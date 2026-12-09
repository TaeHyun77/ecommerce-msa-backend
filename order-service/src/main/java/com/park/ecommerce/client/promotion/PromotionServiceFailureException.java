package com.park.ecommerce.client.promotion;

import com.park.ecommerce.exception.OrderErrorCode;
import com.park.ecommerce.exception.OrderException;

/**
 * promotion-service 자체의 장애 (5xx, 타임아웃, 커넥션 거부)를 나타내는 예외
 * 서킷 브레이커가 실패로 집계할 대상을 타입으로 한정하기 위해 4xx와 분리
 */
public class PromotionServiceFailureException extends OrderException {
    public PromotionServiceFailureException() {
        super(OrderErrorCode.PROMOTION_SERVICE_UNAVAILABLE);
    }

    // 하위 서비스가 5xx로 응답한 경우 - 상태 코드와 본문 요약을 로그용 상세로 남김
    public PromotionServiceFailureException(String detail) {
        super(OrderErrorCode.PROMOTION_SERVICE_UNAVAILABLE, detail, null);
    }

    // 타임아웃, 연결 거부처럼 응답을 받지 못한 경우 - 원인 예외를 보존
    public PromotionServiceFailureException(String detail, Throwable cause) {
        super(OrderErrorCode.PROMOTION_SERVICE_UNAVAILABLE, detail, cause);
    }
}
