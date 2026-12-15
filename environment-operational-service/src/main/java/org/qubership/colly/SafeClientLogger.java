package org.qubership.colly;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import io.quarkus.logging.Log;
import io.vertx.core.MultiMap;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.http.HttpClientRequest;
import io.vertx.core.http.HttpClientResponse;
import jakarta.enterprise.context.ApplicationScoped;
import org.jboss.resteasy.reactive.client.api.ClientLogger;

import java.io.IOException;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

/**
 * Logs the requests and responses of all REST clients at DEBUG, with secrets masked:
 * the {@code Authorization} header and JSON fields whose name contains {@code token},
 * {@code password} or {@code secret} (cluster tokens in cluster-infos). A body that is not
 * JSON is not logged, since it cannot be masked.
 * Quarkus uses a {@link ClientLogger} bean instead of its default logger, which logs
 * everything as is. Turn it on with
 * {@code quarkus.log.category."org.qubership.colly.SafeClientLogger".level=DEBUG}.
 */
@ApplicationScoped
public class SafeClientLogger implements ClientLogger {

    static final String MASK = "***";
    private static final ObjectMapper JSON = new ObjectMapper();

    private int bodySize;

    @Override
    public void setBodySize(int bodySize) {
        this.bodySize = bodySize;
    }

    @Override
    public void logRequest(HttpClientRequest request, Buffer body, boolean omitBody) {
        if (!Log.isDebugEnabled()) {
            return;
        }
        Log.debugf("Request: %s %s Headers[%s]%s", request.getMethod(), request.absoluteURI(),
                headers(request.headers()), omitBody ? "" : body(body));
    }

    @Override
    public void logResponse(HttpClientResponse response, boolean redirect) {
        if (!Log.isDebugEnabled()) {
            return;
        }
        response.bodyHandler(body -> Log.debugf("%s: %s %s, Status[%d %s], Headers[%s]%s",
                redirect ? "Redirect" : "Response", response.request().getMethod(),
                response.request().absoluteURI(), response.statusCode(), response.statusMessage(),
                headers(response.headers()), body(body)));
    }

    static String headers(MultiMap headers) {
        return StreamSupport.stream(headers.spliterator(), false)
                .map(h -> h.getKey() + "=" + ("Authorization".equalsIgnoreCase(h.getKey()) ? MASK : h.getValue()))
                .collect(Collectors.joining(" "));
    }

    String body(Buffer body) {
        if (body == null || body.length() == 0) {
            return "";
        }
        String text;
        try {
            JsonNode json = JSON.readTree(body.getBytes());
            mask(json);
            // Mask before cutting: a cut inside a secret would leave its start unmasked.
            text = json.toString();
        } catch (IOException e) {
            return ", Body omitted (not JSON)";
        }
        if (bodySize >= 0 && text.length() > bodySize) {
            text = text.substring(0, bodySize) + "...";
        }
        return ", Body:\n" + text;
    }

    private static void mask(JsonNode node) {
        if (node instanceof ObjectNode object) {
            object.properties().forEach(field -> {
                if (isSecret(field.getKey())) {
                    field.setValue(TextNode.valueOf(MASK));
                } else {
                    mask(field.getValue());
                }
            });
        } else {
            node.forEach(SafeClientLogger::mask);
        }
    }

    private static boolean isSecret(String fieldName) {
        String name = fieldName.toLowerCase(Locale.ROOT);
        return name.contains("token") || name.contains("password") || name.contains("secret");
    }
}
