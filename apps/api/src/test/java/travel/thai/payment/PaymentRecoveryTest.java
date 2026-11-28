package travel.thai.payment;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.mockito.Mockito.*;

class PaymentRecoveryTest {
    private final JdbcTemplate db=mock(JdbcTemplate.class);
    private final RazorpaySandbox razorpay=mock(RazorpaySandbox.class);
    private final PaymentController payments=mock(PaymentController.class);
    private final PaymentRecovery recovery=new PaymentRecovery(db,razorpay,payments);
    private final ObjectMapper json=new ObjectMapper();

    @Test void demoDoesNotPollTheProvider(){
        recovery.reconcile();
        verifyNoInteractions(db,payments);
    }
    @Test void pollsPendingOrdersAndRecoversVerifiedCreationReceipts()throws Exception{
        UUID created=UUID.randomUUID(), invalid=UUID.randomUUID(), missing=UUID.randomUUID();
        var capture=json.readTree("{\"id\":\"pay_valid\"}");
        when(razorpay.enabled()).thenReturn(true);
        when(db.queryForList(anyString())).thenReturn(List.of(intent(created),intent(invalid),intent(missing),
            Map.of("id",UUID.randomUUID(),"status","PENDING","provider_order_id","order_paid"),
            Map.of("id",UUID.randomUUID(),"status","PENDING","provider_order_id","order_unpaid")));
        when(razorpay.findOrder(created)).thenReturn(Optional.of(json.readTree("{\"id\":\"order_ok\",\"amount\":100,\"currency\":\"INR\"}")));
        when(razorpay.findOrder(invalid)).thenReturn(Optional.of(json.readTree("{\"id\":\"order_bad\",\"amount\":990,\"currency\":\"INR\"}")));
        when(razorpay.findOrder(missing)).thenReturn(Optional.empty());
        when(razorpay.capturedPayment("order_paid")).thenReturn(Optional.of(capture));
        when(razorpay.capturedPayment("order_unpaid")).thenReturn(Optional.empty());
        recovery.reconcile();
        verify(db).update(contains("status='PENDING'"),eq("order_ok"),eq(created));
        verify(db,never()).update(anyString(),eq("order_bad"),eq(invalid));
        verify(payments).recordReconciledCapture("order_paid",capture);
        verifyNoMoreInteractions(payments);
    }
    private Map<String,Object> intent(UUID id){return Map.of("id",id,"status","CREATED","amount_minor",100L,"currency","INR");}
}
