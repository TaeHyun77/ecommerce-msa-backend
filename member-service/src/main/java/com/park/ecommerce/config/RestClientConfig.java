package com.park.ecommerce.config;

import com.park.ecommerce.common.client.ResponseSummary;
import com.park.ecommerce.common.logging.RequestIdInterceptor;
import com.park.ecommerce.exception.MemberErrorCode;
import com.park.ecommerce.exception.MemberException;
import com.park.ecommerce.exception.OrderServiceFailureException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder;
import org.springframework.boot.http.client.HttpClientSettings;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.HttpRequest;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.time.Duration;

@Configuration
public class RestClientConfig {
    @Bean
    public RestClient orderServiceRestClient(
            RestClient.Builder builder,
            @Value("${external.order-service.base-url}") String baseUrl
    ) {
        return builder
                .baseUrl(baseUrl)
                .requestInterceptor(new RequestIdInterceptor())
                .requestFactory(requestFactory())
                .defaultStatusHandler(
                        HttpStatusCode::is5xxServerError,
                        (request, response) -> {
                            throw new OrderServiceFailureException(ResponseSummary.of("order-service", response));
                        }
                )
                .defaultStatusHandler(
                        HttpStatusCode::is4xxClientError,
                        (request, response) -> {
                            // 4xx는 하위 서비스가 정상이고 원인은 이쪽 호출 코드의 버그라는 뜻 - 다시 시도해도 낫지 않아 500(ERROR)으로 응답
                            // 서킷은 *ServiceFailureException만 집계하므로 이 예외로는 열리지 않음
                            throw new MemberException(MemberErrorCode.INTERNAL_ERROR,
                                    contractViolation("order-service", request, response), null);
                        }
                )
                .build();
    }

    // 어떤 호출이 계약을 어겼는지 알 수 있도록 요청 주소를 함께 남김
    private static String contractViolation(String service, HttpRequest request, ClientHttpResponse response)
            throws IOException {
        return "호출 계약 불일치 " + request.getMethod() + " " + request.getURI()
                + " - " + ResponseSummary.of(service, response);
    }

    private ClientHttpRequestFactory requestFactory() {
        // 내부 서비스 간 호출이라 정상 응답이 수십 ms 수준 - 짧게 잡아 서킷이 열리기 전 스레드 점유를 줄인다
        HttpClientSettings settings = HttpClientSettings.defaults()
                .withConnectTimeout(Duration.ofSeconds(1))
                .withReadTimeout(Duration.ofSeconds(2));
        return ClientHttpRequestFactoryBuilder.detect().build(settings);
    }
}
