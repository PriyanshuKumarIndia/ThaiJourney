package travel.thai.booking;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.sql.Date;
import java.time.LocalDate;
import java.util.*;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import travel.thai.pricing.QuoteController;
import static travel.thai.catalog.CatalogController.one;
import static travel.thai.shared.CommerceSupport.*;

@RestController
@RequestMapping("/api/v1/bookings")
public class BookingController {
    public static final String VIEW = """
        select b.id,b.reference,b.status,b.supplier_status,b.financial_status,b.hold_expires_at,b.created_at,
            q.travel_start,q.travel_end,q.total_minor,q.currency,b.snapshot->>'title' title
        from booking b join quote q on q.id=b.quote_id
        """;
    private final JdbcTemplate db;
    private final ObjectMapper mapper;
    public BookingController(JdbcTemplate db,ObjectMapper mapper) { this.db=db; this.mapper=mapper; }

    public record Traveller(@NotBlank @Size(max=100) String name) {}
    public record Contact(@NotBlank @Email @Size(max=160) String email,@Size(max=30) String phone) {}
    public record Create(@NotNull UUID quoteId,@Min(1) int quoteVersion,
        @NotEmpty @Size(max=20) List<@NotNull @Valid Traveller> travellers,@NotNull @Valid Contact contact,
        @Min(1) int acceptedPolicyVersion) {}
    public record Cancellation(@NotBlank @Size(max=1500) String reason) {}

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String,Object> create(@AuthenticationPrincipal Jwt user,@RequestHeader("Idempotency-Key") String key,
        @Valid @RequestBody Create req) {
        if(!key.matches("[A-Za-z0-9_-]{12,100}")) throw invalid("Invalid idempotency key.");
        String subject=user.getSubject(), requestHash=hash(json(mapper,req));
        int inserted=db.update("insert into idempotency(subject,operation,key,payload_hash) values (?,'booking',?,?) on conflict do nothing",
            subject,key,requestHash);
        if(inserted==0){
            var saved=one(db.queryForList("select payload_hash,result_id from idempotency where subject=? and operation='booking' and key=?",subject,key));
            if(!requestHash.equals(saved.get("payload_hash"))) throw conflict("Idempotency key was used for a different booking.");
            return detail(user,(UUID)saved.get("result_id"));
        }
        var quote=one(db.queryForList("""
            select q.*,q.expires_at>now() valid,q.snapshot->>'basis' basis,q.snapshot->>'mode' mode,
              jsonb_array_length(q.child_ages)+q.adults travellers from quote q
            where q.id=? and q.customer_subject=? for update of q
            """,req.quoteId(),subject));
        if(!quote.get("status").equals("ACCEPTED") || !Boolean.TRUE.equals(quote.get("valid")) ||
            !quote.get("version").equals(req.quoteVersion()) || !quote.get("policy_version").equals(req.acceptedPolicyVersion()))
            throw conflict("Accept the latest valid quote and cancellation terms.");
        if(!quote.get("travellers").equals(req.travellers().size())) throw invalid("Enter one traveller name per guest.");
        boolean instant="INSTANT".equals(quote.get("mode"));
        UUID id=UUID.randomUUID();
        String reference="TJ-"+id.toString().replace("-","").substring(0,12).toUpperCase(Locale.ROOT);
        db.update("""
            insert into booking(id,reference,customer_subject,quote_id,status,supplier_status,hold_expires_at,snapshot,contact,travellers,supplier_reference)
            select ?,?,?,id,'PENDING_PAYMENT','CONFIRMED',now()+interval '20 minutes',snapshot,?::jsonb,?::jsonb,snapshot->>'supplierReference' from quote where id=?
            """,id,reference,subject,json(mapper,req.contact()),json(mapper,req.travellers()),req.quoteId());
        LocalDate start=((Date)quote.get("travel_start")).toLocalDate(), end=((Date)quote.get("travel_end")).toLocalDate();
        if(instant){
            long days=QuoteController.stockDays(start,end,(String)quote.get("basis"));
            int units=(int)quote.get("units");
            Object product=quote.get("product_id");
            for(long offset=0;offset<days;offset++){
                LocalDate date=start.plusDays(offset);
                if(db.update("update inventory set held=held+? where product_id=? and service_date=? and capacity-held-confirmed>=?",units,product,date,units)!=1)
                    throw conflict("Availability changed. Please choose new travel dates.");
                db.update("insert into hold_item values (?,?,?,?)",id,product,date,units);
            }
        }
        long total=((Number)quote.get("total_minor")).longValue(), deposit=((Number)quote.get("deposit_minor")).longValue();
        db.update("insert into payment_schedule(booking_id,milestone,amount_minor,due_at) values (?,?,?,now()+interval '20 minutes')",id,deposit==total?"FULL":"DEPOSIT",deposit);
        if(total>deposit) db.update("""
            insert into payment_schedule(booking_id,milestone,amount_minor,due_at)
            values (?,'BALANCE',?,greatest(now(),cast(? as date)::timestamp at time zone 'Asia/Bangkok'))
            """,id,total-deposit,start.minusDays(15));
        db.update("update quote set status='BOOKED' where id=?",req.quoteId());
        db.update("update idempotency set result_id=? where subject=? and operation='booking' and key=?",id,subject,key);
        return detail(user,id);
    }
    @GetMapping
    public List<Map<String,Object>> list(@AuthenticationPrincipal Jwt user) {
        return db.queryForList(VIEW+" where b.customer_subject=? order by b.created_at desc limit 100",user.getSubject());
    }
    @GetMapping("/{id}")
    public Map<String,Object> detail(@AuthenticationPrincipal Jwt user,@PathVariable UUID id) {
        return one(db.queryForList(VIEW+" where b.id=? and b.customer_subject=?",id,user.getSubject()));
    }
    @GetMapping("/{id}/payment-schedule")
    List<Map<String,Object>> schedule(@AuthenticationPrincipal Jwt user,@PathVariable UUID id) {
        detail(user,id);
        return db.queryForList("select id,milestone,amount_minor,due_at,status from payment_schedule where booking_id=? order by case when milestone='BALANCE' then 1 else 0 end",id);
    }
    @PostMapping("/{id}/cancellation-requests")
    @Transactional
    @ResponseStatus(HttpStatus.CREATED)
    void cancellation(@AuthenticationPrincipal Jwt user,@PathVariable UUID id,@Valid @RequestBody Cancellation req) {
        var booking=one(db.queryForList("select status from booking where id=? and customer_subject=? for update",id,user.getSubject()));
        if(!List.of("CONFIRMED","PENDING_PAYMENT").contains(booking.get("status"))) throw conflict("This booking cannot be cancelled.");
        if(db.update("insert into cancellation_request(booking_id,reason) values (?,?) on conflict do nothing",id,req.reason())==0)
            throw conflict("A cancellation request already exists.");
    }
    @Scheduled(fixedDelay=30000)
    @Transactional
    public void expireHolds() {
        var expired=db.queryForList("select id from booking where status='PENDING_PAYMENT' and hold_expires_at<=now() order by id limit 1 for update skip locked",UUID.class);
        for(UUID id:expired){
            adjustInventory(db,id,false,false);
            db.update("update booking set status='EXPIRED' where id=?",id);
        }
        db.update("update quote set status='EXPIRED' where expires_at<=now() and status in ('OFFERED','ACCEPTED')");
    }
    public static void adjustInventory(JdbcTemplate db,UUID id,boolean wasConfirmed,boolean capture) {
        var items=db.queryForList("select product_id,service_date,quantity from hold_item where booking_id=? order by product_id,service_date",id);
        for(var item:items){
            int quantity=(int)item.get("quantity");
            db.update("update inventory set held=held-?,confirmed=confirmed+? where product_id=? and service_date=?",
                wasConfirmed?0:quantity,capture?quantity:(wasConfirmed?-quantity:0),item.get("product_id"),item.get("service_date"));
        }
    }
}
