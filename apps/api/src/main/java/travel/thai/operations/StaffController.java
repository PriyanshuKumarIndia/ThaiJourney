package travel.thai.operations;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import travel.thai.booking.BookingController;
import travel.thai.payment.DemoGateway;
import static travel.thai.catalog.CatalogController.one;
import static travel.thai.shared.CommerceSupport.*;

@RestController
@RequestMapping("/api/v1")
public class StaffController {
    private static final String OPS="hasAnyRole('ADMIN','OPERATIONS_MANAGER','SUPPORT_AGENT')";
    private static final String FINANCE="hasAnyRole('ADMIN','FINANCE_MANAGER')";
    private static final String CONTENT="hasAnyRole('ADMIN','CONTENT_EDITOR')";
    private final JdbcTemplate db;
    private final DemoGateway gateway;
    private final ProviderRefundService providerRefunds;
    private final org.springframework.transaction.support.TransactionTemplate transaction;
    public StaffController(JdbcTemplate db,DemoGateway gateway,ProviderRefundService providerRefunds,
        org.springframework.transaction.support.TransactionTemplate transaction){
        this.db=db;this.gateway=gateway;this.providerRefunds=providerRefunds;this.transaction=transaction;
    }
    public record Enquiry(@NotBlank @Size(max=100) String name,@NotBlank @Email @Size(max=160) String email,@NotBlank @Size(max=3000) String message){}
    public record Supplier(@NotBlank @Size(max=140) String name,@Pattern(regexp="[A-Z]{3}") @NotNull String currency,@NotNull @Size(max=300) String contact,boolean active){}
    public record Product(@NotBlank @Pattern(regexp="[a-z0-9]+(-[a-z0-9]+)*") @Size(max=100) String slug,
        @NotBlank @Size(max=170) String title,@NotBlank @Size(max=1500) String description,@NotBlank String city,
        @NotNull @Pattern(regexp="PACKAGE|ACTIVITY|HOTEL|TRANSFER") String type,@Min(0) @Max(30) int nights,
        @Min(1) @Max(100000000) long baseMinor,@Min(1) @Max(100) int depositPercent,
        @NotNull @Pattern(regexp="INSTANT|REQUEST") String mode,boolean published,UUID supplierId){}
    public record Stock(@NotNull UUID productId,@NotNull LocalDate date,@Min(0) @Max(10000) int capacity){}
    public record Offer(@NotBlank @Size(max=120) String supplierReference,boolean approved){}
    public record Refund(@NotNull UUID paymentId,@Min(1) long amountMinor){}

