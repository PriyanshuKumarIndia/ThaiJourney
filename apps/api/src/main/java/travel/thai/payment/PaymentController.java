package travel.thai.payment;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import travel.thai.booking.BookingController;
import static travel.thai.catalog.CatalogController.one;
import static travel.thai.shared.CommerceSupport.*;

@RestController
@RequestMapping("/api/v1")
public class PaymentController {
    private static final String PAYMENT_VIEW="select id,provider,provider_order_id,amount_minor,currency,status from payment";
    private final JdbcTemplate db;
    private final ObjectMapper mapper;
    private final DemoGateway gateway;
    private final RazorpaySandbox razorpay;
    private final TransactionTemplate transaction;
    public PaymentController(JdbcTemplate db,ObjectMapper mapper,DemoGateway gateway,RazorpaySandbox razorpay,TransactionTemplate transaction){
        this.db=db;this.mapper=mapper;this.gateway=gateway;this.razorpay=razorpay;this.transaction=transaction;
    }
    public record Start(@NotNull UUID milestoneId) {}
    public record Event(String id,String orderId,String paymentId,String currency,long amountMinor,String status) {}
    public record Simulate(@NotNull UUID paymentId, boolean success) {}

    @PostMapping("/bookings/{id}/payments")
    Map<String,Object> start(@AuthenticationPrincipal Jwt user,@PathVariable UUID id,@Valid @RequestBody Start req){
        if(!razorpay.enabled())gateway.requireEnabled();
        var payment=transaction.execute(tx->startIntent(user,id,req));
        if(!razorpay.enabled())return payment;
        UUID paymentId=(UUID)payment.get("id");
        if(Boolean.TRUE.equals(payment.remove("new_intent"))){
            String order=razorpay.order(paymentId,((Number)payment.get("amount_minor")).longValue());
            db.update("update payment set provider_order_id=?,status='PENDING' where id=? and status='CREATED'",order,paymentId);
            payment=one(db.queryForList(PAYMENT_VIEW+" where id=?",paymentId));
        }else if(payment.get("status").equals("CREATED")){
            throw conflict("A sandbox order is being created or requires review.");
        }
        payment.put("checkout_key",razorpay.key());
        return payment;
    }
    private Map<String,Object> startIntent(Jwt user,UUID id,Start req){
        var b=one(db.queryForList("select status,hold_expires_at>now() valid from booking where id=? and customer_subject=? for update",id,user.getSubject()));
        var schedule=one(db.queryForList("select milestone,status,amount_minor from payment_schedule where id=? and booking_id=?",req.milestoneId(),id));
        boolean balance=schedule.get("milestone").equals("BALANCE");
        if(!schedule.get("status").equals("DUE") || (balance?!b.get("status").equals("CONFIRMED"):!b.get("status").equals("PENDING_PAYMENT") || !Boolean.TRUE.equals(b.get("valid"))))
            throw conflict("This payment is unavailable.");
        var pending=db.queryForList(PAYMENT_VIEW+" where schedule_id=? and status in ('PENDING','CREATED')",req.milestoneId());
        if(!pending.isEmpty()){
            String expected=razorpay.enabled()?"razorpay":"demo";
            if(!expected.equals(pending.getFirst().get("provider")))throw conflict("This payment was created with a different provider.");
            return pending.getFirst();
        }
        UUID paymentId=db.queryForObject("""
            insert into payment(schedule_id,provider,provider_order_id,amount_minor,currency,status)
            values (?,?,?,?,'INR',?) returning id
            """,UUID.class,req.milestoneId(),razorpay.enabled()?"razorpay":"demo",(razorpay.enabled()?"intent_":"demo_")+UUID.randomUUID(),
            schedule.get("amount_minor"),razorpay.enabled()?"CREATED":"PENDING");
        var result=one(db.queryForList(PAYMENT_VIEW+" where id=?",paymentId));
        if(razorpay.enabled())result.put("new_intent",true);
        return result;
    }

