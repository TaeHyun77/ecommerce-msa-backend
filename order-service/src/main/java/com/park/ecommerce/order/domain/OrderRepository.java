package com.park.ecommerce.order.domain;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface OrderRepository extends JpaRepository<Order, Long> {
    List<Order> findAllByMemberIdOrderByOrderedAtDesc(Long memberId);

    // 목록에서 품목까지 보여주므로 한 번에 함께 조회 - 주문마다 품목을 따로 조회하는 N+1을 막음
    @EntityGraph(attributePaths = "lines")
    List<Order> findAllWithLinesByMemberIdOrderByOrderedAtDesc(Long memberId);

    Optional<Order> findByOrderNo(String orderNo);

    Optional<Order> findByOrderNoAndMemberId(String orderNo, Long memberId);

    // 기한이 지난 모든 결제 대기 주문을 FAILED로
    // 재고·쿠폰 복구는 product-service·promotion-service가 선점 만료로 따로 처리하므로 건별 후처리 없이 한 번에 실패 처리
    @Modifying
    @Query("update Order o set o.status = FAILED where o.status = PAYMENT_WAITING and o.expiresAt <= :now")
    int failExpired(LocalDateTime now);

    // 결제 대기이고 결제 기한 전인 주문만 승인 중으로 바꿈
    @Modifying
    @Query("""
            update Order o set o.status = APPROVING, o.paymentKey = :paymentKey, o.approvalRequestedAt = :now
            where o.orderNo = :orderNo and o.status = PAYMENT_WAITING and o.expiresAt > :now
            """)
    int startApproval(String orderNo, String paymentKey, LocalDateTime now);

    @Modifying
    @Query("update Order o set o.status = PAID where o.orderNo = :orderNo and o.status = APPROVING")
    int markPaid(String orderNo);

    @Modifying
    @Query("update Order o set o.status = FAILED where o.orderNo = :orderNo and o.status = APPROVING")
    int failApproving(String orderNo);

    // 결제 완료 주문만 취소 중으로 바꿈 - 같은 주문의 취소 요청이 동시에 와도 한쪽만 반영됨
    @Modifying
    @Query("""
            update Order o set o.status = CANCELLING, o.cancelRequestedAt = :now
            where o.orderNo = :orderNo and o.status = PAID
            """)
    int startCancel(String orderNo, LocalDateTime now);

    @Modifying
    @Query("update Order o set o.status = CANCELLED where o.orderNo = :orderNo and o.status = CANCELLING")
    int markCancelled(String orderNo);
}
