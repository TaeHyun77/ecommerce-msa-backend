package com.park.ecommerce.exception;

public class ProductServiceFailureException extends SearchException {
    public ProductServiceFailureException() {
        super(SearchErrorCode.PRODUCT_SERVICE_UNAVAILABLE);
    }

    // 하위 서비스가 5xx로 응답한 경우 - 상태 코드와 본문 요약을 로그용 상세로 남김
    public ProductServiceFailureException(String detail) {
        super(SearchErrorCode.PRODUCT_SERVICE_UNAVAILABLE, detail, null);
    }

    // 타임아웃, 연결 거부처럼 응답을 받지 못한 경우 - 원인 예외를 보존
    public ProductServiceFailureException(String detail, Throwable cause) {
        super(SearchErrorCode.PRODUCT_SERVICE_UNAVAILABLE, detail, cause);
    }
}
