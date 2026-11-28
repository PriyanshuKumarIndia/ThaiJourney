package travel.thai.pricing;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import static travel.thai.shared.CommerceSupport.conflict;

@Service
public class SupplierPricing {
    private final JdbcTemplate db;
    public SupplierPricing(JdbcTemplate db){this.db=db;}
    record Rate(BigDecimal retailMinor,Map<String,Object> snapshot){}
    Optional<Rate> at(UUID product,LocalDate date){
        var rows=db.queryForList("""
            select r.currency,r.amount_major,r.markup_percent,r.priority,s.id supplier_id
            from supplier_rate r join product p on p.id=r.product_id and p.supplier_id=r.supplier_id
            join supplier s on s.id=r.supplier_id and s.active
            where r.product_id=? and ? between r.start_date and r.end_date
            order by r.priority desc limit 2
            """,product,date);
        if(rows.isEmpty())return Optional.empty();
        var row=rows.getFirst();
        if(rows.size()>1 && row.get("priority").equals(rows.get(1).get("priority")))
            throw conflict("Ambiguous supplier rate. Please request a quote.");
        String currency=(String)row.get("currency");
        BigDecimal exchange=BigDecimal.ONE;
        var snapshot=new LinkedHashMap<>(row);
        if(currency.equals("THB")){
            var fx=db.queryForList("""
                select observed_on,thb_to_inr from exchange_rate where observed_on between current_date-30 and current_date
                order by observed_on desc limit 1
                """);
            if(fx.isEmpty())throw conflict("A supplier exchange rate needs staff review.");
            exchange=(BigDecimal)fx.getFirst().get("thb_to_inr");
            snapshot.put("fxObservedOn",fx.getFirst().get("observed_on"));
        }
        snapshot.put("fxInr",exchange);
        BigDecimal markup=((BigDecimal)row.get("markup_percent")).movePointLeft(2).add(BigDecimal.ONE);
        return Optional.of(new Rate(((BigDecimal)row.get("amount_major")).movePointRight(2).multiply(exchange).multiply(markup),snapshot));
    }
}
