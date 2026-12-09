package com.park.ecommerce.common.exception;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.event.Level;
import org.springframework.boot.logging.LogLevel;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

public final class ErrorLogger {
    private static final String MEMBER_ID_HEADER = "X-Member-Id";

    private ErrorLogger() {}

    public static void log(Logger log, HttpServletRequest request, BusinessException e) {
        log(log, request, e.getErrorCode(), e.getLogLevel(), e.getMessage(), e);
    }

    public static void log(Logger log, HttpServletRequest request, ErrorCode errorCode, LogLevel level,
                           String detail, Throwable cause) {
        Level slf4jLevel = toSlf4j(level);
        if (slf4jLevel == null || !log.isEnabledForLevel(slf4jLevel)) {
            return;
        }

        // 메시지는 사람이 읽는 용도, key-value는 JSON 최상위 필드가 되어 Loki에서 에러 코드, 상태, 경로별로 묶고 세는 용도
        var event = log.atLevel(slf4jLevel)
                .addKeyValue("errorCode", errorCode.name())
                .addKeyValue("status", errorCode.getStatus().value())
                .addKeyValue("method", request.getMethod())
                .addKeyValue("uri", request.getRequestURI());
        if (slf4jLevel == Level.ERROR) {
            event = event.setCause(cause);
        }
        event.log("[{}] {} {} memberId={} - {}", errorCode.name(), request.getMethod(), request.getRequestURI(),
                request.getHeader(MEMBER_ID_HEADER), detail);
    }

    // 요청 형식 오류의 원인을 로그 한 줄로 요약 - 입력값에는 개인정보가 섞일 수 있어 값은 남기지 않고 필드, 파라미터 이름만 남김
    public static String describeRequestError(Exception e) {
        if (e instanceof MethodArgumentNotValidException ex) {
            return "검증 실패 필드=" + ex.getBindingResult().getFieldErrors().stream()
                    .map(FieldError::getField).distinct().toList();
        }
        if (e instanceof HandlerMethodValidationException ex) {
            return "검증 실패 파라미터=" + ex.getParameterValidationResults().stream()
                    .map(result -> result.getMethodParameter().getParameterName()).distinct().toList();
        }
        if (e instanceof MissingRequestHeaderException ex) {
            return "헤더 누락 " + ex.getHeaderName();
        }
        if (e instanceof MissingServletRequestParameterException ex) {
            return "파라미터 누락 " + ex.getParameterName();
        }
        if (e instanceof MethodArgumentTypeMismatchException ex) {
            return "파라미터 형식 오류 " + ex.getName();
        }
        if (e instanceof HttpMessageNotReadableException) {
            return "요청 본문 해석 실패";
        }
        return e.getClass().getSimpleName();
    }

    // FATAL은 SLF4J에 없어 ERROR로, OFF는 기록하지 않음
    private static Level toSlf4j(LogLevel level) {
        return switch (level) {
            case TRACE -> Level.TRACE;
            case DEBUG -> Level.DEBUG;
            case INFO -> Level.INFO;
            case WARN -> Level.WARN;
            case ERROR, FATAL -> Level.ERROR;
            case OFF -> null;
        };
    }
}
