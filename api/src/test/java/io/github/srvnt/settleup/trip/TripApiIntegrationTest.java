package io.github.srvnt.settleup.trip;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.srvnt.settleup.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = {
        "spring.security.oauth2.resourceserver.jwt.issuer-uri=https://auth.example.test/auth/v1",
        "spring.security.oauth2.resourceserver.jwt.jwk-set-uri=https://auth.example.test/auth/v1/jwks",
})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class TripApiIntegrationTest {

    private static final String FLAT_SHARE = """
            {"name": "Flat share, October", "currency": "eur", "expenses": [
              {"description": "Internet", "paidBy": "Aino", "amount": "150", "splitBetween": "Aino;Ben;Chloe;Dev;Emil"},
              {"description": "Cleaning supplies", "paidBy": "Dev", "amount": "150.00", "splitBetween": "Aino;Ben;Chloe;Dev;Emil"},
              {"description": "Concert ticket", "paidBy": "Aino", "amount": "30.00", "splitBetween": "Ben"},
              {"description": "Pizza night", "paidBy": "Emil", "amount": "40.00", "splitBetween": "Chloe;Emil"}
            ]}
            """;

    @Autowired
    MockMvc mvc;

    private static JwtRequestPostProcessor user(String subject) {
        return jwt().jwt(j -> j.subject(subject));
    }

    private String createTrip(String owner) throws Exception {
        String body = mvc.perform(post("/api/trips").with(user(owner))
                        .contentType(MediaType.APPLICATION_JSON).content(FLAT_SHARE))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    @Test
    void requiresAToken() throws Exception {
        mvc.perform(get("/api/trips")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/trips").contentType(MediaType.APPLICATION_JSON).content(FLAT_SHARE))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void createReadAndList() throws Exception {
        String owner = "user-create";
        mvc.perform(post("/api/trips").with(user(owner)).contentType(MediaType.APPLICATION_JSON).content(FLAT_SHARE))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", containsString("/api/trips/")))
                .andExpect(jsonPath("$.currency").value("EUR"))
                .andExpect(jsonPath("$.version").value(0))
                .andExpect(jsonPath("$.totalSpent").value("370.00"))
                .andExpect(jsonPath("$.expenses", hasSize(4)))
                .andExpect(jsonPath("$.expenses[0].amount").value("150.00"));

        mvc.perform(get("/api/trips").with(user(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].name").value("Flat share, October"))
                .andExpect(jsonPath("$[0].expenseCount").value(4))
                .andExpect(jsonPath("$[0].totalSpent").value("370.00"));
    }

    @Test
    void settlesASavedTrip() throws Exception {
        String id = createTrip("user-settle");
        mvc.perform(get("/api/trips/{id}/settlement", id).with(user("user-settle")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.strategy").value("exact"))
                .andExpect(jsonPath("$.transfers", hasSize(3)))
                .andExpect(jsonPath("$.transfers[0].from").value("Ben"))
                .andExpect(jsonPath("$.transfers[0].to").value("Dev"))
                .andExpect(jsonPath("$.transfers[0].amount").value("90.00"))
                .andExpect(jsonPath("$.groups", hasSize(2)))
                .andExpect(jsonPath("$.balances.Aino").value("120.00"))
                .andExpect(jsonPath("$.naiveTransferCount").value(7));

        mvc.perform(get("/api/trips/{id}/settlement?strategy=greedy", id).with(user("user-settle")))
                .andExpect(jsonPath("$.transfers", hasSize(4)))
                .andExpect(jsonPath("$.groups", hasSize(0)));

        mvc.perform(get("/api/trips/{id}/settlement?strategy=magic", id).with(user("user-settle")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Unknown strategy 'magic'. Use auto, exact or greedy."));
    }

    @Test
    void usersCannotSeeOrChangeEachOthersTrips() throws Exception {
        String id = createTrip("alice");

        mvc.perform(get("/api/trips/{id}", id).with(user("mallory"))).andExpect(status().isNotFound());
        mvc.perform(get("/api/trips/{id}/settlement", id).with(user("mallory"))).andExpect(status().isNotFound());
        mvc.perform(put("/api/trips/{id}", id).with(user("mallory"))
                        .contentType(MediaType.APPLICATION_JSON).content(FLAT_SHARE))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/trips/{id}", id).with(user("mallory"))).andExpect(status().isNotFound());
        mvc.perform(get("/api/trips").with(user("mallory"))).andExpect(jsonPath("$", hasSize(0)));

        mvc.perform(get("/api/trips/{id}", id).with(user("alice")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(0));
    }

    @Test
    void updatesUseOptimisticLocking() throws Exception {
        String id = createTrip("user-update");
        String renamed = FLAT_SHARE.replace("Flat share, October", "Flat share, Nov")
                .replaceFirst("\\{\"name\"", "{\"version\": 0, \"name\"");

        mvc.perform(put("/api/trips/{id}", id).with(user("user-update"))
                        .contentType(MediaType.APPLICATION_JSON).content(renamed))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Flat share, Nov"))
                .andExpect(jsonPath("$.version").value(1))
                .andExpect(jsonPath("$.expenses", hasSize(4)));

        // A second client still holding version 0 must not overwrite the newer data.
        mvc.perform(put("/api/trips/{id}", id).with(user("user-update"))
                        .contentType(MediaType.APPLICATION_JSON).content(renamed))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value(containsString("latest is 1")));
    }

    @Test
    void invalidExpensesAreReportedPerRow() throws Exception {
        String body = """
                {"name": "Broken", "expenses": [
                  {"description": "Fine", "paidBy": "A", "amount": "10", "splitBetween": "A;B"},
                  {"description": "Taxi", "paidBy": "A", "amount": "12.345", "splitBetween": "A;B"},
                  {"description": "Lunch", "paidBy": "a", "amount": "10", "splitBetween": "A=4;B=5"}
                ]}
                """;
        mvc.perform(post("/api/trips").with(user("user-invalid")).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest())
                .andExpect(header().string("Content-Type", "application/problem+json"))
                .andExpect(jsonPath("$.title").value("Invalid expenses"))
                .andExpect(jsonPath("$.errors", hasSize(2)))
                .andExpect(jsonPath("$.errors[0].row").value(1))
                .andExpect(jsonPath("$.errors[0].message").value("amount '12.345' has more than 2 decimal places"))
                .andExpect(jsonPath("$.errors[1].row").value(2))
                .andExpect(jsonPath("$.errors[1].message").value(
                        "exact shares add up to 9.00, but the amount is 10.00"));
        mvc.perform(get("/api/trips").with(user("user-invalid"))).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void requestFieldsAreValidated() throws Exception {
        mvc.perform(post("/api/trips").with(user("user-fields")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \" \", \"currency\": \"euros\", \"expenses\": []}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[?(@.field == 'name')]").exists())
                .andExpect(jsonPath("$.errors[?(@.field == 'currency')].message")
                        .value("must be a 3 or 4 letter currency code"));
    }

    @Test
    void deleteRemovesTheTrip() throws Exception {
        String id = createTrip("user-delete");
        mvc.perform(delete("/api/trips/{id}", id).with(user("user-delete"))).andExpect(status().isNoContent());
        mvc.perform(get("/api/trips/{id}", id).with(user("user-delete"))).andExpect(status().isNotFound());
    }

    @Test
    void publicSettlementNeedsNoLogin() throws Exception {
        mvc.perform(post("/api/settlement").contentType(MediaType.APPLICATION_JSON)
                        .content(FLAT_SHARE.replace("\"name\": \"Flat share, October\",", "\"strategy\": \"greedy\",")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.strategy").value("greedy"))
                .andExpect(jsonPath("$.transfers", hasSize(4)))
                .andExpect(jsonPath("$.totalSpent").value("370.00"));
    }

    @Test
    void corsAllowsOnlyTheWebsite() throws Exception {
        mvc.perform(options("/api/trips")
                        .header("Origin", "https://srvnt.github.io")
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "authorization,content-type"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "https://srvnt.github.io"));
        mvc.perform(options("/api/trips")
                        .header("Origin", "https://evil.example")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isForbidden());
    }

    @Test
    void healthIsPublicAndEverythingElseIsClosed() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
        mvc.perform(get("/actuator/env").with(user("anyone"))).andExpect(status().isForbidden());
    }
}
