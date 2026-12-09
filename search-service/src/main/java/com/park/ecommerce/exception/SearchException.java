package com.park.ecommerce.exception;

import com.park.ecommerce.common.exception.BusinessException;

public class SearchException extends BusinessException {
    public SearchException(SearchErrorCode errorCode) {
        super(errorCode);
    }

    public SearchException(SearchErrorCode errorCode, Throwable cause) {
        super(errorCode, cause);
    }

    public SearchException(SearchErrorCode errorCode, String detail, Throwable cause) {
        super(errorCode, detail, cause);
    }

    // 호출부가 도메인 ErrorCode 타입 그대로 비교하고 응답을 만들 수 있도록 좁혀서 반환
    @Override
    public SearchErrorCode getErrorCode() {
        return (SearchErrorCode) super.getErrorCode();
    }
}
