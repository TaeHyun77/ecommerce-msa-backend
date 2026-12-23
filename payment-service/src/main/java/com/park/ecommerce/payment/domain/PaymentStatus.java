package com.park.ecommerce.payment.domain;

public enum PaymentStatus {
    REQUESTED, // 승인 요청 - 토스 승인 결과를 아직 확정하지 못한 상태, 같은 요청이 다시 오면 토스에서 결과를 확인
    DONE, // 승인 완료
    FAILED, // 승인 실패 - 토스가 거절 코드로 답했거나, 조회 결과 승인될 수 없거나 상점관리자에서 취소됐음이 확인된 경우
    CANCELED // 승인 후 전액 취소 - 환불이 끝난 상태
}
