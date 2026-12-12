package com.edgefromzero.journal;

import com.edgefromzero.identity.account.domain.Role;
import com.edgefromzero.identity.token.application.AccessTokenIssuer;
import com.edgefromzero.testsupport.PostgresTestBase;
import com.edgefromzero.testsupport.TestTokens;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Shared set-up of the journal's integration tests against PostgreSQL (skipped without Docker): the application's cached
 * context, members with fresh random ids (journal rows reference no identity row, so none is inserted), their tokens and
 * the request helpers. Tests assert only on rows of their own members.
 */
@SpringBootTest(classes = com.edgefromzero.app.PlatformApplication.class, properties = "management.server.port=")
@AutoConfigureMockMvc
public abstract class JournalIntegrationTest extends PostgresTestBase {

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected ObjectMapper mapper;

    @Autowired
    private AccessTokenIssuer issuer;

    private TestTokens tokens;

    protected String suffix;
    protected UUID ada;
    protected UUID bob;

    @BeforeEach
    void setUpMembers() {
        tokens = new TestTokens(issuer);
        suffix = UUID.randomUUID().toString().substring(0, 8);
        ada = UUID.randomUUID();
        bob = UUID.randomUUID();
    }

    /** A verified member's token: it carries {@code JOURNAL_USE}. */
    protected String member(UUID id) {
        return "Bearer " + tokens.of(id, true, false, Role.MEMBER);
    }

    /** A member whose email is not verified: no {@code JOURNAL_USE}. */
    protected String unverified(UUID id) {
        return "Bearer " + tokens.of(id, false, false, Role.MEMBER);
    }

    /** An Administrator with the second factor, who is also a member. */
    protected String administrator(UUID id) {
        return "Bearer " + tokens.of(id, true, true, Role.MEMBER, Role.ADMIN);
    }

    protected ResultActions send(MockHttpServletRequestBuilder request, String token, JsonNode body) throws Exception {
        if (token != null) {
            request.header("Authorization", token);
        }
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(mapper.writeValueAsString(body));
        }
        return mvc.perform(request);
    }

    protected JsonNode read(ResultActions result) throws Exception {
        return mapper.readTree(result.andReturn().getResponse().getContentAsString());
    }

    protected static UUID id(JsonNode node) {
        return UUID.fromString(node.get("id").asText());
    }

    /** Runs the calls at the same moment from a pool and returns their results in order. */
    protected static <T> List<T> concurrently(List<Callable<T>> calls) throws Exception {
        var start = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(calls.size());
        try {
            var futures = calls.stream()
                    .map(call -> pool.submit(() -> {
                        start.await();
                        return call.call();
                    }))
                    .toList();
            start.countDown();
            var results = new ArrayList<T>();
            for (var future : futures) {
                results.add(future.get());
            }
            return results;
        } finally {
            pool.shutdownNow();
        }
    }
}
