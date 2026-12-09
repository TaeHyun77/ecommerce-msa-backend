package com.park.ecommerce.exception;

import com.park.ecommerce.common.exception.BusinessException;
import com.park.ecommerce.common.exception.ErrorDetail;
import lombok.Getter;

import java.util.List;

@Getter
public class ProductException extends BusinessException {
    private final List<ErrorDetail> errors; // 일괄 등록처럼 여러 항목을 검증할 때만 채워짐

    public ProductException(ProductErrorCode errorCode) {
        this(errorCode, List.of());
    }

    public ProductException(ProductErrorCode errorCode, Throwable cause) {
        super(errorCode, cause);
        this.errors = List.of();
    }

    public ProductException(ProductErrorCode errorCode, List<ErrorDetail> errors) {
        super(errorCode);
        this.errors = errors;
    }

    @Override
    public ProductErrorCode getErrorCode() {
        return (ProductErrorCode) super.getErrorCode();
    }
}