    @PostMapping("/enquiries")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    Map<String,Object> enquiry(@AuthenticationPrincipal Jwt user,@Valid @RequestBody Enquiry req){
        if(user!=null) customer(db,user);
        String email=req.email().strip().toLowerCase(Locale.ROOT);
        db.query("select pg_advisory_xact_lock(hashtext(?))",rs->{},email);
        if(db.queryForObject("select count(*) from enquiry where email=? and created_at>now()-interval '1 hour'",Long.class,email)>=5)
            throw new org.springframework.web.server.ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS,"Please try again later.");
        UUID id=db.queryForObject("insert into enquiry(customer_subject,name,email,message) values (?,?,?,?) returning id",
            UUID.class,user==null?null:user.getSubject(),req.name(),email,req.message());
        return Map.of("id",id,"status","NEW");
    }

    @GetMapping("/admin/dashboard")
    @PreAuthorize("hasAnyRole('ADMIN','OPERATIONS_MANAGER','SUPPORT_AGENT','FINANCE_MANAGER','CONTENT_EDITOR')")
    Map<String,Object> dashboard(){
        return one(db.queryForList("""
            select (select count(*) from enquiry where status='NEW') enquiries,
            (select count(*) from quote where status='REQUESTED') supplier_checks,
            (select count(*) from quote where status='OFFERED' and expires_at between now() and now()+interval '15 minutes') expiring_quotes,
            (select count(*) from payment_schedule s join booking b on b.id=s.booking_id where s.milestone='BALANCE' and s.status='DUE' and s.due_at<now() and b.status='CONFIRMED') overdue_balances,
            (select count(*) from cancellation_request where status='REQUESTED') cancellations
            """));
    }
    @GetMapping("/admin/products")
    @PreAuthorize("hasAnyRole('ADMIN','CONTENT_EDITOR','FINANCE_MANAGER','OPERATIONS_MANAGER')")
    List<Map<String,Object>> products(){
        return db.queryForList("""
            select p.id,p.slug,p.title,p.description,d.slug city,p.type,p.nights,p.base_minor,p.deposit_percent,p.mode,p.published,p.supplier_id
            from product p join destination d on d.id=p.destination_id order by p.title limit 100
            """);
    }
    @PostMapping("/admin/products")
    @PreAuthorize(CONTENT)
    @Transactional
    @ResponseStatus(HttpStatus.CREATED)
    Map<String,Object> createProduct(@AuthenticationPrincipal Jwt user,@Valid @RequestBody Product req){
        UUID id=UUID.randomUUID();
        saveProduct(user,id,req,true);
        return Map.of("id",id);
    }
    @PutMapping("/admin/products/{id}")
    @PreAuthorize(CONTENT)
    @Transactional
    void updateProduct(@AuthenticationPrincipal Jwt user,@PathVariable UUID id,@Valid @RequestBody Product req){saveProduct(user,id,req,false);}
    private void saveProduct(Jwt user,UUID id,Product req,boolean create){
        var city=one(db.queryForList("select id,image from destination where slug=?",req.city()));
        if(req.supplierId()!=null) one(db.queryForList("select id from supplier where id=? and active",req.supplierId()));
        String basis=switch(req.type()){case "HOTEL"->"ROOM_NIGHT";case "TRANSFER"->"VEHICLE";default->"PERSON";};
        if(req.type().equals("HOTEL") && req.nights()==0) throw invalid("Set at least one night for a hotel.");
        int updated=create ? db.update("""
            insert into product(destination_id,supplier_id,slug,title,description,type,nights,base_minor,deposit_percent,mode,published,basis,image,id)
            values (?,?,?,?,?,?,?,?,?,?,?,?,?,?)
            """,city.get("id"),req.supplierId(),req.slug(),req.title(),req.description(),req.type(),req.nights(),req.baseMinor(),req.depositPercent(),req.mode(),req.published(),basis,city.get("image"),id)
            : db.update("""
            update product set destination_id=?,supplier_id=?,slug=?,title=?,description=?,type=?,nights=?,base_minor=?,deposit_percent=?,mode=?,published=?,basis=?,image=? where id=?
            """,city.get("id"),req.supplierId(),req.slug(),req.title(),req.description(),req.type(),req.nights(),req.baseMinor(),req.depositPercent(),req.mode(),req.published(),basis,city.get("image"),id);
        if(updated!=1) throw conflict("Product could not be saved.");
        audit(user,create?"PRODUCT_CREATED":"PRODUCT_UPDATED",id);
    }
    @GetMapping("/admin/suppliers")
    @PreAuthorize("hasAnyRole('ADMIN','OPERATIONS_MANAGER','CONTENT_EDITOR')")
    List<Map<String,Object>> suppliers(){return db.queryForList("select id,name,currency,contact,active from supplier order by name limit 100");}
    @PostMapping("/admin/suppliers")
    @PreAuthorize("hasAnyRole('ADMIN','OPERATIONS_MANAGER')")
    @Transactional
    @ResponseStatus(HttpStatus.CREATED)
    Map<String,Object> supplier(@AuthenticationPrincipal Jwt user,@Valid @RequestBody Supplier req){
        UUID id=db.queryForObject("insert into supplier(name,currency,contact,active) values (?,?,?,?) returning id",
            UUID.class,req.name(),req.currency(),req.contact(),req.active());
        audit(user,"SUPPLIER_CREATED",id);
        return Map.of("id",id);
    }
    @PutMapping("/admin/suppliers/{id}")
    @PreAuthorize("hasAnyRole('ADMIN','OPERATIONS_MANAGER')")
    @Transactional
    void supplierUpdate(@AuthenticationPrincipal Jwt user,@PathVariable UUID id,@Valid @RequestBody Supplier req){
        if(db.update("update supplier set name=?,currency=?,contact=?,active=? where id=?",req.name(),req.currency(),req.contact(),req.active(),id)!=1)
            throw conflict("Supplier could not be updated.");
        audit(user,"SUPPLIER_UPDATED",id);
    }
    @PutMapping("/admin/inventory")
    @PreAuthorize("hasAnyRole('ADMIN','OPERATIONS_MANAGER')")
    @Transactional
    void stock(@AuthenticationPrincipal Jwt user,@Valid @RequestBody Stock req){
        one(db.queryForList("select id from product where id=? and mode='INSTANT'",req.productId()));
        if(db.update("""
            insert into inventory(product_id,service_date,capacity) values (?,?,?)
            on conflict(product_id,service_date) do update set capacity=excluded.capacity
            where inventory.held+inventory.confirmed<=excluded.capacity
            """,req.productId(),req.date(),req.capacity())!=1) throw conflict("Capacity cannot fall below reservations.");
        audit(user,"INVENTORY_UPDATED",req.productId());
    }
    @GetMapping("/admin/inventory")
    @PreAuthorize(OPS)
    List<Map<String,Object>> inventory(){
        return db.queryForList("select i.product_id,p.title,i.service_date,i.capacity,i.held,i.confirmed from inventory i join product p on p.id=i.product_id where i.service_date>=current_date order by i.service_date,p.title limit 100");
    }
    @GetMapping("/admin/enquiries")
    @PreAuthorize(OPS)
    List<Map<String,Object>> enquiries(){return db.queryForList("select id,name,email,message,status,customer_subject is not null account_linked,created_at from enquiry order by created_at desc limit 100");}
    @PostMapping("/admin/enquiries/{id}/resolve")
    @PreAuthorize(OPS)
    @Transactional
    void resolve(@AuthenticationPrincipal Jwt user,@PathVariable UUID id){
        if(db.update("update enquiry set status='RESOLVED' where id=? and status='NEW'",id)!=1) throw conflict("Enquiry already resolved.");
        audit(user,"ENQUIRY_RESOLVED",id);
    }
    @GetMapping("/admin/quotes")
    @PreAuthorize(OPS)
    List<Map<String,Object>> quotes(){
        return db.queryForList("select q.id,q.status,q.version,q.travel_start,q.total_minor,q.expires_at,p.title from quote q join product p on p.id=q.product_id order by q.created_at desc limit 100");
    }
    @PostMapping("/admin/quotes/{id}/offer")
    @PreAuthorize("hasAnyRole('ADMIN','OPERATIONS_MANAGER')")
    @Transactional
    void offer(@AuthenticationPrincipal Jwt user,@PathVariable UUID id,@Valid @RequestBody Offer req){
        if(db.update("""
            update quote set status=?,version=version+1,expires_at=now()+interval '24 hours',
              snapshot=jsonb_set(snapshot,'{supplierReference}',to_jsonb(cast(? as text)))
            where id=? and status='REQUESTED' and travel_start>current_date
            """,req.approved()?"OFFERED":"REJECTED",req.supplierReference(),id)!=1) throw conflict("This quote cannot be offered.");
        db.update("insert into quote_revision(quote_id,version,snapshot) select id,version,snapshot from quote where id=?",id);
        audit(user,req.approved()?"SUPPLIER_CONFIRMED":"SUPPLIER_REJECTED",id);
    }
    @GetMapping("/admin/bookings")
    @PreAuthorize("hasAnyRole('ADMIN','OPERATIONS_MANAGER','SUPPORT_AGENT','FINANCE_MANAGER')")
    List<Map<String,Object>> bookings(){return db.queryForList(BookingController.VIEW+" order by b.created_at desc limit 100");}
    @GetMapping("/admin/refunds")
    @PreAuthorize(FINANCE)
    Map<String,Object> refunds(){
        return Map.of("requests",db.queryForList("""
          select c.booking_id,b.reference,c.reason,c.status from cancellation_request c join booking b on b.id=c.booking_id order by c.requested_at desc limit 100
          """),"payments",db.queryForList("""
          select p.id,b.reference,p.provider,p.amount_minor,p.status,
           p.amount_minor-coalesce((select sum(r.amount_minor) from refund r where r.payment_id=p.id and r.status<>'FAILED'),0) refundable_minor,
           (select count(*) from refund r where r.payment_id=p.id and r.status='PENDING') refunds_pending
          from payment p join payment_schedule s on s.id=p.schedule_id join booking b on b.id=s.booking_id
          where p.status in ('SUCCESS','REVIEW') order by p.created_at desc limit 100
          """));
    }
    @PostMapping("/admin/bookings/{id}/cancel")
    @PreAuthorize("hasAnyRole('ADMIN','OPERATIONS_MANAGER')")
    @Transactional
    void cancel(@AuthenticationPrincipal Jwt user,@PathVariable UUID id){
        var booking=one(db.queryForList("select status from booking where id=? for update",id));
        if(!List.of("CONFIRMED","PENDING_PAYMENT").contains(booking.get("status")) ||
            db.update("update cancellation_request set status='APPROVED' where booking_id=? and status='REQUESTED'",id)!=1)
            throw conflict("No actionable cancellation request.");
        BookingController.adjustInventory(db,id,"CONFIRMED".equals(booking.get("status")),false);
        db.update("update booking set status='CANCELLED',supplier_status='CANCELLED',financial_status=case when financial_status in ('UNPAID','REFUNDED') then financial_status else 'REFUND_PENDING' end where id=?",id);
        audit(user,"BOOKING_CANCELLED",id);
    }
    @PostMapping("/admin/refunds")
    @PreAuthorize(FINANCE)
    @ResponseStatus(HttpStatus.CREATED)
    Map<String,Object> refund(@AuthenticationPrincipal Jwt user,@Valid @RequestBody Refund req,
        @RequestHeader(value="Idempotency-Key",required=false) UUID key){
        String provider=(String)one(db.queryForList("select provider from payment where id=?",req.paymentId())).get("provider");
        if("razorpay".equals(provider))return providerRefunds.refund(user.getSubject(),req.paymentId(),req.amountMinor(),key);
        return transaction.execute(tx->demoRefund(user,req));
    }
    private Map<String,Object> demoRefund(Jwt user,Refund req){
        gateway.requireEnabled();
        UUID bookingId=db.queryForObject("select s.booking_id from payment_schedule s join payment p on p.schedule_id=s.id where p.id=?",UUID.class,req.paymentId());
        var b=one(db.queryForList("select status from booking where id=? for update",bookingId));
        var p=one(db.queryForList("select status,amount_minor from payment where id=? and provider='demo' for update",req.paymentId()));
        long previous=db.queryForObject("select coalesce(sum(amount_minor),0) from refund where payment_id=?",Long.class,req.paymentId());
        if((!b.get("status").equals("CANCELLED") || !p.get("status").equals("SUCCESS")) && !p.get("status").equals("REVIEW"))
            throw conflict("Refunds require a cancelled booking or a payment under review.");
        if(req.amountMinor()>((Number)p.get("amount_minor")).longValue()-previous) throw conflict("Refund exceeds captured funds.");
        UUID id=db.queryForObject("insert into refund(payment_id,amount_minor,status) values (?,?,'SUCCESS') returning id",UUID.class,req.paymentId(),req.amountMinor());
        if(p.get("status").equals("SUCCESS")){
            long remaining=db.queryForObject("""
                select coalesce(sum(p.amount_minor-coalesce((select sum(r.amount_minor) from refund r where r.payment_id=p.id),0)),0)
                from payment p join payment_schedule s on s.id=p.schedule_id where s.booking_id=? and p.status='SUCCESS'
                """,Long.class,bookingId);
            db.update("update booking set financial_status=? where id=?",remaining==0?"REFUNDED":"PARTIALLY_REFUNDED",bookingId);
        }
        audit(user,"DEMO_REFUND_CAPTURED",id);
        return Map.of("id",id,"status","SUCCESS");
    }
    @GetMapping("/admin/payments")
    @PreAuthorize(FINANCE)
    List<Map<String,Object>> payments(){
        return db.queryForList("select p.id,p.provider,p.amount_minor,p.currency,p.status,b.reference from payment p join payment_schedule s on s.id=p.schedule_id join booking b on b.id=s.booking_id order by p.created_at desc limit 100");
    }
    @GetMapping("/admin/reports/revenue")
    @PreAuthorize(FINANCE)
    Map<String,Object> revenue(){
        return one(db.queryForList("""
            with sums as (select (select coalesce(sum(amount_minor),0) from payment where status in ('SUCCESS','REVIEW')) captured,
            (select coalesce(sum(amount_minor),0) from refund where status='SUCCESS') refunded)
            select captured,refunded,captured-refunded net from sums
            """));
    }
    @GetMapping("/admin/audit")
    @PreAuthorize("hasRole('ADMIN')")
    List<Map<String,Object>> audit(){return db.queryForList("select actor,action,target,created_at from audit_log order by created_at desc limit 100");}
    private void audit(Jwt user,String action,UUID id){db.update("insert into audit_log(actor,action,target) values (?,?,?)",user.getSubject(),action,id);}
}
