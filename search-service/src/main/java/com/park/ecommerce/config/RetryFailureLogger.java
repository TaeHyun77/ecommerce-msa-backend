package com.park.ecommerce.config;

import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.kafka.listener.RetryListener;

/**
 * 무한 재시도 중인 Kafka 메시지 처리 실패를 기록한다 - 재시도 자체는 프레임워크가 INFO로만 남겨, ES 장애로 색인이 멈춰도 Loki(WARN 이상)에 보이지 않기 때문.
 * 첫 실패는 장애 시작으로 WARN, 같은 메시지가 1분(12회) 넘게 실패하면 사람이 봐야 하므로 ERROR로 올린다.
 * ERROR는 이후에도 1분마다 다시 남겨 알림(최근 5분 ERROR 건수)이 장애가 이어지는 동안 유지되고, 복구 후 5분이 지나면 해제되게 한다.
 */
@Slf4j
public class RetryFailureLogger implements RetryListener {
    // 재시도 간격 5초 기준 1분 - ES 재시작처럼 짧은 중단은 WARN으로만 남기고 알림은 울리지 않음
    static final int ERROR_EVERY_ATTEMPTS = 12;

    @Override
    public void failedDelivery(ConsumerRecord<?, ?> record, Exception ex, int deliveryAttempt) {
        if (deliveryAttempt % ERROR_EVERY_ATTEMPTS == 0) {
            log.error("[Kafka 재시도] 메시지 처리가 계속 실패해 다음 메시지가 막혀 있음 topic={}, partition={}, offset={}, 시도={}회",
                    record.topic(), record.partition(), record.offset(), deliveryAttempt, ex);
        } else if (deliveryAttempt == 1) {
            // 리스너 예외는 ListenerExecutionFailedException으로 감싸여 오므로 실제 원인을 남김
            log.warn("[Kafka 재시도] 메시지 처리 실패로 재시도 시작 topic={}, partition={}, offset={}, 원인={}",
                    record.topic(), record.partition(), record.offset(),
                    NestedExceptionUtils.getMostSpecificCause(ex).toString());
        }
    }
}
