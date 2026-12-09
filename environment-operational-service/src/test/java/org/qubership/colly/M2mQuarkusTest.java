package org.qubership.colly;

import com.sun.net.httpserver.HttpServer;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/**
 * Proves the hybrid M2M flow in the real client stack: the ServiceAccount token
 * read from the (fake) token file reaches the inventory-service, and a 401 is
 * retried once without it. The thread-local handoff between the headers factory
 * and the retry only works if the factory runs on the calling thread, which this
 * test checks. The inventory-service is faked with a JDK HttpServer.
 */
@QuarkusTest
@TestProfile(M2mQuarkusTest.Profile.class)
class M2mQuarkusTest {

    private static final int PORT = 18099;
    private static final Path TOKEN_FILE = Path.of("target", "test-m2m-token");
    private static final String K8S_TOKEN = "k8s-qa-token";

    private static HttpServer server;
    private static volatile String lastAuthorization;
    // Remaining requests to answer with 401, consumed one by one (0 = always 200).
    private static volatile int pending401s;
    private static volatile int requestCount;

    @BeforeAll
    static void startFakeInventory() throws IOException {
        Files.createDirectories(TOKEN_FILE.getParent());
        Files.writeString(TOKEN_FILE, K8S_TOKEN);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", PORT), 0);
        server.createContext("/colly/v2/inventory-service/internal/cluster-infos", exchange -> {
            requestCount++;
            lastAuthorization = exchange.getRequestHeaders().getFirst("Authorization");
            if (pending401s > 0) {
                pending401s--;
                exchange.sendResponseHeaders(401, -1);
                exchange.close();
                return;
            }
            byte[] body = "[]".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
    }

    @AfterAll
    static void stopFakeInventory() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Inject
    @RestClient
    EnvgeneInventoryServiceRest inventoryServiceRest;

    @Inject
    CollyStorage collyStorage;

    @Test
    void hybrid_mode_sends_service_account_token() {
        inventoryServiceRest.getClusterInfos();

        assertEquals("Bearer " + K8S_TOKEN, lastAuthorization);
    }

    @Test
    void hybrid_401_is_retried_once_without_service_account_token() {
        pending401s = 1;
        requestCount = 0;
        try {
            collyStorage.getEnvironments();

            assertEquals(2, requestCount, "the 401 must be retried exactly once");
            // The OIDC client may be unavailable in tests, so the retry can go out
            // without a header; what matters is that it is not the ServiceAccount token.
            assertNotEquals("Bearer " + K8S_TOKEN, lastAuthorization);
        } finally {
            pending401s = 0;
        }
    }

    public static class Profile implements QuarkusTestProfile {
        @Override
        public Map<String, String> getConfigOverrides() {
            return Map.of(
                    "quarkus.rest-client.envgene-inventory-service.url", "http://127.0.0.1:" + PORT,
                    "m2m.auth.mode", "hybrid",
                    "colly.m2m.kubernetes-token-file", TOKEN_FILE.toString());
        }
    }
}
