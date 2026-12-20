### 프로젝트 설명 
---
이커머스 도메인을 멀티 모듈 기반의 MSA 구조로 설계하고 구현한 프로젝트입니다. 

회원, 상품, 주문, 결제, 검색 등의 서비스를 분리하고, 서비스 간 호출과 메시징 과정에서 발생할 수 있는 재고, 결제 정합성 및 검색 데이터 동기화 문제를 해결하는 데 중점을 두었습니다.<br><br>

개발 과정 기술 블로그 : <a href="https://velog.io/@ayeah77/series/E-commerce-MSA-%ED%94%84%EB%A1%9C%EC%A0%9D%ED%8A%B8-%EA%B0%9C%EB%B0%9C%EA%B8%B0" target="_blank">E-commerce MSA 프로젝트 개발기</a><br><br>

### 기술 스택 
---
Backend : Java 17, Spring Boot, Spring MVC, Spring Data JPA, Spring Security, Spring Cloud Gateway

Database / Cache : MySQL, Redis, Elasticsearch

Messaging : Kafka, Outbox Pattern

Infrastructure : Docker, Docker Compose

Etc : Toss Payments API

Test : JUnit 5, Testcontainers<br><br>

### 아키텍처
---
<img width="2216" height="1320" alt="image" src="https://github.com/user-attachments/assets/6f3ea9ea-633c-4d8d-be20-963bfda8289a" /><br><br>

**결제 과정**

<img width="1838" height="1296" alt="image" src="https://github.com/user-attachments/assets/ac92ddad-ec76-4f5f-95ae-3e35353450ce" /><br><br>

1. 상품 상세 페이지나 장바구니 페이지에서 주문 버튼을 누르면 주문 페이지로 이동합니다.
   
2. 결제 버튼을 누르면, 프론트가 주문 생성 API를 호출하여 재고와 쿠폰을 선점한 뒤, 주문을 `PAYMENT_WAITING` 상태로 생성합니다.

    - 선점에 실패하거나 오류가 발생한다면 주문은 생성되지 않습니다.
    - 주문이 생성되면 응답으로 받은 orderNo와 amount로 토스 결제창을 띄웁니다.
      
4. 사용자가 결제창에서 인증을 진행합니다. 결제는 인증과 승인 두 단계로 이루어집니다.
    - 인증 성공 : 토스가 paymentKey를 발급하고 successUrl로 이동시키며, 프론트가 결제 승인 API를 호출합니다. 이 paymentKey 건은 토스 정책에 따라 인증 후 10분 안에 승인하지 않으면 만료됩니다.
    - 인증 실패 또는 결체창 닫기 : failUrl로 이동하며, 이후 스케줄러에 의해 `FAILED` 상태로 변경됩니다.
      
5. 결제 승인 API가 호출되면, 아래 순서대로 처리됩니다.
   
    1. `PAYMENT_WAITING`이면서 결제 기한 안인 주문만 `APPROVING`으로 바꾸고 바로 커밋합니다. 
        
        바꾸지 못한 경우, 기한이 지났으면 `ORDER_EXPIRED`, 이미 처리 중이면 `PAYMENT_IN_PROGRESS`, 이미 결제가 끝났으면 `200`을 반환합니다.
        
    2. 재고와 쿠폰 선점을 확정합니다. 선점이 만료되어 실패하면 선점을 해제하고 `FAILED`로 바꾼 뒤 `ORDER_EXPIRED`로 응답합니다.
    3. payment-service에 승인을 요청하고, payment-service가 토스 승인 API를 호출합니다. orderNo를 기준으로 멱등하게 처리하며, 토스 멱등키도 orderNo입니다.
        - 승인 완료 : `PAID`로 바꾸고 200을 반환합니다.
        - 승인 거절 : 쿠폰을 해제하고 재고를 해제한 뒤, `FAILED`로 바꾸고 오류를 응답합니다.
        - 결과 불명 ( 타임아웃 등 ) : APPROVING을 유지하고 202로 응답합니다. 프론트는 주문 조회로 결과를 기다리고, 복구 스케줄러가 다시 처리합니다.
        - 서킷 열림 : 승인 요청을 보내지 못했으므로 `FAILED`로 바꾸고 쿠폰과 재고를 해제한 뒤 503으로 응답합니다.
