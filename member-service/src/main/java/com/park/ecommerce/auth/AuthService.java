package com.park.ecommerce.auth;

import com.park.ecommerce.auth.dto.TokenResponse;
import com.park.ecommerce.exception.MemberErrorCode;
import com.park.ecommerce.exception.MemberException;
import com.park.ecommerce.member.domain.Member;
import com.park.ecommerce.member.repository.MemberRepository;
import com.park.ecommerce.security.JwtProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AuthService {
    private final JwtProvider jwtProvider;
    private final RefreshTokenRepository refreshTokenRepository;
    private final MemberRepository memberRepository;

    @Transactional
    public TokenResponse reissue(String refreshToken) {
        if (refreshToken == null) {
            throw new MemberException(MemberErrorCode.REFRESH_TOKEN_EXPIRED, "리프레시 토큰 없음", null);
        }
        JwtProvider.TokenStatus status = jwtProvider.validate(refreshToken);
        if (status == JwtProvider.TokenStatus.EXPIRED) {
            throw new MemberException(MemberErrorCode.REFRESH_TOKEN_EXPIRED, "리프레시 토큰 만료", null);
        }
        if (status != JwtProvider.TokenStatus.VALID) {
            throw new MemberException(MemberErrorCode.INVALID_TOKEN, "리프레시 토큰 " + status, null);
        }

        Long memberId = jwtProvider.getMemberId(refreshToken);

        String savedRefreshToken = refreshTokenRepository.findByMemberId(memberId)
                .orElseThrow(() -> new MemberException(
                        MemberErrorCode.REFRESH_TOKEN_NOT_FOUND, "memberId=" + memberId, null));

        if (!savedRefreshToken.equals(refreshToken)) {
            // 저장된 토큰과 다르면 탈취되었을 가능성이 있으므로 즉시 무효화해 강제 재로그인을 유도한다.
            refreshTokenRepository.deleteByMemberId(memberId);
            throw new MemberException(MemberErrorCode.REFRESH_TOKEN_MISMATCH, "memberId=" + memberId, null);
        }

        Member member = memberRepository.findById(memberId)
                .orElseThrow(() -> new MemberException(MemberErrorCode.MEMBER_NOT_FOUND));

        String newAccessToken = jwtProvider.createAccessToken(member.getId(), member.getRole());
        String newRefreshToken = jwtProvider.createRefreshToken(member.getId());
        refreshTokenRepository.save(member.getId(), newRefreshToken, jwtProvider.getRefreshTokenExpirationMillis());

        return TokenResponse.of(newAccessToken, newRefreshToken);
    }

    public void logout(Long memberId) {
        refreshTokenRepository.deleteByMemberId(memberId);
    }
}
