package com.park.ecommerce.exception;

import com.park.ecommerce.common.exception.BusinessException;

public class OrderException extends BusinessException {
    public OrderException(OrderErrorCode errorCode) {
        super(errorCode);
    }

    public OrderException(OrderErrorCode errorCode, Throwable cause) {
        super(errorCode, cause);
    }

    public OrderException(OrderErrorCode errorCode, String detail, Throwable cause) {
        super(errorCode, detail, cause);
    }

    @Override
    public OrderErrorCode getErrorCode() {
        return (OrderErrorCode) super.getErrorCode();
    }
}
