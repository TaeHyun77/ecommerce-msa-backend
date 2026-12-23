package com.park.ecommerce.payment.domain;

import com.park.ecommerce.common.BaseTimeEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.ColumnDefault;

import java.time.LocalDateTime;
import java.util.Objects;

// 주문 1건의 토스페이먼츠 결제 승인 기록 - 승인 결과를 모르는 동안은 REQUESTED 상태로 같은 요청이 오면 토스에서 결과를 확인함
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@Entity
public class Payment extends BaseTimeEntity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // order-service의 주문번호 - 토스페이먼츠 orderId이자 승인 멱등키, 주문 1건에 결제 1건
    @Column(nullable = false, unique = true, length = 36)
    private String orderNo;

    @Column(nullable = false, length = 200) // 토스페이먼츠 paymentKey 최대 길이
    private String paymentKey;

    @Column(nullable = false)
    private Integer amount; // 결제 금액 (원)

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PaymentStatus status;

    private String method; // 결제 수단 (카드, 간편결제 등) - 승인 전에는 null

    private LocalDateTime approvedAt; // 승인 전에는 null

    @Column(length = 500)
    private String failReason; // 승인 실패 전에는 null

    private LocalDateTime canceledAt; // 취소 전에는 null

    // 토스 응답을 늦게 받은 요청이 그사이 확정된 결과를 덮어쓰지 못하게 함 - 기존 행에도 0이 채워지도록 DB 기본값을 둠
    @ColumnDefault("0")
    @Version
    private long version;

    @Builder
    private Payment(String orderNo, String paymentKey, Integer amount) {
        this.orderNo = orderNo;
        this.paymentKey = paymentKey;
        this.amount = amount;
        this.status = PaymentStatus.REQUESTED;
    }

    public boolean isCompleted() {
        return status != PaymentStatus.REQUESTED;
    }

    public void approve(String method, LocalDateTime approvedAt) {
        validateNotCompleted();
        this.status = PaymentStatus.DONE;
        this.method = method;
        this.approvedAt = approvedAt;
    }

    public void fail(String reason) {
        validateNotCompleted();
        this.status = PaymentStatus.FAILED;
        this.failReason = reason;
    }

    public boolean isCanceled() {
        return status == PaymentStatus.CANCELED;
    }

    // 환불할 금액이 있는 승인 완료 결제만 취소할 수 있음
    public void cancel(LocalDateTime canceledAt) {
        if (status != PaymentStatus.DONE) {
            throw new IllegalStateException("승인 완료된 결제만 취소할 수 있습니다. orderNo=" + orderNo);
        }
        this.status = PaymentStatus.CANCELED;
        this.canceledAt = canceledAt;
    }

    // 토스에서 확정된 결과는 바뀌지 않으므로, 이미 확정된 결제를 다시 바꾸려는 것은 처리 흐름의 오류로 판단
    private void validateNotCompleted() {
        if (isCompleted()) {
            throw new IllegalStateException("이미 결과가 확정된 결제입니다. orderNo=" + orderNo);
        }
    }
}
