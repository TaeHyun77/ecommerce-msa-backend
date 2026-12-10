package com.park.ecommerce.exception;

import com.park.ecommerce.common.exception.BaseExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

// 서비스 고유 처리만 둔다 - 도메인 예외, 요청 형식 오류, 안전망은 BaseExceptionHandler가 처리
@RestControllerAdvice
public class GlobalExceptionHandler extends BaseExceptionHandler {
    public GlobalExceptionHandler() {
        super(CouponErrorCode.INVALID_INPUT, CouponErrorCode.INTERNAL_ERROR);
    }
}
