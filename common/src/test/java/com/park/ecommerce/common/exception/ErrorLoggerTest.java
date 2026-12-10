package com.park.ecommerce.common.exception;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.boot.logging.LogLevel;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class ErrorLoggerTest {
    private final Logger logger = (Logger) LoggerFactory.getLogger(ErrorLoggerTest.class);
    private final ListAppender<ILoggingEvent> appender = new ListAppender<>();

    @BeforeEach
    void setUp() {
        appender.start();
        logger.addAppender(appender);
    }

    @AfterEach
    void tearDown() {
        logger.detachAppender(appender);
    }

    @Test
    @DisplayName("에러 코드, 상태, 메서드, 경로를 JSON 필드가 되는 key-value로 함께 남긴다")
    void addsErrorFieldsAsKeyValues() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/orders/ORDER-0001/payment");

        ErrorLogger.log(logger, request, TestErrorCode.SOMETHING_FAILED, LogLevel.WARN, "orderNo=ORDER-0001", null);

        ILoggingEvent event = appender.list.get(0);
        Map<String, Object> fields = event.getKeyValuePairs().stream()
                .collect(Collectors.toMap(pair -> pair.key, pair -> pair.value));
        assertThat(fields).containsEntry("errorCode", "SOMETHING_FAILED")
                .containsEntry("status", 409)
                .containsEntry("method", "POST")
                .containsEntry("uri", "/api/orders/ORDER-0001/payment");
        assertThat(event.getFormattedMessage()).startsWith("[SOMETHING_FAILED] POST /api/orders/ORDER-0001/payment");
    }

    private enum TestErrorCode implements ErrorCode {
        SOMETHING_FAILED;

        @Override
        public HttpStatus getStatus() {
            return HttpStatus.CONFLICT;
        }

        @Override
        public String getMessage() {
            return "실패했습니다.";
        }

        @Override
        public LogLevel getLogLevel() {
            return LogLevel.WARN;
        }
    }
}
