package com.park.ecommerce.client;

import com.park.ecommerce.client.payment.PaymentServiceFailureException;
import com.park.ecommerce.common.exception.BusinessException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import org.springframework.boot.logging.LogLevel;

/**
 * 결과 불명으로 남기는 catch(승인, 취소, 결제 조회)에서 예외를 예상한 실패와 버그로 나누는 기준.
 * 예상한 실패(하위 서비스 장애, 타임아웃, 서킷 차단)는 복구 스케줄러가 다시 처리하므로 WARN으로 사유만 남기고,
 * 호출 계약 위반이나 예상하지 못한 예외는 코드를 고쳐야 하므로 ERROR와 스택 트레이스로 남긴다.
 */
public final class RemoteCallFailure {
    private RemoteCallFailure() {
    }

    public static boolean isExpected(RuntimeException e) {
        if (e instanceof BusinessException businessException) {
            return businessException.getLogLevel() != LogLevel.ERROR;
        }
        return e instanceof PaymentServiceFailureException || e instanceof CallNotPermittedException;
    }
}