    @PostMapping("/bookings/{id}/payments/simulate")
    @Transactional
    Map<String,Object> simulate(@AuthenticationPrincipal Jwt user,@PathVariable UUID id,@Valid @RequestBody Simulate req) {
        gateway.requireEnabled();
        var p=one(db.queryForList("""
            select p.provider_order_id,p.amount_minor,p.currency from payment p
            join payment_schedule s on s.id=p.schedule_id join booking b on b.id=s.booking_id
            where p.id=? and b.id=? and b.customer_subject=? and p.provider='demo'
            """,req.paymentId(),id,user.getSubject()));
        String status=req.success()?"SUCCESS":"FAILED";
        String body=json(mapper,new Event(req.paymentId()+"-"+status,(String)p.get("provider_order_id"),
            "demo_payment_"+req.paymentId(),(String)p.get("currency"),((Number)p.get("amount_minor")).longValue(),status));
        return processSigned(body,gateway.sign(body));
    }
    @PostMapping("/webhooks/payments/demo")
    @Transactional
    Map<String,Object> webhook(@RequestBody String body,@RequestHeader(value="X-Demo-Signature",required=false) String signature){
        return processSigned(body,signature);
    }
    @PostMapping("/webhooks/payments/razorpay")
    Map<String,Object> razorpayWebhook(@RequestBody String body,
        @RequestHeader(value="X-Razorpay-Signature",required=false) String signature,
        @RequestHeader(value="X-Razorpay-Event-Id",required=false) String eventId){
        if(body.length()>32768 || !razorpay.verify(body,signature) || eventId==null || eventId.length()>120)
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Invalid Razorpay signature or event ID.");
        com.fasterxml.jackson.databind.JsonNode payload;
        try{payload=mapper.readTree(body);}catch(com.fasterxml.jackson.core.JsonProcessingException ex){throw invalid("Malformed Razorpay event.");}
        if(payload==null || !payload.isObject())throw invalid("Malformed Razorpay event.");
        var type=payload.path("event").asText();
        if(!List.of("payment.captured","payment.failed").contains(type))return Map.of("status","IGNORED");
        var entity=payload.path("payload").path("payment").path("entity");
        String orderId=entity.path("order_id").asText(),paymentId=entity.path("id").asText();
        String expected=type.equals("payment.captured")?"captured":"failed";
        var verified=razorpay.payment(paymentId);
        if(verified==null || !verified.path("order_id").asText().equals(orderId) || !verified.path("status").asText().equals(expected)
            || verified.path("amount").asLong()!=entity.path("amount").asLong() || !verified.path("currency").asText().equals(entity.path("currency").asText()))
            throw conflict("Razorpay event could not be reconciled.");
        var event=new Event(eventId,orderId,paymentId,verified.path("currency").asText(),verified.path("amount").asLong(),expected.equals("captured")?"SUCCESS":"FAILED");
        return transaction.execute(tx->record(event,body,"razorpay"));
    }
    private Map<String,Object> processSigned(String body,String signature){
        gateway.requireEnabled();
        if(body.length()>8192 || !gateway.verifies(body,signature))
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Invalid payment signature.");
        Event e;
        try{e=mapper.readValue(body,Event.class);}
        catch(com.fasterxml.jackson.core.JsonProcessingException ex){throw invalid("Malformed payment event.");}
        if(e==null || e.id()==null || e.id().length()>120 || e.orderId()==null || e.paymentId()==null ||
            e.status()==null || !List.of("SUCCESS","FAILED").contains(e.status())) throw invalid("Invalid payment event.");
        return record(e,body,gateway.provider());
    }
    private Map<String,Object> record(Event e,String body,String provider){
        String digest=hash(body);
        if(db.update("insert into payment_event(provider,event_id,payload_hash,processing_status) values (?,?,?,'RECEIVED') on conflict do nothing",provider,e.id(),digest)==0){
            var prior=one(db.queryForList("select payload_hash,processing_status from payment_event where provider=? and event_id=?",provider,e.id()));
            if(!digest.equals(prior.get("payload_hash"))) throw conflict("The event ID was used with a different payload.");
            return Map.of("status",prior.get("processing_status"),"duplicate",true);
        }
        UUID id=(UUID)one(db.queryForList("""
            select s.booking_id from payment p join payment_schedule s on s.id=p.schedule_id where p.provider_order_id=? and p.provider=?
            """,e.orderId(),provider)).get("booking_id");
        var b=one(db.queryForList("select status,hold_expires_at>now() valid from booking where id=? for update",id));
        var p=one(db.queryForList("""
            select p.id,p.schedule_id,p.status,p.amount_minor,p.currency,s.milestone,s.status schedule_status
            from payment p join payment_schedule s on s.id=p.schedule_id where p.provider_order_id=? for update of p
            """,e.orderId()));
        if(e.amountMinor()!=((Number)p.get("amount_minor")).longValue() || !p.get("currency").equals(e.currency()))
            throw conflict("Payment amount or currency mismatch.");
        String result="IGNORED";
        boolean balance=p.get("milestone").equals("BALANCE");
        if(p.get("status").equals("PENDING") && e.status().equals("FAILED")){
            if(provider.equals("razorpay")){
                result="RETRY_AVAILABLE";
            }else{
                db.update("update payment set status='FAILED' where id=?",p.get("id"));
                result="FAILED";
            }
        }else if(List.of("PENDING","FAILED").contains(p.get("status")) && e.status().equals("SUCCESS")){
            boolean bookingActive=balance ? b.get("status").equals("CONFIRMED") :
                b.get("status").equals("PENDING_PAYMENT") && Boolean.TRUE.equals(b.get("valid"));
            Long other=db.queryForObject("select count(*) from payment where schedule_id=? and id<>? and status in ('CREATED','PENDING','SUCCESS','LATE')",Long.class,p.get("schedule_id"),p.get("id"));
            boolean allowed=bookingActive && p.get("schedule_status").equals("DUE") && other==0;
            if(!allowed){
                db.update("update payment set status='REVIEW',provider_payment_id=? where id=?",e.paymentId(),p.get("id"));
                db.update("insert into outbox(event_type,booking_id) values ('PAYMENT_REVIEW',?)",id);
                result="MANUAL_REVIEW";
            } else {
                db.update("update payment set status='SUCCESS',provider_payment_id=? where id=?",e.paymentId(),p.get("id"));
                db.update("update payment_schedule set status='PAID' where id=?",p.get("schedule_id"));
                if(!balance){
                    BookingController.adjustInventory(db,id,false,true);
                    db.update("insert into outbox(event_type,booking_id) values ('BOOKING_CONFIRMED',?)",id);
                }
                boolean partial=p.get("milestone").equals("DEPOSIT");
                db.update("update booking set status='CONFIRMED',financial_status=?,hold_expires_at=null where id=?",partial?"PARTIALLY_PAID":"PAID",id);
                result="SUCCESS";
            }
        }
        db.update("update payment_event set processing_status=? where provider=? and event_id=?",result,provider,e.id());
        return Map.of("status",result);
    }
    void recordReconciledCapture(String order,com.fasterxml.jackson.databind.JsonNode payment){
        String paymentId=payment.path("id").asText();
        if(!paymentId.matches("pay_[A-Za-z0-9]+") || !order.equals(payment.path("order_id").asText())
            || !"captured".equals(payment.path("status").asText()))
            throw conflict("Razorpay capture does not match the order.");
        var event=new Event("reconciled-"+paymentId,order,paymentId,payment.path("currency").asText(),payment.path("amount").asLong(),"SUCCESS");
        transaction.executeWithoutResult(tx->record(event,json(mapper,event),"razorpay"));
    }
}
