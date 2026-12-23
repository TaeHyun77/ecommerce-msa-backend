package com.park.ecommerce.order.domain;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 회원의 주문 1건 - 주문 시점의 상품명/단가를 품목에 스냅샷으로 보관
@Entity
@Table(name = "orders") // order는 MySQL 예약어라 테이블명으로 사용할 수 없음
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Order {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 외부와 다른 서비스에 노출하는 주문 식별자 - 토스페이먼츠 orderId 규격(영문/숫자·-·_ 6~64자)을 만족하는 UUID
    // 순번 id를 노출하지 않아 다른 주문을 추측할 수 없도록 함
    @Column(nullable = false, unique = true, length = 36)
    private String orderNo;

    // member-service의 Member를 직접 참조하지 않고 식별자만 보관
    @Column(nullable = false)
    private Long memberId;

    @Column(nullable = false)
    private Integer totalAmount; // 할인 전 상품 합계 (원)

    // promotion-service의 회원 쿠폰을 직접 참조하지 않고 식별자만 보관 - 쿠폰을 쓰지 않은 주문은 null
    private Long memberCouponId;

    @Column(nullable = false)
    private Integer discountAmount; // 쿠폰 할인액 (원)

    // 엔티티 UPDATE에서 제외 - 상태는 OrderRepository의 조건부 UPDATE로만 변경
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private OrderStatus status;

    @Column(nullable = false)
    private LocalDateTime orderedAt;

    @Column(nullable = false)
    private LocalDateTime expiresAt; // 결제 기한 - 재고 선점 만료 시각과 같은 값

    @Column(length = 200) // 토스페이먼츠 paymentKey 최대 길이
    private String paymentKey; // 결제 승인을 시작할 때 기록

    private LocalDateTime approvalRequestedAt; // 결제 승인을 시작한 시각

    private LocalDateTime cancelRequestedAt; // 취소를 시작한 시각

    // 결과 불명 재시도 시각 - 재설계 전이라 지금은 기록하지 않음, 재설계에서 다시 쓸 수 있어 컬럼을 남겨 둠
    private LocalDateTime nextRetryAt;

    // 품목은 주문과 생명주기가 같아 함께 저장
    @OneToMany(mappedBy = "order", cascade = CascadeType.PERSIST)
    private List<OrderLine> lines = new ArrayList<>();

    @Builder
    private Order(Long memberId, LocalDateTime orderedAt, LocalDateTime expiresAt) {
        if (memberId == null) {
            throw new IllegalArgumentException("회원은 필수입니다.");
        }

        this.orderNo = UUID.randomUUID().toString();
        this.memberId = memberId;
        this.totalAmount = 0;
        this.discountAmount = 0;
        this.status = OrderStatus.PAYMENT_WAITING;
        this.orderedAt = orderedAt;
        this.expiresAt = expiresAt;
    }

    public void addLine(Long productId, String productName, Integer unitPrice, Integer quantity) {
        lines.add(new OrderLine(this, productId, productName, unitPrice, quantity));
        this.totalAmount += unitPrice * quantity;
    }

    // 할인액은 상품 합계를 기준으로 계산되므로 품목을 모두 담은 뒤 호출해야 함
    public void applyCoupon(Long memberCouponId, int discountAmount) {
        if (memberCouponId == null) {
            throw new IllegalArgumentException("쿠폰은 필수입니다.");
        }
        if (discountAmount < 0 || discountAmount > totalAmount) { // 결제 금액이 음수가 되지 않도록 방어
            throw new IllegalArgumentException("할인액은 0원 이상, 상품 합계 이하여야 합니다.");
        }

        this.memberCouponId = memberCouponId;
        this.discountAmount = discountAmount;
    }

    public boolean hasCoupon() {
        return memberCouponId != null;
    }

    // 실제 청구 금액 - 토스 결제 요청과 승인에 쓰는 금액 (원)
    public int getPaymentAmount() {
        return totalAmount - discountAmount;
    }

    // 결제창에 표시할 주문명 - 토스페이먼츠 결제 요청의 orderName으로 사용
    public String getOrderName() {
        String firstProductName = lines.get(0).getProductName();
        return lines.size() == 1 ? firstProductName : firstProductName + " 외 " + (lines.size() - 1) + "건";
    }
}
