package com.park.ecommerce.cart.dto;

import com.park.ecommerce.cart.domain.CartItem;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record CartItemAddRequest(
        @NotNull(message = "상품은 필수입니다.")
        Long productId,

        @NotNull(message = "수량은 필수입니다.")
        @Min(value = 1, message = "수량은 1개 이상이어야 합니다.")
        @Max(value = CartItem.MAX_QUANTITY, message = "수량은 99개 이하여야 합니다.")
        Integer quantity
) {}

