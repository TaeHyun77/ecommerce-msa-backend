package com.park.ecommerce.common.client;

import org.springframework.http.client.ClientHttpResponse;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

// 하위 서비스의 오류 상태 코드와 응답 본문을 호출 측 로그에 기록하여, 별도 로그 조회 없이 실패 원인을 파악할 수 있도록 함
public final class ResponseSummary {
    private static final int MAX_BODY_BYTES = 200;

    private ResponseSummary() {}

    public static String of(String service, ClientHttpResponse response) throws IOException {
        return service + " 응답 status=" + response.getStatusCode().value() + ", body=" + readBodyPrefix(response);
    }

    private static String readBodyPrefix(ClientHttpResponse response) {
        try {
            byte[] bytes = response.getBody().readNBytes(MAX_BODY_BYTES);
            return new String(bytes, StandardCharsets.UTF_8).replaceAll("\\s+", " ");
        } catch (IOException e) {
            return "(본문 읽기 실패: " + e.getClass().getSimpleName() + ")";
        }
    }
}
