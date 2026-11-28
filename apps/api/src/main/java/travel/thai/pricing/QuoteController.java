package travel.thai.pricing;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import travel.thai.catalog.CatalogController;
import static travel.thai.catalog.CatalogController.one;
import static travel.thai.shared.CommerceSupport.*;

@RestController
@RequestMapping("/api/v1")
public class QuoteController {
    private static final ZoneId THAILAND = ZoneId.of("Asia/Bangkok");
    private static final String VIEW = """
        select q.id,q.status,q.version,q.expires_at,q.currency,q.total_minor,q.deposit_minor,q.total_minor-q.deposit_minor balance_minor,
        q.travel_start,q.travel_end,q.policy_version,q.snapshot->>'title' title,q.snapshot->>'mode' mode,q.snapshot->>'slug' slug,
        q.adults+jsonb_array_length(q.child_ages) travellers
        from quote q
        """;
    private final JdbcTemplate db;
    private final CatalogController catalog;
    private final ObjectMapper mapper;
    private final SupplierPricing supplierPricing;
    public QuoteController(JdbcTemplate db,CatalogController catalog,ObjectMapper mapper,SupplierPricing supplierPricing) {
        this.db=db; this.catalog=catalog; this.mapper=mapper; this.supplierPricing=supplierPricing;
    }
    public record QuoteRequest(@NotNull UUID productId,@NotNull LocalDate travelStart,LocalDate travelEnd,
        @Min(1) @Max(20) int adults,@NotNull @Size(max=12) List<@NotNull @Min(0) @Max(17) Integer> childrenAges,
        @Min(1) @Max(10) int rooms,@NotNull @Pattern(regexp="INR") String currency) {}
    private record Terms(Map<String,Object> product,LocalDate end,int units,long total,long deposit,List<Map<String,Object>> rateSnapshot) {}

