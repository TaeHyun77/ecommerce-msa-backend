package com.park.ecommerce.order.service;

import com.park.ecommerce.exception.OrderErrorCode;
import com.park.ecommerce.exception.OrderException;
import com.park.ecommerce.client.RemoteCallFailure;
import com.park.ecommerce.client.exception.PaymentServiceFailureException;
import com.park.ecommerce.client.exception.PaymentServiceUnreachableException;
import com.park.ecommerce.order.domain.Order;
import com.park.ecommerce.order.domain.OrderRepository;
import com.park.ecommerce.order.domain.OrderStatus;
import com.park.ecommerce.order.dto.OrderDetailResponse;
import com.park.ecommerce.order.dto.OrderPaymentRequest;
import com.park.ecommerce.order.dto.OrderPaymentResponse;
import com.park.ecommerce.client.payment.PaymentApiClient;
import com.park.ecommerce.client.payment.dto.PaymentApproveRequest;
import com.park.ecommerce.client.payment.dto.PaymentResponse;
import com.park.ecommerce.client.product.ProductApiClient;
import com.park.ecommerce.client.promotion.PromotionApiClient;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class OrderPaymentService {
    private final OrderRepository orderRepository;
    private final OrderService orderService;
    private final ProductApiClient productApiClient;
    private final PaymentApiClient paymentApiClient;
    private final PromotionApiClient promotionApiClient;

    // 주문 상세 조회 ( 결제 정보 포함 )
    public OrderDetailResponse getOrderWithPayment(Long memberId, String orderNo) {
        OrderDetailResponse order = orderService.getOrder(memberId, orderNo);
        // 결제 안된 주문은 단순히 주문 정보만 반환
        if (order.status() == OrderStatus.PAYMENT_WAITING || order.status() == OrderStatus.APPROVING) {
            return order;
        }

        return order.withPayment(findPayment(orderNo));
    }

    // 주문 결제 정보 조회
    private PaymentResponse findPayment(String orderNo) {
        try {
            return paymentApiClient.findPayment(orderNo).orElse(null);
        } catch (PaymentServiceFailureException | CallNotPermittedException | OrderException e) {
            if (RemoteCallFailure.isExpected(e)) {
                log.warn("[주문] 결제 정보 조회 실패로 결제 정보 없이 응답 orderNo={}, 사유={}", orderNo, e.toString());
            } else {
                log.error("[주문] 결제 정보 조회 중 호출 계약 위반, 결제 정보 없이 응답 orderNo={}", orderNo, e);
            }
            return null;
        }
    }

    // 주문 결제 승인 (주문 검증 및 APPROVING로 전환)
    public OrderPaymentResponse approvePayment(Long memberId, String orderNo, OrderPaymentRequest request) {
        Order order = getOwnOrder(memberId, orderNo);

        if (order.getPaymentAmount() != request.amount()) { // 가격 검증 - 토스 연동 가이드 필수 항목
            throw new OrderException(OrderErrorCode.PAYMENT_AMOUNT_MISMATCH);
        }

        if (!orderService.startApproval(orderNo, request.paymentKey())) {
            return respondToNotPayable(getOwnOrder(memberId, orderNo));
        }

        ApprovalOutcome outcome = executeApproval(order, request.paymentKey());
        return toResponse(orderNo, outcome);
    }

    private ApprovalOutcome executeApproval(Order order, String paymentKey) {
        String orderNo = order.getOrderNo();

        // 1. 재고 선점 확정
        if (!productApiClient.confirmReservation(orderNo)) {
            orderService.failApproving(orderNo);
            log.debug("[결제] 재고 선점 만료로 주문 실패 처리 orderNo={}", orderNo);
            return ApprovalOutcome.RESERVATION_EXPIRED;
        }

        // 2. 쿠폰 선점 확정
        if (order.hasCoupon() && !promotionApiClient.confirmCoupon(orderNo)) {
            productApiClient.releaseReservation(orderNo);
            orderService.failApproving(orderNo);
            log.debug("[결제] 쿠폰 선점 만료로 재고 선점 해제 후 주문 실패 처리 orderNo={}", orderNo);
            return ApprovalOutcome.RESERVATION_EXPIRED;
        }

        // 3. 승인 요청 - 0원 주문은 청구할 금액이 없어 PG 승인을 생략
        boolean approved;
        try {
            approved = order.getPaymentAmount() == 0
                    || paymentApiClient.approve(
                            new PaymentApproveRequest(orderNo, paymentKey, order.getPaymentAmount())).isDone();
        } catch (CallNotPermittedException e) {
            return failWithoutApproval(order, "서킷 열림");
        } catch (PaymentServiceUnreachableException e) {
            return failWithoutApproval(order, "연결 실패 " + e.getMessage());
        } catch (OrderException e) {
            failWithoutApproval(order, "호출 계약 오류(4xx)");
            throw e;
        }

        if (approved) { // 승인 성공 시, PAID로 변경 + 응답
            orderService.markPaid(orderNo);
            log.debug("[결제] 결제 완료 orderNo={}", orderNo);
            return ApprovalOutcome.PAID;
        }

        if (order.hasCoupon()) { // 승인 거절 시, 쿠폰 및 재고 선점 해제 + FAILED로 변경 + 응답
            promotionApiClient.releaseCoupon(orderNo);
        }
        productApiClient.releaseReservation(orderNo);
        orderService.failApproving(orderNo);
        log.debug("[결제] 결제 거절로 선점 해제 후 주문 실패 처리 orderNo={}", orderNo);
        return ApprovalOutcome.PAYMENT_FAILED;
    }

    private ApprovalOutcome failWithoutApproval(Order order, String reason) {
        String orderNo = order.getOrderNo();
        orderService.failApproving(orderNo);

        // 승인 거절 처리와 같은 순서로 쿠폰을 먼저 해제
        if (order.hasCoupon()) {
            try {
                promotionApiClient.releaseCoupon(orderNo);
            } catch (RuntimeException e) {
                log.error("[결제] 실패 처리한 주문의 쿠폰 해제 실패, 수동 해제 필요 orderNo={}", orderNo, e);
            }
        }
        try {
            productApiClient.releaseReservation(orderNo);
        } catch (RuntimeException e) {
            log.error("[결제] 실패 처리한 주문의 재고 선점 해제 실패, 수동 해제 필요 orderNo={}", orderNo, e);
        }

        log.warn("[결제] 승인 요청이 토스까지 가지 않아 결제 없이 주문 실패 처리 orderNo={}, 사유={}", orderNo, reason);
        return ApprovalOutcome.PAYMENT_SERVICE_UNAVAILABLE;
    }

    // 결제 금액이 0원인 주문 - 토스 결제창을 띄울 수 없어 주문 생성 직후 PG 승인 없이 선점만 확정
    public OrderPaymentResponse approveFreeOrder(Order order) {
        if (!orderService.startApproval(order.getOrderNo(), null)) {
            throw new OrderException(OrderErrorCode.ORDER_EXPIRED);
        }
        return toResponse(order.getOrderNo(), executeApproval(order, null));
    }

    private OrderPaymentResponse respondToNotPayable(Order order) {
        if (order.getStatus() == OrderStatus.PAID) {
            return new OrderPaymentResponse(order.getOrderNo(), OrderStatus.PAID);
        }

        OrderErrorCode errorCode = switch (order.getStatus()) {
            case APPROVING -> OrderErrorCode.PAYMENT_IN_PROGRESS;
            case PAYMENT_WAITING -> OrderErrorCode.ORDER_EXPIRED;
            default -> OrderErrorCode.ORDER_NOT_PAYABLE;
        };
        throw new OrderException(errorCode);
    }

    // 다른 회원의 주문은 존재 여부도 드러내지 않도록 없는 주문과 같은 404로 응답
    private Order getOwnOrder(Long memberId, String orderNo) {
        return orderRepository.findByOrderNoAndMemberId(orderNo, memberId)
                .orElseThrow(() -> new OrderException(OrderErrorCode.ORDER_NOT_FOUND));
    }

    private OrderPaymentResponse toResponse(String orderNo, ApprovalOutcome outcome) {
        return switch (outcome) {
            case PAID -> new OrderPaymentResponse(orderNo, OrderStatus.PAID);
            case RESERVATION_EXPIRED -> throw new OrderException(OrderErrorCode.ORDER_EXPIRED);
            case PAYMENT_FAILED -> throw new OrderException(OrderErrorCode.PAYMENT_FAILED);
            case PAYMENT_SERVICE_UNAVAILABLE -> throw new OrderException(OrderErrorCode.PAYMENT_SERVICE_UNAVAILABLE);
        };
    }

    private enum ApprovalOutcome {
        PAID,
        RESERVATION_EXPIRED,
        PAYMENT_FAILED,
        PAYMENT_SERVICE_UNAVAILABLE // 서킷 열림이나 연결 실패로 승인 요청이 전달되지 않아 결제 없이 실패 처리한 경우
    }
}
