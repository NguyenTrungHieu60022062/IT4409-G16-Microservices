package vn.it4409.g16.payment.config;
import java.util.List;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.web.cors.*;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
@EnableConfigurationProperties({ServiceProperties.class, VnpayProperties.class})
public class SecurityConfig {
    /** /internal/** chỉ dành cho order-service: xác thực bằng X-Internal-Service-Token, không dùng JWT. */
    @Bean @Order(1) SecurityFilterChain internalApi(HttpSecurity http, ServiceProperties p) throws Exception {
        return http.securityMatcher("/internal/**").csrf(c -> c.disable()).cors(c -> c.disable())
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .httpBasic(b -> b.disable()).formLogin(f -> f.disable())
            .authorizeHttpRequests(a -> a.anyRequest().hasAuthority(InternalTokenFilter.AUTHORITY))
            .addFilterBefore(new InternalTokenFilter(p.internalServiceToken()), AnonymousAuthenticationFilter.class).build();
    }
    @Bean @Order(2) SecurityFilterChain api(HttpSecurity http, JwtAuthenticationConverter converter) throws Exception {
        return http.csrf(c -> c.disable()).cors(Customizer.withDefaults()).sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(a -> a.requestMatchers(HttpMethod.GET,"/actuator/health").permitAll().requestMatchers("/error").permitAll()
                // VNPay gọi IPN không kèm JWT; return do trình duyệt chuyển về. Cả hai được bảo vệ bằng chữ ký HMAC.
                .requestMatchers(HttpMethod.GET,"/api/payments/vnpay/ipn","/api/payments/vnpay/return").permitAll()
                .requestMatchers("/api/admin/**").hasRole("ADMIN").anyRequest().authenticated())
            .oauth2ResourceServer(o -> o.jwt(j -> j.jwtAuthenticationConverter(converter))).build();
    }
    @Bean JwtAuthenticationConverter jwtAuthenticationConverter() { var roles = new JwtGrantedAuthoritiesConverter(); roles.setAuthoritiesClaimName("roles"); roles.setAuthorityPrefix("ROLE_"); var c = new JwtAuthenticationConverter(); c.setJwtGrantedAuthoritiesConverter(roles); return c; }
    @Bean JwtDecoder jwtDecoder(ServiceProperties p) { var d = NimbusJwtDecoder.withJwkSetUri(p.jwksUri()).jwsAlgorithm(SignatureAlgorithm.RS256).build(); OAuth2TokenValidator<Jwt> v = new DelegatingOAuth2TokenValidator<>(JwtValidators.createDefaultWithIssuer(p.issuer()), new JwtClaimValidator<List<String>>(JwtClaimNames.AUD,a -> a != null && a.contains(p.audience()))); d.setJwtValidator(v); return d; }
    @Bean CorsConfigurationSource corsConfigurationSource(ServiceProperties p) { var c = new CorsConfiguration(); c.setAllowedOrigins(p.allowedOrigins()); c.setAllowedMethods(List.of("GET","POST","PATCH","OPTIONS")); c.setAllowedHeaders(List.of("Authorization","Content-Type")); c.setAllowCredentials(false); var s = new UrlBasedCorsConfigurationSource(); s.registerCorsConfiguration("/**",c); return s; }
}
