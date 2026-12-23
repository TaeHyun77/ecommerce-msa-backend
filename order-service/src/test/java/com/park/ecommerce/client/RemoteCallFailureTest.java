package com.park.ecommerce.client;

import com.park.ecommerce.client.exception.PaymentServiceFailureException;
import com.park.ecommerce.client.exception.ProductServiceFailureException;
import com.park.ecommerce.exception.OrderErrorCode;
import com.park.ecommerce.exception.OrderException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RemoteCallFailureTest {
    @Test
    @DisplayName("하위 서비스 장애와 결과 불명은 예상한 실패로 본다")
    void treatsOutagesAsExpected() {
        assertThat(RemoteCallFailure.isExpected(new PaymentServiceFailureException("연결 실패"))).isTrue();
        assertThat(RemoteCallFailure.isExpected(new ProductServiceFailureException("타임아웃", null))).isTrue();
    }

    @Test
    @DisplayName("호출 계약 위반과 예상하지 못한 예외는 예상한 실패로 보지 않는다")
    void treatsContractViolationsAndBugsAsUnexpected() {
        assertThat(RemoteCallFailure.isExpected(
                new OrderException(OrderErrorCode.INTERNAL_ERROR, "호출 계약 불일치 status=400", null))).isFalse();
        assertThat(RemoteCallFailure.isExpected(new IllegalStateException("버그"))).isFalse();
    }
}
