package travel.thai.catalog;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1")
public class CatalogController {
    private static final String FIELDS = """
        select p.id,p.slug,p.title,p.description,p.image,p.type,p.nights,p.base_minor,p.deposit_percent,p.mode,p.basis,
          p.policy_version,p.itinerary::text itinerary,d.slug city,d.name city_name
        from product p join destination d on d.id=p.destination_id where p.published and d.published
        """;
    private final JdbcTemplate db;
    public CatalogController(JdbcTemplate db) { this.db = db; }

    @GetMapping("/destinations")
    List<Map<String,Object>> destinations() {
        return db.queryForList("select slug,name,description,image from destination where published order by name");
    }
    @GetMapping("/destinations/{slug}")
    Map<String,Object> destination(@PathVariable String slug) {
        return one(db.queryForList("select slug,name,description,image from destination where published and slug=?", slug));
    }
    @GetMapping({"/products","/packages","/hotels","/activities","/transfers"})
    List<Map<String,Object>> products(jakarta.servlet.http.HttpServletRequest request,
        @RequestParam(defaultValue="") String city,@RequestParam(defaultValue="") String type,
        @RequestParam(defaultValue="") String q,@RequestParam(defaultValue="0") int maxNights,
        @RequestParam(defaultValue="0") long budget,@RequestParam(required=false) LocalDate date,
        @RequestParam(defaultValue="1") int travellers,@RequestParam(defaultValue="0") int page,
        @RequestParam(defaultValue="24") int size) {
        if (q.length()>100 || page<0 || page>10000 || size<1 || size>100 || travellers<1 || travellers>20 || budget<0 || maxNights<0)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid search filters");
        String category = switch (request.getServletPath()) {
            case "/api/v1/packages" -> "PACKAGE";
            case "/api/v1/hotels" -> "HOTEL";
            case "/api/v1/activities" -> "ACTIVITY";
            case "/api/v1/transfers" -> "TRANSFER";
            default -> type;
        };
        return db.queryForList(FIELDS+"""
            and (?='' or d.slug=?) and (?='' or p.type=?) and (?='' or strpos(lower(p.title||' '||p.description),lower(?))>0)
            and (?=0 or p.nights<=?) and (?=0 or p.base_minor<=?)
            and (cast(? as date) is null or p.mode='REQUEST' or exists(select 1 from inventory i
              where i.product_id=p.id and i.service_date=? and i.capacity-i.held-i.confirmed>=case when p.basis='PERSON' then ? else 1 end))
            order by p.created_at,p.base_minor,p.slug limit ? offset ?
            """,city,city,category,category,q,q,maxNights,maxNights,budget,budget,date,date,travellers,size,page*size);
    }
    @GetMapping({"/products/{slug}","/packages/{slug}","/hotels/{slug}","/activities/{slug}"})
    Map<String,Object> product(@PathVariable String slug, jakarta.servlet.http.HttpServletRequest request) {
        String type = switch (request.getServletPath().split("/")[3]) {
            case "packages" -> "PACKAGE"; case "hotels" -> "HOTEL"; case "activities" -> "ACTIVITY"; default -> "";
        };
        return one(db.queryForList(FIELDS+" and p.slug=? and (?='' or p.type=?)",slug,type,type));
    }
    public Map<String,Object> product(UUID id) {
        return one(db.queryForList(FIELDS+" and p.id=?",id));
    }
    public static Map<String,Object> one(List<Map<String,Object>> rows) {
        if (rows.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND,"Resource not found");
        return rows.getFirst();
    }
}
