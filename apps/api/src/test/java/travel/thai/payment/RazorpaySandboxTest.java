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
}
