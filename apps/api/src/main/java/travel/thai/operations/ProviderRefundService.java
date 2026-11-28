package travel.thai.operations;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import travel.thai.payment.RazorpaySandbox;
import static travel.thai.catalog.CatalogController.one;
import static travel.thai.shared.CommerceSupport.conflict;

@Service
class ProviderRefundService {
    private static final Logger log=LoggerFactory.getLogger(ProviderRefundService.class);
    private final JdbcTemplate db;
    private final TransactionTemplate transaction;
    private final RazorpaySandbox gateway;
    private record Intent(UUID id,UUID bookingId,String providerPayment,long amount,String status,boolean created){}
    ProviderRefundService(JdbcTemplate db,TransactionTemplate transaction,RazorpaySandbox gateway){
        this.db=db;this.transaction=transaction;this.gateway=gateway;
    }

    Map<String,Object> refund(String actor,UUID paymentId,long amount,UUID key){
        if(!gateway.enabled())throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Razorpay refunds are disabled.");
        if(key==null)throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"A UUID Idempotency-Key is required for refunds.");
        var intent=transaction.execute(tx->reserve(actor,paymentId,amount,key));
        if(!intent.created())return response(intent.id(),intent.status());
        try{
            String status=applyResult(intent,gateway.createRefund(intent.providerPayment(),intent.id(),intent.amount()));
            return response(intent.id(),status);
        }catch(ResponseStatusException ex){
            // The provider may have accepted the request. Never repeat the POST after an ambiguous outcome.
            log.warn("Razorpay refund {} awaits reconciliation (status {})",intent.id(),ex.getStatusCode().value());
            return response(intent.id(),"PENDING");
        }
    }

    private Intent reserve(String actor,UUID paymentId,long amount,UUID key){
        UUID bookingId=(UUID)one(db.queryForList("""
            select s.booking_id from payment p join payment_schedule s on s.id=p.schedule_id
                where p.id=? and p.provider='razorpay'
            """,paymentId)).get("booking_id");
        var booking=one(db.queryForList("select status from booking where id=? for update",bookingId));
        var payment=one(db.queryForList("select status,amount_minor,provider_payment_id from payment where id=? for update",paymentId));
        String providerPayment=(String)payment.get("provider_payment_id");
        var previous=db.queryForList("select id,status,amount_minor from refund where payment_id=? and request_key=?",paymentId,key);
        if(!previous.isEmpty()){
            var existing=previous.getFirst();
            if(amount!=((Number)existing.get("amount_minor")).longValue())throw conflict("Refund key was reused with a different amount.");
            return new Intent((UUID)existing.get("id"),bookingId,providerPayment,amount,(String)existing.get("status"),false);
        }
        if(providerPayment==null || (!"REVIEW".equals(payment.get("status")) &&
            !("CANCELLED".equals(booking.get("status")) && "SUCCESS".equals(payment.get("status")))))
            throw conflict("Refunds require a verified capture on a cancelled booking or a payment under review.");
        long reserved=db.queryForObject("select coalesce(sum(amount_minor),0) from refund where payment_id=? and status<>'FAILED'",Long.class,paymentId);
        if(amount>((Number)payment.get("amount_minor")).longValue()-reserved)throw conflict("Refund exceeds available captured funds.");
        UUID id=db.queryForObject("""
            insert into refund(payment_id,amount_minor,status,request_key,reconcile_after)
            values (?,?,'PENDING',?,now()+interval '1 minute') returning id
            """,UUID.class,paymentId,amount,key);
        db.update("insert into audit_log(actor,action,target) values (?,'RAZORPAY_REFUND_REQUESTED',?)",actor,id);
        return new Intent(id,bookingId,providerPayment,amount,"PENDING",true);
    }

    @Scheduled(fixedDelay=45_000)
    void reconcile(){
        if(!gateway.enabled())return;
        var due=db.queryForList("""
            with due as (
                select r.id,p.provider_payment_id,s.booking_id from refund r join payment p on p.id=r.payment_id
                join payment_schedule s on s.id=p.schedule_id
                where r.status='PENDING' and p.provider='razorpay' and r.reconcile_after<=now()
                order by r.reconcile_after limit 5 for update of r skip locked
            )
            update refund r set reconcile_after=now()+interval '5 minutes' from due where r.id=due.id
            returning r.id,r.amount_minor,due.provider_payment_id,due.booking_id
            """);
        for(var row:due){
            var intent=new Intent((UUID)row.get("id"),(UUID)row.get("booking_id"),(String)row.get("provider_payment_id"),
                ((Number)row.get("amount_minor")).longValue(),"PENDING",false);
            try{gateway.findRefund(intent.providerPayment(),intent.id()).ifPresent(result->applyResult(intent,result));}
            catch(ResponseStatusException ex){log.warn("Razorpay refund {} requires reconciliation (status {})",intent.id(),ex.getStatusCode().value());}
        }
    }

    private String applyResult(Intent intent,JsonNode result){
        if(result==null || !intent.id().toString().equals(result.path("receipt").asText())
            || !intent.providerPayment().equals(result.path("payment_id").asText())
            || intent.amount()!=result.path("amount").asLong() || !"INR".equals(result.path("currency").asText())
            || !result.path("id").asText().matches("rfnd_[A-Za-z0-9]+"))throw conflict("Refund response did not match the stored intent.");
        String status=switch(result.path("status").asText()){
            case "processed"->"SUCCESS";case "failed"->"FAILED";case "pending"->"PENDING";
            default->throw conflict("Unknown Razorpay refund status.");
        };
        return transaction.execute(tx->{
            db.queryForList("select id from booking where id=? for update",intent.bookingId());
            int updated=db.update("""
                update refund set status=?,provider_refund_id=? where id=? and status='PENDING'
                and (provider_refund_id is null or provider_refund_id=?)
                """,status,result.path("id").asText(),intent.id(),result.path("id").asText());
            if(updated==0)return db.queryForObject("select status from refund where id=?",String.class,intent.id());
            if(status.equals("SUCCESS")){
                db.update("""
                    update booking b set financial_status=case
                      when totals.refunded>=totals.captured then 'REFUNDED' else 'PARTIALLY_REFUNDED' end
                    from (select coalesce(sum(p.amount_minor),0) captured,
                        coalesce(sum((select coalesce(sum(r.amount_minor),0) from refund r where r.payment_id=p.id and r.status='SUCCESS')),0) refunded
                        from payment p join payment_schedule s on s.id=p.schedule_id
                        where s.booking_id=? and p.status='SUCCESS') totals
                    where b.id=? and b.status='CANCELLED' and totals.refunded>0
                    """,intent.bookingId(),intent.bookingId());
            }
            return status;
        });
    }
    private static Map<String,Object> response(UUID id,String status){return Map.of("id",id,"status",status);}
}
