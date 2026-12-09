package com.park.ecommerce.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import io.jsonwebtoken.security.SecurityException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;

// member-service가 발급한 Access Token을 검증
// member-service의 JwtProvider와 시크릿을 공유해야 서명 검증이 통과함
@Component
public class JwtValidator {
    private static final String ROLE_CLAIM = "role";

    private final SecretKey key;

    public JwtValidator(@Value("${jwt.secret}") String secret) {
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    // 인증 실패 로그의 레벨을 사유별로 나누기 위해 실패 종류를 구분해 돌려줌
    // 만료는 정상 사용 중에도 흔하고, 서명 오류와 형식 오류는 위조나 잘못된 클라이언트의 신호다
    public enum TokenStatus { VALID, EXPIRED, INVALID_SIGNATURE, MALFORMED }

    public TokenStatus validate(String token) {
        try {
            parseClaims(token);
            return TokenStatus.VALID;
        } catch (ExpiredJwtException e) {
            return TokenStatus.EXPIRED;
        } catch (SecurityException e) { // 서명 불일치, 키 오류
            return TokenStatus.INVALID_SIGNATURE;
        } catch (JwtException | IllegalArgumentException e) { // 구조가 깨졌거나 지원하지 않는 형식, 빈 토큰
            return TokenStatus.MALFORMED;
        }
    }

    public Long getMemberId(String token) {
        return Long.valueOf(parseClaims(token).getSubject());
    }

    public String getRole(String token) {
        return parseClaims(token).get(ROLE_CLAIM, String.class);
    }

    private Claims parseClaims(String token) {
        return Jwts.parser()
                .verifyWith(key)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }
}
