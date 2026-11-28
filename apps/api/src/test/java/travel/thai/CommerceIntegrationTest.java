package travel.thai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.containers.PostgreSQLContainer;
import travel.thai.booking.BookingController;
import travel.thai.payment.DemoGateway;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={
    "spring.flyway.locations=classpath:db/migration,classpath:db/demo","trip.gateway=demo",
    "trip.demo-secret=integration-test-webhook-secret-change-me"
})
@AutoConfigureMockMvc
class CommerceIntegrationTest {
    private static PostgreSQLContainer<?> postgres;
    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry){
        String external=System.getenv("THAIJOURNEY_TEST_DATABASE_URL");
        if(external!=null && !external.isBlank()){
            if(!external.endsWith("/thaijourney_test"))throw new IllegalArgumentException("Use a database dedicated to ThaiJourney tests.");
            registry.add("spring.datasource.url",()->external);
            registry.add("spring.datasource.username",()->System.getenv("THAIJOURNEY_TEST_DATABASE_USER"));
            registry.add("spring.datasource.password",()->System.getenv("THAIJOURNEY_TEST_DATABASE_PASSWORD"));
        }else{
            postgres=new PostgreSQLContainer<>("postgres:17.9-alpine");
            postgres.start();
            registry.add("spring.datasource.url",postgres::getJdbcUrl);
            registry.add("spring.datasource.username",postgres::getUsername);
            registry.add("spring.datasource.password",postgres::getPassword);
        }
    }
    @AfterAll static void stop(){if(postgres!=null)postgres.stop();}
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired ObjectMapper json;
    @Autowired DemoGateway gateway;
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean
    travel.thai.payment.RazorpaySandbox razorpay;
    @Autowired BookingController bookings;
    private RequestPostProcessor customer;
    private final LocalDate date=LocalDate.now(ZoneId.of("Asia/Bangkok")).plusDays(42);
    @BeforeEach void actor(){customer=jwt().jwt(token->token.subject("test-"+UUID.randomUUID()).claim("email","demo@example.test"));}

    @Test void providerRefundReservesFundsAndDoesNotReplayAnAmbiguousPost()throws Exception{
        String booking=reserve("canal-trip");
        UUID bookingId=UUID.fromString(booking);
        String providerPayment="pay_"+UUID.randomUUID().toString().replace("-","");
        UUID paymentId=db.queryForObject("""
            insert into payment(schedule_id,provider,provider_order_id,provider_payment_id,amount_minor,currency,status,reconcile_after)
            select id,'razorpay',?,?,1000,'INR','REVIEW',now()+interval '1 day'
            from payment_schedule where booking_id=? limit 1 returning id
            """,UUID.class,"order_"+UUID.randomUUID(),providerPayment,bookingId);
        org.mockito.Mockito.doReturn(true).when(razorpay).enabled();
        org.mockito.Mockito.doThrow(new org.springframework.web.server.ResponseStatusException(
            org.springframework.http.HttpStatus.BAD_GATEWAY)).when(razorpay).createRefund(
            org.mockito.ArgumentMatchers.eq(providerPayment),org.mockito.ArgumentMatchers.any(UUID.class),org.mockito.ArgumentMatchers.eq(800L));
        String key=UUID.randomUUID().toString();
        String request=json.writeValueAsString(Map.of("paymentId",paymentId,"amountMinor",800));
        var first=mvc.perform(post("/api/v1/admin/refunds").with(staff()).header("Idempotency-Key",key)
                .contentType(MediaType.APPLICATION_JSON).content(request))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("PENDING"));
        String id=parse(first.andReturn().getResponse().getContentAsString()).path("id").asText();
        mvc.perform(post("/api/v1/admin/refunds").with(staff()).header("Idempotency-Key",key)
                .contentType(MediaType.APPLICATION_JSON).content(request))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(id));
        mvc.perform(post("/api/v1/admin/refunds").with(staff()).header("Idempotency-Key",UUID.randomUUID())
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("paymentId",paymentId,"amountMinor",201))))
            .andExpect(status().isConflict());
        org.mockito.Mockito.verify(razorpay,org.mockito.Mockito.times(1)).createRefund(
            providerPayment,UUID.fromString(id),800L);
        org.mockito.Mockito.doAnswer(call->json.valueToTree(Map.of(
            "id","rfnd_"+UUID.randomUUID().toString().replace("-",""),"payment_id",providerPayment,
            "amount",200,"receipt",call.getArgument(1).toString(),"currency","INR","status","processed")))
            .when(razorpay).createRefund(org.mockito.ArgumentMatchers.eq(providerPayment),
                org.mockito.ArgumentMatchers.any(UUID.class),org.mockito.ArgumentMatchers.eq(200L));
        mvc.perform(post("/api/v1/admin/refunds").with(staff()).header("Idempotency-Key",UUID.randomUUID())
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("paymentId",paymentId,"amountMinor",200))))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("SUCCESS"));
    }

    @Test void depositCaptureIsIdempotentAndCannotAuthorizeAnotherCustomer() throws Exception {
        String id=reserve("bangkok-pattaya-escape");
        mvc.perform(get("/api/v1/bookings/"+id).with(jwt().jwt(token->token.subject("somebody-else")))).andExpect(status().isNotFound());
        JsonNode schedule=parse(mvc.perform(get("/api/v1/bookings/"+id+"/payment-schedule").with(customer)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        JsonNode p=attempt(id,schedule.path(0).path("id").asText());
        String body=event(p,"capture-"+UUID.randomUUID(),"SUCCESS",p.path("amount_minor").asLong());
        webhook(body,"invalid").andExpect(status().isUnauthorized());
        String mismatched=event(p,"wrong-amount-"+UUID.randomUUID(),"SUCCESS",1);
        webhook(mismatched,gateway.sign(mismatched)).andExpect(status().isConflict());
        webhook(body,gateway.sign(body)).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SUCCESS"));
        webhook(body,gateway.sign(body)).andExpect(status().isOk()).andExpect(jsonPath("$.duplicate").value(true));
        String failed=event(p,"later-failure-"+UUID.randomUUID(),"FAILED",p.path("amount_minor").asLong());
        webhook(failed,gateway.sign(failed)).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("IGNORED"));
        mvc.perform(get("/api/v1/bookings/"+id).with(customer)).andExpect(jsonPath("$.financial_status").value("PARTIALLY_PAID"));
        JsonNode balance=attempt(id,schedule.path(1).path("id").asText());
        String rest=event(balance,"balance-"+UUID.randomUUID(),"SUCCESS",balance.path("amount_minor").asLong());
        webhook(rest,gateway.sign(rest)).andExpect(jsonPath("$.status").value("SUCCESS"));
        mvc.perform(get("/api/v1/bookings/"+id).with(customer)).andExpect(jsonPath("$.financial_status").value("PAID"));
    }

    @Test void lateCaptureAfterExpiryDoesNotConfirm() throws Exception {
        String id=reserve("railay-kayak");
        JsonNode schedule=parse(mvc.perform(get("/api/v1/bookings/"+id+"/payment-schedule").with(customer)).andReturn().getResponse().getContentAsString());
        JsonNode p=attempt(id,schedule.path(0).path("id").asText());
        db.update("update booking set hold_expires_at=now()-interval '1 second' where id=?",UUID.fromString(id));
        bookings.expireHolds();
        String body=event(p,"late-"+UUID.randomUUID(),"SUCCESS",p.path("amount_minor").asLong());
        webhook(body,gateway.sign(body)).andExpect(jsonPath("$.status").value("MANUAL_REVIEW"));
        mvc.perform(get("/api/v1/bookings/"+id).with(customer)).andExpect(jsonPath("$.status").value("EXPIRED"));
    }

    @Test void rejectsExpiredQuotesAndSoldOutInventory() throws Exception {
        mvc.perform(post("/api/v1/quotes").with(customer).contentType(MediaType.APPLICATION_JSON).content(quotePayload("krabi-short-break")))
            .andExpect(status().isConflict());
        JsonNode q=quote("gulf-family-break");
        db.update("update quote set expires_at=now()-interval '1 minute' where id=?",UUID.fromString(q.path("id").asText()));
        mvc.perform(post("/api/v1/quotes/"+q.path("id").asText()+"/accept").with(customer)).andExpect(status().isConflict());
        mvc.perform(get("/api/v1/admin/dashboard").with(customer)).andExpect(status().isForbidden());
    }

    @Test void roomNightAvailabilityHonoursEveryNight() throws Exception {
        String room="city-orchid";
        UUID product=product(room);
        LocalDate soldOut=date.plusDays(31);
        db.update("update inventory set capacity=0 where product_id=? and service_date=?",product,soldOut);
        try{
            var request=Map.of("productId",product,"travelStart",soldOut.minusDays(1),"travelEnd",soldOut.plusDays(1),
                "adults",2,"childrenAges",List.of(),"rooms",1,"currency","INR");
            mvc.perform(post("/api/v1/availability/check").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(request)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.available").value(false));
        }finally{db.update("update inventory set capacity=18 where product_id=? and service_date=?",product,soldOut);}
    }

    @Test void supplierOfferIsStaffOwnedAndReservationDoesNotAllocateInstantCapacity() throws Exception {
        JsonNode q=quote("krabi-phuket-discovery");
        String quoteId=q.path("id").asText(), offerPath="/api/v1/admin/quotes/"+quoteId+"/offer";
        String offer=json.writeValueAsString(Map.of("supplierReference","DEMO-VERIFIED","approved",true));
        mvc.perform(post(offerPath).with(customer).contentType(MediaType.APPLICATION_JSON).content(offer)).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/quotes/"+quoteId+"/accept").with(customer)).andExpect(status().isConflict());
        mvc.perform(post(offerPath).with(staff()).contentType(MediaType.APPLICATION_JSON).content(offer)).andExpect(status().isOk());
        q=parse(mvc.perform(get("/api/v1/quotes/"+quoteId).with(customer)).andExpect(status().isOk())
            .andExpect(jsonPath("$.version").value(2)).andReturn().getResponse().getContentAsString());
        String id=reserveQuote(q);
        assertEquals(0,db.queryForObject("select count(*) from hold_item where booking_id=?",Integer.class,UUID.fromString(id)));
        assertEquals("DEMO-VERIFIED",db.queryForObject("select supplier_reference from booking where id=?",String.class,UUID.fromString(id)));
    }

    @Test void failureRetryCancellationAndRefundUseVerifiedCapturedAmount() throws Exception {
        String id=reserve("canal-trip");
        JsonNode schedule=parse(mvc.perform(get("/api/v1/bookings/"+id+"/payment-schedule").with(customer)).andReturn().getResponse().getContentAsString());
        String milestone=schedule.path(0).path("id").asText();
        JsonNode initial=attempt(id,milestone);
        assertEquals(initial.path("id"),attempt(id,milestone).path("id"));
        simulate(id,initial,false,"FAILED");
        JsonNode retry=attempt(id,milestone);
        assertNotEquals(initial.path("id"),retry.path("id"));
        simulate(id,retry,true,"SUCCESS");
        long amount=retry.path("amount_minor").asLong();
        var cancel=MediaType.APPLICATION_JSON;
        String reason="{\"reason\":\"Integration cancellation\"}";
        mvc.perform(post("/api/v1/bookings/"+id+"/cancellation-requests").with(customer).contentType(cancel).content(reason)).andExpect(status().isCreated());
        mvc.perform(post("/api/v1/bookings/"+id+"/cancellation-requests").with(customer).contentType(cancel).content(reason)).andExpect(status().isConflict());
        mvc.perform(post("/api/v1/admin/bookings/"+id+"/cancel").with(staff())).andExpect(status().isOk());
        mvc.perform(post("/api/v1/bookings/"+id+"/cancellation-requests").with(customer).contentType(cancel).content(reason)).andExpect(status().isConflict());
        refund(retry,amount+1).andExpect(status().isConflict());
        refund(retry,amount-1).andExpect(status().isCreated());
        refund(retry,2).andExpect(status().isConflict());
        refund(retry,1).andExpect(status().isCreated());
        mvc.perform(get("/api/v1/bookings/"+id).with(customer)).andExpect(jsonPath("$.financial_status").value("REFUNDED"));
    }

    @Test void rejectsBadQuoteOptionsAndBudgetsCapacityAcrossTypes() throws Exception {
        for (var test : List.of(
            Map.of("productId",product("bangkok-pattaya-escape"),"travelStart",date.minusYears(1),"adults",2,"childrenAges",List.of(),"rooms",1,"currency","INR"),
            Map.of("productId",product("bkk-city"),"travelStart",date,"adults",5,"childrenAges",List.of(),"rooms",1,"currency","INR"),
            Map.of("productId",product("city-orchid"),"travelStart",date,"travelEnd",date,"adults",2,"childrenAges",List.of(),"rooms",1,"currency","INR"),
            Map.of("productId",product("city-orchid"),"travelStart",date,"travelEnd",date.plusDays(2),"adults",4,"childrenAges",List.of(),"rooms",1,"currency","INR"),
            Map.of("productId",product("canal-trip"),"travelStart",date,"travelEnd",date.plusDays(2),"adults",2,"childrenAges",List.of(),"rooms",1,"currency","INR"))){
            mvc.perform(post("/api/v1/availability/check").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(test)))
                .andExpect(status().isUnprocessableEntity());
        }
        mvc.perform(post("/api/v1/availability/check").contentType(MediaType.APPLICATION_JSON).content(quotePayload("andaman-for-two")))
            .andExpect(status().isOk()).andExpect(jsonPath("$.bookingMode").value("REQUEST")).andExpect(jsonPath("$.available").value(false));
        mvc.perform(post("/api/v1/availability/check").contentType(MediaType.APPLICATION_JSON).content(quotePayload("bkk-city")))
            .andExpect(status().isOk()).andExpect(jsonPath("$.available").value(true));
    }

    @Test void invalidPoliciesAndBookingKeysCannotConsumeQuote()throws Exception{
        JsonNode q=quote("gulf-boat");
        String quoteId=q.path("id").asText();
        mvc.perform(post("/api/v1/quotes/"+quoteId+"/accept").with(customer)).andExpect(status().isOk());
        var request=new HashMap<String,Object>(bookingData(q));
        mvc.perform(post("/api/v1/bookings").with(customer).header("Idempotency-Key","short")
            .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(request))).andExpect(status().isUnprocessableEntity());
        request.put("acceptedPolicyVersion",2);
        mvc.perform(post("/api/v1/bookings").with(customer).header("Idempotency-Key",UUID.randomUUID().toString())
            .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(request))).andExpect(status().isConflict());
        request.put("acceptedPolicyVersion",1);
        request.put("travellers",List.of(Map.of("name","One")));
        mvc.perform(post("/api/v1/bookings").with(customer).header("Idempotency-Key",UUID.randomUUID().toString())
            .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(request))).andExpect(status().isUnprocessableEntity());
        mvc.perform(get("/api/v1/quotes").with(customer)).andExpect(jsonPath("$[0].status").value("ACCEPTED"));
    }

    @Test void supplierFxAndMarkupAreSnapshottedOutOfPublicResponse()throws Exception{
        UUID product=product("old-town");
        LocalDate today=LocalDate.now(java.time.ZoneOffset.UTC);
        String rate=json.writeValueAsString(Map.of("productId",product,"start",date.minusDays(1),"end",date.plusDays(1),
            "currency","THB","amount",100,"markup",25,"priority",100));
        mvc.perform(put("/api/v1/admin/supplier-rates").with(staff()).contentType(MediaType.APPLICATION_JSON).content(rate)).andExpect(status().isOk());
        db.update("delete from exchange_rate where observed_on=?",today);
        try{
            mvc.perform(post("/api/v1/availability/check").contentType(MediaType.APPLICATION_JSON).content(quotePayload("old-town")))
                .andExpect(status().isConflict());
            mvc.perform(put("/api/v1/admin/exchange-rates").with(staff()).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("observedOn",today,"thbToInr","2.50")))).andExpect(status().isOk());
            JsonNode q=quote("old-town");
            assertFalse(q.has("rateSnapshot"));
            UUID id=UUID.fromString(q.path("id").asText());
            JsonNode line=parse(db.queryForObject("select (snapshot->'rateSnapshot'->0)::text from quote where id=?",String.class,id));
            assertEquals(2.5,line.path("fxInr").asDouble());
            long expected=java.math.BigDecimal.valueOf(62500).multiply(line.path("seasonMultiplier").decimalValue()).longValueExact();
            assertEquals(expected,q.path("total_minor").asLong());
            db.update("update exchange_rate set thb_to_inr=3 where observed_on=?",today);
            mvc.perform(get("/api/v1/quotes/"+id).with(customer)).andExpect(jsonPath("$.total_minor").value(expected));
        }finally{
            db.update("delete from exchange_rate where observed_on=?",today);
            db.update("delete from supplier_rate where product_id=? and start_date=? and priority=100",product,date.minusDays(1));
        }
    }

    @Test void customerCanAcceptRevisedCustomEnquiryOffer()throws Exception{
        String email="custom-"+UUID.randomUUID()+"@example.test";
        String enquiry=parse(mvc.perform(post("/api/v1/enquiries").with(customer).contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(Map.of("name","Demo Customer","email",email,"message","Two people for a customised demo itinerary."))))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).path("id").asText();
        var offer=new HashMap<String,Object>(Map.of("productId",product("krabi-phuket-discovery"),"travelStart",date,
            "travellers",2,"totalMinor",5_000_000,"supplierReference","CUSTOM-DEMO"));
        String path="/api/v1/admin/enquiries/"+enquiry+"/offer";
        String id=parse(mvc.perform(post(path).with(staff()).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(offer)))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).path("id").asText();
        offer.put("totalMinor",4_500_000);
        mvc.perform(post(path).with(staff()).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(offer)))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(id));
        JsonNode q=parse(mvc.perform(get("/api/v1/quotes/"+id).with(customer)).andExpect(jsonPath("$.total_minor").value(4_500_000))
            .andExpect(jsonPath("$.version").value(2)).andReturn().getResponse().getContentAsString());
        reserveQuote(q);
        mvc.perform(post(path).with(staff()).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(offer)))
            .andExpect(status().isConflict());
    }

    private UUID product(String slug){return db.queryForObject("select id from product where slug=?",UUID.class,slug);}
    private String quotePayload(String slug) throws Exception{
        return json.writeValueAsString(Map.of("productId",product(slug),"travelStart",date,"adults",2,"childrenAges",List.of(),"rooms",1,"currency","INR"));
    }
    private JsonNode quote(String slug) throws Exception{
        return parse(mvc.perform(post("/api/v1/quotes").with(customer).contentType(MediaType.APPLICATION_JSON).content(quotePayload(slug)))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString());
    }
    private String reserve(String slug) throws Exception{
        JsonNode q=quote(slug);
        return reserveQuote(q);
    }
    private String reserveQuote(JsonNode q) throws Exception{
        mvc.perform(post("/api/v1/quotes/"+q.path("id").asText()+"/accept").with(customer)).andExpect(status().isOk());
        var payload=bookingData(q);
        String key=UUID.randomUUID().toString(),body=json.writeValueAsString(payload);
        var request=post("/api/v1/bookings").with(customer).header("Idempotency-Key",key).contentType(MediaType.APPLICATION_JSON).content(body);
        String id=parse(mvc.perform(request).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).path("id").asText();
        mvc.perform(post("/api/v1/bookings").with(customer).header("Idempotency-Key",key).contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(id));
        return id;
    }
    private Map<String,Object> bookingData(JsonNode q){
        return Map.of("quoteId",q.path("id").asText(),"quoteVersion",q.path("version").asInt(),
            "acceptedPolicyVersion",q.path("policy_version").asInt(),"travellers",List.of(Map.of("name","One"),Map.of("name","Two")),
            "contact",Map.of("email","demo@example.test"));
    }
    private RequestPostProcessor staff(){
        return jwt().jwt(token->token.subject("staff-fixture")).authorities(new SimpleGrantedAuthority("ROLE_ADMIN"));
    }
    private void simulate(String id,JsonNode p,boolean success,String result)throws Exception{
        mvc.perform(post("/api/v1/bookings/"+id+"/payments/simulate").with(customer).contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(Map.of("paymentId",p.path("id").asText(),"success",success))))
            .andExpect(status().isOk()).andExpect(jsonPath("$.status").value(result));
    }
    private org.springframework.test.web.servlet.ResultActions refund(JsonNode p,long amount)throws Exception{
        return mvc.perform(post("/api/v1/admin/refunds").with(staff()).contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(Map.of("paymentId",p.path("id").asText(),"amountMinor",amount))));
    }
    private JsonNode attempt(String booking,String milestone) throws Exception{
        return parse(mvc.perform(post("/api/v1/bookings/"+booking+"/payments").with(customer).contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(Map.of("milestoneId",milestone)))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }
    private String event(JsonNode payment,String id,String status,long amount) throws Exception{
        return json.writeValueAsString(Map.of("id",id,"orderId",payment.path("provider_order_id").asText(),"paymentId","p-"+payment.path("id").asText(),
            "currency","INR","amountMinor",amount,"status",status));
    }
    private JsonNode parse(String body)throws Exception{return json.readTree(body);}
    private org.springframework.test.web.servlet.ResultActions webhook(String body,String signature)throws Exception{
        return mvc.perform(post("/api/v1/webhooks/payments/demo").header("X-Demo-Signature",signature)
            .contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
