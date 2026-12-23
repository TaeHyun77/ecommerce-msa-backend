package com.park.ecommerce.payment;

import com.park.ecommerce.exception.PaymentErrorCode;
import com.park.ecommerce.exception.PaymentException;
import com.park.ecommerce.payment.domain.Payment;
import com.park.ecommerce.payment.domain.PaymentRepository;
import com.park.ecommerce.payment.domain.PaymentStatus;
import com.park.ecommerce.payment.dto.PaymentApproveRequest;
import com.park.ecommerce.payment.dto.PaymentApproveResponse;
import com.park.ecommerce.payment.dto.PaymentResponse;
import com.park.ecommerce.toss.TossPaymentsClient;
import com.park.ecommerce.toss.TossPaymentsException;
import com.park.ecommerce.toss.dto.TossPaymentResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Optional;
import java.util.Set;

// 토스페이먼츠 결제 승인 - 결과를 모르는 order-service가 같은 요청을 다시 보내도 안전하도록 멱등하게 동작함
@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentService {
    private static final Set<String> NOT_APPROVED_YET = Set.of("READY", "IN_PROGRESS"); // 아직 승인되지 않은 토스 결제 상태
    private static final String CANCEL_REASON = "주문 취소";
    private static final String CANCEL_IDEMPOTENCY_KEY_PREFIX = "cancel-"; // 승인의 멱등키(주문번호)와 구분

    private final PaymentRepository paymentRepository;
    private final TossPaymentsClient tossPaymentsClient;

    // 결제 정보 조회
    public PaymentResponse getPayment(String orderNo) {
        Payment payment = paymentRepository.findByOrderNo(orderNo)
                .orElseThrow(() -> new PaymentException(PaymentErrorCode.PAYMENT_NOT_FOUND));

        return PaymentResponse.from(payment);
    }

    // 결제 승인
    public PaymentApproveResponse approve(PaymentApproveRequest request) {
        Optional<Payment> requested = paymentRepository.findByOrderNo(request.orderNo());
        Payment payment = requested.orElseGet(() -> paymentRepository.save(request.toEntity()));

        if (payment.isCompleted()) { // 이미 결과가 확정된 결제건이라면 결과 즉시 응답 - PAID or FAIL
            return PaymentApproveResponse.from(payment);
        }

        // 결과를 몰라 다시 온 요청은 조회부터 하고, 아직 승인 전일 때만 승인을 다시 요청
        // 같은 멱등키의 승인은 첫 응답을 그대로 돌려줘, 그 뒤 상점관리자에서 취소한 결제도 승인된 것으로 보임
        if (requested.isEmpty() || !applyIfFinished(payment)) {
            requestApproval(payment);
        }

        paymentRepository.save(payment);
        log.debug("[결제] 승인 결과 확정 orderNo={}, 상태={}", payment.getOrderNo(), payment.getStatus());
        return PaymentApproveResponse.from(payment);
    }

    private void requestApproval(Payment payment) {
        try {
            applyTossStatus(payment, tossPaymentsClient.confirm(
                    payment.getPaymentKey(), payment.getOrderNo(), payment.getAmount()), null);
        } catch (TossPaymentsException e) { // 응답이 없으면 결과 불명, 거절 코드면 바로 실패, 그 외에는 조회로 결과를 정함
            if (e.isNoResponse()) {
                throw resultUnknown(payment, "승인 응답 없음: " + e.getMessage(), e);
            }
            if (e.isDeclined()) {
                payment.fail(describe(e));
            } else {
                resolveByInquiry(payment, e);
            }
        }
    }

    // 토스에서 이미 끝난 결제면 그 결과를 반영하고 true, 아직 승인 전이면 false
    private boolean applyIfFinished(Payment payment) {
        TossPaymentResponse found;
        try {
            found = tossPaymentsClient.find(payment.getPaymentKey());
        } catch (TossPaymentsException e) {
            if (e.isPaymentNotFound()) { // 없는 결제인지는 승인 요청의 오류까지 보고 정함
                return false;
            }
            throw resultUnknown(payment, "재요청의 결제 조회 실패: " + describe(e), e);
        }

        if (NOT_APPROVED_YET.contains(found.status())) {
            return false;
        }
        applyInquiry(payment, found, null);
        return true;
    }

    // 결제 전액 취소 - 결과를 모르는 order-service가 같은 요청을 다시 보내도 한 번만 환불되도록 멱등하게 동작
    public PaymentResponse cancel(String orderNo) {
        Payment payment = paymentRepository.findByOrderNo(orderNo)
                .orElseThrow(() -> new PaymentException(PaymentErrorCode.CANCEL_PAYMENT_NOT_FOUND));

        if (payment.isCanceled()) {
            return PaymentResponse.from(payment);
        }
        if (payment.getStatus() != PaymentStatus.DONE) {
            throw new PaymentException(PaymentErrorCode.PAYMENT_NOT_CANCELABLE);
        }

        applyCanceled(payment, requestCancel(payment));

        paymentRepository.save(payment);
        log.debug("[결제] 취소 완료 orderNo={}", orderNo);
        return PaymentResponse.from(payment);
    }

    // 취소 요청이 오류 응답이면 결제를 조회해 이미 취소됐는지 확인 - 취소는 승인과 달리 오류 코드로 결과를 정하지 않음
    private TossPaymentResponse requestCancel(Payment payment) {
        try {
            return tossPaymentsClient.cancel(payment.getPaymentKey(), CANCEL_REASON,
                    CANCEL_IDEMPOTENCY_KEY_PREFIX + payment.getOrderNo());
        } catch (TossPaymentsException cancelError) {
            if (cancelError.isNoResponse()) {
                throw resultUnknown(payment, "취소 응답 없음: " + cancelError.getMessage(), cancelError);
            }

            try {
                return tossPaymentsClient.find(payment.getPaymentKey());
            } catch (TossPaymentsException e) {
                throw resultUnknown(payment, "취소 실패(" + describe(cancelError) + ") 후 결제 조회도 실패: " + e.getMessage(), e);
            }
        }
    }

    // 취소가 확인된 경우에만 기록하고, 그 외에는 환불 여부를 알 수 없으므로 결과 불명으로 남겨 다시 요청받음
    private void applyCanceled(Payment payment, TossPaymentResponse tossPayment) {
        if (!"CANCELED".equals(tossPayment.status())) {
            throw resultUnknown(payment, "취소 요청 후 결제 상태 " + tossPayment.status(), null);
        }
        payment.cancel(inServerTimeZone(tossPayment.canceledAt()));
    }

    // 승인 오류만으로 실패를 확정할 수 없으면 조회로 확인하고, 조회로도 확인할 수 없으면 결과 불명으로 처리
    private void resolveByInquiry(Payment payment, TossPaymentsException confirmError) {
        TossPaymentResponse found;
        try {
            found = tossPaymentsClient.find(payment.getPaymentKey());
        } catch (TossPaymentsException e) {
            // 승인도 같은 이유로 실패한 때만 없는 결제로 확정
            if (e.isPaymentNotFound() && confirmError.isPaymentNotFound()) {
                payment.fail(describe(confirmError));
                return;
            }
            throw resultUnknown(payment,
                    "승인 실패(" + describe(confirmError) + ") 후 결제 조회도 실패: " + describe(e), confirmError);
        }

        applyInquiry(payment, found, confirmError);

        if (confirmError.isSystemError()) { // 결과가 정해져 예외가 나가지 않으므로 여기서 기록
            log.error("[결제] 토스 연동 설정 오류 orderNo={}, 결제 결과={}", payment.getOrderNo(), payment.getStatus(), confirmError);
        }
    }

    // 토스의 결제 상태로 결과를 정함
    private void applyTossStatus(Payment payment, TossPaymentResponse tossPayment, TossPaymentsException confirmError) {
        if (tossPayment.orderId() != null && !tossPayment.orderId().equals(payment.getOrderNo())) {
            payment.fail("다른 주문의 결제 키 orderId=" + tossPayment.orderId());
            return;
        }

        switch (tossPayment.status()) {
            case "DONE" -> payment.approve(tossPayment.method(), inServerTimeZone(tossPayment.approvedAt()));
            // 승인 실패, 만료, 상점관리자에서 직접 취소
            case "ABORTED", "EXPIRED", "CANCELED" -> payment.fail(describe(tossPayment, confirmError));
            default -> throw resultUnknown(payment, "결제 상태 " + describe(tossPayment, confirmError), confirmError);
        }
    }

    // 조회로 찾은 승인은 우리 요청에 대한 응답이 아니므로 금액도 비교
    // 이미 돈이 나간 결제라 실패로 확정하지 않고, ERROR로 알려 개발자가 확인 (저장 전에 예외가 나가므로 결과 불명으로 남음)
    private void applyInquiry(Payment payment, TossPaymentResponse found, TossPaymentsException confirmError) {
        applyTossStatus(payment, found, confirmError);

        if (payment.getStatus() == PaymentStatus.DONE && !payment.getAmount().equals(found.totalAmount())) {
            throw new PaymentException(PaymentErrorCode.INTERNAL_ERROR, "[결제] 승인 금액 불일치 orderNo=" + payment.getOrderNo()
                    + ", 요청=" + payment.getAmount() + ", 토스=" + found.totalAmount(), confirmError);
        }
    }

    // UTC로 변환된 시간을 서버 시간대 (+09:00)로 변환하여 저장 ( toLocalDateTime() 사용 시 9시간 차이 발생 )
    private static LocalDateTime inServerTimeZone(OffsetDateTime dateTime) {
        return LocalDateTime.ofInstant(dateTime.toInstant(), ZoneId.systemDefault());
    }

    private static String describe(TossPaymentResponse tossPayment, TossPaymentsException confirmError) {
        return confirmError == null ? tossPayment.status() : tossPayment.status() + " / " + describe(confirmError);
    }

    private static String describe(TossPaymentsException error) {
        return error.getCode() == null ? error.getMessage() : error.getCode() + ": " + error.getMessage();
    }

    // 원인이 우리 설정이면 기다려도 풀리지 않으므로, ERROR로 기록되는 INTERNAL_ERROR를 사용
    private static PaymentException resultUnknown(Payment payment, String reason, TossPaymentsException cause) {
        PaymentErrorCode errorCode = cause != null && cause.isSystemError()
                ? PaymentErrorCode.INTERNAL_ERROR
                : PaymentErrorCode.PAYMENT_RESULT_UNKNOWN;
        return new PaymentException(errorCode, "[결제] 결과 불명 orderNo=" + payment.getOrderNo() + ", 사유=" + reason, cause);
    }
}
