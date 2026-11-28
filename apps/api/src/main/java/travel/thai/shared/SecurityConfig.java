package travel.thai.shared;

import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {
    @Bean
    JwtDecoder decoder(@Value("${trip.jwks}") String jwks, @Value("${trip.issuer}") String issuer) {
        var decoder = NimbusJwtDecoder.withJwkSetUri(jwks).build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
            JwtValidators.createDefaultWithIssuer(issuer), new JwtClaimValidator<List<String>>("aud",
                audience -> audience != null && audience.contains("thaijourney-api"))));
        return decoder;
    }

    @Bean
    SecurityFilterChain security(HttpSecurity http) throws Exception {
        return http.csrf(csrf -> csrf.disable())
            .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/actuator/health/**", "/v3/api-docs/**").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/v1/destinations/**", "/api/v1/products/**", "/api/v1/packages/**", "/api/v1/hotels/**", "/api/v1/activities/**", "/api/v1/transfers").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/v1/enquiries", "/api/v1/availability/check", "/api/v1/webhooks/payments/demo", "/api/v1/webhooks/payments/razorpay").permitAll()
                .anyRequest().authenticated())
            .oauth2ResourceServer(oauth -> oauth.jwt(jwt -> jwt.jwtAuthenticationConverter(token -> {
                Map<String, Object> realm = token.getClaimAsMap("realm_access");
                List<?> roles = realm != null && realm.get("roles") instanceof List<?> values ? values : List.of();
                return new JwtAuthenticationToken(token, roles.stream().filter(String.class::isInstance)
                    .map(role -> new SimpleGrantedAuthority("ROLE_" + role)).toList());
            }))).build();
    }
}
