package com.park.ecommerce.gateway;

import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.UUID;
import java.util.regex.Pattern;

@Component
public class RequestIdGatewayFilter implements GlobalFilter, Ordered {
    public static final String REQUEST_ID_HEADER = "X-Request-Id";

    // 하위 서비스의 RequestIdFilter와 같은 형식 - 여기서 통과한 값이 하위에서 다시 바뀌지 않도록 맞춤
    private static final Pattern VALID_REQUEST_ID = Pattern.compile("^[A-Za-z0-9-]{1,64}$");

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String received = exchange.getRequest().getHeaders().getFirst(REQUEST_ID_HEADER);
        boolean valid = received != null && VALID_REQUEST_ID.matcher(received).matches();
        String requestId = valid ? received : UUID.randomUUID().toString();

        // 응답 헤더는 본문을 쓰기 시작하면 바꿀 수 없으므로 하위 호출 전에 넣음 - 게이트웨이가 직접 응답하는 401에도 붙음
        exchange.getResponse().getHeaders().set(REQUEST_ID_HEADER, requestId);
        if (valid) {
            return chain.filter(exchange);
        }

        ServerHttpRequest request = exchange.getRequest().mutate()
                .headers(headers -> headers.set(REQUEST_ID_HEADER, requestId))
                .build();
        return chain.filter(exchange.mutate().request(request).build());
    }

    // 인증 실패(401) 같은 이후 필터의 로그에도 식별자를 쓸 수 있도록 가장 먼저 실행
    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }
}
