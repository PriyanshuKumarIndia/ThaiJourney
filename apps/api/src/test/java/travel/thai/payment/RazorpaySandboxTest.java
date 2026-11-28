package travel.thai.payment;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class RazorpaySandboxTest {
    private static final String HOOK="fictional-test-webhook-signing-secret";
    private static final String BASE="https://api.razorpay.com/v1";
    @Test void refusesLiveOrMissingCredentials(){
        assertThrows(IllegalStateException.class,()->new RazorpaySandbox("razorpay-sandbox","rzp_live_example","test",HOOK));
        assertThrows(IllegalStateException.class,()->new RazorpaySandbox("razorpay-sandbox","rzp_test_example","",HOOK));
        assertThrows(IllegalStateException.class,()->new RazorpaySandbox("razorpay-sandbox","rzp_test_example","test","short"));
        assertFalse(new RazorpaySandbox("disabled","","","").verify("{}",null));
    }
    @Test void sandboxChecksOrdersPaymentsAndSignedBodies(){
        var builder=RestClient.builder();
        var server=MockRestServiceServer.bindTo(builder).build();
        var adapter=new RazorpaySandbox("razorpay-sandbox","rzp_test_example","credential",HOOK,builder);
        assertTrue(adapter.enabled());
        assertEquals("rzp_test_example",adapter.key());
        assertTrue(adapter.verify("{}",DemoGateway.signature("{}",HOOK)));
        assertFalse(adapter.verify("{}",DemoGateway.signature("[]",HOOK)));
        assertFalse(adapter.verify("{}",null));
        UUID receipt=UUID.randomUUID();
        server.expect(requestTo(BASE+"/orders")).andExpect(jsonPath("$.receipt").value(receipt.toString())).andExpect(jsonPath("$.amount").value(123))
            .andRespond(withSuccess("{\"id\":\"order_abc\",\"amount\":123,\"currency\":\"INR\"}",MediaType.APPLICATION_JSON));
        server.expect(requestTo(BASE+"/orders")).andRespond(withSuccess("{\"id\":\"order_abc\",\"amount\":12,\"currency\":\"INR\"}",MediaType.APPLICATION_JSON));
        server.expect(requestTo(BASE+"/orders")).andRespond(withServerError());
        server.expect(requestTo(BASE+"/payments/pay_valid")).andRespond(withSuccess("{\"status\":\"captured\"}",MediaType.APPLICATION_JSON));
        server.expect(requestTo(BASE+"/payments/pay_failed")).andRespond(withServerError());
        assertEquals("order_abc",adapter.order(receipt,123));
        assertEquals(409,assertThrows(ResponseStatusException.class,()->adapter.order(receipt,123)).getStatusCode().value());
        assertEquals(502,assertThrows(ResponseStatusException.class,()->adapter.order(receipt,123)).getStatusCode().value());
        assertEquals("captured",adapter.payment("pay_valid").path("status").asText());
        assertEquals(409,assertThrows(ResponseStatusException.class,()->adapter.payment("unknown")).getStatusCode().value());
        assertEquals(502,assertThrows(ResponseStatusException.class,()->adapter.payment("pay_failed")).getStatusCode().value());
        server.verify();
    }
    @Test void webhookRejectsInvalidOrUnreconciledEventsBeforePersistence()throws Exception{
        var db=mock(JdbcTemplate.class);
        var tx=mock(TransactionTemplate.class);
        var adapter=mock(RazorpaySandbox.class);
        var mapper=new ObjectMapper();
        var controller=new PaymentController(db,mapper,mock(DemoGateway.class),adapter,tx);
        assertEquals(401,assertThrows(ResponseStatusException.class,()->controller.razorpayWebhook("{}","bad","id")).getStatusCode().value());
        when(adapter.verify(anyString(),eq("valid"))).thenReturn(true);
        assertEquals(401,assertThrows(ResponseStatusException.class,()->controller.razorpayWebhook("{}","valid",null)).getStatusCode().value());
        assertEquals(422,assertThrows(ResponseStatusException.class,()->controller.razorpayWebhook("[","valid","id")).getStatusCode().value());
        assertEquals(422,assertThrows(ResponseStatusException.class,()->controller.razorpayWebhook("[]","valid","id")).getStatusCode().value());
        assertEquals(Map.of("status","IGNORED"),controller.razorpayWebhook("{\"event\":\"account.ignored\"}","valid","id"));
        String raw="""
            {"event":"payment.captured","payload":{"payment":{"entity":{"id":"pay_valid","order_id":"order_abc","amount":123,"currency":"INR"}}}}
            """;
        when(adapter.payment("pay_valid")).thenReturn(mapper.readTree("""
            {"order_id":"order_abc","amount":125,"currency":"INR","status":"captured"}
            """));
        assertEquals(409,assertThrows(ResponseStatusException.class,()->controller.razorpayWebhook(raw,"valid","id")).getStatusCode().value());
        verifyNoInteractions(db,tx);
    }
    @Test void reconcilesOrdersAndRefundsByReceiptRatherThanCreatingDuplicates()throws Exception{
        var builder=RestClient.builder();
        var server=MockRestServiceServer.bindTo(builder).build();
        var adapter=new RazorpaySandbox("razorpay-sandbox","rzp_test_example","credential",HOOK,builder);
        UUID receipt=UUID.randomUUID();
        String request=BASE+"/orders?receipt="+receipt+"&count=100";
        server.expect(requestTo(request)).andRespond(withSuccess("""
            {"items":[{"receipt":"another-receipt","id":"order_other"},{"receipt":"%s","id":"order_abc"}]}
            """.formatted(receipt),MediaType.APPLICATION_JSON));
        server.expect(requestTo(request)).andRespond(withSuccess("{\"items\":[]}",MediaType.APPLICATION_JSON));
        server.expect(requestTo(request)).andRespond(withSuccess("""
            {"items":[{"receipt":"%s"},{"receipt":"%s"}]}
            """.formatted(receipt,receipt),MediaType.APPLICATION_JSON));
        server.expect(requestTo(BASE+"/orders/order_abc/payments")).andRespond(withSuccess("""
            {"items":[{"status":"failed"},{"id":"pay_valid","status":"captured"}]}
            """,MediaType.APPLICATION_JSON));
        server.expect(requestTo(BASE+"/orders/order_empty/payments")).andRespond(withSuccess("{\"items\":[]}",MediaType.APPLICATION_JSON));
        server.expect(requestTo(BASE+"/orders/order_invalid/payments")).andRespond(withSuccess("{}",MediaType.APPLICATION_JSON));
        server.expect(requestTo(BASE+"/payments/pay_valid/refund")).andExpect(jsonPath("$.receipt").value(receipt.toString()))
            .andExpect(jsonPath("$.amount").value(123)).andRespond(withServerError());
        server.expect(requestTo(BASE+"/payments/pay_valid/refunds?count=100")).andRespond(withSuccess("""
            {"items":[{"id":"rfnd_valid","receipt":"%s","status":"processed"}]}
            """.formatted(receipt),MediaType.APPLICATION_JSON));
        server.expect(requestTo(BASE+"/payments/pay_missing/refunds?count=100")).andRespond(withServerError());
        assertEquals("order_abc",adapter.findOrder(receipt).orElseThrow().path("id").asText());
        assertTrue(adapter.findOrder(receipt).isEmpty());
        assertThrows(ResponseStatusException.class,()->adapter.findOrder(receipt));
        assertEquals("pay_valid",adapter.capturedPayment("order_abc").orElseThrow().path("id").asText());
        assertTrue(adapter.capturedPayment("order_empty").isEmpty());
        assertThrows(ResponseStatusException.class,()->adapter.capturedPayment("order_invalid"));
        assertThrows(ResponseStatusException.class,()->adapter.capturedPayment("invalid"));
        assertThrows(ResponseStatusException.class,()->adapter.createRefund("pay_valid",receipt,123));
        assertEquals("rfnd_valid",adapter.findRefund("pay_valid",receipt).orElseThrow().path("id").asText());
        assertThrows(ResponseStatusException.class,()->adapter.findRefund("pay_missing",receipt));
        assertThrows(ResponseStatusException.class,()->adapter.findRefund("invalid",receipt));
        server.verify();
    }
}
