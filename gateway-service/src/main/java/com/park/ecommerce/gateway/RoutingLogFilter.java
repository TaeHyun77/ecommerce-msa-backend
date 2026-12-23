package com.park.ecommerce.gateway;

import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.cloud.gateway.filter.RouteToRequestUrlFilter;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.net.ConnectException;
import java.net.URI;
import java.net.UnknownHostException;

import static org.springframework.cloud.gateway.support.ServerWebExchangeUtils.GATEWAY_REQUEST_URL_ATTR;
import static org.springframework.cloud.gateway.support.ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR;

@Slf4j
@Component
public class RoutingLogFilter implements GlobalFilter, Ordered {

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();
        Route route = exchange.getAttribute(GATEWAY_ROUTE_ATTR);
        URI requestUrl = exchange.getAttribute(GATEWAY_REQUEST_URL_ATTR);
        String requestId = request.getHeaders().getFirst(RequestIdGatewayFilter.REQUEST_ID_HEADER);
        long startTime = System.currentTimeMillis();

        log.atInfo().addKeyValue("requestId", requestId)
                .log("요청 전달: {} {} -> route={}, uri={}",
                        request.getMethod(), request.getPath(), route.getId(), requestUrl);

        return chain.filter(exchange)
                // 연결 거부, DNS 실패, 연결 타임아웃은 기본 처리로 500이 되지만 서버 버그가 아니라 일시적 장애이므로 503으로 응답
                .onErrorMap(RoutingLogFilter::isConnectFailure,
                        e -> new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "하위 서비스에 연결할 수 없습니다.", e))
                .doOnError(ResponseStatusException.class, e -> {
                    if (isUnreachable(e)) {
                        // 스택에 앱 코드가 없어 수집 쪽이 어느 하위 서비스의 장애인지 구분할 수 있도록 route를 필드로 남긴다
                        // 필드 uri는 다른 서비스의 에러 로그와 같은 요청 경로이고, 메시지의 uri=는 하위 서비스 주소다
                        log.atError().addKeyValue("requestId", requestId)
                                .addKeyValue("route", route.getId())
                                .addKeyValue("method", request.getMethod().name())
                                .addKeyValue("uri", request.getPath().value())
                                .setCause(e.getCause())
                                .log("[하위 서비스 응답 실패] {} {} -> route={}, uri={}, status={}",
                                        request.getMethod(), request.getPath(), route.getId(), requestUrl,
                                        e.getStatusCode().value());
                    }
                })
                .doFinally(signal -> log.atInfo().addKeyValue("requestId", requestId)
                        .log("응답 반환: {} {} <- {} ({}ms)",
                                request.getMethod(), request.getPath(), exchange.getResponse().getStatusCode(),
                                System.currentTimeMillis() - startTime));
    }

    private static boolean isConnectFailure(Throwable e) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            // 연결 타임아웃(Netty ConnectTimeoutException)도 ConnectException의 하위 타입
            if (cause instanceof ConnectException || cause instanceof UnknownHostException) {
                return true;
            }
        }
        return false;
    }

    // 503은 위에서 바꾼 연결 실패, 504는 게이트웨이(NettyRoutingFilter)의 응답 타임아웃
    private static boolean isUnreachable(ResponseStatusException e) {
        return e.getStatusCode().value() == HttpStatus.SERVICE_UNAVAILABLE.value()
                || e.getStatusCode().value() == HttpStatus.GATEWAY_TIMEOUT.value();
    }

    // 전달 주소(GATEWAY_REQUEST_URL_ATTR)는 RouteToRequestUrlFilter가 채우므로 그 직후에 실행해야 함
    @Override
    public int getOrder() {
        return RouteToRequestUrlFilter.ROUTE_TO_URL_FILTER_ORDER + 1;
    }
}
