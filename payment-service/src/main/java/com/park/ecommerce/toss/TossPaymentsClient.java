package com.park.ecommerce.toss;

import com.park.ecommerce.toss.dto.TossCancelRequest;
import com.park.ecommerce.toss.dto.TossConfirmRequest;
import com.park.ecommerce.toss.dto.TossErrorResponse;
import com.park.ecommerce.toss.dto.TossPaymentResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.util.function.Supplier;

// 토스페이먼츠 결제 승인, 조회, 취소 API 호출
@Component
@RequiredArgsConstructor
public class TossPaymentsClient {
    private static final String IDEMPOTENCY_KEY_HEADER = "Idempotency-Key";
    private final RestClient tossPaymentsRestClient;
    private final RestClient tossInquiryRestClient;

    // 결제 결과 조회
    public TossPaymentResponse find(String paymentKey) {
        return call(() -> tossInquiryRestClient.get()
                .uri("/v1/payments/{paymentKey}", paymentKey)
                .retrieve()
                .body(TossPaymentResponse.class)
        );
    }

    // 결제 최종 승인 요청 - 주문번호를 멱등키로 사용하여 재요청 시 중복 승인 없이 처음 결과 반환
    public TossPaymentResponse confirm(String paymentKey, String orderId, int amount) {
        return call(() -> tossPaymentsRestClient.post()
                .uri("/v1/payments/confirm")
                .header(IDEMPOTENCY_KEY_HEADER, orderId)
                .body(new TossConfirmRequest(paymentKey, orderId, amount))
                .retrieve()
                .body(TossPaymentResponse.class)
        );
    }

    // 결제 전액 취소 요청
    // 멱등키를 붙여 결과를 모른 채 다시 요청해도 한 번만 취소됨 - 승인의 멱등키(주문번호)와 겹치지 않는 값을 넘겨야 함
    public TossPaymentResponse cancel(String paymentKey, String cancelReason, String idempotencyKey) {
        return call(() -> tossPaymentsRestClient.post()
                .uri("/v1/payments/{paymentKey}/cancel", paymentKey)
                .header(IDEMPOTENCY_KEY_HEADER, idempotencyKey)
                .body(new TossCancelRequest(cancelReason))
                .retrieve()
                .body(TossPaymentResponse.class)
        );
    }

    // 토스 호출 실패를 공통 예외로 통일하는 래퍼
    private TossPaymentResponse call(Supplier<TossPaymentResponse> request) {
        try {
            return request.get();
        } catch (RestClientResponseException e) { // 요청 실패 : HTTP 상태가 4xx나 5xx인 응답
            TossErrorResponse error = readError(e);
            if (error == null) {
                throw new TossPaymentsException(null, "토스페이먼츠 오류 응답 status=" + e.getStatusCode().value(), e);
            }
            throw new TossPaymentsException(error.code(), error.message(), e);
        } catch (RestClientException e) { // 결과 불명 : 타임아웃, 연결 실패, 읽을 수 없는 응답 본문
            throw TossPaymentsException.noResponse("토스페이먼츠 호출 실패: " + e.getMessage() + ", 원인=" + e.getCause(), e);
        }
    }

    // 토스 형식이 아닌 본문(HTML, 깨진 JSON)이면 null - 결과는 PaymentService가 결제를 조회하여 판단하므로 에러 코드가 없어도 됨
    private static TossErrorResponse readError(RestClientResponseException e) {
        try {
            return e.getResponseBodyAs(TossErrorResponse.class);
        } catch (RestClientException unreadable) {
            return null;
        }
    }
}