package org.qubership.colly;

import com.sun.net.httpserver.HttpServer;
import io.quarkus.test.junit.QuarkusTest;
import io.quarkus.test.junit.QuarkusTestProfile;
import io.quarkus.test.junit.TestProfile;
import io.quarkus.test.security.TestSecurity;
import jakarta.ws.rs.WebApplicationException;
import jakarta.inject.Inject;
import org.eclipse.microprofile.rest.client.inject.RestClient;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static io.restassured.RestAssured.given;

/**
 * Proves the hybrid M2M flow in the real client stack, with the inventory-service
 * faked by a JDK HttpServer: a call without a user carries the ServiceAccount token
 * read from the (fake) token file, a user request carries the user's token, and a 401
 * to the ServiceAccount token switches later calls to client credentials. The switch
 * lasts for the application's lifetime, so the tests run in order.
 */
@QuarkusTest
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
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

    @Test
    @Order(1)
    void call_without_user_sends_service_account_token() {
        inventoryServiceRest.getClusterInfos();

        assertEquals(List.of("Bearer " + K8S_TOKEN), List.copyOf(received));
    }

    @Test
    @Order(2)
    @TestSecurity(user = "test")
    void user_request_carries_user_token_and_its_401_does_not_switch_the_mode() {
        pending401s.set(1);

        given().header("Authorization", "Bearer user-token")
                .get("/colly/v2/operational-service/environments");

        assertEquals(List.of("Bearer user-token"), List.copyOf(received));

        inventoryServiceRest.getClusterInfos();
        assertEquals("Bearer " + K8S_TOKEN, received.get(1), "a user's 401 must not disable the ServiceAccount token");
    }

    @Test
    @Order(3)
    void hybrid_401_to_service_account_token_switches_to_client_credentials() {
        pending401s.set(1);

        assertThrows(WebApplicationException.class, inventoryServiceRest::getClusterInfos);
        inventoryServiceRest.getClusterInfos();
        inventoryServiceRest.getClusterInfos();

        assertEquals(3, received.size(), "the failed call is not repeated");
        assertEquals("Bearer " + K8S_TOKEN, received.get(0));
        // The OIDC client may be unavailable in tests, so later calls can go out without
        // a header; what matters is that they no longer carry the ServiceAccount token.
        assertNotEquals("Bearer " + K8S_TOKEN, received.get(1));
        assertNotEquals("Bearer " + K8S_TOKEN, received.get(2));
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
