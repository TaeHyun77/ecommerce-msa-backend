package com.park.ecommerce.exception;

import com.park.ecommerce.common.exception.BusinessException;

public class MemberException extends BusinessException {
    public MemberException(MemberErrorCode errorCode) {
        super(errorCode);
    }

    public MemberException(MemberErrorCode errorCode, Throwable cause) {
        super(errorCode, cause);
    }

    public MemberException(MemberErrorCode errorCode, String detail, Throwable cause) {
        super(errorCode, detail, cause);
    }

    // 호출부가 도메인 ErrorCode 타입 그대로 비교하고 응답을 만들 수 있도록 좁혀서 반환
    @Override
    public MemberErrorCode getErrorCode() {
        return (MemberErrorCode) super.getErrorCode();
    }
}
