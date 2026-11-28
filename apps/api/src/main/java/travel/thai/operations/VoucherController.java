package travel.thai.operations;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import travel.thai.booking.BookingController;
import static travel.thai.shared.CommerceSupport.conflict;

@RestController
@RequestMapping("/api/v1/bookings")
public class VoucherController {
    private final BookingController bookings;
    public VoucherController(BookingController bookings){this.bookings=bookings;}
    @GetMapping("/{id}/vouchers")
    ResponseEntity<byte[]> voucher(@AuthenticationPrincipal Jwt user,@PathVariable UUID id) throws IOException {
        Map<String,Object> b=bookings.detail(user,id);
        if(!b.get("status").equals("CONFIRMED") || !b.get("supplier_status").equals("CONFIRMED"))
            throw conflict("Vouchers are available after confirmation.");
        try(var doc=new PDDocument(); var out=new ByteArrayOutputStream()){
            var page=new PDPage();
            doc.addPage(page);
            try(var content=new PDPageContentStream(doc,page)){
                content.beginText();
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA),14);
                content.setLeading(26);
                content.newLineAtOffset(50,720);
                for(String line: new String[]{"ThaiJourney | DEMO travel voucher","Reference: "+b.get("reference"),
                    "Trip: "+b.get("title"),"Travel: "+b.get("travel_start")+" to "+b.get("travel_end"),
                    "Travel dates follow Asia/Bangkok local time.","Demo only. Flights and visa services excluded."}){
                    content.showText(line.replaceAll("[^ -~]","?"));
                    content.newLine();
                }
                content.endText();
            }
            doc.save(out);
            return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).header(HttpHeaders.CACHE_CONTROL,"no-store")
                .header(HttpHeaders.CONTENT_DISPOSITION,"attachment; filename=thaijourney-"+b.get("reference")+".pdf").body(out.toByteArray());
        }
    }
}
