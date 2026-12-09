package com.park.ecommerce.gateway;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class RequestIdGatewayFilterTest {
    private static final String REQUEST_ID = "550e8400-e29b-41d4-a716-446655440000";

    private final RequestIdGatewayFilter filter = new RequestIdGatewayFilter();

    private final AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();
    private final GatewayFilterChain chain = exchange -> {
        forwarded.set(exchange);
        return Mono.empty();
    };

    @Test
    @DisplayName("X-Request-Id가 없으면 새로 만들어 하위로 전달한다")
    void generatesWhenMissing() {
        filter.filter(MockServerWebExchange.from(MockServerHttpRequest.get("/api/orders")), chain).block();

        assertThat(forwardedRequestId()).isNotBlank();
    }

    @Test
    @DisplayName("형식이 맞는 X-Request-Id는 그대로 전달한다")
    void keepsValidRequestId() {
        filter.filter(MockServerWebExchange.from(MockServerHttpRequest.get("/api/orders")
                .header("X-Request-Id", REQUEST_ID)), chain).block();

        assertThat(forwardedRequestId()).isEqualTo(REQUEST_ID);
    }

    @Test
    @DisplayName("형식이 맞지 않는 X-Request-Id는 새 값으로 바꿔 전달한다")
    void replacesMalformedRequestId() {
        filter.filter(MockServerWebExchange.from(MockServerHttpRequest.get("/api/orders")
                .header("X-Request-Id", "bad value")), chain).block();

        assertThat(forwardedRequestId()).isNotBlank().isNotEqualTo("bad value");
    }

    @Test
    @DisplayName("하위로 전달한 X-Request-Id를 응답 헤더에도 넣어 사용자가 문의할 때 쓸 수 있게 한다")
    void exposesRequestIdInResponse() {
        MockServerWebExchange valid = MockServerWebExchange.from(MockServerHttpRequest.get("/api/orders")
                .header("X-Request-Id", REQUEST_ID));
        filter.filter(valid, chain).block();
        assertThat(valid.getResponse().getHeaders().getFirst("X-Request-Id")).isEqualTo(REQUEST_ID);

        MockServerWebExchange generated = MockServerWebExchange.from(MockServerHttpRequest.get("/api/orders"));
        filter.filter(generated, chain).block();
        assertThat(generated.getResponse().getHeaders().getFirst("X-Request-Id")).isEqualTo(forwardedRequestId());
    }

    private String forwardedRequestId() {
        return forwarded.get().getRequest().getHeaders().getFirst("X-Request-Id");
    }
}
