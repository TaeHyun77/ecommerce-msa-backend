package com.park.ecommerce.common.logging;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;
import java.util.regex.Pattern;

@Order(Ordered.HIGHEST_PRECEDENCE) // 보안 필터 등 다른 필터가 남기는 로그에도 식별자가 붙도록 가장 먼저 실행
@Component
public class RequestIdFilter extends OncePerRequestFilter {
    public static final String HEADER = "X-Request-Id";
    public static final String MDC_KEY = "requestId";

    // 게이트웨이는 UUID를 만들지만, 외부 추적 도구가 붙인 값도 받을 수 있도록 영문, 숫자, 하이픈 64자까지 허용
    private static final Pattern VALID_REQUEST_ID = Pattern.compile("^[A-Za-z0-9-]{1,64}$");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        MDC.put(MDC_KEY, resolveRequestId(request.getHeader(HEADER)));
        try {
            chain.doFilter(request, response);
        } finally {
            // 요청 스레드는 풀에서 재사용되므로 지우지 않으면 다음 요청 로그에 이전 식별자가 남음
            MDC.remove(MDC_KEY);
        }
    }

    private String resolveRequestId(String header) {
        if (header != null && VALID_REQUEST_ID.matcher(header).matches()) {
            return header;
        }
        return UUID.randomUUID().toString();
    }
}
