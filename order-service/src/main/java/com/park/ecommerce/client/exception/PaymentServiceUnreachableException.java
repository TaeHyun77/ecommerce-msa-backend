package com.park.ecommerce.client.exception;

// payment-service에 연결하지 못해 요청이 도착하지 않은 상태 - 승인이 일어나지 않았음이 확실해 결과 불명과 구분
// payment-service 장애이므로 상위 타입처럼 서킷 실패로 집계됨
public class PaymentServiceUnreachableException extends PaymentServiceFailureException {
    public PaymentServiceUnreachableException(String message, Throwable cause) {
        super(message, cause);
    }
}
