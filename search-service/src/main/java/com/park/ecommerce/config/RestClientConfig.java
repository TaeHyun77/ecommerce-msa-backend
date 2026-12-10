package com.park.ecommerce.config;

import com.park.ecommerce.common.client.ResponseSummary;
import com.park.ecommerce.common.logging.RequestIdInterceptor;
import com.park.ecommerce.exception.ProductServiceFailureException;
import com.park.ecommerce.exception.SearchErrorCode;
import com.park.ecommerce.exception.SearchException;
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
    public RestClient productServiceRestClient(
            RestClient.Builder builder,
            @Value("${external.product-service.base-url}") String baseUrl
    ) {
        return builder
                .baseUrl(baseUrl)
                .requestInterceptor(new RequestIdInterceptor())
                // 연결 1초, 읽기 2초
                .requestFactory(requestFactory(Duration.ofSeconds(1), Duration.ofSeconds(2)))
                .defaultStatusHandler(
                        HttpStatusCode::is5xxServerError,
                        (request, response) -> {
                            throw new ProductServiceFailureException(ResponseSummary.of("product-service", response));
                        }
                )
                .defaultStatusHandler(
                        HttpStatusCode::is4xxClientError,
                        (request, response) -> {
                            // 4xx는 하위 서비스가 정상이고 원인은 이쪽 호출 코드의 버그라는 뜻 - 다시 시도해도 낫지 않아 500(ERROR)으로 응답
                            // 서킷은 *ServiceFailureException만 집계하므로 이 예외로는 열리지 않음
                            throw new SearchException(SearchErrorCode.INTERNAL_ERROR,
                                    contractViolation("product-service", request, response), null);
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

    private ClientHttpRequestFactory requestFactory(Duration connectTimeout, Duration readTimeout) {
        HttpClientSettings settings = HttpClientSettings.defaults()
                .withConnectTimeout(connectTimeout)
                .withReadTimeout(readTimeout);
        return ClientHttpRequestFactoryBuilder.detect().build(settings);
    }
}
