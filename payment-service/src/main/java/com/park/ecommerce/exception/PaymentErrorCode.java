package com.park.ecommerce.exception;

import com.park.ecommerce.common.exception.ErrorCode;
import lombok.Getter;
import org.springframework.boot.logging.LogLevel;
import org.springframework.http.HttpStatus;

@Getter
public enum PaymentErrorCode implements ErrorCode {
    INVALID_INPUT(HttpStatus.BAD_REQUEST, "입력값이 올바르지 않습니다.", LogLevel.WARN),
    PAYMENT_NOT_FOUND(HttpStatus.NOT_FOUND, "결제 정보를 찾을 수 없습니다.", LogLevel.INFO),
    // 조회의 404는 결제 전 실패한 주문에서 정상적으로 나오지만, 취소는 결제 완료 주문만 요청하므로 404면 데이터 불일치라 분리
    CANCEL_PAYMENT_NOT_FOUND(HttpStatus.NOT_FOUND, "결제 정보를 찾을 수 없습니다.", LogLevel.WARN),
    PAYMENT_REQUEST_MISMATCH(HttpStatus.CONFLICT, "이미 다른 결제 정보로 승인을 요청한 주문입니다.", LogLevel.WARN),
    PAYMENT_NOT_CANCELABLE(HttpStatus.CONFLICT, "승인이 완료된 결제만 취소할 수 있습니다.", LogLevel.WARN),
    PAYMENT_RESULT_UNKNOWN(HttpStatus.SERVICE_UNAVAILABLE, "결제 결과를 확인하지 못했습니다. 잠시 후 다시 확인해주세요.", LogLevel.WARN),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "일시적인 오류가 발생했습니다. 잠시 후 다시 시도해주세요.", LogLevel.ERROR);

    private final HttpStatus status;
    private final String message;
    private final LogLevel logLevel;

    PaymentErrorCode(HttpStatus status, String message, LogLevel logLevel) {
        this.status = status;
        this.message = message;
        this.logLevel = logLevel;
    }
}
