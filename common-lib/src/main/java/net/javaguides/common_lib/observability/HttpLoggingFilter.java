package net.javaguides.common_lib.observability;

import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;

@Order(Ordered.HIGHEST_PRECEDENCE)
public class HttpLoggingFilter extends OncePerRequestFilter {
    private static final Logger LOGGER = LoggerFactory.getLogger(HttpLoggingFilter.class);
    private static final String CORRELATION_ID_HEADER = "X-Correlation-ID";
    private static final String REQUEST_ID_HEADER = "X-Request-ID";

    private final Environment environment;
    private final ObjectProvider<Tracer> tracerProvider;

    public HttpLoggingFilter(Environment environment, ObjectProvider<Tracer> tracerProvider) {
        this.environment = environment;
        this.tracerProvider = tracerProvider;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        Map<String, String> previousContext = MDC.getCopyOfContextMap();
        long startedAt = System.nanoTime();
        String correlationId = firstNonBlank(request.getHeader(CORRELATION_ID_HEADER), request.getHeader(REQUEST_ID_HEADER), UUID.randomUUID().toString());
        Throwable error = null;

        try {
            response.setHeader(CORRELATION_ID_HEADER, correlationId);
            putCommonContext(request, correlationId);
            filterChain.doFilter(request, response);
        } catch (ServletException | IOException | RuntimeException ex) {
            error = ex;
            throw ex;
        } finally {
            putIfPresent("http.route", route(request));
            putIfPresent("httpRoute", route(request));
            putIfPresent("http.response.status_code", String.valueOf(response.getStatus()));
            putIfPresent("httpResponseStatusCode", String.valueOf(response.getStatus()));
            putIfPresent("http.status_code", String.valueOf(response.getStatus()));
            putIfPresent("http.statusCode", String.valueOf(response.getStatus()));
            putIfPresent("httpStatusCode", String.valueOf(response.getStatus()));
            String durationMs = String.valueOf((System.nanoTime() - startedAt) / 1_000_000);
            putIfPresent("event.duration_ms", durationMs);
            putIfPresent("eventDurationMs", durationMs);
            putTraceContext(request);
            if (error != null) {
                putIfPresent("error.type", error.getClass().getName());
                putIfPresent("errorType", error.getClass().getName());
            }
            LOGGER.info("http.server.request.completed");
            restoreContext(previousContext);
        }
    }

    private void putCommonContext(HttpServletRequest request, String correlationId) {
        putIfPresent("correlation.id", correlationId);
        putIfPresent("correlationId", correlationId);
        putIfPresent("request.id", firstNonBlank(request.getHeader(REQUEST_ID_HEADER), correlationId));
        putIfPresent("requestId", firstNonBlank(request.getHeader(REQUEST_ID_HEADER), correlationId));
        putIfPresent("http.method", request.getMethod());
        putIfPresent("httpMethod", request.getMethod());
        putIfPresent("http.request.method", request.getMethod());
        putIfPresent("httpRequestMethod", request.getMethod());
        putIfPresent("url.path", request.getRequestURI());
        putIfPresent("urlPath", request.getRequestURI());
        putIfPresent("url.query", request.getQueryString());
        putIfPresent("urlQuery", request.getQueryString());
        String target = requestTarget(request);
        putIfPresent("http.target", target);
        putIfPresent("httpTarget", target);
        String clientIp = clientIp(request);
        putIfPresent("client.address", clientIp);
        putIfPresent("clientAddress", clientIp);
        putIfPresent("network.client.ip", clientIp);
        putIfPresent("clientIp", clientIp);
        putIfPresent("user_agent.original", request.getHeader("User-Agent"));
        putIfPresent("userAgentOriginal", request.getHeader("User-Agent"));
        putTraceContext(request);
    }

    private void putTraceContext(HttpServletRequest request) {
        Tracer tracer = tracerProvider.getIfAvailable();
        Span span = tracer == null ? null : tracer.currentSpan();
        String traceId = span != null ? span.context().traceId() : traceIdFromTraceparent(request.getHeader("traceparent"));
        String spanId = span != null ? span.context().spanId() : spanIdFromTraceparent(request.getHeader("traceparent"));
        putIfPresent("trace.id", traceId);
        putIfPresent("traceId", traceId);
        putIfPresent("span.id", spanId);
        putIfPresent("spanId", spanId);
    }

    private static String requestTarget(HttpServletRequest request) {
        String query = request.getQueryString();
        return query == null || query.isBlank() ? request.getRequestURI() : request.getRequestURI() + "?" + query;
    }

    private static String route(HttpServletRequest request) {
        Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        return pattern == null ? request.getRequestURI() : pattern.toString();
    }

    private static String clientIp(HttpServletRequest request) {
        return firstNonBlank(request.getHeader("X-Forwarded-For"), request.getHeader("X-Real-IP"), request.getRemoteAddr()).split(",")[0].trim();
    }

    private static String traceIdFromTraceparent(String traceparent) {
        if (traceparent == null || traceparent.length() < 55) return null;
        String[] parts = traceparent.split("-");
        return parts.length >= 4 ? parts[1] : null;
    }

    private static String spanIdFromTraceparent(String traceparent) {
        if (traceparent == null || traceparent.length() < 55) return null;
        String[] parts = traceparent.split("-");
        return parts.length >= 4 ? parts[2] : null;
    }

    private static String firstNonBlank(String... values) {
        if (values == null) return null;
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return null;
    }

    private static void putIfPresent(String key, String value) {
        if (value != null && !value.isBlank()) {
            MDC.put(key, value);
        }
    }

    private static void restoreContext(Map<String, String> previousContext) {
        if (previousContext == null) {
            MDC.clear();
        } else {
            MDC.setContextMap(previousContext);
        }
    }
}
