package travel.thai.operations;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import travel.thai.pricing.Money;
import static travel.thai.catalog.CatalogController.one;
import static travel.thai.shared.CommerceSupport.*;

@RestController
@RequestMapping("/api/v1/admin/enquiries")
public class CustomOfferController {
    private final JdbcTemplate db;
    public CustomOfferController(JdbcTemplate db){this.db=db;}
    public record Offer(@NotNull UUID productId,@NotNull LocalDate travelStart,@Min(1) @Max(20) int travellers,
        @Min(1) @Max(200000000) long totalMinor,@NotBlank @Size(max=120) String supplierReference){}

    @PostMapping("/{id}/offer")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN','OPERATIONS_MANAGER')")
    @Transactional
    Map<String,Object> offer(@AuthenticationPrincipal Jwt user,@PathVariable UUID id,@Valid @RequestBody Offer req){
        LocalDate today=LocalDate.now(ZoneId.of("Asia/Bangkok"));
        if(!req.travelStart().isAfter(today) || req.travelStart().isAfter(today.plusDays(365)))throw invalid("Choose future travel dates.");
        var enquiry=one(db.queryForList("select customer_subject,status,issued_quote_id from enquiry where id=? for update",id));
        String subject=(String)enquiry.get("customer_subject");
        if(subject==null)throw conflict("The customer must sign in before submitting an enquiry for an account offer.");
        var product=one(db.queryForList("""
            select slug,title,itinerary,basis,mode,nights,policy_version,deposit_percent from product
            where id=? and published and mode='REQUEST' and type='PACKAGE'
            """,req.productId()));
        LocalDate end=req.travelStart().plusDays((int)product.get("nights"));
        long deposit=Money.deposit(req.totalMinor(),(int)product.get("deposit_percent"));
        UUID quote=(UUID)enquiry.get("issued_quote_id");
        if(quote==null){
            if(!"NEW".equals(enquiry.get("status")))throw conflict("This enquiry is closed.");
            quote=db.queryForObject("""
                insert into quote(customer_subject,product_id,travel_start,travel_end,adults,child_ages,rooms,units,total_minor,deposit_minor,
                  expires_at,status,policy_version,snapshot)
                select ?,id,?,?,?,'[]',1,?,?,?,now()+interval '24 hours','OFFERED',policy_version,
                  jsonb_build_object('title',title,'slug',slug,'itinerary',itinerary,'mode',mode,'basis',basis,
                    'totalMinor',cast(? as bigint),'depositMinor',cast(? as bigint),'supplierReference',cast(? as text),'terms','Demo cancellation terms')
                from product where id=? returning id
                """,UUID.class,subject,req.travelStart(),end,req.travellers(),req.travellers(),req.totalMinor(),deposit,
                req.totalMinor(),deposit,req.supplierReference(),req.productId());
            db.update("update enquiry set issued_quote_id=?,status='OFFERED' where id=?",quote,id);
        }else{
            if(db.update("""
                update quote set travel_start=?,travel_end=?,adults=?,units=?,total_minor=?,deposit_minor=?,expires_at=now()+interval '24 hours',
                version=version+1,status='OFFERED',snapshot=snapshot||jsonb_build_object('totalMinor',cast(? as bigint),
                    'depositMinor',cast(? as bigint),'supplierReference',cast(? as text))
                where id=? and product_id=? and status in ('OFFERED','EXPIRED')
                """,req.travelStart(),end,req.travellers(),req.travellers(),req.totalMinor(),deposit,req.totalMinor(),deposit,req.supplierReference(),quote,req.productId())!=1)
                throw conflict("Only an unaccepted offer for the original package can be revised.");
        }
        db.update("insert into quote_revision(quote_id,version,snapshot) select id,version,snapshot from quote where id=?",quote);
        db.update("insert into audit_log(actor,action,target) values (?,'CUSTOM_OFFER_ISSUED',?)",user.getSubject(),quote);
        return Map.of("id",quote,"status","OFFERED");
    }
}
