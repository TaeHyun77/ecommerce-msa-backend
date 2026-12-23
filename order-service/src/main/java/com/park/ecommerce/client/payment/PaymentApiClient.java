package com.park.ecommerce.client.payment;

import com.park.ecommerce.client.exception.PaymentServiceFailureException;
import com.park.ecommerce.client.exception.PaymentServiceUnreachableException;
import com.park.ecommerce.client.payment.dto.PaymentApproveRequest;
import com.park.ecommerce.client.payment.dto.PaymentApproveResponse;
import com.park.ecommerce.client.payment.dto.PaymentResponse;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import java.net.ConnectException;
import java.net.http.HttpConnectTimeoutException;
import java.util.Optional;

@RequiredArgsConstructor
@CircuitBreaker(name = "paymentService")
@Component
public class PaymentApiClient {
    private final RestClient paymentServiceRestClient;

    // 연결 실패는 요청이 도착하지 않아 승인이 없었음이 확실하므로 결과를 알 수 없는 나머지 실패와 다른 예외로 던짐
    public PaymentApproveResponse approve(PaymentApproveRequest request) {
        try {
            return paymentServiceRestClient.post()
                    .uri("/internal/payments/approve")
                    .body(request)
                    .retrieve()
                    .body(PaymentApproveResponse.class);
        } catch (ResourceAccessException e) {
            if (isConnectFailure(e)) {
                throw new PaymentServiceUnreachableException("payment-service 연결 실패: " + e.getMessage(), e); // 연결 실패 시
            }
            // 호출 실패 시 : 읽기 타임아웃 or 연결 끊김 (결과 불명 상태)
            throw new PaymentServiceFailureException("payment-service 호출 실패: " + e.getMessage(), e);
        }
    }

    public void cancel(String orderNo) {
        try {
            paymentServiceRestClient.post()
                    .uri("/internal/payments/{orderNo}/cancel", orderNo)
                    .retrieve()
                    .toBodilessEntity();
        } catch (ResourceAccessException e) {
            throw new PaymentServiceFailureException("payment-service 호출 실패: " + e.getMessage(), e);
        }
    }

    // 결제 정보 조회
    public Optional<PaymentResponse> findPayment(String orderNo) {
        try {
            ResponseEntity<PaymentResponse> response = paymentServiceRestClient.get()
                    .uri("/internal/payments/{orderNo}", orderNo)
                    .retrieve()
                    .onStatus(status -> status == HttpStatus.NOT_FOUND, (request, res) -> {
                    })
                    .toEntity(PaymentResponse.class);

            if (response.getStatusCode() == HttpStatus.NOT_FOUND) {
                return Optional.empty();
            }
            return Optional.ofNullable(response.getBody());
        } catch (ResourceAccessException e) {
            throw new PaymentServiceFailureException("payment-service 호출 실패: " + e.getMessage(), e);
        }
    }

    // 연결 실패인지 결과 불명인지 판별
    private static boolean isConnectFailure(Throwable e) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConnectException || cause instanceof HttpConnectTimeoutException) { // 연결 실패 시
                return true;
            }
        }
        return false;
    }
}
