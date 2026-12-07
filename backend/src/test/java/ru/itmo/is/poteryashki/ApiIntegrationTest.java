package ru.itmo.is.poteryashki;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Transactional;
import ru.itmo.is.poteryashki.persistence.SqlStore;
import ru.itmo.is.poteryashki.web.WebSessions;
import ru.itmo.is.poteryashki.web.WebTokens;

import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "app.jobs-enabled=false")
@AutoConfigureMockMvc
@Transactional
@EnabledIfEnvironmentVariable(named = "RUN_DB_TESTS", matches = "true")
class ApiIntegrationTest {
    private static final String API = "/api/v1";
    private static final String PASSWORD = "DemoCourse2026!";

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired SqlStore store;
    @Autowired WebSessions sessions;
    @Autowired WebTokens tokens;

    @BeforeAll
    static void disposableFixture() {
        assertEquals("lf3check_", System.getenv("DB_PREFIX"));
    }

    @Test
    void swaggerDocumentsTheFiveUseCasesAndBearerAuthentication() throws Exception {
        mvc.perform(get("/swagger-ui/index.html"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Swagger UI")));
        var spec = body(mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()));
        assertEquals("bearer", spec.at("/components/securitySchemes/bearerAuth/scheme").asText());
        var paths = spec.path("paths");
        assertTrue(paths.has(API + "/auth/login"));
        assertTrue(paths.has(API + "/listings"));
        assertTrue(paths.has(API + "/claims/{id}/reserve"));
        assertTrue(paths.has(API + "/staff/complaints/{id}/review"));
        assertTrue(paths.has(API + "/auctions/{id}/bids"));
        assertFalse(paths.has("/catalog"));
        assertTrue(paths.get(API + "/listings").get("get").get("security").isArray());
        var parameters = paths.get(API + "/listings").get("get").get("parameters");
        assertFalse(parameters.toString().contains("\"name\":\"actor\""));
    }

    @Test
    void apiRejectsCookiesAndUnauthorizedRolesAndKeepsMetroPublic() throws Exception {
        mvc.perform(get(API + "/organizations")).andExpect(status().isOk());
        mvc.perform(get(API + "/listings")).andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        var session = sessions.login("finder@example.invalid", PASSWORD);
        mvc.perform(get(API + "/listings").cookie(new Cookie("LF_ACCESS", tokens.access(session.identity()))))
                .andExpect(status().isUnauthorized());
        mvc.perform(get(API + "/listings").header(HttpHeaders.AUTHORIZATION, "Bearer invalid"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON));
        String finder = login("finder");
        mvc.perform(bearer(get(API + "/staff/queues/PROFILES"), finder)).andExpect(status().isForbidden());
        mvc.perform(bearer(get(API + "/admin/users"), login("moderator"))).andExpect(status().isForbidden());
        mvc.perform(bearer(get(API + "/listings").param("limit", "101"), finder))
                .andExpect(status().isBadRequest());
    }

    @Test
    void registrationConfirmationModerationAndIdempotentPayment() throws Exception {
        String email = "api-new@example.invalid";
        long user = id(postJson("/auth/register", null, Map.of(
                "email", email, "displayName", "Участник API", "password", PASSWORD)), 201);
        String newcomer = login("api-new");
        var letters = body(mvc.perform(bearer(get(API + "/account/mail"), newcomer)).andExpect(status().isOk()));
        String link = letters.get(0).get("link").asText();
        String token = link.substring(link.indexOf("token=") + 6);
        postJson("/auth/email/confirm", null, Map.of("token", token)).andExpect(status().isNoContent());
        long verification = id(postJson("/account/verification", newcomer, Map.of()), 200);
        postJson("/staff/profiles/" + verification + "/review", login("moderator"),
                Map.of("approved", true, "reason", "Профиль проверен")).andExpect(status().isNoContent());
        mvc.perform(bearer(get(API + "/account"), newcomer)).andExpect(status().isUnauthorized());
        newcomer = login("api-new");

        var orderRequest = Map.of("tariffId", 1, "requestKey", UUID.randomUUID());
        long order = id(postJson("/subscriptions/orders", newcomer, orderRequest), 201);
        assertEquals(order, id(postJson("/subscriptions/orders", newcomer, orderRequest), 201));
        var payment = Map.of("eventId", UUID.randomUUID());
        long period = id(postJson("/subscriptions/orders/" + order + "/pay", newcomer, payment), 200);
        assertEquals(period, id(postJson("/subscriptions/orders/" + order + "/pay", newcomer, payment), 200));
        mvc.perform(bearer(get(API + "/account"), newcomer)).andExpect(jsonPath("$.id").value((int) user))
                .andExpect(jsonPath("$.state").value("verified")).andExpect(jsonPath("$.paidUntil").exists());
        mvc.perform(bearer(get(API + "/listings"), newcomer)).andExpect(status().isOk());
    }

    @Test
    void publishListingAndKeepPrivateAttributesOutOfTheCatalog() throws Exception {
        String finder = login("finder");
        long listing = id(postJson("/listings", finder, Map.of(
                "kind", "found", "categoryId", 1, "locationId", 1,
                "title", "Зонт для API", "description", "Найден вчера",
                "eventAt", OffsetDateTime.now().minusDays(1))), 201);
        mvc.perform(bearer(put(API + "/listings/" + listing + "/attributes")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("name", "Маркировка", "value", "Закрытая примета"))), finder))
                .andExpect(status().isNoContent());
        postJson("/listings/" + listing + "/submit", finder, null).andExpect(status().isNoContent());
        postJson("/staff/listings/" + listing + "/review", login("moderator"), Map.of("approved", true))
                .andExpect(status().isNoContent());
        String owner = login("owner");
        mvc.perform(bearer(get(API + "/listings/" + listing), owner))
                .andExpect(status().isOk()).andExpect(jsonPath("$.state").value("published"))
                .andExpect(content().string(org.hamcrest.Matchers.not(containsString("Закрытая примета"))));
        mvc.perform(bearer(get(API + "/listings/" + listing + "/attributes"), owner)).andExpect(status().isForbidden());
    }

    @Test
    void claimConversationReservationAndTwoSidedHandover() throws Exception {
        String owner = login("owner");
        String finder = login("finder");
        long claim = id(postJson("/listings/4/claims", owner, Map.of("evidence", "Особая примета")), 201);
        var ownClaim = body(mvc.perform(bearer(get(API + "/claims"), owner)).andExpect(status().isOk())).get(0);
        assertEquals(claim, ownClaim.get("id").asLong());
        long conversation = ownClaim.get("conversationId").asLong();
        postJson("/conversations/" + conversation + "/messages", owner, Map.of("body", "Договоримся о встрече"))
                .andExpect(status().isCreated());
        mvc.perform(bearer(get(API + "/conversations/" + conversation + "/messages"), finder))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].body").value("Договоримся о встрече"));
        mvc.perform(bearer(get(API + "/conversations/" + conversation + "/messages"), login("buyer")))
                .andExpect(status().isForbidden());

        long transfer = id(postJson("/claims/" + claim + "/reserve", finder, null), 200);
        postJson("/transfers/" + transfer + "/confirm", finder, null).andExpect(jsonPath("$.completed").value(false));
        postJson("/transfers/" + transfer + "/confirm", owner, null).andExpect(jsonPath("$.completed").value(true));
        mvc.perform(bearer(get(API + "/listings/4"), owner)).andExpect(jsonPath("$.state").value("returned"));
        store.update("set constraints all immediate");
    }

    @Test
    void complaintScopesPrivateEvidenceUntilAResolution() throws Exception {
        String owner = login("owner");
        String finder = login("finder");
        String moderator = login("moderator");
        long transfer = id(postJson("/claims/1/reserve", finder, null), 200);
        long complaint = id(postJson("/complaints", owner, Map.of("listingId", 1, "reason", "Спор по встрече")), 201);
        mvc.perform(bearer(get(API + "/staff/complaints/" + complaint + "/case"), moderator))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.privateAttributes[0].name").value("Надпись на ручке"))
                .andExpect(jsonPath("$.conversations[0].id").value(1));
        mvc.perform(bearer(get(API + "/conversations/1/messages"), moderator)).andExpect(status().isOk());
        postJson("/staff/transfers/" + transfer + "/resolve", moderator, Map.of("reason", "Выдача подтверждена"))
                .andExpect(status().isNoContent());
        postJson("/staff/complaints/" + complaint + "/review", moderator,
                Map.of("resolved", true, "reason", "Выдача проверена")).andExpect(status().isNoContent());
        mvc.perform(bearer(get(API + "/conversations/1/messages"), moderator)).andExpect(status().isForbidden());
        mvc.perform(bearer(get(API + "/complaints"), owner)).andExpect(jsonPath("$[0].state").value("resolved"));
        store.update("set constraints all immediate");
    }

    @Test
    void auctionAcceptsAProofBidAndHandsTheLotToTheWinner() throws Exception {
        String finder = login("finder");
        String owner = login("owner");
        String moderator = login("moderator");
        var proof = new MockMultipartFile("file", "proof.pdf", "application/pdf", "%PDF-1.4\nproof".getBytes());
        long permit = id(mvc.perform(bearer(multipart(API + "/auction-permissions").file(proof)
                .param("listingId", "6").param("basis", "other_title"), finder)), 201);
        postJson("/staff/auction-permissions/" + permit + "/review", moderator,
                Map.of("approved", true, "reason", "Документ проверен")).andExpect(status().isNoContent());

        var end = OffsetDateTime.now().plusSeconds(4);
        long auction = id(postJson("/auctions", finder, Map.of("listingId", 6, "permissionId", permit,
                "startsAt", end.minusMinutes(1), "endsAt", end, "startPrice", 100, "bidStep", 10)), 201);
        var bid = Map.of("amount", 100, "requestKey", UUID.randomUUID());
        long bidId = id(postJson("/auctions/" + auction + "/bids", owner, bid), 201);
        assertEquals(bidId, id(postJson("/auctions/" + auction + "/bids", owner, bid), 201));
        long wait = end.toInstant().toEpochMilli() - System.currentTimeMillis() + 100;
        if (wait > 0) Thread.sleep(wait);
        postJson("/staff/auctions/" + auction + "/close", moderator, null)
                .andExpect(status().isOk()).andExpect(jsonPath("$.winnerBidId").value((int) bidId));
        mvc.perform(bearer(get(API + "/claims"), owner))
                .andExpect(jsonPath("$[0].auctionId").value((int) auction))
                .andExpect(jsonPath("$[0].transferId").exists());
        store.update("set constraints all immediate");
    }

    private String login(String alias) throws Exception {
        return body(postJson("/auth/login", null, Map.of("email", alias + "@example.invalid", "password", PASSWORD))
                .andExpect(status().isOk())).get("accessToken").asText();
    }

    private ResultActions postJson(String route, String token, Object data) throws Exception {
        var request = post(API + route);
        if (data != null) request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(data));
        return mvc.perform(token == null ? request : bearer(request, token));
    }

    private static MockHttpServletRequestBuilder bearer(MockHttpServletRequestBuilder request, String token) {
        return request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }

    private long id(ResultActions response, int statusCode) throws Exception {
        return body(response.andExpect(status().is(statusCode))).get("id").asLong();
    }

    private JsonNode body(ResultActions response) throws Exception {
        return json.readTree(response.andReturn().getResponse().getContentAsByteArray());
    }
}
