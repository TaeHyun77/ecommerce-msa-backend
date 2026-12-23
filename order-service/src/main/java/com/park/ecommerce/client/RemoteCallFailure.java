package com.park.ecommerce.client;

import com.park.ecommerce.client.exception.PaymentServiceFailureException;
import com.park.ecommerce.common.exception.BusinessException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import org.springframework.boot.logging.LogLevel;

public final class RemoteCallFailure {
    private RemoteCallFailure() {}

    public static boolean isExpected(RuntimeException e) {
        if (e instanceof BusinessException businessException) {
            return businessException.getLogLevel() != LogLevel.ERROR;
        }
        return e instanceof PaymentServiceFailureException || e instanceof CallNotPermittedException;
    }
}
