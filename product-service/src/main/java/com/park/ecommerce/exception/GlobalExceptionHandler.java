package com.park.ecommerce.exception;

import com.park.ecommerce.common.exception.BaseExceptionHandler;
import com.park.ecommerce.common.exception.ErrorLogger;
import com.park.ecommerce.common.exception.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler extends BaseExceptionHandler {
    public GlobalExceptionHandler() {
        super(ProductErrorCode.INVALID_INPUT, ProductErrorCode.INTERNAL_ERROR);
    }

    // 일괄 등록 거부처럼 행별 사유를 함께 담는 상품 예외 - 공통 BusinessException 처리보다 구체적인 타입이라 이 핸들러가 선택됨
    @ExceptionHandler(ProductException.class)
    public ResponseEntity<ErrorResponse> handleProductException(ProductException e, HttpServletRequest request) {
        ProductErrorCode errorCode = e.getErrorCode();
        ErrorLogger.log(log, request, e);
        return respond(errorCode, ErrorResponse.of(errorCode, errorCode.getMessage(), e.getErrors()));
    }
}
