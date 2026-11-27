package org.qubership.colly.logging;

import jakarta.ws.rs.container.ContainerRequestContext;
import jakarta.ws.rs.container.ContainerResponseContext;
import org.jboss.logmanager.MDC;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;
import java.util.function.BiFunction;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Behavior of the trace fields the release log-traceability validation reads out of every log
 * line. The service modules only pin the console format (LogTraceabilityTest); this test keeps
 * the single implementation of the filter honest for all of them.
 *
 * <p>The JAX-RS contexts are JDK proxies instead of Mockito mocks: the filter only calls
 * getHeaderString, and this module needs no mocking library (and no agent self-attach) for it.</p>
 */
class RequestTraceFilterTest {

    private final RequestTraceFilter filter = new RequestTraceFilter();

    @AfterEach
    void clearMdc() {
        MDC.remove(RequestTraceFilter.REQUEST_ID_KEY);
        MDC.remove(RequestTraceFilter.TENANT_ID_KEY);
    }

    @Test
    void request_headers_are_put_into_the_mdc() {
        filter.filter(requestWith("req-123", "tenant-42"));

        assertEquals("req-123", MDC.get(RequestTraceFilter.REQUEST_ID_KEY));
        assertEquals("tenant-42", MDC.get(RequestTraceFilter.TENANT_ID_KEY));
    }

    @Test
    void missing_headers_clear_pooled_thread_residue_and_invent_nothing() {
        MDC.put(RequestTraceFilter.REQUEST_ID_KEY, "stale-id");
        MDC.put(RequestTraceFilter.TENANT_ID_KEY, "stale-tenant");

        filter.filter(requestWith(null, null));

        assertNull(MDC.get(RequestTraceFilter.REQUEST_ID_KEY), "no X-Request-ID header, so no id is invented");
        assertNull(MDC.get(RequestTraceFilter.TENANT_ID_KEY), "no X-Tenant-Id header, so no placeholder");
    }

    @Test
    void blank_headers_are_treated_as_missing() {
        MDC.put(RequestTraceFilter.REQUEST_ID_KEY, "stale-id");
        MDC.put(RequestTraceFilter.TENANT_ID_KEY, "stale-tenant");

        filter.filter(requestWith("  ", ""));

        assertNull(MDC.get(RequestTraceFilter.REQUEST_ID_KEY));
        assertNull(MDC.get(RequestTraceFilter.TENANT_ID_KEY));
    }

    @Test
    void response_half_clears_the_mdc() {
        ContainerRequestContext request = requestWith("req-123", "tenant-42");
        filter.filter(request);

        filter.filter(request, response());

        assertNull(MDC.get(RequestTraceFilter.REQUEST_ID_KEY));
        assertNull(MDC.get(RequestTraceFilter.TENANT_ID_KEY));
    }

    /** Only getHeaderString is called on a request context by the filter. */
    private static ContainerRequestContext requestWith(String requestId, String tenantId) {
        Map<String, String> headers = new HashMap<>();
        headers.put(RequestTraceFilter.REQUEST_ID_HEADER, requestId);
        headers.put(RequestTraceFilter.TENANT_ID_HEADER, tenantId);
        return proxy(ContainerRequestContext.class,
                (method, args) -> "getHeaderString".equals(method.getName()) ? headers.get(args[0]) : null);
    }

    /** The filter only clears the MDC on the response half, it never reads the response. */
    private static ContainerResponseContext response() {
        return proxy(ContainerResponseContext.class, (method, args) -> null);
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, BiFunction<Method, Object[], Object> calls) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (instance, method, args) -> calls.apply(method, args));
    }
}
