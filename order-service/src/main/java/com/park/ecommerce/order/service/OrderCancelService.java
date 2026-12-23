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
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

// 결제 완료 주문의 취소 - 전액 환불 → 쿠폰 복구 → 재고 복구 → 취소 완료
@Slf4j
@Service
@RequiredArgsConstructor
public class OrderCancelService {
    private final OrderRepository orderRepository;
    private final OrderService orderService;
    private final PaymentApiClient paymentApiClient;
    private final PromotionApiClient promotionApiClient;
    private final ProductApiClient productApiClient;

    public OrderCancelResponse cancelOrder(Long memberId, String orderNo) {
        Order order = findOwnOrder(memberId, orderNo);

        if (!orderService.startCancel(orderNo)) {
            return respondToNotPaid(findOwnOrder(memberId, orderNo));
        }
        return new OrderCancelResponse(orderNo, processCancel(order));
    }

    // 결과 불명 처리는 재설계 전이라, 환불·복구 중 원격 호출이 실패하면 예외를 그대로 던짐 - 주문은 취소 중으로 남음
    private OrderStatus processCancel(Order order) {
        String orderNo = order.getOrderNo();
        // 0원 주문은 PG 승인 없이 완료됐으므로 환불할 결제가 없음
        if (order.getPaymentAmount() > 0) {
            paymentApiClient.cancel(orderNo);
        }
        if (order.hasCoupon()) {
            promotionApiClient.releaseCoupon(orderNo);
        }
        productApiClient.releaseReservation(orderNo);

        orderService.markCancelled(orderNo);
        log.debug("[주문 취소] 취소 완료 orderNo={}", orderNo);
        return OrderStatus.CANCELLED;
    }

    // 이미 취소했거나 취소 중인 주문의 재요청은 오류 없이 현재 상태로 응답
    private OrderCancelResponse respondToNotPaid(Order order) {
        if (order.getStatus() == OrderStatus.CANCELLED || order.getStatus() == OrderStatus.CANCELLING) {
            return new OrderCancelResponse(order.getOrderNo(), order.getStatus());
        }
        throw new OrderException(OrderErrorCode.ORDER_NOT_CANCELABLE);
    }

    // 다른 회원의 주문은 존재 여부도 드러내지 않도록 없는 주문과 같은 404로 응답
    private Order findOwnOrder(Long memberId, String orderNo) {
        return orderRepository.findByOrderNoAndMemberId(orderNo, memberId)
                .orElseThrow(() -> new OrderException(OrderErrorCode.ORDER_NOT_FOUND));
    }
}
