package com.park.ecommerce.exception;

import com.park.ecommerce.common.exception.ErrorCode;
import lombok.Getter;
import org.springframework.boot.logging.LogLevel;
import org.springframework.http.HttpStatus;

@Getter
public enum ProductErrorCode implements ErrorCode {
    // 공통
    INVALID_INPUT(HttpStatus.BAD_REQUEST, "입력값이 올바르지 않습니다.", LogLevel.INFO),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "일시적인 오류가 발생했습니다. 잠시 후 다시 시도해주세요.", LogLevel.ERROR),

    // 상품
    PRODUCT_NOT_FOUND(HttpStatus.NOT_FOUND, "상품을 찾을 수 없습니다.", LogLevel.INFO),
    DUPLICATE_PRODUCT_CODE(HttpStatus.CONFLICT, "이미 등록된 상품코드입니다.", LogLevel.INFO),
    DUPLICATE_PRODUCT_CODE_IN_REQUEST(HttpStatus.BAD_REQUEST, "요청 안에 중복된 상품코드가 있습니다.", LogLevel.INFO),
    INSUFFICIENT_STOCK(HttpStatus.CONFLICT, "재고가 부족합니다.", LogLevel.INFO),

    // 카테고리
    CATEGORY_NOT_FOUND(HttpStatus.NOT_FOUND, "카테고리를 찾을 수 없습니다.", LogLevel.INFO),
    INVALID_PARENT_CATEGORY(HttpStatus.BAD_REQUEST, "하위 카테고리 아래에는 카테고리를 만들 수 없습니다.", LogLevel.INFO),
    NOT_SUB_CATEGORY(HttpStatus.BAD_REQUEST, "상품은 하위 카테고리에만 등록할 수 있습니다.", LogLevel.INFO),

    // 입고
    DUPLICATE_LINE_PRODUCT(HttpStatus.BAD_REQUEST, "같은 상품이 여러 품목에 중복되어 있습니다.", LogLevel.INFO),

    // 재고 선점 - order-service의 내부 요청이라 중복 품목과 없는 선점은 호출 계약·데이터 이상으로 보고 WARN
    DUPLICATE_RESERVATION_PRODUCT(HttpStatus.BAD_REQUEST, "같은 상품이 여러 품목에 중복되어 있습니다.", LogLevel.WARN),
    RESERVATION_NOT_FOUND(HttpStatus.NOT_FOUND, "재고 선점 정보를 찾을 수 없습니다.", LogLevel.WARN),
    RESERVATION_EXPIRED(HttpStatus.CONFLICT, "재고 선점이 만료되었거나 해제되었습니다.", LogLevel.INFO);

    private final HttpStatus status;
    private final String message;
    private final LogLevel logLevel;

    ProductErrorCode(HttpStatus status, String message, LogLevel logLevel) {
        this.status = status;
        this.message = message;
        this.logLevel = logLevel;
    }
}
