package com.park.ecommerce.common.logging;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class RequestIdFilterTest {
    private final RequestIdFilter filter = new RequestIdFilter();

    @Test
    @DisplayName("형식이 맞는 X-Request-Id는 그대로 MDC에 넣고, 요청이 끝나면 지운다")
    void usesValidHeaderAndClearsAfterRequest() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Request-Id", "550e8400-e29b-41d4-a716-446655440000");

        String seen = runAndCaptureRequestId(request);

        assertThat(seen).isEqualTo("550e8400-e29b-41d4-a716-446655440000");
        assertThat(MDC.get("requestId")).isNull();
    }

    @Test
    @DisplayName("X-Request-Id가 없으면 새로 만든다")
    void generatesWhenHeaderMissing() throws Exception {
        String seen = runAndCaptureRequestId(new MockHttpServletRequest());

        assertThat(seen).isNotBlank();
    }

    @Test
    @DisplayName("형식이 맞지 않는 X-Request-Id는 버리고 새로 만든다")
    void replacesMalformedHeader() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Request-Id", "bad value\n{\"level\":\"ERROR\"}");

        String seen = runAndCaptureRequestId(request);

        assertThat(seen).isNotBlank().doesNotContain(" ", "\n");
    }

    private String runAndCaptureRequestId(MockHttpServletRequest request) throws Exception {
        AtomicReference<String> seen = new AtomicReference<>();
        filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> seen.set(MDC.get("requestId")));
        return seen.get();
    }
}
