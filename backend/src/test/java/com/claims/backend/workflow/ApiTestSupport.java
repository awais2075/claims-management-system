package com.claims.backend.workflow;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.claims.backend.TestcontainersConfiguration;
import com.jayway.jsonpath.JsonPath;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Real sign-ins against the seeded accounts (V3, V5), and small helpers for calling the API. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
abstract class ApiTestSupport {

    static final String PASSWORD = "Claims#2026";
    static final String SG_MOTOR_POLICY = "30000000-0000-0000-0000-000000000001";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    private final Map<String, String> tokens = new HashMap<>();

    String token(String email) throws Exception {
        if (!tokens.containsKey(email)) {
            var body = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\":\"%s\",\"password\":\"%s\"}".formatted(email, PASSWORD)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            tokens.put(email, JsonPath.read(body, "$.accessToken"));
        }
        return tokens.get(email);
    }

    ResultActions getAs(String email, String url, Object... vars) throws Exception {
        return mvc.perform(get(url, vars).header("Authorization", "Bearer " + token(email)));
    }

    ResultActions postAs(String email, String json, String url, Object... vars) throws Exception {
        var request = post(url, vars).header("Authorization", "Bearer " + token(email));
        if (json != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return mvc.perform(request);
    }

    ResultActions putAs(String email, String json, String url, Object... vars) throws Exception {
        return mvc.perform(put(url, vars).header("Authorization", "Bearer " + token(email))
            .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    static String body(ResultActions result) throws Exception {
        return result.andReturn().getResponse().getContentAsString();
    }

    /** A new SG motor claim by claimant.sg; returns its id. */
    String submitSgMotorClaim() throws Exception {
        var json = """
            {"policyId":"%s","lossCause":"COLLISION","incidentAt":"%s","incidentLocation":"Orchard Road",
             "description":"Hit from behind at the lights.","claimedAmount":8500,
             "motor":{"driverName":"Wei Ling Tan","driverIsPolicyholder":true,"thirdPartyInvolved":true}}
            """.formatted(SG_MOTOR_POLICY, OffsetDateTime.now(ZoneOffset.ofHours(8)).minusDays(1).withNano(0));
        return JsonPath.read(body(postAs("claimant.sg@example.com", json, "/api/claims")
            .andExpect(status().isCreated())), "$.id");
    }
}
