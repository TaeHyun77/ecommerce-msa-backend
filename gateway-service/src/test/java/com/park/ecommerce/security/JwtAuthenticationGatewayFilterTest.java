package com.park.ecommerce.security;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
class JwtAuthenticationGatewayFilterTest {
    @Mock
    private JwtValidator jwtValidator;

    @InjectMocks
    private JwtAuthenticationGatewayFilter filter;

    private final AtomicReference<ServerWebExchange> forwarded = new AtomicReference<>();
    private final GatewayFilterChain chain = exchange -> {
        forwarded.set(exchange);
        return Mono.empty();
    };

    @Test
    @DisplayName("상품 검색 API는 로그인하지 않아도 백엔드로 전달된다")
    void forwardsSearchWithoutToken() {
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/search/products"));

        filter.filter(exchange, chain).block();

        assertThat(forwarded.get()).isNotNull();
        assertThat(forwardedHeaders().getFirst("X-Member-Id")).isNull();
        assertThat(exchange.getResponse().getStatusCode()).isNull();
    }

    @Test
    @DisplayName("상품 검색 API에 유효한 토큰이 있으면 회원 식별 헤더를 붙여 전달한다")
    void attachesMemberHeadersToSearchWithValidToken() {
        given(jwtValidator.validate("valid-token")).willReturn(JwtValidator.TokenStatus.VALID);
        given(jwtValidator.getMemberId("valid-token")).willReturn(1L);
        given(jwtValidator.getRole("valid-token")).willReturn("USER");
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/search/products")
                .header(HttpHeaders.AUTHORIZATION, "Bearer valid-token"));

        filter.filter(exchange, chain).block();

        assertThat(forwardedHeaders().getFirst("X-Member-Id")).isEqualTo("1");
        assertThat(forwardedHeaders().getFirst("X-Role")).isEqualTo("USER");
    }

    @Test
    @DisplayName("상품 검색 API에 유효하지 않은 토큰이 있으면 비회원으로 넘기지 않고 401로 막는다")
    void rejectsSearchWithInvalidToken() {
        given(jwtValidator.validate("invalid-token")).willReturn(JwtValidator.TokenStatus.INVALID_SIGNATURE);
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/search/products")
                .header(HttpHeaders.AUTHORIZATION, "Bearer invalid-token"));

        filter.filter(exchange, chain).block();

        assertThat(forwarded.get()).isNull();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    @DisplayName("토큰 재발급 API는 만료된 토큰이 함께 와도 막지 않고 전달한다")
    void forwardsReissueWithExpiredToken() {
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.post("/api/auth/reissue")
                .header(HttpHeaders.AUTHORIZATION, "Bearer expired-token"));

        filter.filter(exchange, chain).block();

        assertThat(forwarded.get()).isNotNull();
        assertThat(exchange.getResponse().getStatusCode()).isNull();
    }

    @Test
    @DisplayName("공개 API에 클라이언트가 직접 넣은 식별 헤더는 제거하고 전달한다")
    void stripsSpoofedIdentityHeadersOnPublicApi() {
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/products/1")
                .header("X-Member-Id", "999")
                .header("X-Role", "ADMIN")
                .header("X-Visitor-Id", "spoofed"));

        filter.filter(exchange, chain).block();

        assertThat(forwardedHeaders().getFirst("X-Member-Id")).isNull();
        assertThat(forwardedHeaders().getFirst("X-Role")).isNull();
        assertThat(forwardedHeaders().getFirst("X-Visitor-Id")).isNull();
    }

    @Test
    @DisplayName("로그인이 필요한 API는 클라이언트가 넣은 식별 헤더 대신 토큰의 회원 정보로 전달한다")
    void replacesSpoofedIdentityHeadersOnProtectedApi() {
        given(jwtValidator.validate("valid-token")).willReturn(JwtValidator.TokenStatus.VALID);
        given(jwtValidator.getMemberId("valid-token")).willReturn(1L);
        given(jwtValidator.getRole("valid-token")).willReturn("USER");
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/orders/ORDER-0001")
                .header(HttpHeaders.AUTHORIZATION, "Bearer valid-token")
                .header("X-Member-Id", "999")
                .header("X-Visitor-Id", "spoofed"));

        filter.filter(exchange, chain).block();

        assertThat(forwardedHeaders().get("X-Member-Id")).containsExactly("1");
        assertThat(forwardedHeaders().getFirst("X-Visitor-Id")).isNull();
    }

    @Test
    @DisplayName("로그인이 필요한 API는 토큰이 없으면 백엔드로 보내지 않고 401로 막으며, 정상 흐름이라 INFO로 남긴다")
    void rejectsProtectedApiWithoutToken(CapturedOutput output) {
        MockServerWebExchange exchange =
                MockServerWebExchange.from(MockServerHttpRequest.get("/api/orders/ORDER-0001"));

        filter.filter(exchange, chain).block();

        assertThat(forwarded.get()).isNull();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(output.getAll().lines().filter(line -> line.contains("사유=토큰 없음")).findFirst()).hasValueSatisfying(
                line -> assertThat(line).contains("INFO"));
    }

    private HttpHeaders forwardedHeaders() {
        return forwarded.get().getRequest().getHeaders();
    }

    @Test
    @DisplayName("만료된 토큰의 401은 정상 흐름이라 INFO로 남기고, 토큰 값은 남기지 않는다")
    void logsExpiredTokenAsInfoWithoutTokenValue(CapturedOutput output) {
        given(jwtValidator.validate("expired-token-value")).willReturn(JwtValidator.TokenStatus.EXPIRED);
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/orders/ORDER-0001")
                .header(HttpHeaders.AUTHORIZATION, "Bearer expired-token-value")
                .header("X-Request-Id", "req-1"));

        filter.filter(exchange, chain).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(output).contains("INFO").contains("[인증 실패] GET /api/orders/ORDER-0001 사유=EXPIRED")
                .doesNotContain("expired-token-value");
    }

    @Test
    @DisplayName("인증 실패 로그는 requestId를 문장이 아닌 필드로 남겨 하위 서비스 로그와 같은 조건으로 조회되게 한다")
    void logsRequestIdAsField() {
        Logger logger = (Logger) LoggerFactory.getLogger(JwtAuthenticationGatewayFilter.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            filter.filter(MockServerWebExchange.from(MockServerHttpRequest.get("/api/orders/ORDER-0001")
                    .header("X-Request-Id", "req-1")), chain).block();
        } finally {
            logger.detachAppender(appender);
        }

        ILoggingEvent event = appender.list.get(0);
        assertThat(event.getKeyValuePairs()).anySatisfy(pair -> {
            assertThat(pair.key).isEqualTo("requestId");
            assertThat(pair.value).isEqualTo("req-1");
        });
        assertThat(event.getFormattedMessage()).doesNotContain("req-1");
    }

    @Test
    @DisplayName("서명이 맞지 않는 토큰의 401은 공격 신호일 수 있어 WARN으로 남기고, 토큰 값은 남기지 않는다")
    void logsInvalidSignatureAsWarnWithoutTokenValue(CapturedOutput output) {
        given(jwtValidator.validate("forged-token-value")).willReturn(JwtValidator.TokenStatus.INVALID_SIGNATURE);
        MockServerWebExchange exchange = MockServerWebExchange.from(MockServerHttpRequest.get("/api/orders/ORDER-0001")
                .header(HttpHeaders.AUTHORIZATION, "Bearer forged-token-value"));

        filter.filter(exchange, chain).block();

        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(output).contains("WARN").contains("사유=INVALID_SIGNATURE")
                .doesNotContain("forged-token-value");
    }
}
