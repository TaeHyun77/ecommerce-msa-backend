package com.park.ecommerce.common.logging;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.event.CircuitBreakerOnStateTransitionEvent;
import io.github.resilience4j.core.registry.EntryAddedEvent;
import io.github.resilience4j.core.registry.EntryRemovedEvent;
import io.github.resilience4j.core.registry.EntryReplacedEvent;
import io.github.resilience4j.core.registry.RegistryEventConsumer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.stereotype.Component;

// 모든 서킷 브레이커의 상태 변경을 기록하며, 장애 시작은 ERROR, 복구 과정은 WARN으로 구분하여 불필요한 알림을 방지
@Slf4j
@ConditionalOnClass(name = "io.github.resilience4j.circuitbreaker.CircuitBreaker")
@Component
public class CircuitBreakerStateLogger implements RegistryEventConsumer<CircuitBreaker> {
    @Override
    public void onEntryAddedEvent(EntryAddedEvent<CircuitBreaker> event) {
        subscribe(event.getAddedEntry());
    }

    @Override
    public void onEntryRemovedEvent(EntryRemovedEvent<CircuitBreaker> event) {
    }

    @Override
    public void onEntryReplacedEvent(EntryReplacedEvent<CircuitBreaker> event) {
        subscribe(event.getNewEntry());
    }

    private void subscribe(CircuitBreaker circuitBreaker) {
        circuitBreaker.getEventPublisher().onStateTransition(event -> logTransition(circuitBreaker, event));
    }

    private void logTransition(CircuitBreaker circuitBreaker, CircuitBreakerOnStateTransitionEvent event) {
        CircuitBreaker.StateTransition transition = event.getStateTransition();
        CircuitBreaker.Metrics metrics = circuitBreaker.getMetrics();
        // 실패율, 느린 호출 비율은 최소 호출 수를 채우기 전이면 -1
        String message = "[서킷] {} 상태 변경 {} -> {} 실패율={}% 느린호출율={}% 실패={}건 느린호출={}건";
        Object[] args = {event.getCircuitBreakerName(), transition.getFromState(), transition.getToState(),
                metrics.getFailureRate(), metrics.getSlowCallRate(),
                metrics.getNumberOfFailedCalls(), metrics.getNumberOfSlowCalls()};

        if (transition == CircuitBreaker.StateTransition.CLOSED_TO_OPEN) {
            log.error(message, args);
        } else {
            log.warn(message, args);
        }
    }
}
