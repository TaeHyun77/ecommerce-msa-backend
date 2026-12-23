package com.park.ecommerce.client.exception;

// payment-service 호출 실패(5xx, 타임아웃, 연결 실패)로 승인, 취소 결과를 알 수 없는 상태 - 결과 불명 처리는 재설계 예정이라 지금은 그대로 전파됨
// 승인 요청의 연결 실패는 결과가 확실하므로 하위 타입 PaymentServiceUnreachableException으로 구분
// 서킷 브레이커의 실패 집계 대상이며, 호출 계약 오류 (4xx)는 INTERNAL_ERROR로 별도 처리
public class PaymentServiceFailureException extends RuntimeException {
    public PaymentServiceFailureException(String message) {
        super(message);
    }

    public PaymentServiceFailureException(String message, Throwable cause) {
        super(message, cause);
    }
}
