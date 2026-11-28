package travel.thai.shared;

import java.net.URI;
import java.util.Arrays;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration(proxyBeanMethods=false)
@Profile({"prod","staging"})
class DeploymentGuard {
    @Bean
    static BeanFactoryPostProcessor deploymentConfiguration(Environment env){
        return beanFactory->{
            requireHttps(env,"trip.issuer");
            requireHttps(env,"trip.jwks");
            String database=env.getProperty("spring.datasource.url","");
            if(!certificateVerified(database))
                throw new IllegalStateException("Staging and production require a PostgreSQL URL with sslmode=verify-full.");
            String password=env.getProperty("spring.datasource.password","");
            if(password.isBlank() || password.startsWith("local-only") || password.startsWith("CHANGE_ME"))
                throw new IllegalStateException("A staging or production database credential is required.");
            if(!"classpath:db/migration".equals(env.getProperty("spring.flyway.locations")) ||
                env.getProperty("trip.demo-mail",Boolean.class,false))
                throw new IllegalStateException("Demo seed and mail configuration are forbidden outside local development.");
            String mode=env.getProperty("trip.gateway");
            if(!"disabled".equals(mode) && !("razorpay-sandbox".equals(mode) &&
                !env.acceptsProfiles(org.springframework.core.env.Profiles.of("prod"))))
                throw new IllegalStateException("This deployment profile does not permit the selected payment mode.");
        };
    }
    @Bean
    ApplicationRunner verifyDatabaseIsolation(JdbcTemplate db){
        return args->{
            Boolean demo=db.queryForObject("select exists(select 1 from flyway_schema_history where version='9000' and success)",Boolean.class);
            if(Boolean.TRUE.equals(demo))throw new IllegalStateException("Staging and production require a fresh database without demo seed history.");
        };
    }
    private static void requireHttps(Environment env,String name){
        String value=env.getProperty(name,"");
        URI uri=URI.create(value);
        if(!"https".equals(uri.getScheme()) || uri.getHost()==null || uri.getUserInfo()!=null ||
           uri.getRawQuery()!=null || uri.getRawFragment()!=null)
            throw new IllegalStateException(name+" must be an HTTPS endpoint without credentials, query or fragment.");
    }
    private static boolean certificateVerified(String database){
        if(!database.startsWith("jdbc:postgresql://"))return false;
        URI uri=URI.create(database.substring("jdbc:".length()));
        if(uri.getUserInfo()!=null || uri.getFragment()!=null || uri.getQuery()==null)return false;
        var modes=Arrays.stream(uri.getQuery().split("&")).filter(q->q.startsWith("sslmode=")).toList();
        return modes.equals(java.util.List.of("sslmode=verify-full"));
    }
}
