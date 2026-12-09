package com.park.ecommerce.common.exception;

import lombok.Getter;
import org.springframework.boot.logging.LogLevel;

// 예외 발생 시 핸들러에 오류 코드, 메시지, 로그 레벨을 전달하는 공통 예외 클래스
@Getter
public class BusinessException extends RuntimeException {
    private final ErrorCode errorCode;

    public BusinessException(ErrorCode errorCode) {
        super(errorCode.getMessage());
        this.errorCode = errorCode;
    }

    public BusinessException(ErrorCode errorCode, Throwable cause) {
        super(errorCode.getMessage(), cause);
        this.errorCode = errorCode;
    }

    public BusinessException(ErrorCode errorCode, String detail, Throwable cause) {
        super(detail, cause);
        this.errorCode = errorCode;
    }

    public LogLevel getLogLevel() {
        return errorCode.getLogLevel();
    }
}
