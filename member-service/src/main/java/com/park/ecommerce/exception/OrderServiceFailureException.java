package com.park.ecommerce.exception;

// order-service 자체의 장애 (5xx, 타임아웃, 커넥션 거부)를 나타내는 예외
// 서킷 브레이커가 장애 횟수로 셀 대상 정의 ( 이 예외가 쌓이면 서킷이 열림 )
public class OrderServiceFailureException extends MemberException {
    public OrderServiceFailureException() {
        super(MemberErrorCode.ORDER_SERVICE_UNAVAILABLE);
    }

    // 하위 서비스가 5xx로 응답한 경우
    public OrderServiceFailureException(String detail) {
        super(MemberErrorCode.ORDER_SERVICE_UNAVAILABLE, detail, null);
    }

    // 타임아웃, 연결 거부처럼 응답을 받지 못한 경우
    public OrderServiceFailureException(String detail, Throwable cause) {
        super(MemberErrorCode.ORDER_SERVICE_UNAVAILABLE, detail, cause);
    }
}
