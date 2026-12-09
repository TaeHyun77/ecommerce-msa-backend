package com.park.ecommerce.exception;

import com.park.ecommerce.common.exception.ErrorCode;
import lombok.Getter;
import org.springframework.boot.logging.LogLevel;
import org.springframework.http.HttpStatus;

@Getter
public enum MemberErrorCode implements ErrorCode {
    // 공통
    INVALID_INPUT(HttpStatus.BAD_REQUEST, "입력값이 올바르지 않습니다.", LogLevel.INFO),
    ORDER_SERVICE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "주문 정보를 가져오지 못했습니다. 잠시 후 다시 시도해주세요.", LogLevel.WARN),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "일시적인 오류가 발생했습니다. 잠시 후 다시 시도해주세요.", LogLevel.ERROR),

    // 토큰 재발급
    // 쿠키 수명이 토큰 만료와 같아 토큰 없음도 대부분 만료나 로그아웃 뒤다 - 정상 사용자에게 흔해 INFO
    REFRESH_TOKEN_EXPIRED(HttpStatus.UNAUTHORIZED, "로그인이 만료되었습니다. 다시 로그인해주세요.", LogLevel.INFO),
    // 서명 오류, 형식 오류 - 급증하면 위조 시도의 신호라 WARN
    INVALID_TOKEN(HttpStatus.UNAUTHORIZED, "유효하지 않은 토큰입니다.", LogLevel.WARN),
    REFRESH_TOKEN_NOT_FOUND(HttpStatus.UNAUTHORIZED, "재발급 정보를 찾을 수 없습니다. 다시 로그인해주세요.", LogLevel.WARN),
    REFRESH_TOKEN_MISMATCH(HttpStatus.UNAUTHORIZED, "토큰 정보가 일치하지 않습니다. 다시 로그인해주세요.", LogLevel.WARN),

    // 회원
    MEMBER_NOT_FOUND(HttpStatus.NOT_FOUND, "존재하지 않는 회원입니다.", LogLevel.WARN),
    ALREADY_WITHDRAWN_MEMBER(HttpStatus.CONFLICT, "이미 탈퇴한 회원입니다.", LogLevel.INFO);

    private final HttpStatus status;
    private final String message;
    private final LogLevel logLevel;

    MemberErrorCode(HttpStatus status, String message, LogLevel logLevel) {
        this.status = status;
        this.message = message;
        this.logLevel = logLevel;
    }
}
