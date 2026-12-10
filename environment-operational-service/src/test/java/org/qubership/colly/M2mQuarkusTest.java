package org.qubership.colly;

import com.sun.net.httpserver.HttpServer;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import jakarta.inject.Inject;
import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/**
 * Proves the hybrid M2M flow in the real client stack, with the inventory-service
 * faked by a JDK HttpServer: the M2M call carries the ServiceAccount token read from
 * the (fake) token file, a 401 is retried once with another token, and a call that is
 * not an M2M call never carries the ServiceAccount token.
 */
@QuarkusTest
@TestProfile(M2mQuarkusTest.Profile.class)
class M2mQuarkusTest {

    private static final int PORT = 18099;
    private static final Path TOKEN_FILE = Path.of("target", "test-m2m-token");
    private static final String K8S_TOKEN = "k8s-qa-token";

    private static HttpServer server;
    // Authorization header of every request, in arrival order (null when absent).
    private static final List<String> received = new CopyOnWriteArrayList<>();
    // Remaining requests to answer with 401, consumed one by one (0 = always 200).
    private static final AtomicInteger pending401s = new AtomicInteger();

    @BeforeAll
    static void startFakeInventory() throws IOException {
        Files.createDirectories(TOKEN_FILE.getParent());
        Files.writeString(TOKEN_FILE, K8S_TOKEN);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", PORT), 0);
        server.createContext("/colly/v2/inventory-service/internal/cluster-infos", exchange -> {
            received.add(exchange.getRequestHeaders().getFirst("Authorization"));
            if (pending401s.getAndUpdate(n -> Math.max(0, n - 1)) > 0) {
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

    @BeforeEach
    void reset() {
        received.clear();
        pending401s.set(0);
    }

    @Inject
    @RestClient
    EnvgeneInventoryServiceRest inventoryServiceRest;

    @Inject
    InventoryServiceM2mClient m2mClient;

    @Test
    void hybrid_m2m_call_sends_service_account_token() {
        m2mClient.getClusterInfos();

        assertEquals(1, received.size());
        assertEquals("Bearer " + K8S_TOKEN, received.get(0));
    }

    @Test
    void hybrid_m2m_401_is_retried_once_without_service_account_token() {
        pending401s.set(1);

        m2mClient.getClusterInfos();

        assertEquals(2, received.size(), "the 401 must be retried exactly once");
        assertEquals("Bearer " + K8S_TOKEN, received.get(0));
        // The OIDC client may be unavailable in tests, so the retry can go out without
        // a header; what matters is that it is not the ServiceAccount token.
        assertNotEquals("Bearer " + K8S_TOKEN, received.get(1));
    }

    @Test
    void call_that_is_not_m2m_never_carries_service_account_token() {
        inventoryServiceRest.getClusterInfos();

        assertEquals(1, received.size());
        assertNotEquals("Bearer " + K8S_TOKEN, received.get(0));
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
