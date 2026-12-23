package com.park.ecommerce.config;

import com.park.ecommerce.common.client.ResponseSummary;
import com.park.ecommerce.common.logging.RequestIdInterceptor;
import com.park.ecommerce.exception.OrderErrorCode;
import com.park.ecommerce.exception.OrderException;
import com.park.ecommerce.client.exception.PaymentServiceFailureException;
import com.park.ecommerce.client.exception.ProductServiceFailureException;
import com.park.ecommerce.client.exception.PromotionServiceFailureException;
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

// 외부 서비스 (payment, product, promotion)와 통신하는 RestClient를 생성하고, 서비스별 타임아웃 및 HTTP 응답 상태에 따른 예외 처리 정책을 설정
@Configuration
public class RestClientConfig {
    @Bean
    public RestClient paymentServiceRestClient(
            RestClient.Builder builder,
            @Value("${external.payment-service.base-url}") String baseUrl
    ) {
        return builder
                .baseUrl(baseUrl)
                .requestInterceptor(new RequestIdInterceptor())
                .requestFactory(requestFactory(
                        Duration.ofSeconds(2), // 연결 타임아웃
                        Duration.ofSeconds(70)) // 읽기 타임아웃 : 토스 승인 타임아웃(최대 60초)과 내부 처리 시간 고려
                )
                .defaultStatusHandler(
                        HttpStatusCode::is5xxServerError,
                        (request, response) -> {
                            throw new PaymentServiceFailureException(ResponseSummary.of("payment-service", response));
                        }
                )
                .defaultStatusHandler(
                        HttpStatusCode::is4xxClientError,
                        (request, response) -> {
                            // 4xx는 이쪽 호출 코드의 버그 - 승인·취소는 그대로 500으로 응답하고, 조회는 결제 정보 없이 응답하며 ERROR로 기록
                            throw new OrderException(OrderErrorCode.INTERNAL_ERROR,
                                    contractViolation("payment-service", request, response), null);
                        }
                )
                .build();
    }

    @Bean
    public RestClient productServiceRestClient(
            RestClient.Builder builder,
            @Value("${external.product-service.base-url}") String baseUrl
    ) {
        return builder
                .baseUrl(baseUrl)
                .requestInterceptor(new RequestIdInterceptor())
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
                            throw new OrderException(OrderErrorCode.INTERNAL_ERROR,
                                    contractViolation("product-service", request, response), null);
                        }
                )
                .build();
    }

    @Bean
    public RestClient promotionServiceRestClient(
            RestClient.Builder builder,
            @Value("${external.promotion-service.base-url}") String baseUrl
    ) {
        return builder
                .baseUrl(baseUrl)
                .requestInterceptor(new RequestIdInterceptor())
                .requestFactory(requestFactory(Duration.ofSeconds(1), Duration.ofSeconds(2)))
                .defaultStatusHandler(
                        HttpStatusCode::is5xxServerError,
                        (request, response) -> {
                            throw new PromotionServiceFailureException(
                                    ResponseSummary.of("promotion-service", response));
                        }
                )
                .defaultStatusHandler(
                        HttpStatusCode::is4xxClientError,
                        (request, response) -> {
                            throw new OrderException(OrderErrorCode.INTERNAL_ERROR,
                                    contractViolation("promotion-service", request, response), null);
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
