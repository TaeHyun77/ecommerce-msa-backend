package com.park.ecommerce.client.payment;

/**
 * payment-service 자체의 장애 (5xx, 타임아웃, 커넥션 거부) - 승인·취소 요청이 처리됐는지 알 수 없는 결과 불명 상태다.
 * 주문을 실패로 확정하지 않고 승인 중(APPROVING)·취소 중(CANCELLING)으로 남겨 복구 스케줄러가 같은 요청을 다시 보내게 한다.
 * 서킷 브레이커가 실패로 집계하는 대상이다 (record-exceptions). 호출 계약 오류(4xx)는 버그라 INTERNAL_ERROR로 따로 던진다.
 * 승인·취소·조회의 catch가 모두 처리해 GlobalExceptionHandler까지 가지 않으므로 ErrorCode 없이 RuntimeException을 상속한다.
 */
public class PaymentServiceFailureException extends RuntimeException {
    public PaymentServiceFailureException(String message) {
        super(message);
    }

    public PaymentServiceFailureException(String message, Throwable cause) {
        super(message, cause);
    }
}
