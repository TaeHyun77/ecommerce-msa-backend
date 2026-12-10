package com.park.ecommerce.common.exception;

import org.springframework.boot.logging.LogLevel;
import org.springframework.http.HttpStatus;

public interface ErrorCode {
    String name();

    HttpStatus getStatus();

    String getMessage();

    LogLevel getLogLevel();
}
