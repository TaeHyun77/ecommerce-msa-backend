package com.park.ecommerce.toss;

import lombok.Getter;

import java.util.Set;

// 토스페이먼츠 호출이 성공 응답을 받지 못한 경우 - 오류 응답, 타임아웃, 연결 실패
@Getter
public class TossPaymentsException extends RuntimeException {
    // 결제되지 않았음이 확실한 코드, 빠뜨린 거절 코드는 조회로 결과를 정하므로 안전함
    private static final Set<String> DECLINED_CODES = Set.of(
            "REJECT_CARD_PAYMENT", "REJECT_ACCOUNT_PAYMENT", "REJECT_CARD_COMPANY");

    // API 키, 가맹점 설정, 요청 값이 잘못되어 개발자가 고쳐야 하는 코드
    // FORBIDDEN_REQUEST와 NOT_FOUND_PAYMENT는 브라우저가 보낸 결제 키 때문에도 나올 수 있기에 제외
    private static final Set<String> SYSTEM_CODES = Set.of(
            "INVALID_API_KEY", "UNAUTHORIZED_KEY", "INCORRECT_BASIC_AUTH_FORMAT", "API_KEY_ACCESS_DENIED",
            "NOT_FOUND_TERMINAL_ID", "INVALID_UNREGISTERED_SUBMALL", "NOT_REGISTERED_BUSINESS",
            "INVALID_AUTHORIZE_AUTH", "INVALID_REQUEST", "INVALID_IDEMPOTENCY_KEY", "UNAPPROVED_ORDER_ID");

    // 존재하지 않는 결제, 인증 유효 시간이 지나 진행 데이터가 사라진 결제
    private static final Set<String> NOT_FOUND_CODES = Set.of("NOT_FOUND_PAYMENT", "NOT_FOUND_PAYMENT_SESSION");

    private final String code; // 토스 에러 코드 : 응답을 받지 못했거나 오류 응답에 본문이 없으면 null
    private final boolean noResponse; // 타임아웃, 연결 실패로 응답을 받지 못했거나 본문을 읽지 못한 경우

    private TossPaymentsException(String code, String message, boolean noResponse, Throwable cause) {
        super(message, cause);
        this.code = code;
        this.noResponse = noResponse;
    }

    public TossPaymentsException(String code, String message) {
        this(code, message, false, null);
    }

    public TossPaymentsException(String code, String message, Throwable cause) {
        this(code, message, false, cause);
    }

    public static TossPaymentsException noResponse(String message, Throwable cause) {
        return new TossPaymentsException(null, message, true, cause);
    }

    public boolean isDeclined() {
        return hasCodeIn(DECLINED_CODES);
    }

    public boolean isSystemError() {
        return hasCodeIn(SYSTEM_CODES);
    }

    public boolean isPaymentNotFound() {
        return hasCodeIn(NOT_FOUND_CODES);
    }

    // Set.of의 contains(null)은 NullPointerException을 던지므로 null을 먼저 확인
    private boolean hasCodeIn(Set<String> codes) {
        return code != null && codes.contains(code);
    }
}