package com.park.ecommerce.order.service;

import com.park.ecommerce.client.payment.PaymentApiClient;
import com.park.ecommerce.client.product.ProductApiClient;
import com.park.ecommerce.client.promotion.PromotionApiClient;
import com.park.ecommerce.exception.OrderErrorCode;
import com.park.ecommerce.exception.OrderException;
import com.park.ecommerce.order.domain.Order;
import com.park.ecommerce.order.domain.OrderRepository;
import com.park.ecommerce.order.domain.OrderStatus;
import com.park.ecommerce.order.dto.OrderCancelResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

// 상태 전이는 조건부 UPDATE의 조건이 핵심이라 실제 MySQL로 확인하고, 외부 서비스인 product·promotion·payment-service만 대체한다
@Testcontainers
@SpringBootTest(properties = {
        // 테스트 중 만료 스케줄러 개입 방지
        "order.payment-waiting.expire-poll-delay=1h"
})
class OrderCancelServiceTest {
    private static final Long MEMBER_ID = 1L;
    private static final Long MEMBER_COUPON_ID = 10L;

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.0");

    @Autowired
    private OrderCancelService orderCancelService;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private ProductApiClient productApiClient;

    @MockitoBean
    private PaymentApiClient paymentApiClient;

    @MockitoBean
    private PromotionApiClient promotionApiClient;

    @Test
    @DisplayName("결제 완료 주문을 취소하면 환불을 먼저 한 뒤 쿠폰과 재고를 되돌리고 취소 완료로 바꾼다")
    void refundsBeforeReleasingCouponAndStock() {
        String orderNo = paidOrder(2_000);

        OrderCancelResponse response = orderCancelService.cancelOrder(MEMBER_ID, orderNo);

        assertThat(response.status()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(statusOf(orderNo)).isEqualTo(OrderStatus.CANCELLED);
        InOrder inOrder = inOrder(paymentApiClient, promotionApiClient, productApiClient);
        inOrder.verify(paymentApiClient).cancel(orderNo);
        inOrder.verify(promotionApiClient).releaseCoupon(orderNo);
        inOrder.verify(productApiClient).releaseReservation(orderNo);
    }

    @Test
    @DisplayName("쿠폰을 쓰지 않은 주문은 쿠폰 해제를 요청하지 않는다")
    void skipsCouponReleaseForOrderWithoutCoupon() {
        String orderNo = paidOrder(null);

        orderCancelService.cancelOrder(MEMBER_ID, orderNo);

        assertThat(statusOf(orderNo)).isEqualTo(OrderStatus.CANCELLED);
        verify(promotionApiClient, never()).releaseCoupon(anyString());
    }

    @Test
    @DisplayName("0원 주문은 환불할 결제가 없으므로 환불을 요청하지 않고 쿠폰과 재고만 되돌린다")
    void skipsRefundForFreeOrder() {
        String orderNo = paidOrder(7_800);

        orderCancelService.cancelOrder(MEMBER_ID, orderNo);

        assertThat(statusOf(orderNo)).isEqualTo(OrderStatus.CANCELLED);
        verify(paymentApiClient, never()).cancel(anyString());
        verify(promotionApiClient).releaseCoupon(orderNo);
        verify(productApiClient).releaseReservation(orderNo);
    }

    @Test
    @DisplayName("이미 취소한 주문을 다시 취소하면 환불을 다시 요청하지 않고 취소 완료를 응답한다")
    void returnsCancelledWithoutRefundingAgain() {
        String orderNo = paidOrder(null);
        orderCancelService.cancelOrder(MEMBER_ID, orderNo);

        OrderCancelResponse response = orderCancelService.cancelOrder(MEMBER_ID, orderNo);

        assertThat(response.status()).isEqualTo(OrderStatus.CANCELLED);
        verify(paymentApiClient, times(1)).cancel(orderNo);
        verify(productApiClient, times(1)).releaseReservation(orderNo);
    }

    @Test
    @DisplayName("결제가 완료되지 않은 주문은 취소를 거절한다")
    void rejectsOrderNotPaid() {
        String waiting = savedOrder(null);
        String approving = savedOrder(null);
        jdbcTemplate.update("update orders set status = 'APPROVING' where order_no = ?", approving);

        for (String orderNo : List.of(waiting, approving)) {
            assertThatThrownBy(() -> orderCancelService.cancelOrder(MEMBER_ID, orderNo))
                    .isInstanceOf(OrderException.class)
                    .extracting("errorCode")
                    .isEqualTo(OrderErrorCode.ORDER_NOT_CANCELABLE);
        }
        verifyNoInteractions(paymentApiClient, productApiClient);
    }

    @Test
    @DisplayName("다른 회원의 주문은 없는 주문과 같이 404로 거절한다")
    void rejectsOtherMembersOrder() {
        String orderNo = paidOrder(null);

        assertThatThrownBy(() -> orderCancelService.cancelOrder(MEMBER_ID + 1, orderNo))
                .isInstanceOf(OrderException.class)
                .extracting("errorCode")
                .isEqualTo(OrderErrorCode.ORDER_NOT_FOUND);
        assertThat(statusOf(orderNo)).isEqualTo(OrderStatus.PAID);
    }

    // 상품 합계 7,800원의 결제 완료 주문 - discountAmount가 있으면 쿠폰을 쓴 주문
    private String paidOrder(Integer discountAmount) {
        String orderNo = savedOrder(discountAmount);
        jdbcTemplate.update("update orders set status = 'PAID' where order_no = ?", orderNo);
        return orderNo;
    }

    private String savedOrder(Integer discountAmount) {
        Order order = Order.builder()
                .memberId(MEMBER_ID)
                .orderedAt(LocalDateTime.now().minusMinutes(1))
                .expiresAt(LocalDateTime.now().plusMinutes(10))
                .build();
        order.addLine(1L, "유기농 우유 900ml", 3_900, 2);
        if (discountAmount != null) {
            order.applyCoupon(MEMBER_COUPON_ID, discountAmount);
        }
        orderRepository.save(order);
        return order.getOrderNo();
    }

    private OrderStatus statusOf(String orderNo) {
        return orderRepository.findByOrderNo(orderNo).map(Order::getStatus).orElseThrow();
    }
}
