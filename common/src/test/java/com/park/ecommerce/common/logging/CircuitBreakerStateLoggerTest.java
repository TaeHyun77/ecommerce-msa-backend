package com.park.ecommerce.common.logging;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(OutputCaptureExtension.class)
class CircuitBreakerStateLoggerTest {
    private final CircuitBreakerRegistry registry =
            CircuitBreakerRegistry.of(CircuitBreakerConfig.ofDefaults(), new CircuitBreakerStateLogger());

    @Test
    @DisplayName("CLOSED에서 OPEN으로 바뀌면 ERROR로 남긴다")
    void logsClosedToOpenAsError(CapturedOutput output) {
        CircuitBreaker circuitBreaker = registry.circuitBreaker("productService");

        circuitBreaker.transitionToOpenState();

        assertThat(lineOf(output, "CLOSED -> OPEN")).contains("ERROR").contains("[서킷] productService");
    }

    @Test
    @DisplayName("HALF_OPEN 전이, CLOSED 복귀, HALF_OPEN에서 다시 열림은 WARN으로 남긴다")
    void logsOtherTransitionsAsWarn(CapturedOutput output) {
        CircuitBreaker circuitBreaker = registry.circuitBreaker("paymentService");

        circuitBreaker.transitionToOpenState();
        circuitBreaker.transitionToHalfOpenState();
        circuitBreaker.transitionToOpenState();
        circuitBreaker.transitionToHalfOpenState();
        circuitBreaker.transitionToClosedState();

        assertThat(lineOf(output, "OPEN -> HALF_OPEN")).contains("WARN");
        assertThat(lineOf(output, "HALF_OPEN -> OPEN")).contains("WARN");
        assertThat(lineOf(output, "HALF_OPEN -> CLOSED")).contains("WARN");
    }

    private String lineOf(CapturedOutput output, String transition) {
        return output.getAll().lines()
                .filter(line -> line.contains(transition))
                .findFirst()
                .orElseThrow(() -> new AssertionError("로그 없음: " + transition));
    }
}
