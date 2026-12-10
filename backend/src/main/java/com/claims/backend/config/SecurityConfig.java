package com.claims.backend.config;

import com.claims.backend.observability.RequestLoggingFilter;
import com.claims.backend.observability.UserLoggingFilter;
import com.claims.backend.repository.UserRepository;
import com.claims.backend.security.ClaimsUserDetailsService;
import com.claims.backend.security.TokenService;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AccountStatusUserDetailsChecker;
import org.springframework.security.authentication.AuthenticationEventPublisher;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/**
 * The backend signs people in with Spring Security's {@link DaoAuthenticationProvider}
 * (email and BCrypt password, users loaded by {@link ClaimsUserDetailsService}) and issues
 * its own JWTs (D26). Every other API call must
 * carry one as {@code Authorization: Bearer <token>}; its signature, issuer and expiry are
 * checked. The token's {@code roles} claim (CLAIMANT, SG_REVIEWER, ...) becomes Spring
 * authorities ROLE_CLAIMANT, ROLE_SG_REVIEWER, ...
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    public static final String ROLES_CLAIM = "roles";

    /** The user name Prometheus sends with the scrape token over HTTP Basic. */
    public static final String SCRAPER_USER = "prometheus";

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http,
                                            @Value("${claims.metrics.scrape-token:}") String scrapeToken) throws Exception {
        http
            // Stateless API with bearer tokens: no session, so no CSRF token needed.
            .csrf(csrf -> csrf.disable())
            .cors(Customizer.withDefaults())
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(HttpMethod.POST, "/api/auth/login").permitAll()
                .requestMatchers("/actuator/health/**", "/actuator/info").permitAll()
                // Metrics hold business figures (volumes, approved amounts): only for the scraper with
                // the token, or a signed-in user (F4, review 2026-12-11).
                .requestMatchers(scraper(scrapeToken)).permitAll()
                .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                .anyRequest().authenticated())
            .oauth2ResourceServer(oauth2 -> oauth2.jwt(jwt -> jwt.jwtAuthenticationConverter(rolesConverter())))
            // The signed-in user's id on every log line of the request.
            .addFilterAfter(new UserLoggingFilter(), BearerTokenAuthenticationFilter.class);
        return http.build();
    }

    /**
     * Lets the Angular app call the API from its own origin (CORS_ALLOWED_ORIGINS,
     * comma-separated; http://localhost:4200 by default).
     */
    @Bean
    CorsConfigurationSource corsConfigurationSource(
            @Value("${claims.cors.allowed-origins:http://localhost:4200}") List<String> allowedOrigins) {
        var config = new CorsConfiguration();
        config.setAllowedOrigins(allowedOrigins);
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type", RequestLoggingFilter.HEADER));
        config.setExposedHeaders(List.of("Location", "Content-Disposition", "WWW-Authenticate", RequestLoggingFilter.HEADER));
        config.setMaxAge(3600L);
        var source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", config);
        return source;
    }

    /**
     * GET /actuator/prometheus with {@code Authorization: Basic prometheus:<token>}. Never
     * matches when no token is configured.
     */
    static RequestMatcher scraper(String token) {
        var expected = token == null || token.isBlank() ? null
            : ("Basic " + Base64.getEncoder().encodeToString((SCRAPER_USER + ":" + token).getBytes(StandardCharsets.UTF_8)))
                .getBytes(StandardCharsets.UTF_8);
        return request -> {
            if (expected == null || !"/actuator/prometheus".equals(request.getRequestURI())) {
                return false;
            }
            var header = request.getHeader(HttpHeaders.AUTHORIZATION);
            return header != null && MessageDigest.isEqual(expected, header.getBytes(StandardCharsets.UTF_8));
        };
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    /**
     * Password sign-in, used by POST /api/auth/login.
     *
     * <p>Account status (inactive, locked) is checked after the password, not before as
     * Spring does by default, so every failed sign-in takes about the same time and can't
     * reveal that an account exists. Unknown emails are also hashed against a dummy password,
     * and all failures are reported as bad credentials.
     */
    @Bean
    AuthenticationManager authenticationManager(ClaimsUserDetailsService userDetailsService,
                                                PasswordEncoder passwordEncoder,
                                                AuthenticationEventPublisher eventPublisher) {
        var provider = new DaoAuthenticationProvider(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder);
        provider.setUserDetailsPasswordService(userDetailsService);
        provider.setPreAuthenticationChecks(user -> { });
        provider.setPostAuthenticationChecks(new AccountStatusUserDetailsChecker());
        var manager = new ProviderManager(provider);
        manager.setAuthenticationEventPublisher(eventPublisher);
        return manager;
    }

    @Bean
    JwtEncoder jwtEncoder(JwtProperties properties) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(signingKey(properties)));
    }

    /**
     * Checks signature (HS256 with our key), expiry and issuer, and that the token's version
     * is still the user's: a password change withdraws every older token (F7).
     */
    @Bean
    JwtDecoder jwtDecoder(JwtProperties properties, UserRepository users) {
        var decoder = NimbusJwtDecoder.withSecretKey(signingKey(properties)).macAlgorithm(MacAlgorithm.HS256).build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
            JwtValidators.createDefaultWithIssuer(properties.issuer()), currentVersion(users)));
        return decoder;
    }

    /** The token's {@code ver} (0 when absent, for tokens from before it existed) must equal the user's. */
    static OAuth2TokenValidator<Jwt> currentVersion(UserRepository users) {
        var withdrawn = OAuth2TokenValidatorResult.failure(
            new OAuth2Error("invalid_token", "This token was withdrawn; sign in again", null));
        return jwt -> {
            UUID userId;
            try {
                userId = UUID.fromString(jwt.getSubject());
            } catch (IllegalArgumentException | NullPointerException e) {
                return withdrawn;
            }
            var claim = jwt.getClaims().get(TokenService.VERSION_CLAIM);
            var version = claim instanceof Number n ? n.intValue() : 0;
            return users.findTokenVersion(userId).filter(v -> v == version).isPresent()
                ? OAuth2TokenValidatorResult.success() : withdrawn;
        };
    }

    private static SecretKey signingKey(JwtProperties properties) {
        return new SecretKeySpec(properties.secret().getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }

    private JwtAuthenticationConverter rolesConverter() {
        var converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(SecurityConfig::roles);
        return converter;
    }

    static Collection<GrantedAuthority> roles(Jwt jwt) {
        var roles = jwt.getClaimAsStringList(ROLES_CLAIM);
        if (roles == null) {
            return List.of();
        }
        return roles.stream().map(role -> (GrantedAuthority) new SimpleGrantedAuthority("ROLE_" + role)).toList();
    }
}
