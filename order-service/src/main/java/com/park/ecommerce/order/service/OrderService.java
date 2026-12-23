package com.park.ecommerce.order.service;

import com.park.ecommerce.exception.OrderErrorCode;
import com.park.ecommerce.exception.OrderException;
import com.park.ecommerce.order.domain.Order;
import com.park.ecommerce.order.domain.OrderRepository;
import com.park.ecommerce.order.dto.OrderDetailResponse;
import com.park.ecommerce.order.dto.OrderResponse;
import com.park.ecommerce.order.dto.OrderSummaryResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Service
@Transactional(readOnly = true)
public class OrderService {
    private final OrderRepository orderRepository;

    public OrderService(OrderRepository orderRepository) {
        this.orderRepository = orderRepository;
    }

    // 주문 목록 조회
    public List<OrderResponse> getOrdersByMemberId(Long memberId) {
        return orderRepository.findAllByMemberIdOrderByOrderedAtDesc(memberId).stream()
                .map(OrderResponse::from)
                .toList();
    }

    // 주문 목록 조회
    public List<OrderSummaryResponse> getOrderSummaries(Long memberId) {
        return orderRepository.findAllWithLinesByMemberIdOrderByOrderedAtDesc(memberId).stream()
                .map(OrderSummaryResponse::from)
                .toList();
    }

    // 단건 상세 주문 조회
    public OrderDetailResponse getOrder(Long memberId, String orderNo) {
        Order order = orderRepository.findByOrderNoAndMemberId(orderNo, memberId)
                .orElseThrow(() -> new OrderException(OrderErrorCode.ORDER_NOT_FOUND));

        return OrderDetailResponse.from(order);
    }

    // 승인 중으로 바꾼 뒤 바로 커밋 - 같은 주문의 승인 요청이 동시에 와도 한쪽만 진행되도록 함
    @Transactional
    public boolean startApproval(String orderNo, String paymentKey) {
        return orderRepository.startApproval(orderNo, paymentKey, LocalDateTime.now()) == 1;
    }

    @Transactional
    public void markPaid(String orderNo) {
        orderRepository.markPaid(orderNo);
    }

    @Transactional
    public void failApproving(String orderNo) {
        orderRepository.failApproving(orderNo);
    }

    // 취소 중으로 바꾼 뒤 바로 커밋 - 같은 주문의 취소 요청이 동시에 와도 한쪽만 진행되도록 함
    @Transactional
    public boolean startCancel(String orderNo) {
        return orderRepository.startCancel(orderNo, LocalDateTime.now()) == 1;
    }

    @Transactional
    public void markCancelled(String orderNo) {
        orderRepository.markCancelled(orderNo);
    }

    @Transactional
    public int failExpiredOrders() {
        return orderRepository.failExpired(LocalDateTime.now());
    }
}
