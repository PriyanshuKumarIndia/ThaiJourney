package travel.thai.payment;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

interface PaymentGateway {
    String provider();
    String sign(String body);
    boolean verifies(String body,String signature);
}

@Component
public class DemoGateway implements PaymentGateway {
    private final String mode,secret;
    public DemoGateway(@Value("${trip.gateway}") String mode,@Value("${trip.demo-secret}") String secret,Environment env){
        this.mode=mode; this.secret=secret;
        if (env.acceptsProfiles(Profiles.of("prod")) && !mode.equals("disabled"))
            throw new IllegalStateException("Production payment adapter is unavailable.");
    }
    public void requireEnabled(){
        if(!mode.equals("demo") || secret.length()<32)
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Demo payments are disabled.");
    }
    public String provider(){return "demo";}
    public String sign(String body){
        requireEnabled();
        return signature(body,secret);
    }
    static String signature(String body,String secret){
        try{
            var mac=Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8),"HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(body.getBytes(StandardCharsets.UTF_8)));
        }catch(java.security.GeneralSecurityException ex){throw new IllegalStateException(ex);}
    }
    public boolean verifies(String body,String signature){
        return signature!=null && MessageDigest.isEqual(sign(body).getBytes(StandardCharsets.US_ASCII),signature.getBytes(StandardCharsets.US_ASCII));
    }
}
