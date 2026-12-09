package com.park.ecommerce.exception;

import com.park.ecommerce.common.exception.BaseExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler extends BaseExceptionHandler {
    public GlobalExceptionHandler() {
        super(PaymentErrorCode.INVALID_INPUT, PaymentErrorCode.INTERNAL_ERROR);
    }
}