    @PostMapping("/availability/check")
    Map<String,Object> availability(@Valid @RequestBody QuoteRequest req) {
        Terms terms = terms(req);
        boolean instant = terms.product().get("mode").equals("INSTANT");
        return Map.of("available",instant && available(req,terms),"bookingMode",terms.product().get("mode"),"currency","INR",
            "totalMinor",terms.total(),"depositMinor",terms.deposit(),"balanceMinor",terms.total()-terms.deposit());
    }
    @PostMapping({"/quotes","/transfers/quote"})
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    Map<String,Object> create(@AuthenticationPrincipal Jwt user,@Valid @RequestBody QuoteRequest req) {
        Terms terms = terms(req);
        boolean instant = terms.product().get("mode").equals("INSTANT");
        if (instant && !available(req,terms)) throw conflict("This trip does not have enough availability on the selected dates.");
        customer(db,user);
        var snapshot = new LinkedHashMap<>(terms.product());
        snapshot.put("totalMinor",terms.total());
        snapshot.put("depositMinor",terms.deposit());
        snapshot.put("currency","INR");
        snapshot.put("rateSnapshot",terms.rateSnapshot());
        snapshot.put("terms","Demo only. Flights and visas excluded. Cancellation requests require staff review.");
        UUID id = db.queryForObject("""
            insert into quote(customer_subject,product_id,travel_start,travel_end,adults,child_ages,rooms,units,total_minor,deposit_minor,
              expires_at,status,policy_version,snapshot) values (?,?,?,?,?,?::jsonb,?,?,?,?,now()+interval '30 minutes',?,?,?::jsonb) returning id
            """,UUID.class,user.getSubject(),req.productId(),req.travelStart(),terms.end(),req.adults(),json(mapper,req.childrenAges()),
            req.rooms(),terms.units(),terms.total(),terms.deposit(),instant?"OFFERED":"REQUESTED",terms.product().get("policy_version"),json(mapper,snapshot));
        db.update("insert into quote_revision(quote_id,version,snapshot) select id,version,snapshot from quote where id=?",id);
        return get(user,id);
    }
    @GetMapping("/quotes/{id}")
    Map<String,Object> get(@AuthenticationPrincipal Jwt user,@PathVariable UUID id) {
        return one(db.queryForList(VIEW+" where q.id=? and q.customer_subject=?",id,user.getSubject()));
    }
    @PostMapping("/quotes/{id}/accept")
    @Transactional
    Map<String,Object> accept(@AuthenticationPrincipal Jwt user,@PathVariable UUID id) {
        get(user,id);
        if(db.update("update quote set status='ACCEPTED' where id=? and status='OFFERED' and expires_at>now()",id)==0)
            throw conflict("Only an unexpired offered quote can be accepted.");
        return get(user,id);
    }
    @GetMapping("/quotes")
    List<Map<String,Object>> list(@AuthenticationPrincipal Jwt user) {
        return db.queryForList(VIEW+" where q.customer_subject=? order by q.created_at desc limit 100",user.getSubject());
    }
    private Terms terms(QuoteRequest req) {
        Map<String,Object> p = catalog.product(req.productId());
        LocalDate today=LocalDate.now(THAILAND);
        int nights=(int)p.get("nights");
        String basis=(String)p.get("basis");
        LocalDate end=basis.equals("ROOM_NIGHT") && req.travelEnd()!=null ? req.travelEnd() : req.travelStart().plusDays(nights);
        long length=end.toEpochDay()-req.travelStart().toEpochDay();
        if (!req.travelStart().isAfter(today) || req.travelStart().isAfter(today.plusDays(365)) || length<0 || length>30 ||
            (basis.equals("ROOM_NIGHT") && length<1) || (req.travelEnd()!=null && !req.travelEnd().equals(end)))
            throw invalid("Check your travel dates. Trips must start in the next year.");
        int people=req.adults()+req.childrenAges().size();
        if (people>20 || (basis.equals("VEHICLE") && people>4) || (basis.equals("ROOM_NIGHT") && people>3*req.rooms()))
            throw invalid("Traveller count exceeds the selected capacity.");
        int units=switch(basis){case "ROOM_NIGHT" -> req.rooms(); case "VEHICLE" -> 1; default -> people;};
        BigDecimal quantity=basis.equals("PERSON") ? Money.passengerUnits(req.adults(),req.childrenAges()) : BigDecimal.valueOf(units);
        long base=((Number)p.get("base_minor")).longValue();
        long total=0;
        var rateSnapshot=new ArrayList<Map<String,Object>>();
        long priceDays=basis.equals("ROOM_NIGHT") ? length : 1;
        for(int day=0;day<priceDays;day++){
            LocalDate date=req.travelStart().plusDays(day);
            var rates=db.queryForList("select multiplier,priority from price_calendar where product_id=? and ? between start_date and end_date order by priority desc limit 2",req.productId(),date);
            if(rates.size()==2 && rates.get(0).get("priority").equals(rates.get(1).get("priority"))) throw conflict("Overlapping price rules require staff review.");
            BigDecimal multiplier=rates.isEmpty()?BigDecimal.ONE:(BigDecimal)rates.getFirst().get("multiplier");
            var supplier=supplierPricing.at(req.productId(),date);
            BigDecimal unit=supplier.map(SupplierPricing.Rate::retailMinor).orElse(BigDecimal.valueOf(base));
            long subtotal=Money.amount(unit,quantity,multiplier);
            total=Math.addExact(total,subtotal);
            var line=new LinkedHashMap<String,Object>();
            supplier.ifPresent(rate->line.putAll(rate.snapshot()));
            line.put("travelDate",date);
            line.put("quantity",quantity);
            line.put("seasonMultiplier",multiplier);
            line.put("customerSubtotalMinor",subtotal);
            rateSnapshot.add(line);
        }
        return new Terms(p,end,units,total,Money.deposit(total,(int)p.get("deposit_percent")),rateSnapshot);
    }
    private boolean available(QuoteRequest req,Terms terms) {
        long days=stockDays(req.travelStart(),terms.end(),(String)terms.product().get("basis"));
        return days==db.queryForObject("""
            select count(*) from inventory where product_id=? and service_date>=? and service_date<?
            and capacity-held-confirmed>=?
            """,Long.class,req.productId(),req.travelStart(),req.travelStart().plusDays(days),terms.units());
    }
    public static long stockDays(LocalDate start,LocalDate end,String basis) {
        return basis.equals("ROOM_NIGHT") ? end.toEpochDay()-start.toEpochDay() : 1;
    }
}
