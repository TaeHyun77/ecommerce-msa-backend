package com.park.ecommerce.common.exception;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Getter;

import java.util.List;

@Getter
public class ErrorResponse {
    private final String code;
    private final String message;

    @JsonInclude(JsonInclude.Include.NON_EMPTY) // 항목별 오류가 없는 응답은 code, message만 나가도록
    private final List<ErrorDetail> errors;

    private ErrorResponse(String code, String message, List<ErrorDetail> errors) {
        this.code = code;
        this.message = message;
        this.errors = errors;
    }

    public static ErrorResponse from(ErrorCode errorCode) {
        return new ErrorResponse(errorCode.name(), errorCode.getMessage(), List.of());
    }

    // 어떤 필드가 잘못됐는지 알려주기 위해 ErrorCode의 기본 메시지 대신 검증 메시지를 사용
    public static ErrorResponse of(ErrorCode errorCode, String message) {
        return new ErrorResponse(errorCode.name(), message, List.of());
    }

    public static ErrorResponse of(ErrorCode errorCode, String message, List<ErrorDetail> errors) {
        return new ErrorResponse(errorCode.name(), message, errors);
    }
}
