package travel.thai.shared;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.env.MockEnvironment;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DeploymentGuardTest {
    private MockEnvironment configuration(){
        var env=new MockEnvironment();
        env.setActiveProfiles("staging");
        return env.withProperty("trip.issuer","https://login.example.test/realms/travel")
            .withProperty("trip.jwks","https://login.example.test/keys")
            .withProperty("spring.datasource.url","jdbc:postgresql://db.example.test/travel?sslmode=verify-full")
            .withProperty("spring.datasource.password","separate-test-credential")
            .withProperty("spring.flyway.locations","classpath:db/migration")
            .withProperty("trip.gateway","razorpay-sandbox");
    }
    private void validate(MockEnvironment env){
        DeploymentGuard.deploymentConfiguration(env).postProcessBeanFactory(mock(ConfigurableListableBeanFactory.class));
    }
    @Test void stagingAcceptsOnlyNonDemoConfiguration(){
        assertDoesNotThrow(()->validate(configuration()));
        assertThrows(IllegalStateException.class,()->validate(configuration().withProperty("trip.gateway","demo")));
        assertThrows(IllegalStateException.class,()->validate(configuration().withProperty("trip.demo-mail","true")));
        assertThrows(IllegalStateException.class,()->validate(configuration().withProperty("trip.jwks","http://localhost:8180/keys")));
    }
    @Test void requiresPostgresToVerifyItsPeer(){
        assertThrows(IllegalStateException.class,()->validate(configuration().withProperty("spring.datasource.url",
            "jdbc:postgresql://db.example.test/travel?sslmode=verify-full&sslmode=disable")));
    }
    @Test void refusesToReuseASeededDemoDatabase()throws Exception{
        var jdbc=mock(JdbcTemplate.class);
        when(jdbc.queryForObject(contains("flyway_schema_history"),eq(Boolean.class))).thenReturn(true,false);
        var inspection=new DeploymentGuard().verifyDatabaseIsolation(jdbc);
        assertThrows(IllegalStateException.class,()->inspection.run(null));
        assertDoesNotThrow(()->inspection.run(null));
    }
}
