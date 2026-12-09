package com.park.ecommerce.coupon;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.data.jpa.mapping.JpaMetamodelMappingContext;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(CouponReservationController.class)
class CouponReservationControllerTest {
    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private CouponReservationFacade couponReservationFacade;

    @MockitoBean
    private CouponService couponService;

    // 메인 클래스의 @EnableJpaAuditing이 웹 슬라이스 테스트에서도 JPA 메타모델을 요구하므로 대체
    @MockitoBean
    private JpaMetamodelMappingContext jpaMetamodelMappingContext;

    @Test
    @DisplayName("JSON 형식이 깨진 선점 요청은 500이 아니라 400과 INVALID_INPUT으로 응답한다")
    void rejectsMalformedJson() throws Exception {
        mockMvc.perform(post("/internal/coupon-reservations").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberCouponId\":"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    @DisplayName("필수값이 빠진 선점 요청은 400과 필드별 사유로 응답한다")
    void rejectsMissingField() throws Exception {
        mockMvc.perform(post("/internal/coupon-reservations").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"memberCouponId\":1,\"memberId\":1,\"orderAmount\":10000,"
                                + "\"expiresAt\":\"2099-01-01T00:00:00\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.message").value("주문번호는 필수입니다."))
                .andExpect(jsonPath("$.errors[0].field").value("orderNo"));
    }
}
