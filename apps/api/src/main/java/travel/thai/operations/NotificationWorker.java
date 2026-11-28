package travel.thai.operations;

import java.util.Map;
import java.util.UUID;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name="trip.demo-mail",havingValue="true")
public class NotificationWorker {
    private final JdbcTemplate db;
    private final JavaMailSender mail;
    public NotificationWorker(JdbcTemplate db,JavaMailSender mail){this.db=db;this.mail=mail;}
    @Scheduled(fixedDelay=10000)
    void sendNext(){
        var events=db.queryForList("""
            with leased as (
              update outbox set lease_until=now()+interval '1 minute',attempts=attempts+1
              where id=(select id from outbox where dispatched_at is null and next_attempt_at<=now()
                and (lease_until is null or lease_until<=now()) and event_type='BOOKING_CONFIRMED'
                order by next_attempt_at limit 1 for update skip locked)
              returning id,booking_id,attempts
            ) select l.id,l.attempts,b.reference,b.contact->>'email' email from leased l join booking b on b.id=l.booking_id
            """);
        if(events.isEmpty())return;
        Map<String,Object> event=events.getFirst();
        UUID id=(UUID)event.get("id");
        int attempts=(int)event.get("attempts");
        var message=new SimpleMailMessage();
        message.setFrom("demo@thaijourney.example");
        message.setTo((String)event.get("email"));
        message.setSubject("ThaiJourney demo confirmation "+event.get("reference"));
        message.setText("Your demonstration booking "+event.get("reference")+" is confirmed. View your payment schedule and voucher in your account.");
        try{
            mail.send(message);
            db.update("update outbox set dispatched_at=now(),lease_until=null where id=? and attempts=?",id,attempts);
        }catch(MailException e){
            db.update("update outbox set next_attempt_at=now()+interval '1 second'*?,lease_until=null where id=? and attempts=?",
                Math.min(3600,10*(1<<Math.min(8,attempts))),id,attempts);
        }
    }
}
