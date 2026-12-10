package com.park.ecommerce.exception;

import com.park.ecommerce.common.exception.BaseExceptionHandler;
import com.park.ecommerce.common.exception.ErrorLogger;
import com.park.ecommerce.common.exception.ErrorResponse;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler extends BaseExceptionHandler {
    public GlobalExceptionHandler() {
        super(MemberErrorCode.INVALID_INPUT, MemberErrorCode.INTERNAL_ERROR);
    }

    // 서킷이 열려 호출이 차단된 경우 - 대상 서비스 장애와 같은 의미이므로 동일한 503으로 응답
    // 서킷이 둘 이상이 되면 e.getCausingCircuitBreakerName()으로 ErrorCode를 분기
    @ExceptionHandler(CallNotPermittedException.class)
    public ResponseEntity<ErrorResponse> handleCallNotPermitted(
            CallNotPermittedException e, HttpServletRequest request) {
        MemberErrorCode errorCode = MemberErrorCode.ORDER_SERVICE_UNAVAILABLE;
        String detail = "서킷 열림 circuitBreaker=" + e.getCausingCircuitBreakerName();
        ErrorLogger.log(log, request, errorCode, errorCode.getLogLevel(), detail, e);
        return respond(errorCode, ErrorResponse.from(errorCode));
    }
}
