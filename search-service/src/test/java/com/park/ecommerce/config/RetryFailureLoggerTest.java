package com.park.ecommerce.config;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.kafka.listener.ListenerExecutionFailedException;

import java.net.ConnectException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(OutputCaptureExtension.class)
class RetryFailureLoggerTest {
    private final RetryFailureLogger logger = new RetryFailureLogger();
    private final ConsumerRecord<String, String> record = new ConsumerRecord<>("product.changed", 0, 42L, null, "{}");
    private final Exception failure =
            new ListenerExecutionFailedException("리스너 실패", new ConnectException("Connection refused"));

    @Test
    @DisplayName("첫 실패는 원인과 함께 WARN으로 남기고, 그 뒤 1분이 되기 전까지는 다시 남기지 않는다")
    void logsFirstFailureAsWarnOnly(CapturedOutput output) {
        for (int attempt = 1; attempt < RetryFailureLogger.ERROR_EVERY_ATTEMPTS; attempt++) {
            logger.failedDelivery(record, failure, attempt);
        }

        List<String> lines = retryLines(output);
        assertThat(lines).hasSize(1);
        assertThat(lines.get(0)).contains("WARN").contains("offset=42")
                .contains("java.net.ConnectException: Connection refused");
    }

    @Test
    @DisplayName("1분(12회) 넘게 실패하면 ERROR로 올리고, 실패가 이어지는 동안 1분마다 다시 남긴다")
    void escalatesToErrorEveryMinute(CapturedOutput output) {
        for (int attempt = 1; attempt <= RetryFailureLogger.ERROR_EVERY_ATTEMPTS * 2; attempt++) {
            logger.failedDelivery(record, failure, attempt);
        }

        List<String> errors = retryLines(output).stream().filter(line -> line.contains("ERROR")).toList();
        assertThat(errors).hasSize(2);
        assertThat(errors.get(0)).contains("시도=12회");
        assertThat(errors.get(1)).contains("시도=24회");
        assertThat(output.getAll()).contains("ListenerExecutionFailedException"); // ERROR는 스택 트레이스 포함
    }

    private static List<String> retryLines(CapturedOutput output) {
        return output.getAll().lines().filter(line -> line.contains("[Kafka 재시도]")).toList();
    }
}
