package travel.thai.payment;

import com.fasterxml.jackson.databind.JsonNode;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;
import static travel.thai.shared.CommerceSupport.conflict;

@Component
public class RazorpaySandbox {
    private final boolean enabled;
    private final String key,webhookSecret;
    private final RestClient client;
    @Autowired
    public RazorpaySandbox(@Value("${trip.gateway}") String mode,@Value("${trip.razorpay-key}") String key,
        @Value("${trip.razorpay-secret}") String secret,@Value("${trip.razorpay-webhook}") String webhookSecret){
        this(mode,key,secret,webhookSecret,clientBuilder());
    }
    RazorpaySandbox(String mode,String key,String secret,String webhookSecret,RestClient.Builder builder){
        enabled=mode.equals("razorpay-sandbox");
        this.key=key;
        this.webhookSecret=webhookSecret;
        if(enabled && (!key.startsWith("rzp_test_") || secret.isBlank() || webhookSecret.length()<16))
            throw new IllegalStateException("Razorpay sandbox requires test credentials and a webhook secret.");
        client=builder.baseUrl("https://api.razorpay.com/v1")
            .defaultHeaders(headers->headers.setBasicAuth(key,secret)).build();
    }
    private static RestClient.Builder clientBuilder(){
        var factory=new JdkClientHttpRequestFactory(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build());
        factory.setReadTimeout(Duration.ofSeconds(10));
        return RestClient.builder().requestFactory(factory);
    }
    public boolean enabled(){return enabled;}
    public String key(){return key;}
    boolean verify(String raw,String signature){
        return enabled && signature!=null && MessageDigest.isEqual(
            DemoGateway.signature(raw,webhookSecret).getBytes(StandardCharsets.US_ASCII),signature.getBytes(StandardCharsets.US_ASCII));
    }
    String order(UUID receipt,long amount){
        try{
            JsonNode order=client.post().uri("/orders").body(Map.of("amount",amount,"currency","INR","receipt",receipt.toString()))
                .retrieve().body(JsonNode.class);
            String id=order==null?"":order.path("id").asText();
            if(!id.matches("order_[A-Za-z0-9]+") || order.path("amount").asLong()!=amount || !order.path("currency").asText().equals("INR"))
                throw conflict("Gateway order response requires review.");
            return id;
        }catch(RestClientException e){
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"The sandbox order could not be verified. Staff can review the payment attempt.");
        }
    }
    JsonNode payment(String id){
        if(!id.matches("pay_[A-Za-z0-9]+"))throw conflict("Invalid Razorpay payment ID.");
        try{return client.get().uri("/payments/{id}",id).retrieve().body(JsonNode.class);}
        catch(RestClientException e){throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"Razorpay could not verify the payment.");}
    }
}
