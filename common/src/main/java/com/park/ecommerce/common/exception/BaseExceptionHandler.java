package com.park.ecommerce.common.exception;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.util.List;

// 공통 예외 처리와 로그 기록을 담당하며, 각 서비스는 자체 ErrorCode와 고유 예외 처리만 구현
public abstract class BaseExceptionHandler {
    protected final Logger log = LoggerFactory.getLogger(getClass());

    private final ErrorCode invalidInput;
    private final ErrorCode internalError;

    // 요청 형식 오류와 예상하지 못한 오류에 쓸 코드 - 로그 레벨이 서비스마다 다를 수 있어 서비스가 넘기도록 함
    protected BaseExceptionHandler(ErrorCode invalidInput, ErrorCode internalError) {
        this.invalidInput = invalidInput;
        this.internalError = internalError;
    }

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ErrorResponse> handleBusinessException(BusinessException e, HttpServletRequest request) {
        ErrorLogger.log(log, request, e);
        return respond(e.getErrorCode(), ErrorResponse.from(e.getErrorCode()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidationException(
            MethodArgumentNotValidException e, HttpServletRequest request) {
        logRequestError(request, e);
        List<ErrorDetail> errors = e.getBindingResult().getFieldErrors().stream()
                .map(error -> new ErrorDetail(error.getField(), error.getDefaultMessage()))
                .toList();
        String message = errors.isEmpty() ? invalidInput.getMessage() : errors.get(0).message();
        return respond(invalidInput, ErrorResponse.of(invalidInput, message, errors));
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    public ResponseEntity<ErrorResponse> handleMethodValidationException(
            HandlerMethodValidationException e, HttpServletRequest request) {
        logRequestError(request, e);
        String message = e.getAllErrors().stream()
                .findFirst()
                .map(MessageSourceResolvable::getDefaultMessage)
                .orElse(invalidInput.getMessage());
        return respond(invalidInput, ErrorResponse.of(invalidInput, message));
    }

    @ExceptionHandler({
            HttpMessageNotReadableException.class,
            MissingRequestHeaderException.class,
            MissingServletRequestParameterException.class,
            MethodArgumentTypeMismatchException.class
    })
    public ResponseEntity<ErrorResponse> handleInvalidRequestException(Exception e, HttpServletRequest request) {
        logRequestError(request, e);
        return respond(invalidInput, ErrorResponse.from(invalidInput));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpectedException(Exception e, HttpServletRequest request)
            throws Exception {
        if (e instanceof org.springframework.web.ErrorResponse) {
            throw e;
        }
        String detail = e.getClass().getSimpleName() + ": " + e.getMessage();
        ErrorLogger.log(log, request, internalError, internalError.getLogLevel(), detail, e);
        return respond(internalError, ErrorResponse.from(internalError));
    }

    protected ResponseEntity<ErrorResponse> respond(ErrorCode errorCode, ErrorResponse body) {
        return ResponseEntity.status(errorCode.getStatus()).body(body);
    }

    // 입력값은 남기지 않고 실패한 필드나 파라미터 이름만 기록
    private void logRequestError(HttpServletRequest request, Exception e) {
        ErrorLogger.log(log, request, invalidInput, invalidInput.getLogLevel(), ErrorLogger.describeRequestError(e), e);
    }
}
