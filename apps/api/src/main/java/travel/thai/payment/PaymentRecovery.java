package travel.thai.payment;

import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import static travel.thai.shared.CommerceSupport.conflict;

@Service
class PaymentRecovery {
    private static final Logger log=LoggerFactory.getLogger(PaymentRecovery.class);
    private final JdbcTemplate db;
    private final RazorpaySandbox razorpay;
    private final PaymentController payments;
    PaymentRecovery(JdbcTemplate db,RazorpaySandbox razorpay,PaymentController payments){
        this.db=db;this.razorpay=razorpay;this.payments=payments;
    }
    @Scheduled(fixedDelay=30_000)
    void reconcile(){
        if(!razorpay.enabled())return;
        var due=db.queryForList("""
            with due as (
                select id from payment where provider='razorpay' and status in ('CREATED','PENDING','FAILED')
                    and reconcile_after<=now() and created_at>now()-interval '7 days'
                order by reconcile_after limit 5 for update skip locked
            )
            update payment p set reconcile_after=now()+interval '2 minutes' from due where p.id=due.id
            returning p.id,p.provider_order_id,p.status,p.amount_minor,p.currency
            """);
        for(var row:due){
            try{ recover(row); }
            catch(ResponseStatusException ex){log.warn("Razorpay payment {} requires reconciliation (status {})",row.get("id"),ex.getStatusCode().value());}
        }
    }
    private void recover(Map<String,Object> row){
        UUID id=(UUID)row.get("id");
        if("CREATED".equals(row.get("status"))){
            razorpay.findOrder(id).ifPresent(order->{
                String remote=order.path("id").asText();
                if(!remote.matches("order_[A-Za-z0-9]+") || order.path("amount").asLong()!=((Number)row.get("amount_minor")).longValue()
                    || !row.get("currency").equals(order.path("currency").asText()))
                    throw conflict("Recovered Razorpay order does not match the payment intent.");
                db.update("update payment set provider_order_id=?,status='PENDING',reconcile_after=now() where id=? and status='CREATED'",remote,id);
            });
            return;
        }
        String order=(String)row.get("provider_order_id");
        razorpay.capturedPayment(order).ifPresent(payment->payments.recordReconciledCapture(order,payment));
    }
}
