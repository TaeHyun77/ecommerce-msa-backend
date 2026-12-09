package com.park.ecommerce.exception;

import com.park.ecommerce.common.exception.BusinessException;

public class CouponException extends BusinessException {
    public CouponException(CouponErrorCode errorCode) {
        super(errorCode);
    }

    public CouponException(CouponErrorCode errorCode, Throwable cause) {
        super(errorCode, cause);
    }

    public CouponException(CouponErrorCode errorCode, String detail, Throwable cause) {
        super(errorCode, detail, cause);
    }

    @Override
    public CouponErrorCode getErrorCode() {
        return (CouponErrorCode) super.getErrorCode();
    }
}
