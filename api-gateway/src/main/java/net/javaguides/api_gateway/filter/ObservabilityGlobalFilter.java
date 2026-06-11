package net.javaguides.api_gateway.filter;

import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.core.Ordered;
import org.springframework.core.env.Environment;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.Map;
import java.util.UUID;

import static org.springframework.cloud.gateway.support.ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR;

@Component
public class ObservabilityGlobalFilter implements GlobalFilter, Ordered {
    private static final Logger LOGGER = LoggerFactory.getLogger(ObservabilityGlobalFilter.class);
    private static final String CORRELATION_ID_HEADER = "X-Correlation-ID";
    private static final String REQUEST_ID_HEADER = "X-Request-ID";

    private final Environment environment;
    private final ObjectProvider<Tracer> tracerProvider;

    public ObservabilityGlobalFilter(Environment environment, ObjectProvider<Tracer> tracerProvider) {
        this.environment = environment;
        this.tracerProvider = tracerProvider;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        long startedAt = System.nanoTime();
        String correlationId = firstNonBlank(
                exchange.getRequest().getHeaders().getFirst(CORRELATION_ID_HEADER),
                exchange.getRequest().getHeaders().getFirst(REQUEST_ID_HEADER),
                UUID.randomUUID().toString()
        );

        ServerHttpRequest request = exchange.getRequest().mutate()
                .header(CORRELATION_ID_HEADER, correlationId)
                .header(REQUEST_ID_HEADER, correlationId)
                .build();
        ServerWebExchange observedExchange = exchange.mutate().request(request).build();
        observedExchange.getResponse().beforeCommit(() -> {
            if (!observedExchange.getResponse().getHeaders().containsKey(CORRELATION_ID_HEADER)) {
                observedExchange.getResponse().getHeaders().set(CORRELATION_ID_HEADER, correlationId);
            }
            return Mono.empty();
        });

        return chain.filter(observedExchange)
                .doOnError(error -> logRequest(observedExchange, correlationId, startedAt, error))
                .doOnSuccess(unused -> logRequest(observedExchange, correlationId, startedAt, null));
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }

    private void logRequest(ServerWebExchange exchange, String correlationId, long startedAt, Throwable error) {
        Map<String, String> previousContext = MDC.getCopyOfContextMap();
        try {
            ServerHttpRequest request = exchange.getRequest();
            putIfPresent("correlation.id", correlationId);
            putIfPresent("correlationId", correlationId);
            putIfPresent("request.id", correlationId);
            putIfPresent("requestId", correlationId);
            putIfPresent("http.method", request.getMethod().name());
            putIfPresent("httpMethod", request.getMethod().name());
            putIfPresent("http.request.method", request.getMethod().name());
            putIfPresent("httpRequestMethod", request.getMethod().name());
            String route = route(exchange);
            putIfPresent("http.route", route);
            putIfPresent("httpRoute", route);
            String path = request.getPath().pathWithinApplication().value();
            putIfPresent("url.path", path);
            putIfPresent("urlPath", path);
            putIfPresent("url.query", request.getURI().getRawQuery());
            putIfPresent("urlQuery", request.getURI().getRawQuery());
            String target = requestTarget(request);
            putIfPresent("http.target", target);
            putIfPresent("httpTarget", target);
            String statusCode = statusCode(exchange, error);
            putIfPresent("http.response.status_code", statusCode);
            putIfPresent("httpResponseStatusCode", statusCode);
            putIfPresent("http.status_code", statusCode);
            putIfPresent("http.statusCode", statusCode);
            putIfPresent("httpStatusCode", statusCode);
            String durationMs = String.valueOf((System.nanoTime() - startedAt) / 1_000_000);
            putIfPresent("event.duration_ms", durationMs);
            putIfPresent("eventDurationMs", durationMs);
            String clientIp = clientIp(exchange);
            putIfPresent("client.address", clientIp);
            putIfPresent("clientAddress", clientIp);
            putIfPresent("network.client.ip", clientIp);
            putIfPresent("clientIp", clientIp);
            putIfPresent("user_agent.original", request.getHeaders().getFirst("User-Agent"));
            putIfPresent("userAgentOriginal", request.getHeaders().getFirst("User-Agent"));
            putTraceContext(request);
            if (error != null) {
                putIfPresent("error.type", error.getClass().getName());
                putIfPresent("errorType", error.getClass().getName());
            }
            LOGGER.info("http.server.request.completed");
        } finally {
            restoreContext(previousContext);
        }
    }

    private void putTraceContext(ServerHttpRequest request) {
        Tracer tracer = tracerProvider.getIfAvailable();
        Span span = tracer == null ? null : tracer.currentSpan();
        String traceId = span != null ? span.context().traceId() : traceIdFromTraceparent(request.getHeaders().getFirst("traceparent"));
        String spanId = span != null ? span.context().spanId() : spanIdFromTraceparent(request.getHeaders().getFirst("traceparent"));
        putIfPresent("trace.id", traceId);
        putIfPresent("traceId", traceId);
        putIfPresent("span.id", spanId);
        putIfPresent("spanId", spanId);
    }

    private static String route(ServerWebExchange exchange) {
        Route route = exchange.getAttribute(GATEWAY_ROUTE_ATTR);
        return route == null ? exchange.getRequest().getPath().pathWithinApplication().value() : route.getId();
    }

    private static String requestTarget(ServerHttpRequest request) {
        String query = request.getURI().getRawQuery();
        return query == null || query.isBlank() ? request.getURI().getRawPath() : request.getURI().getRawPath() + "?" + query;
    }

    private static String statusCode(ServerWebExchange exchange, Throwable error) {
        if (exchange.getResponse().getStatusCode() != null) {
            int value = exchange.getResponse().getStatusCode().value();
            if (error == null || value >= 400) {
                return String.valueOf(value);
            }
        }
        return error == null ? null : "503";
    }

    private static String clientIp(ServerWebExchange exchange) {
        String forwardedFor = exchange.getRequest().getHeaders().getFirst("X-Forwarded-For");
        if (forwardedFor != null && !forwardedFor.isBlank()) {
            return forwardedFor.split(",")[0].trim();
        }
        return exchange.getRequest().getRemoteAddress() == null ? null : exchange.getRequest().getRemoteAddress().getAddress().getHostAddress();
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
            if (value != null && !value.isBlank() && !"?null".equals(value)) {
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
