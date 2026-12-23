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
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

// 승인 기록과 재요청 시의 멱등 처리는 실제 DB로 확인하고, 외부 서비스인 토스페이먼츠만 대체한다
@ExtendWith(OutputCaptureExtension.class)
@Testcontainers
@SpringBootTest(properties = "toss.payments.secret-key=test_sk_dummy")
class PaymentServiceTest {
    private static final String PAYMENT_KEY = "tgen_pay_0001";
    private static final int AMOUNT = 7_800;
    private static final OffsetDateTime APPROVED_AT =
            OffsetDateTime.of(2026, 9, 22, 12, 0, 5, 0, ZoneOffset.ofHours(9));
    private static final OffsetDateTime CANCELED_AT =
            OffsetDateTime.of(2026, 9, 22, 13, 30, 0, 0, ZoneOffset.ofHours(9));

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.0");

    @Autowired
    private PaymentService paymentService;

    @Autowired
    private PaymentRepository paymentRepository;

    @MockitoBean
    private TossPaymentsClient tossPaymentsClient;

    @Test
    @DisplayName("토스가 승인하면 결제 수단·승인 시각과 함께 완료로 기록하고 완료를 응답한다")
    void recordsApprovedPayment() {
        String orderNo = newOrderNo();
        given(tossPaymentsClient.confirm(PAYMENT_KEY, orderNo, AMOUNT)).willReturn(tossPayment(orderNo, "DONE"));

        PaymentApproveResponse response = paymentService.approve(request(orderNo));

        assertThat(response.status()).isEqualTo(PaymentStatus.DONE);
        Payment payment = paymentOf(orderNo);
        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.DONE);
        assertThat(payment.getMethod()).isEqualTo("카드");
        assertThat(payment.getApprovedAt()).isEqualTo(inServerTimeZone(APPROVED_AT));
    }

    @Test
    @DisplayName("승인 시각은 응답의 오프셋과 관계없이 같은 순간을 서버 시간대 시각으로 기록한다 - 역직렬화에서 UTC로 바뀌어 와도")
    void recordsApprovedAtInServerTimeZone() {
        String orderNo = newOrderNo();
        // 한국 시각 14:38:18(+09:00)과 같은 순간 - Jackson은 OffsetDateTime을 읽을 때 기본으로 UTC로 바꾼다
        OffsetDateTime approvedAtInUtc = OffsetDateTime.of(2026, 9, 22, 5, 38, 18, 0, ZoneOffset.UTC);
        given(tossPaymentsClient.confirm(PAYMENT_KEY, orderNo, AMOUNT))
                .willReturn(
                        new TossPaymentResponse(PAYMENT_KEY, orderNo, "DONE", "간편결제", AMOUNT, approvedAtInUtc, null));

        paymentService.approve(request(orderNo));

        assertThat(paymentOf(orderNo).getApprovedAt()).isEqualTo(inServerTimeZone(approvedAtInUtc));
    }

    @ParameterizedTest
    @ValueSource(strings = {"REJECT_CARD_PAYMENT", "REJECT_ACCOUNT_PAYMENT", "REJECT_CARD_COMPANY"})
    @DisplayName("카드사나 은행이 거절한 코드면 결제를 조회하지 않고 실패로 확정한다")
    void failsWithoutInquiryWhenDeclined(String code) {
        String orderNo = newOrderNo();
        given(tossPaymentsClient.confirm(PAYMENT_KEY, orderNo, AMOUNT))
                .willThrow(new TossPaymentsException(code, "승인이 거절됐습니다."));

        PaymentApproveResponse response = paymentService.approve(request(orderNo));

        assertThat(response.status()).isEqualTo(PaymentStatus.FAILED);
        assertThat(response.failReason()).isEqualTo(code + ": 승인이 거절됐습니다.");
        assertThat(paymentOf(orderNo).getStatus()).isEqualTo(PaymentStatus.FAILED);
        verify(tossPaymentsClient, never()).find(anyString());
    }

    @Test
    @DisplayName("거절 목록에 없는 코드는 결제를 조회해, 승인 실패로 끝난 결제면 실패로 확정한다")
    void recordsFailureConfirmedByInquiry() {
        String orderNo = newOrderNo();
        given(tossPaymentsClient.confirm(PAYMENT_KEY, orderNo, AMOUNT))
                .willThrow(new TossPaymentsException("INVALID_STOPPED_CARD", "정지된 카드 입니다."));
        given(tossPaymentsClient.find(PAYMENT_KEY)).willReturn(tossPayment(orderNo, "ABORTED"));

        PaymentApproveResponse response = paymentService.approve(request(orderNo));

        assertThat(response.status()).isEqualTo(PaymentStatus.FAILED);
        assertThat(response.failReason()).isEqualTo("ABORTED / INVALID_STOPPED_CARD: 정지된 카드 입니다.");
        assertThat(paymentOf(orderNo).getStatus()).isEqualTo(PaymentStatus.FAILED);
    }

    @Test
    @DisplayName("오류 응답에서 에러 코드를 읽지 못해도 결제를 조회해 결과를 정한다 - 토스 장애로 본문이 없거나 HTML인 경우")
    void resolvesByInquiryWhenErrorHasNoCode() {
        String orderNo = newOrderNo();
        given(tossPaymentsClient.confirm(PAYMENT_KEY, orderNo, AMOUNT))
                .willThrow(new TossPaymentsException(null, "토스페이먼츠 오류 응답 status=503"));
        given(tossPaymentsClient.find(PAYMENT_KEY)).willReturn(tossPayment(orderNo, "DONE"));

        PaymentApproveResponse response = paymentService.approve(request(orderNo));

        assertThat(response.status()).isEqualTo(PaymentStatus.DONE);
    }

    @Test
    @DisplayName("오류 응답을 받았어도 조회 결과 승인됐으면 완료로 기록한다 - 이미 처리된 결제처럼 실패가 아닌 오류 코드")
    void recordsApprovalFoundByInquiry() {
        String orderNo = newOrderNo();
        given(tossPaymentsClient.confirm(PAYMENT_KEY, orderNo, AMOUNT))
                .willThrow(new TossPaymentsException("ALREADY_PROCESSED_PAYMENT", "이미 처리된 결제 입니다."));
        given(tossPaymentsClient.find(PAYMENT_KEY)).willReturn(tossPayment(orderNo, "DONE"));

        PaymentApproveResponse response = paymentService.approve(request(orderNo));

        assertThat(response.status()).isEqualTo(PaymentStatus.DONE);
        assertThat(paymentOf(orderNo).getStatus()).isEqualTo(PaymentStatus.DONE);
    }

    @ParameterizedTest
    @CsvSource({"ALREADY_PROCESSED_PAYMENT, DONE", "FORBIDDEN_REQUEST, IN_PROGRESS"})
    @DisplayName("조회한 결제가 다른 주문의 것이면 상태와 관계없이 실패로 확정한다 - 다른 주문의 결제 키로 승인되거나 재고를 묶지 못하도록")
    void failsWhenPaymentBelongsToAnotherOrder(String code, String status) {
        String orderNo = newOrderNo();
        String otherOrderNo = newOrderNo();
        given(tossPaymentsClient.confirm(PAYMENT_KEY, orderNo, AMOUNT))
                .willThrow(new TossPaymentsException(code, "승인할 수 없는 결제입니다."));
        given(tossPaymentsClient.find(PAYMENT_KEY)).willReturn(tossPayment(otherOrderNo, status));

        PaymentApproveResponse response = paymentService.approve(request(orderNo));

        assertThat(response.status()).isEqualTo(PaymentStatus.FAILED);
        assertThat(paymentOf(orderNo).getStatus()).isEqualTo(PaymentStatus.FAILED);
        assertThat(paymentOf(orderNo).getFailReason()).contains(otherOrderNo);
    }

    @Test
    @DisplayName("승인 응답을 받지 못하면 결제를 조회하지 않고 결과 불명으로 남긴다 - 최대 처리 시간이 승인 타임아웃을 넘지 않도록")
    void leavesRequestedWithoutInquiryWhenNoResponse() {
        String orderNo = newOrderNo();
        given(tossPaymentsClient.confirm(PAYMENT_KEY, orderNo, AMOUNT))
                .willThrow(TossPaymentsException.noResponse(
                        "토스페이먼츠 호출 실패: Read timed out", new ResourceAccessException("Read timed out")));

        assertResultUnknown(orderNo);
        verify(tossPaymentsClient, never()).find(anyString());
    }

    @Test
    @DisplayName("조회 결과 아직 승인 전이면 결과 불명으로 알리고 승인 요청 상태로 남긴다")
    void leavesRequestedWhenStillInProgress() {
        String orderNo = newOrderNo();
        given(tossPaymentsClient.confirm(PAYMENT_KEY, orderNo, AMOUNT))
                .willThrow(new TossPaymentsException("IDEMPOTENT_REQUEST_PROCESSING", "이전 멱등 요청이 처리 중입니다."));
        given(tossPaymentsClient.find(PAYMENT_KEY)).willReturn(tossPayment(orderNo, "IN_PROGRESS"));

        assertResultUnknown(orderNo);
    }

    @Test
    @DisplayName("결제 조회마저 실패하면 결과 불명으로 알리고 승인 요청 상태로 남긴다")
    void leavesRequestedWhenInquiryFails() {
        String orderNo = newOrderNo();
        given(tossPaymentsClient.confirm(PAYMENT_KEY, orderNo, AMOUNT))
                .willThrow(new TossPaymentsException("FAILED_INTERNAL_SYSTEM_PROCESSING", "내부 시스템 처리 작업이 실패했습니다."));
        given(tossPaymentsClient.find(PAYMENT_KEY))
                .willThrow(TossPaymentsException.noResponse(
                        "토스페이먼츠 호출 실패: Connection refused", new ResourceAccessException("Connection refused")));

        assertResultUnknown(orderNo);
    }

    @ParameterizedTest
    @ValueSource(strings = {"NOT_FOUND_PAYMENT", "NOT_FOUND_PAYMENT_SESSION"})
    @DisplayName("승인과 조회 모두 토스에 없는 결제라고 하면 실패로 확정한다 - 인증을 거치지 않은 결제 키로 재고를 계속 묶지 못하도록")
    void failsWhenPaymentDoesNotExistInToss(String code) {
        String orderNo = newOrderNo();
        given(tossPaymentsClient.confirm(PAYMENT_KEY, orderNo, AMOUNT))
                .willThrow(new TossPaymentsException(code, "존재하지 않는 결제 정보 입니다."));
        given(tossPaymentsClient.find(PAYMENT_KEY))
                .willThrow(new TossPaymentsException("NOT_FOUND_PAYMENT", "존재하지 않는 결제 정보 입니다."));

        PaymentApproveResponse response = paymentService.approve(request(orderNo));

        assertThat(response.status()).isEqualTo(PaymentStatus.FAILED);
        assertThat(paymentOf(orderNo).getStatus()).isEqualTo(PaymentStatus.FAILED);
    }

    @Test
    @DisplayName("승인은 다른 오류였는데 조회에서만 없는 결제라고 하면 실패로 단정하지 않고 결과 불명으로 남긴다")
    void leavesRequestedWhenOnlyInquirySaysNotFound() {
        String orderNo = newOrderNo();
        given(tossPaymentsClient.confirm(PAYMENT_KEY, orderNo, AMOUNT))
                .willThrow(new TossPaymentsException("IDEMPOTENT_REQUEST_PROCESSING", "이전 멱등 요청이 처리 중입니다."));
        given(tossPaymentsClient.find(PAYMENT_KEY))
                .willThrow(new TossPaymentsException("NOT_FOUND_PAYMENT", "존재하지 않는 결제 정보 입니다."));

        assertResultUnknown(orderNo);
    }

    @Test
    @DisplayName("조회로 찾은 승인의 금액이 요청과 다르면 완료나 실패로 확정하지 않고 내부 오류로 알린다")
    void reportsWhenApprovedAmountDiffers() {
        String orderNo = newOrderNo();
        given(tossPaymentsClient.confirm(PAYMENT_KEY, orderNo, AMOUNT))
                .willThrow(new TossPaymentsException("ALREADY_PROCESSED_PAYMENT", "이미 처리된 결제 입니다."));
        given(tossPaymentsClient.find(PAYMENT_KEY))
                .willReturn(new TossPaymentResponse(PAYMENT_KEY, orderNo, "DONE", "카드", 100, APPROVED_AT, null));

        assertReportedAsInternalError(orderNo);
    }

    @Test
    @DisplayName("토스 설정 오류로 결과를 알 수 없으면 내부 오류로 알린다 - 기다려도 풀리지 않아 개발자가 고쳐야 하므로")
    void reportsSystemErrorWhenResultUnknown() {
        String orderNo = newOrderNo();
        given(tossPaymentsClient.confirm(PAYMENT_KEY, orderNo, AMOUNT))
                .willThrow(new TossPaymentsException("UNAUTHORIZED_KEY", "인증되지 않은 시크릿 키 혹은 클라이언트 키 입니다."));
        given(tossPaymentsClient.find(PAYMENT_KEY))
                .willThrow(new TossPaymentsException("UNAUTHORIZED_KEY", "인증되지 않은 시크릿 키 혹은 클라이언트 키 입니다."));

        assertReportedAsInternalError(orderNo);
    }

    @Test
    @DisplayName("토스 설정 오류여도 조회로 실패가 확인되면 실패로 확정하고 ERROR 로그를 남긴다")
    void logsSystemErrorWhenFailureConfirmed(CapturedOutput output) {
        String orderNo = newOrderNo();
        given(tossPaymentsClient.confirm(PAYMENT_KEY, orderNo, AMOUNT))
                .willThrow(new TossPaymentsException("NOT_FOUND_TERMINAL_ID", "단말기번호(Terminal Id)가 없습니다."));
        given(tossPaymentsClient.find(PAYMENT_KEY)).willReturn(tossPayment(orderNo, "ABORTED"));

        PaymentApproveResponse response = paymentService.approve(request(orderNo));

        assertThat(response.status()).isEqualTo(PaymentStatus.FAILED);
        assertThat(output.getOut().lines().filter(line -> line.contains(orderNo) && line.contains("토스 연동 설정 오류")))
                .singleElement().asString().contains("ERROR");
    }

    @Test
    @DisplayName("결과를 몰라 다시 요청했을 때 이미 승인된 결제면 승인을 다시 보내지 않고 완료로 확정한다")
    void completesReRequestByInquiry() {
        String orderNo = resultUnknownPayment();
        given(tossPaymentsClient.find(PAYMENT_KEY)).willReturn(tossPayment(orderNo, "DONE"));

        assertThat(paymentService.approve(request(orderNo)).status()).isEqualTo(PaymentStatus.DONE);
        verify(tossPaymentsClient, times(1)).confirm(PAYMENT_KEY, orderNo, AMOUNT); // 첫 요청뿐
    }

    @Test
    @DisplayName("다시 요청했을 때 아직 승인 전이면 승인을 다시 요청한다")
    void reRequestsApprovalWhenNotApprovedYet() {
        String orderNo = resultUnknownPayment();
        given(tossPaymentsClient.find(PAYMENT_KEY)).willReturn(tossPayment(orderNo, "IN_PROGRESS"));
        willReturn(tossPayment(orderNo, "DONE")).given(tossPaymentsClient).confirm(PAYMENT_KEY, orderNo, AMOUNT);

        assertThat(paymentService.approve(request(orderNo)).status()).isEqualTo(PaymentStatus.DONE);
        verify(tossPaymentsClient, times(2)).confirm(PAYMENT_KEY, orderNo, AMOUNT);
    }

    @Test
    @DisplayName("결과를 모르는 동안 상점관리자에서 취소한 결제는 완료로 되살리지 않는다 - 같은 멱등키의 승인은 취소 전 응답을 돌려줌")
    void doesNotReviveCanceledPayment() {
        String orderNo = resultUnknownPayment();
        given(tossPaymentsClient.find(PAYMENT_KEY)).willReturn(canceledTossPayment(orderNo));
        willReturn(tossPayment(orderNo, "DONE")).given(tossPaymentsClient).confirm(PAYMENT_KEY, orderNo, AMOUNT);

        assertThat(paymentService.approve(request(orderNo)).status()).isEqualTo(PaymentStatus.FAILED);
    }

    @Test
    @DisplayName("다시 요청했을 때 조회에 실패하면 승인을 보내지 않고 결과 불명으로 남긴다")
    void staysUnknownWhenReRequestInquiryFails() {
        String orderNo = resultUnknownPayment();
        given(tossPaymentsClient.find(PAYMENT_KEY)).willThrow(TossPaymentsException.noResponse(
                "토스페이먼츠 호출 실패: Read timed out", new ResourceAccessException("Read timed out")));

        assertResultUnknown(orderNo);
        verify(tossPaymentsClient, times(1)).confirm(PAYMENT_KEY, orderNo, AMOUNT);
    }

    @Test
    @DisplayName("다시 요청해 조회로 찾은 승인도 금액이 요청과 다르면 확정하지 않고 내부 오류로 알린다")
    void reportsWhenReRequestAmountDiffers() {
        String orderNo = resultUnknownPayment();
        given(tossPaymentsClient.find(PAYMENT_KEY))
                .willReturn(new TossPaymentResponse(PAYMENT_KEY, orderNo, "DONE", "카드", 100, APPROVED_AT, null));

        assertReportedAsInternalError(orderNo);
    }

    @Test
    @DisplayName("늦게 끝난 승인이 그사이 취소된 결제를 완료로 되돌리지 못한다")
    void lateApprovalCannotOverwriteCancel() {
        String orderNo = newOrderNo();
        given(tossPaymentsClient.confirm(PAYMENT_KEY, orderNo, AMOUNT)).willAnswer(invocation -> {
            // 첫 요청이 응답을 기다리는 사이, 재요청이 승인을 기록하고 사용자가 취소함
            Payment payment = paymentOf(orderNo);
            payment.approve("카드", inServerTimeZone(APPROVED_AT));
            payment.cancel(inServerTimeZone(CANCELED_AT));
            paymentRepository.save(payment);
            return tossPayment(orderNo, "DONE");
        });

        assertThatThrownBy(() -> paymentService.approve(request(orderNo)))
                .isInstanceOf(OptimisticLockingFailureException.class);

        assertThat(paymentOf(orderNo).getStatus()).isEqualTo(PaymentStatus.CANCELED);
    }

    @Test
    @DisplayName("이미 승인이 확정된 주문을 다시 요청하면 토스를 다시 호출하지 않고 같은 결과를 응답한다")
    void returnsCompletedResultWithoutCallingToss() {
        String orderNo = newOrderNo();
        paymentRepository.save(completed(orderNo));

        PaymentApproveResponse response = paymentService.approve(request(orderNo));

        assertThat(response.status()).isEqualTo(PaymentStatus.DONE);
        verify(tossPaymentsClient, never()).confirm(anyString(), anyString(), anyInt());
    }

    @Test
    @DisplayName("승인 완료된 결제를 취소하면 주문번호와 겹치지 않는 멱등키로 토스에 취소를 요청하고 취소 시각과 함께 취소로 기록한다")
    void cancelsDonePayment() {
        String orderNo = newOrderNo();
        paymentRepository.save(completed(orderNo));
        given(tossPaymentsClient.cancel(PAYMENT_KEY, "주문 취소", "cancel-" + orderNo))
                .willReturn(canceledTossPayment(orderNo));

        PaymentResponse response = paymentService.cancel(orderNo);

        assertThat(response.status()).isEqualTo(PaymentStatus.CANCELED);
        assertThat(response.canceledAt()).isEqualTo(inServerTimeZone(CANCELED_AT));
        assertThat(paymentOf(orderNo).getStatus()).isEqualTo(PaymentStatus.CANCELED);
    }

    @Test
    @DisplayName("이미 취소된 결제를 다시 취소하면 토스를 다시 호출하지 않고 같은 결과를 응답한다")
    void returnsCanceledResultWithoutCallingToss() {
        String orderNo = newOrderNo();
        Payment payment = completed(orderNo);
        payment.cancel(CANCELED_AT.toLocalDateTime());
        paymentRepository.save(payment);

        PaymentResponse response = paymentService.cancel(orderNo);

        assertThat(response.status()).isEqualTo(PaymentStatus.CANCELED);
        verify(tossPaymentsClient, never()).cancel(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("승인이 완료되지 않은 결제는 취소를 거절한다 - 환불할 금액이 없음")
    void rejectsCancelingPaymentNotDone() {
        String orderNo = newOrderNo();
        paymentRepository.save(request(orderNo).toEntity());

        assertThatThrownBy(() -> paymentService.cancel(orderNo))
                .isInstanceOf(PaymentException.class)
                .extracting("errorCode")
                .isEqualTo(PaymentErrorCode.PAYMENT_NOT_CANCELABLE);
        verify(tossPaymentsClient, never()).cancel(anyString(), anyString(), anyString());
    }

    @Test
    @DisplayName("취소 응답을 받지 못하면 결과 불명으로 알리고 승인 완료로 남긴다 - 다시 요청하면 취소를 다시 시도")
    void staysDoneWhenCancelHasNoResponse() {
        String orderNo = newOrderNo();
        paymentRepository.save(completed(orderNo));
        given(tossPaymentsClient.cancel(PAYMENT_KEY, "주문 취소", "cancel-" + orderNo))
                .willThrow(TossPaymentsException.noResponse(
                        "토스페이먼츠 호출 실패: Read timed out", new ResourceAccessException("Read timed out")))
                .willReturn(canceledTossPayment(orderNo));

        assertCancelResultUnknown(orderNo);

        assertThat(paymentService.cancel(orderNo).status()).isEqualTo(PaymentStatus.CANCELED);
    }

    @Test
    @DisplayName("취소가 오류 응답이어도 조회 결과 이미 취소됐으면 취소로 기록한다")
    void recordsCancelFoundByInquiry() {
        String orderNo = newOrderNo();
        paymentRepository.save(completed(orderNo));
        given(tossPaymentsClient.cancel(PAYMENT_KEY, "주문 취소", "cancel-" + orderNo))
                .willThrow(new TossPaymentsException("ALREADY_CANCELED_PAYMENT", "이미 취소된 결제 입니다."));
        given(tossPaymentsClient.find(PAYMENT_KEY)).willReturn(canceledTossPayment(orderNo));

        PaymentResponse response = paymentService.cancel(orderNo);

        assertThat(response.status()).isEqualTo(PaymentStatus.CANCELED);
        assertThat(paymentOf(orderNo).getCanceledAt()).isEqualTo(inServerTimeZone(CANCELED_AT));
    }

    @Test
    @DisplayName("취소가 오류 응답이고 조회 결과 아직 승인 완료면 결과 불명으로 알리고 승인 완료로 남긴다")
    void staysDoneWhenCancelFailsAndStillDone() {
        String orderNo = newOrderNo();
        paymentRepository.save(completed(orderNo));
        given(tossPaymentsClient.cancel(PAYMENT_KEY, "주문 취소", "cancel-" + orderNo))
                .willThrow(new TossPaymentsException("FAILED_INTERNAL_SYSTEM_PROCESSING", "내부 시스템 처리 작업이 실패했습니다."));
        given(tossPaymentsClient.find(PAYMENT_KEY)).willReturn(tossPayment(orderNo, "DONE"));

        assertCancelResultUnknown(orderNo);
    }

    @Test
    @DisplayName("결제 기록이 없는 주문을 취소하면 404 예외를 던진다")
    void rejectsCancelingUnknownOrder() {
        assertThatThrownBy(() -> paymentService.cancel(newOrderNo()))
                .isInstanceOf(PaymentException.class)
                .extracting("errorCode")
                .isEqualTo(PaymentErrorCode.CANCEL_PAYMENT_NOT_FOUND);
    }

    @Test
    @DisplayName("결제 정보를 조회하면 상태·금액·결제 수단·승인 시각을 돌려준다")
    void findsPayment() {
        String orderNo = newOrderNo();
        paymentRepository.save(completed(orderNo));

        PaymentResponse response = paymentService.getPayment(orderNo);

        assertThat(response.orderNo()).isEqualTo(orderNo);
        assertThat(response.status()).isEqualTo(PaymentStatus.DONE);
        assertThat(response.amount()).isEqualTo(AMOUNT);
        assertThat(response.method()).isEqualTo("카드");
        assertThat(response.approvedAt()).isEqualTo(APPROVED_AT.toLocalDateTime());
    }

    @Test
    @DisplayName("결제 기록이 없는 주문의 결제 정보를 조회하면 404 예외를 던진다")
    void throwsNotFoundWhenNoPayment() {
        assertThatThrownBy(() -> paymentService.getPayment(newOrderNo()))
                .isInstanceOf(PaymentException.class)
                .extracting("errorCode")
                .isEqualTo(PaymentErrorCode.PAYMENT_NOT_FOUND);
    }

    // 승인 응답을 받지 못해 결과 불명으로 남은 결제
    private String resultUnknownPayment() {
        String orderNo = newOrderNo();
        given(tossPaymentsClient.confirm(PAYMENT_KEY, orderNo, AMOUNT)).willThrow(TossPaymentsException.noResponse(
                "토스페이먼츠 호출 실패: Read timed out", new ResourceAccessException("Read timed out")));
        assertResultUnknown(orderNo);
        return orderNo;
    }

    private void assertResultUnknown(String orderNo) {
        assertThatThrownBy(() -> paymentService.approve(request(orderNo)))
                .isInstanceOf(PaymentException.class)
                .extracting("errorCode")
                .isEqualTo(PaymentErrorCode.PAYMENT_RESULT_UNKNOWN);

        assertThat(paymentOf(orderNo).getStatus()).isEqualTo(PaymentStatus.REQUESTED);
    }

    private void assertReportedAsInternalError(String orderNo) {
        assertThatThrownBy(() -> paymentService.approve(request(orderNo)))
                .isInstanceOf(PaymentException.class)
                .extracting("errorCode")
                .isEqualTo(PaymentErrorCode.INTERNAL_ERROR);

        assertThat(paymentOf(orderNo).getStatus()).isEqualTo(PaymentStatus.REQUESTED);
    }

    private void assertCancelResultUnknown(String orderNo) {
        assertThatThrownBy(() -> paymentService.cancel(orderNo))
                .isInstanceOf(PaymentException.class)
                .extracting("errorCode")
                .isEqualTo(PaymentErrorCode.PAYMENT_RESULT_UNKNOWN);

        assertThat(paymentOf(orderNo).getStatus()).isEqualTo(PaymentStatus.DONE);
    }

    private static LocalDateTime inServerTimeZone(OffsetDateTime dateTime) {
        return LocalDateTime.ofInstant(dateTime.toInstant(), ZoneId.systemDefault());
    }

    private Payment paymentOf(String orderNo) {
        return paymentRepository.findByOrderNo(orderNo).orElseThrow();
    }

    private static Payment completed(String orderNo) {
        Payment payment = request(orderNo).toEntity();
        payment.approve("카드", APPROVED_AT.toLocalDateTime());
        return payment;
    }

    private static PaymentApproveRequest request(String orderNo) {
        return new PaymentApproveRequest(orderNo, PAYMENT_KEY, AMOUNT);
    }

    private static TossPaymentResponse tossPayment(String orderNo, String status) {
        OffsetDateTime approvedAt = "DONE".equals(status) ? APPROVED_AT : null;
        String method = "DONE".equals(status) ? "카드" : null;
        return new TossPaymentResponse(PAYMENT_KEY, orderNo, status, method, AMOUNT, approvedAt, null);
    }

    private static TossPaymentResponse canceledTossPayment(String orderNo) {
        return new TossPaymentResponse(PAYMENT_KEY, orderNo, "CANCELED", "카드", AMOUNT, APPROVED_AT,
                List.of(new TossPaymentResponse.Cancel(CANCELED_AT)));
    }

    private static String newOrderNo() {
        return UUID.randomUUID().toString();
    }
}
