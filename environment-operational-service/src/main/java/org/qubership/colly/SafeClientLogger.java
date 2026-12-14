package org.qubership.colly;

import io.quarkus.logging.Log;
import io.vertx.core.MultiMap;
import io.vertx.core.buffer.Buffer;
import io.vertx.core.http.HttpClientRequest;
import io.vertx.core.http.HttpClientResponse;
import jakarta.enterprise.context.ApplicationScoped;
import org.jboss.resteasy.reactive.client.api.ClientLogger;

import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

/**
 * Logs the requests and responses of all REST clients at DEBUG, with secrets masked:
 * the {@code Authorization} header and JSON string fields whose name contains
 * {@code token}, {@code password} or {@code secret} (cluster tokens in cluster-infos).
 * Quarkus uses a {@link ClientLogger} bean instead of its default logger, which logs
 * everything as is. Turn it on with
 * {@code quarkus.log.category."org.qubership.colly.SafeClientLogger".level=DEBUG}.
 */
@ApplicationScoped
public class SafeClientLogger implements ClientLogger {

    static final String MASK = "***";
    private static final Pattern SECRET_FIELD =
            Pattern.compile("(\"[^\"]*(?i:token|password|secret)[^\"]*\"\\s*:\\s*\")(?:[^\"\\\\]|\\\\.)*(\")");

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
        // Mask before cutting: a cut inside a secret would leave its start unmasked.
        String text = SECRET_FIELD.matcher(body.toString()).replaceAll("$1" + MASK + "$2");
        if (bodySize >= 0 && text.length() > bodySize) {
            text = text.substring(0, bodySize) + "...";
        }
        return ", Body:\n" + text;
    }
}
