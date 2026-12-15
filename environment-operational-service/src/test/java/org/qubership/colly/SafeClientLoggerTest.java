package org.qubership.colly;

import io.vertx.core.MultiMap;
import io.vertx.core.buffer.Buffer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SafeClientLoggerTest {

    private final SafeClientLogger logger = new SafeClientLogger();

    @Test
    void authorization_header_is_masked() {
        MultiMap headers = MultiMap.caseInsensitiveMultiMap()
                .add("authorization", "Bearer secret-jwt")
                .add("Accept", "application/json");

        assertEquals("authorization=*** Accept=application/json", SafeClientLogger.headers(headers));
    }

    @Test
    void secret_fields_in_body_are_masked_and_the_rest_is_kept() {
        logger.setBodySize(10_000);
        String json = "[{\"id\":\"c1\",\"name\":\"cluster-1\",\"token\":\"k8s-tok\\\"en\","
                + "\"cloudApiHost\":\"https://api\",\"dbPassword\" : \"p\",\"clientSecret\":\"s\"}]";

        String logged = logger.body(Buffer.buffer(json));

        assertFalse(logged.contains("k8s-tok"));
        assertFalse(logged.contains("\"p\""));
        assertFalse(logged.contains("\"s\""));
        assertTrue(logged.contains("\"token\":\"***\""));
        assertTrue(logged.contains("\"dbPassword\":\"***\""));
        assertTrue(logged.contains("\"name\":\"cluster-1\""));
        assertTrue(logged.contains("\"cloudApiHost\":\"https://api\""));
    }

    @Test
    void body_is_cut_to_the_body_limit() {
        logger.setBodySize(5);

        assertEquals(", Body:\n[1,2,...", logger.body(Buffer.buffer("[1, 2, 3, 4]")));
    }

    @Test
    void nested_secrets_are_masked_whatever_their_type() {
        logger.setBodySize(10_000);

        assertEquals(", Body:\n{\"a\":[{\"tokens\":\"***\",\"b\":{\"secret\":\"***\"}}]}",
                logger.body(Buffer.buffer("{\"a\":[{\"tokens\":[\"t1\"],\"b\":{\"secret\":42}}]}")));
    }

    @Test
    void body_that_is_not_json_is_not_logged() {
        assertEquals(", Body omitted (not JSON)", logger.body(Buffer.buffer("token=abc")));
    }

    @Test
    void secret_cut_by_the_body_limit_is_still_masked() {
        logger.setBodySize(13);

        assertEquals(", Body:\n{\"token\":\"***...", logger.body(Buffer.buffer("{\"token\":\"abcdefghij\"}")));
    }

    @Test
    void empty_body_logs_nothing() {
        assertEquals("", logger.body(Buffer.buffer()));
        assertEquals("", logger.body(null));
    }
}
