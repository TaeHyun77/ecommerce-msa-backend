package com.park.ecommerce.payment;

import com.park.ecommerce.client.payment.PaymentApiClient;
import com.park.ecommerce.client.exception.PaymentServiceFailureException;
import com.park.ecommerce.client.exception.PaymentServiceUnreachableException;
import com.park.ecommerce.client.payment.dto.PaymentApproveRequest;
import com.park.ecommerce.client.payment.dto.PaymentApproveResponse;
import com.park.ecommerce.client.payment.dto.PaymentResponse;
import com.park.ecommerce.config.RestClientConfig;
import com.park.ecommerce.exception.OrderErrorCode;
import com.park.ecommerce.exception.OrderException;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 서비스 간 계약(요청 형식, 결과 불명 신호)은 실제 HTTP를 거쳐야 검증되므로 JDK 내장 서버로 payment-service를 흉내 낸다
class PaymentApiClientTest {
    private static final PaymentApproveRequest REQUEST =
            new PaymentApproveRequest("ORDER-0001", "tgen_pay_0001", 7_800);

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    private HttpServer server;
    private PaymentApiClient paymentApiClient;

    private int responseStatus;
    private long responseDelayMillis;
    private String responseBody = "";
    private String receivedRequest;
    private String receivedBody;

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        server.createContext("/", exchange -> {
            receivedRequest = exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath();
            receivedBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            sleep(responseDelayMillis);

            byte[] body = responseBody.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(responseStatus, body.length == 0 ? -1 : body.length);
            if (body.length > 0) {
                exchange.getResponseBody().write(body);
            }
            exchange.close();
        });
        server.start();

        String baseUrl = "http://localhost:" + server.getAddress().getPort();
        RestClient restClient = new RestClientConfig().paymentServiceRestClient(RestClient.builder(), baseUrl);
        paymentApiClient = new PaymentApiClient(restClient);
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // 요청 팩토리가 주어진 I/O 예외를 던지는 클라이언트 - 실제 네트워크로 재현하기 어려운 연결 타임아웃, 연결 끊김용
    private static PaymentApiClient clientThrowing(IOException e) {
        RestClient restClient = RestClient.builder()
                .baseUrl("http://localhost")
                .requestFactory((uri, method) -> {
                    throw e;
                })
                .build();
        return new PaymentApiClient(restClient);
    }

    @Test
    @DisplayName("승인을 요청하면 주문번호·결제 키·금액을 payment-service 계약 형식으로 보낸다")
    void sendsApproveInContractFormat() {
        responseStatus = 200;
        responseBody = """
                { "orderNo": "ORDER-0001", "status": "DONE", "failReason": null }
                """;

        paymentApiClient.approve(REQUEST);

        assertThat(receivedRequest).isEqualTo("POST /internal/payments/approve");
        assertThat(jsonMapper.readTree(receivedBody)).isEqualTo(jsonMapper.readTree("""
                { "orderNo": "ORDER-0001", "paymentKey": "tgen_pay_0001", "amount": 7800 }
                """));
    }

    @Test
    @DisplayName("승인 완료 응답은 완료로, 승인 실패 응답은 완료가 아닌 것으로 읽는다")
    void readsConfirmedResult() {
        responseStatus = 200;
        responseBody = """
                { "orderNo": "ORDER-0001", "status": "DONE", "failReason": null }
                """;
        PaymentApproveResponse done = paymentApiClient.approve(REQUEST);

        responseBody = """
                { "orderNo": "ORDER-0001", "status": "FAILED",
                  "failReason": "ABORTED / REJECT_CARD_COMPANY: 카드사에서 거절했습니다." }
                """;
        PaymentApproveResponse failed = paymentApiClient.approve(REQUEST);

        assertThat(done.isDone()).isTrue();
        assertThat(failed.isDone()).isFalse();
        assertThat(failed.failReason()).isEqualTo("ABORTED / REJECT_CARD_COMPANY: 카드사에서 거절했습니다.");
    }

    @Test
    @DisplayName("취소를 요청하면 주문번호 경로로 보내고, 결과 불명(503) 응답이면 결과 불명 예외를 던진다")
    void sendsCancelAndThrowsUnknownOnServerError() {
        responseStatus = 200;
        responseBody = """
                { "orderNo": "ORDER-0001", "status": "CANCELED" }
                """;

        paymentApiClient.cancel("ORDER-0001");

        assertThat(receivedRequest).isEqualTo("POST /internal/payments/ORDER-0001/cancel");

        responseStatus = 503;
        assertThatThrownBy(() -> paymentApiClient.cancel("ORDER-0001"))
                .isInstanceOf(PaymentServiceFailureException.class);
    }

    @Test
    @DisplayName("payment-service가 결과 불명(503)으로 응답하면 결과 불명 예외를 던진다")
    void throwsUnknownWhenPaymentResultUnknown() {
        responseStatus = 503;
        responseBody = """
                { "code": "PAYMENT_RESULT_UNKNOWN", "message": "결제 결과를 확인하지 못했습니다. 잠시 후 다시 확인해주세요." }
                """;

        assertThatThrownBy(() -> paymentApiClient.approve(REQUEST))
                .isInstanceOf(PaymentServiceFailureException.class);
    }

