package com.claims.backend.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.claims.backend.TestcontainersConfiguration;
import com.claims.backend.config.JwtProperties;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.web.servlet.MockMvc;

/** Real sign-in against the seeded accounts (V3, V5) and checks on real tokens (D26). */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AuthControllerTest {

    static final String PASSWORD = "Claims#2026";

    @Autowired
    MockMvc mvc;

    @Autowired
    JwtProperties jwtProperties;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder passwordEncoder;

    /** A claimant with the given status and the sample password; returns their email. */
    String claimantWithStatus(String status) {
        var email = status.toLowerCase() + "." + UUID.randomUUID() + "@example.com";
        jdbc.update("""
            INSERT INTO users (user_type, email, password_hash, full_name, home_market, status, created_by, updated_by)
            VALUES ('CLAIMANT', ?, ?, 'Test Person', 'SG', ?, '00000000-0000-0000-0000-000000000001',
                    '00000000-0000-0000-0000-000000000001')
            """, email, passwordEncoder.encode(PASSWORD), status);
        return email;
    }

    String login(String email, String password) throws Exception {
        var body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, password)))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        return body.replaceAll(".*\"accessToken\":\"([^\"]+)\".*", "$1");
    }

    /** A token signed with the given secret, as an attacker or another system might make. */
    String forge(String secret, String issuer, Instant expiresAt) {
        var key = new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
        var claims = JwtClaimsSet.builder().issuer(issuer).subject("10000000-0000-0000-0000-000000000001")
            .issuedAt(expiresAt.minusSeconds(3600)).expiresAt(expiresAt).claim("roles", List.of("CLAIMANT")).build();
        return new NimbusJwtEncoder(new ImmutableSecret<>(key))
            .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
    }

    @Test
    void claimantSignsInAndTokenWorks() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"Claimant.SG@example.com\",\"password\":\"" + PASSWORD + "\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.tokenType").value("Bearer"))
            .andExpect(jsonPath("$.expiresIn").value(3600))
            .andExpect(jsonPath("$.user.roles[0]").value("CLAIMANT"));

        var token = login("claimant.sg@example.com", PASSWORD);
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.email").value("claimant.sg@example.com"))
            .andExpect(jsonPath("$.userType").value("CLAIMANT"));
    }

    @Test
    void staffTokenCarriesMarketRoles() throws Exception {
        var token = login("reviewer.sgmy@example.com", PASSWORD);
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.roles[0]").value("MY_REVIEWER"))
            .andExpect(jsonPath("$.roles[1]").value("SG_REVIEWER"));
    }

    @Test
    void realClaimantTokenCanSubmitAndStaffTokenCannot() throws Exception {
        var claim = """
            {"policyId":"30000000-0000-0000-0000-000000000001","lossCause":"COLLISION",
             "incidentAt":"%s","incidentLocation":"Orchard Road","description":"Scraped in a car park.",
             "motor":{"driverName":"Wei Ling Tan","driverIsPolicyholder":true,"thirdPartyInvolved":false}}
            """.formatted(java.time.OffsetDateTime.now(java.time.ZoneOffset.ofHours(8)).minusDays(1).withNano(0));
        mvc.perform(post("/api/claims").header("Authorization", "Bearer " + login("claimant.sg@example.com", PASSWORD))
                .contentType(MediaType.APPLICATION_JSON).content(claim))
            .andExpect(status().isCreated());
        mvc.perform(post("/api/claims").header("Authorization", "Bearer " + login("reviewer.sg@example.com", PASSWORD))
                .contentType(MediaType.APPLICATION_JSON).content(claim))
            .andExpect(status().isForbidden());
    }

    @Test
    void wrongPasswordAndUnknownEmailGetTheSameAnswer() throws Exception {
        for (var body : List.of("{\"email\":\"claimant.sg@example.com\",\"password\":\"wrong\"}",
                                "{\"email\":\"nobody@example.com\",\"password\":\"" + PASSWORD + "\"}")) {
            mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Invalid email or password."));
        }
    }

    @Test
    void inactiveAndLockedAccountsGetTheSameAnswer() throws Exception {
        for (var status : List.of("INACTIVE", "LOCKED")) {
            var body = "{\"email\":\"%s\",\"password\":\"%s\"}".formatted(claimantWithStatus(status), PASSWORD);
            mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Invalid email or password."));
        }
    }

    @Test
    void systemUserCannotSignIn() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"system@claims.local\",\"password\":\"anything\"}"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void signInRecordsLastLogin() throws Exception {
        var before = java.time.Instant.now().minusSeconds(1);
        login("supervisor.hk@example.com", PASSWORD);
        var lastLogin = jdbc.queryForObject(
            "SELECT last_login_at FROM users WHERE email = 'supervisor.hk@example.com'", java.sql.Timestamp.class);
        assertThat(lastLogin.toInstant()).isAfter(before);
    }

    @Test
    void missingFieldsAreRejected() throws Exception {
        mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.errors.email").exists())
            .andExpect(jsonPath("$.errors.password").exists());
    }

    @Test
    void noTokenIsRefused() throws Exception {
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void tamperedTokenIsRefused() throws Exception {
        var token = login("claimant.sg@example.com", PASSWORD);
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token.substring(0, token.length() - 4) + "AAAA"))
            .andExpect(status().isUnauthorized())
            .andExpect(header().string("WWW-Authenticate", containsString("invalid_token")));
    }

    @Test
    void expiredTokenIsRefused() throws Exception {
        var expired = forge(jwtProperties.secret(), jwtProperties.issuer(), Instant.now().minusSeconds(600));
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + expired))
            .andExpect(status().isUnauthorized())
            .andExpect(header().string("WWW-Authenticate", containsString("expired")));
    }

    @Test
    void tokenSignedWithAnotherKeyIsRefused() throws Exception {
        var forged = forge("some-other-secret-that-is-long-enough-123", jwtProperties.issuer(), Instant.now().plusSeconds(600));
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + forged))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void tokenFromAnotherIssuerIsRefused() throws Exception {
        var foreign = forge(jwtProperties.secret(), "someone-else", Instant.now().plusSeconds(600));
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + foreign))
            .andExpect(status().isUnauthorized())
            .andExpect(header().string("WWW-Authenticate", startsWith("Bearer")));
    }
}
