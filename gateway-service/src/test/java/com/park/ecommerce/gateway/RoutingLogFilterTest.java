package com.park.ecommerce.gateway;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ResponseStatusException;
import reactor.core.publisher.Mono;

import java.net.ConnectException;
import java.net.URI;
import java.util.List;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;
import static org.springframework.cloud.gateway.support.ServerWebExchangeUtils.GATEWAY_REQUEST_URL_ATTR;
import static org.springframework.cloud.gateway.support.ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR;

class RoutingLogFilterTest {
    private final RoutingLogFilter filter = new RoutingLogFilter();
    private final Logger logger = (Logger) LoggerFactory.getLogger(RoutingLogFilter.class);
    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

    @BeforeEach
    void attachAppender() {
        appender.start();
        logger.addAppender(appender);
    }

    @AfterEach
    void detachAppender() {
        logger.detachAppender(appender);
    }

    @Test
    @DisplayName("하위 서비스에 연결하지 못하면 500이 아닌 503으로 바꾸고, requestId를 붙여 ERROR로 남긴다")
    void mapsConnectFailureTo503AndLogsError() {
        GatewayFilterChain chain = exchange -> Mono.error(new ConnectException("Connection refused"));

        assertThatThrownBy(() -> filter.filter(exchange(), chain).block())
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));

        ILoggingEvent error = singleError();
        assertThat(error.getFormattedMessage()).contains("status=503");
        assertThat(error.getThrowableProxy().getClassName()).isEqualTo(ConnectException.class.getName());
    }

    @Test
    @DisplayName("응답 타임아웃(504)은 상태를 그대로 두고, 기본 핸들러가 남기지 않는 ERROR를 requestId와 함께 남긴다")
    void logsResponseTimeoutAsError() {
        GatewayFilterChain chain = exchange -> Mono.error(
                new ResponseStatusException(HttpStatus.GATEWAY_TIMEOUT, "Response took longer than timeout",
                        new TimeoutException()));

        assertThatThrownBy(() -> filter.filter(exchange(), chain).block())
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode()).isEqualTo(HttpStatus.GATEWAY_TIMEOUT));

        assertThat(singleError().getFormattedMessage()).contains("status=504");
    }

    @Test
    @DisplayName("하위 서비스와 무관한 예외는 바꾸지 않고 기본 핸들러에 맡긴다")
    void leavesOtherFailuresToDefaultHandler() {
        GatewayFilterChain chain = exchange -> Mono.error(new IllegalStateException("bug"));

        assertThatThrownBy(() -> filter.filter(exchange(), chain).block()).isInstanceOf(IllegalStateException.class);

        assertThat(appender.list).noneMatch(event -> event.getLevel() == Level.ERROR);
    }

    private MockServerWebExchange exchange() {
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/products/1")
                .header(RequestIdGatewayFilter.REQUEST_ID_HEADER, "req-1"));
        exchange.getAttributes().put(GATEWAY_ROUTE_ATTR, Route.async()
                .id("product-service").uri(URI.create("http://localhost:8081")).predicate(e -> true).build());
        exchange.getAttributes().put(GATEWAY_REQUEST_URL_ATTR, URI.create("http://localhost:8081/api/products/1"));
        return exchange;
    }

    private ILoggingEvent singleError() {
        List<ILoggingEvent> errors = appender.list.stream().filter(event -> event.getLevel() == Level.ERROR).toList();
        assertThat(errors).hasSize(1);
        // 수집 쪽이 route로 하위 서비스별 그룹을 나누고, method·uri로 요청을 표시한다
        assertThat(errors.get(0).getKeyValuePairs())
                .extracting(pair -> pair.key, pair -> pair.value)
                .contains(tuple("requestId", "req-1"), tuple("route", "product-service"),
                        tuple("method", "GET"), tuple("uri", "/api/products/1"));
        return errors.get(0);
    }
}
