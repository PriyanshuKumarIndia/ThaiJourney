package travel.thai.payment;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.*;

class DemoGatewayTest {
    @Test void verifiesOnlyExactSignedBody(){
        var gateway=new DemoGateway("demo","0123456789abcdef0123456789abcdef",new MockEnvironment());
        String sig=gateway.sign("{\"amount\":100}");
        assertTrue(gateway.verifies("{\"amount\":100}",sig));
        assertFalse(gateway.verifies("{\"amount\":101}",sig));
        assertFalse(gateway.verifies("{\"amount\":100}",null));
        assertEquals("demo",gateway.provider());
    }
    @Test void disabledAndProductionFailClosed(){
        var env=new MockEnvironment();
        assertThrows(ResponseStatusException.class,()->new DemoGateway("disabled","",env).requireEnabled());
        assertThrows(ResponseStatusException.class,()->new DemoGateway("demo","short",env).requireEnabled());
        env.setActiveProfiles("prod");
        assertThrows(IllegalStateException.class,()->new DemoGateway("demo","test",env));
    }
}
