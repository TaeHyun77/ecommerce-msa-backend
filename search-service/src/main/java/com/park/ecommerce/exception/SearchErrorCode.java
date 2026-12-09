package com.park.ecommerce.exception;

import com.park.ecommerce.common.exception.ErrorCode;
import lombok.Getter;
import org.springframework.boot.logging.LogLevel;
import org.springframework.http.HttpStatus;

@Getter
public enum SearchErrorCode implements ErrorCode {
    INVALID_INPUT(HttpStatus.BAD_REQUEST, "입력값이 올바르지 않습니다.", LogLevel.INFO),
    INVALID_SEARCH_QUERY(HttpStatus.BAD_REQUEST, "검색어는 1자 이상 50자 이하로 입력해주세요.", LogLevel.INFO),
    PAGE_OUT_OF_RANGE(HttpStatus.BAD_REQUEST, "조회할 수 있는 페이지 범위를 넘었습니다.", LogLevel.INFO),
    PRODUCT_SERVICE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "상품 정보를 가져오지 못했습니다. 잠시 후 다시 시도해주세요.", LogLevel.WARN),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "일시적인 오류가 발생했습니다. 잠시 후 다시 시도해주세요.", LogLevel.ERROR);

    private final HttpStatus status;
    private final String message;
    private final LogLevel logLevel;

    SearchErrorCode(HttpStatus status, String message, LogLevel logLevel) {
        this.status = status;
        this.message = message;
        this.logLevel = logLevel;
    }
}