    @Test
    @DisplayName("호출 계약 오류(4xx)는 이쪽 버그라 INTERNAL_ERROR를 던진다 - 승인 쪽에서 결제 없이 실패 처리한다")
    void throwsInternalErrorOnContractError() {
        responseStatus = 409;
        responseBody = """
                { "code": "PAYMENT_REQUEST_MISMATCH", "message": "이미 다른 결제 정보로 승인을 요청한 주문입니다." }
                """;

        assertThatThrownBy(() -> paymentApiClient.approve(REQUEST))
                .isInstanceOf(OrderException.class)
                .extracting("errorCode")
                .isEqualTo(OrderErrorCode.INTERNAL_ERROR);
    }

    @Test
    @DisplayName("payment-service가 연결을 거부하면 요청이 도착하지 않았으므로 연결 실패 예외를 던진다")
    void throwsUnreachableWhenConnectionRefused() {
        server.stop(0);

        assertThatThrownBy(() -> paymentApiClient.approve(REQUEST))
                .isInstanceOf(PaymentServiceUnreachableException.class);
    }

    @Test
    @DisplayName("연결 타임아웃은 요청이 도착하지 않았으므로 연결 실패 예외를 던진다")
    void throwsUnreachableWhenConnectTimedOut() {
        PaymentApiClient client = clientThrowing(new HttpConnectTimeoutException("HTTP connect timed out"));

        assertThatThrownBy(() -> client.approve(REQUEST))
                .isInstanceOf(PaymentServiceUnreachableException.class);
    }

    @Test
    @DisplayName("읽기 타임아웃은 요청이 도착했을 수 있으므로 연결 실패로 보지 않는다 - 실제 지연 응답으로 확인")
    void doesNotTreatReadTimeoutAsUnreachable() {
        responseDelayMillis = 1_000;
        String baseUrl = "http://localhost:" + server.getAddress().getPort();
        RestClient shortReadTimeout = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(ClientHttpRequestFactoryBuilder.detect()
                        .build(HttpClientSettings.defaults().withReadTimeout(Duration.ofMillis(200))))
                .build();
        PaymentApiClient client = new PaymentApiClient(shortReadTimeout);

        assertThatThrownBy(() -> client.approve(REQUEST))
                .isInstanceOf(PaymentServiceFailureException.class)
                .isNotInstanceOf(PaymentServiceUnreachableException.class)
                .hasRootCauseInstanceOf(HttpTimeoutException.class);
    }

    @Test
    @DisplayName("요청을 보낸 뒤 연결이 끊기면 요청이 도착했을 수 있으므로 연결 실패로 보지 않는다")
    void doesNotTreatConnectionResetAsUnreachable() {
        PaymentApiClient client = clientThrowing(new IOException("Connection reset"));

        assertThatThrownBy(() -> client.approve(REQUEST))
                .isInstanceOf(PaymentServiceFailureException.class)
                .isNotInstanceOf(PaymentServiceUnreachableException.class);
    }

    @Test
    @DisplayName("결제 정보를 조회하면 주문번호로 조회하고 상태·금액·결제 수단·승인 시각을 읽는다")
    void findsPayment() {
        responseStatus = 200;
        responseBody = """
                { "orderNo": "ORDER-0001", "status": "DONE", "amount": 7800,
                  "method": "카드", "approvedAt": "2026-09-22T12:00:05" }
                """;

        Optional<PaymentResponse> payment = paymentApiClient.findPayment("ORDER-0001");

        assertThat(receivedRequest).isEqualTo("GET /internal/payments/ORDER-0001");
        assertThat(payment).contains(new PaymentResponse("DONE", 7_800, "카드", LocalDateTime.of(2026, 9, 22, 12, 0, 5)));
    }

    @Test
    @DisplayName("결제 기록이 없어 404가 오면 예외 없이 빈 값을 돌려준다")
    void returnsEmptyWhenNoPayment() {
        responseStatus = 404;
        responseBody = """
                { "code": "PAYMENT_NOT_FOUND", "message": "결제 정보를 찾을 수 없습니다." }
                """;

        assertThat(paymentApiClient.findPayment("ORDER-0001")).isEmpty();
    }

    @Test
    @DisplayName("결제 정보를 조회할 때 payment-service가 404가 아닌 4xx로 응답하면 이쪽 버그로 보고 INTERNAL_ERROR를 던진다")
    void throwsInternalErrorOnClientErrorWhenFindingPayment() {
        responseStatus = 400;

        assertThatThrownBy(() -> paymentApiClient.findPayment("ORDER-0001"))
                .isInstanceOf(OrderException.class)
                .isNotInstanceOf(PaymentServiceFailureException.class)
                .extracting("errorCode")
                .isEqualTo(OrderErrorCode.INTERNAL_ERROR);
    }

    @Test
    @DisplayName("결제 정보를 조회할 때 payment-service가 5xx로 응답하면 장애 예외를 던진다")
    void throwsUnavailableOnServerErrorWhenFindingPayment() {
        responseStatus = 500;

        assertThatThrownBy(() -> paymentApiClient.findPayment("ORDER-0001"))
                .isInstanceOf(PaymentServiceFailureException.class);
    }
}
