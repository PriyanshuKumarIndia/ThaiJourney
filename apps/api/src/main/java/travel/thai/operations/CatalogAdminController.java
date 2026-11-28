package travel.thai.operations;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import static travel.thai.catalog.CatalogController.one;
import static travel.thai.shared.CommerceSupport.*;

@RestController
@RequestMapping("/api/v1/admin")
public class CatalogAdminController {
    private final JdbcTemplate db;
    public CatalogAdminController(JdbcTemplate db){this.db=db;}
    public record Destination(@NotBlank @Pattern(regexp="[a-z0-9]+(-[a-z0-9]+)*") @Size(max=100) String slug,
        @NotBlank @Size(max=100) String name,@NotBlank @Size(max=1500) String description,
        @NotNull @Pattern(regexp="bangkok|thailand|krabi|mountains|islands") String image,boolean published) {}
    public record Season(@NotNull UUID productId,@NotNull LocalDate start,@NotNull LocalDate end,
        @NotNull @DecimalMin("0.01") @DecimalMax("20") @Digits(integer=2,fraction=4) BigDecimal multiplier,@Min(1) @Max(1000) int priority) {}
    public record SupplierRate(@NotNull UUID productId,@NotNull LocalDate start,@NotNull LocalDate end,
        @NotNull @Pattern(regexp="THB|INR") String currency,@NotNull @DecimalMin("0.01") @Digits(integer=7,fraction=2) BigDecimal amount,
        @NotNull @DecimalMin("0") @DecimalMax("300") @Digits(integer=3,fraction=4) BigDecimal markup,@Min(1) @Max(1000) int priority) {}
    public record Fx(@NotNull LocalDate observedOn,@NotNull @DecimalMin("0.000001") @Digits(integer=3,fraction=6) BigDecimal thbToInr) {}
    public record Pickup(@NotNull UUID bookingId,@NotNull LocalDateTime localTime,@NotBlank @Size(max=300) String location,@NotNull @Size(max=600) String notes) {}
    @GetMapping("/destinations")
    @PreAuthorize("hasAnyRole('ADMIN','CONTENT_EDITOR')")
    List<Map<String,Object>> destinations(){return db.queryForList("select id,slug,name,description,image,published from destination order by name");}
    @PutMapping("/destinations")
    @PreAuthorize("hasAnyRole('ADMIN','CONTENT_EDITOR')")
    @Transactional
    void destination(@AuthenticationPrincipal Jwt user,@Valid @RequestBody Destination req){
        UUID id=db.queryForObject("""
            insert into destination(slug,name,description,image,published) values (?,?,?,?,?)
            on conflict(slug) do update set name=excluded.name, description=excluded.description,
              image=excluded.image, published=excluded.published returning id
            """,UUID.class,req.slug(),req.name(),req.description(),req.image(),req.published());
        audit(user,"DESTINATION_SAVED",id);
    }
    @GetMapping("/pricing")
    @PreAuthorize("hasAnyRole('ADMIN','FINANCE_MANAGER')")
    List<Map<String,Object>> pricing(){return db.queryForList("""
        select c.product_id,p.title,c.start_date,c.end_date,c.multiplier,c.priority from price_calendar c
        join product p on p.id=c.product_id order by c.start_date desc,p.title limit 100
        """);}
    @PutMapping("/pricing")
    @PreAuthorize("hasAnyRole('ADMIN','FINANCE_MANAGER')")
    @Transactional
    void price(@AuthenticationPrincipal Jwt user,@Valid @RequestBody Season req){
        if(req.end().isBefore(req.start()))throw invalid("The seasonal end date precedes its start.");
        one(db.queryForList("select id from product where id=? for update",req.productId()));
        if(db.queryForObject("""
            select count(*) from price_calendar where product_id=? and priority=? and start_date<>?
            and start_date<=? and end_date>=?
            """,Long.class,req.productId(),req.priority(),req.start(),req.end(),req.start())>0)
            throw conflict("A rule with the same priority already overlaps these dates.");
        db.update("""
            insert into price_calendar(product_id,start_date,end_date,multiplier,priority) values (?,?,?,?,?)
            on conflict(product_id,start_date,priority) do update set end_date=excluded.end_date,multiplier=excluded.multiplier
            """,req.productId(),req.start(),req.end(),req.multiplier(),req.priority());
        audit(user,"SEASONAL_RATE_SAVED",req.productId());
    }
    @GetMapping("/supplier-rates")
    @PreAuthorize("hasAnyRole('ADMIN','FINANCE_MANAGER')")
    List<Map<String,Object>> supplierRates(){return db.queryForList("""
        select r.product_id,p.title,s.name supplier,r.start_date,r.end_date,r.currency,r.amount_major,r.markup_percent,r.priority
        from supplier_rate r join product p on p.id=r.product_id join supplier s on s.id=r.supplier_id
        order by r.start_date desc,p.title limit 100
        """);}
    @PutMapping("/supplier-rates")
    @PreAuthorize("hasAnyRole('ADMIN','FINANCE_MANAGER')")
    @Transactional
    void supplierRate(@AuthenticationPrincipal Jwt user,@Valid @RequestBody SupplierRate req){
        if(req.end().isBefore(req.start()))throw invalid("The supplier rate end date precedes its start.");
        var product=one(db.queryForList("""
            select p.supplier_id from product p join supplier s on s.id=p.supplier_id and s.active where p.id=? for update of p
            """,req.productId()));
        UUID supplier=(UUID)product.get("supplier_id");
        if(db.queryForObject("""
            select count(*) from supplier_rate where product_id=? and supplier_id=? and priority=? and start_date<>?
                and start_date<=? and end_date>=?
            """,Long.class,req.productId(),supplier,req.priority(),req.start(),req.end(),req.start())>0)
            throw conflict("An equal-priority supplier rate overlaps these dates.");
        db.update("""
            insert into supplier_rate(product_id,supplier_id,start_date,end_date,priority,currency,amount_major,markup_percent)
            values (?,?,?,?,?,?,?,?) on conflict(product_id,supplier_id,start_date,priority) do update
            set end_date=excluded.end_date,currency=excluded.currency,amount_major=excluded.amount_major,markup_percent=excluded.markup_percent
            """,req.productId(),supplier,req.start(),req.end(),req.priority(),req.currency(),req.amount(),req.markup());
        audit(user,"SUPPLIER_RATE_SAVED",req.productId());
    }
    @GetMapping("/exchange-rates")
    @PreAuthorize("hasAnyRole('ADMIN','FINANCE_MANAGER')")
    List<Map<String,Object>> exchanges(){
        return db.queryForList("select observed_on,thb_to_inr from exchange_rate order by observed_on desc limit 100");
    }
    @PutMapping("/exchange-rates")
    @PreAuthorize("hasAnyRole('ADMIN','FINANCE_MANAGER')")
    @Transactional
    void exchange(@AuthenticationPrincipal Jwt user,@Valid @RequestBody Fx req){
        if(req.observedOn().isAfter(LocalDate.now(java.time.ZoneOffset.UTC)))throw invalid("An exchange observation cannot be in the future.");
        db.update("""
            insert into exchange_rate(observed_on,thb_to_inr) values (?,?) on conflict(observed_on) do update set thb_to_inr=excluded.thb_to_inr
            """,req.observedOn(),req.thbToInr());
        audit(user,"THB_INR_RATE_SAVED",UUID.nameUUIDFromBytes(req.observedOn().toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }
    @GetMapping("/pickups")
    @PreAuthorize("hasAnyRole('ADMIN','OPERATIONS_MANAGER')")
    List<Map<String,Object>> pickups(){return db.queryForList("""
        select b.id,b.reference,b.snapshot->>'title' title,p.local_time,p.location,p.notes
        from booking b left join pickup p on p.booking_id=b.id where b.status='CONFIRMED' order by b.created_at desc limit 100
        """);}
    @PutMapping("/pickups")
    @PreAuthorize("hasAnyRole('ADMIN','OPERATIONS_MANAGER')")
    @Transactional
    void pickup(@AuthenticationPrincipal Jwt user,@Valid @RequestBody Pickup req){
        one(db.queryForList("select id from booking where id=? and status='CONFIRMED' for update",req.bookingId()));
        db.update("""
            insert into pickup(booking_id,local_time,location,notes) values (?,?,?,?)
            on conflict(booking_id) do update set local_time=excluded.local_time,location=excluded.location,notes=excluded.notes,updated_at=now()
            """,req.bookingId(),req.localTime(),req.location(),req.notes());
        audit(user,"PICKUP_SAVED",req.bookingId());
    }
    private void audit(Jwt user,String action,UUID id){db.update("insert into audit_log(actor,action,target) values (?,?,?)",user.getSubject(),action,id);}
}
