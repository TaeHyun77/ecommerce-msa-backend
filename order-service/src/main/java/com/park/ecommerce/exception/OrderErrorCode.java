package com.park.ecommerce.exception;

import com.park.ecommerce.common.exception.ErrorCode;
import lombok.Getter;
import org.springframework.boot.logging.LogLevel;
import org.springframework.http.HttpStatus;

@Getter
public enum OrderErrorCode implements ErrorCode {
    // 공통 - GlobalExceptionHandler
    INVALID_INPUT(HttpStatus.BAD_REQUEST, "입력값이 올바르지 않습니다.", LogLevel.INFO),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "일시적인 오류가 발생했습니다. 잠시 후 다시 시도해주세요.", LogLevel.ERROR),

    // 상품 확인 - 장바구니 담기와 주문 생성에서 함께 사용
    PRODUCT_NOT_FOUND(HttpStatus.NOT_FOUND, "존재하지 않는 상품입니다.", LogLevel.INFO),
    PRODUCT_NOT_ON_SALE(HttpStatus.BAD_REQUEST, "판매 중이 아닌 상품입니다.", LogLevel.INFO),
    INSUFFICIENT_STOCK(HttpStatus.CONFLICT, "재고가 부족합니다.", LogLevel.INFO),

    // 장바구니 - CartService
    MAX_QUANTITY_EXCEEDED(HttpStatus.BAD_REQUEST, "한 상품은 99개까지 담을 수 있습니다.", LogLevel.INFO),
    PRODUCT_SOLD_OUT(HttpStatus.CONFLICT, "품절된 상품입니다.", LogLevel.INFO),
    CART_ITEM_NOT_FOUND(HttpStatus.NOT_FOUND, "장바구니에 담겨 있지 않은 상품입니다.", LogLevel.INFO),

    // 주문 생성 - OrderPlacementService
    DUPLICATE_ORDER_PRODUCT(HttpStatus.BAD_REQUEST, "같은 상품이 여러 품목에 중복되어 있습니다.", LogLevel.INFO),

    // 쿠폰 선점 - 주문 생성 중 PromotionApiClient.reserveCoupon이 promotion 응답을 변환
    COUPON_NOT_FOUND(HttpStatus.NOT_FOUND, "보유한 쿠폰을 찾을 수 없습니다.", LogLevel.INFO),
    COUPON_NOT_IN_USE_PERIOD(HttpStatus.BAD_REQUEST, "쿠폰 사용 기간이 아닙니다.", LogLevel.INFO),
    COUPON_NOT_AVAILABLE(HttpStatus.CONFLICT, "다른 주문에 사용 중이거나 이미 사용한 쿠폰입니다.", LogLevel.INFO),

    // 주문 조회 - 조회, 결제, 취소에서 함께 사용
    ORDER_NOT_FOUND(HttpStatus.NOT_FOUND, "주문을 찾을 수 없습니다.", LogLevel.WARN),

    // 결제 - OrderPaymentService
    ORDER_NOT_PAYABLE(HttpStatus.CONFLICT, "결제할 수 없는 주문입니다.", LogLevel.INFO),
    ORDER_EXPIRED(HttpStatus.CONFLICT, "결제 가능 시간이 지났습니다. 다시 주문해주세요.", LogLevel.INFO),
    PAYMENT_AMOUNT_MISMATCH(HttpStatus.BAD_REQUEST, "결제 금액이 주문 금액과 다릅니다.", LogLevel.WARN),
    PAYMENT_IN_PROGRESS(HttpStatus.CONFLICT, "결제를 처리하고 있습니다. 잠시 후 주문 상태를 확인해주세요.", LogLevel.INFO),
    PAYMENT_FAILED(HttpStatus.CONFLICT, "결제가 승인되지 않았습니다. 다시 주문해주세요.", LogLevel.WARN),
    PAYMENT_SERVICE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE,
            "결제 서비스에 일시적인 문제가 있어 결제되지 않았습니다. 다시 주문해주세요.", LogLevel.WARN),

    // 취소 - OrderCancelService
    ORDER_NOT_CANCELABLE(HttpStatus.CONFLICT, "결제가 완료된 주문만 취소할 수 있습니다.", LogLevel.INFO),

    // 하위 서비스 장애 - RestClientConfig의 5xx 변환, 서킷 차단
    PRODUCT_SERVICE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "상품 정보를 가져오지 못했습니다. 잠시 후 다시 시도해주세요.", LogLevel.WARN),
    PROMOTION_SERVICE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "쿠폰 정보를 가져오지 못했습니다. 잠시 후 다시 시도해주세요.", LogLevel.WARN);

    private final HttpStatus status;
    private final String message;
    private final LogLevel logLevel;

    OrderErrorCode(HttpStatus status, String message, LogLevel logLevel) {
        this.status = status;
        this.message = message;
        this.logLevel = logLevel;
    }
}
