package com.park.ecommerce.exception;

import com.park.ecommerce.common.exception.BusinessException;

public class PaymentException extends BusinessException {
    public PaymentException(PaymentErrorCode errorCode) {
        super(errorCode);
    }

    public PaymentException(PaymentErrorCode errorCode, Throwable cause) {
        super(errorCode, cause);
    }

    public PaymentException(PaymentErrorCode errorCode, String detail, Throwable cause) {
        super(errorCode, detail, cause);
    }

    @Override
    public PaymentErrorCode getErrorCode() {
        return (PaymentErrorCode) super.getErrorCode();
    }
}
