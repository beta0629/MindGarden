package com.coresolution.core.security;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.Base64;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/**
 * 공용 앱 소셜 가입용 서명 토큰 발급·검증.
 *
 * <p>형식: {@code base64url(tenantId).base64url(provider).base64url(providerUserId).jti.issuedAt.base64url(HMAC-SHA256)} (6구간).
 * 서명 키는 기존 {@code jwt.secret} 에서 용도 라벨 {@link #KEY_DERIVATION_LABEL} 로 파생한다. OAuth state 서명 키
 * ({@link OAuthStateSigner})와 라벨이 달라, state 와 가입 토큰은 서로 대체될 수 없다(구간 수도 다름).
 * 키가 없으면 발급은 실패하고 검증은 항상 실패(fail-closed)한다. TTL 은 {@link OAuthStateSigner#STATE_TTL_SECONDS}(900초).</p>
 *
 * @author CoreSolution
 * @since 2026-12-12
 */
@Component
public class SocialSignupTenantTokenSigner {

    /** 파생 키 용도 라벨(OAuth state 와 도메인 분리). */
    static final String KEY_DERIVATION_LABEL = "clinic-os.social-signup-tenant-token.v1";

    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final String SEP = ".";
    private static final int SEGMENT_COUNT = 6;
    private static final long CLOCK_SKEW_SECONDS = 60L;

    /**
     * 검증된 토큰 내용.
     *
     * @param tenantId       테넌트
     * @param provider       공급자(대문자 정규형)
     * @param providerUserId 공급자 사용자 ID
     * @param jti            1회용 식별자
     * @param expiresAtEpoch 만료 시각(초)
     */
    public record Claims(String tenantId, String provider, String providerUserId, String jti, long expiresAtEpoch) {
    }

    private final byte[] derivedKey;
    private final Clock clock;

    @Autowired
    public SocialSignupTenantTokenSigner(@Value("${jwt.secret:}") String jwtSecret) {
        this(jwtSecret, Clock.systemUTC());
    }

    public SocialSignupTenantTokenSigner(String jwtSecret, Clock clock) {
        this.derivedKey = StringUtils.hasText(jwtSecret)
                ? hmac(jwtSecret.getBytes(StandardCharsets.UTF_8), KEY_DERIVATION_LABEL.getBytes(StandardCharsets.UTF_8))
                : null;
        this.clock = clock;
    }

    /**
     * 가입 토큰을 발급한다.
     *
     * @param tenantId       서버가 확정한 테넌트
     * @param provider       공급자(대문자 정규형)
     * @param providerUserId 서버가 공급자에서 확인한 사용자 ID
     * @return 서명 토큰
     */
    public String mint(String tenantId, String provider, String providerUserId) {
        if (derivedKey == null) {
            throw new IllegalStateException("가입 토큰 서명 키를 사용할 수 없습니다.");
        }
        if (!StringUtils.hasText(tenantId) || !StringUtils.hasText(provider) || !StringUtils.hasText(providerUserId)) {
            throw new IllegalStateException("가입 토큰 필수 값이 없습니다.");
        }
        String payload = b64(tenantId) + SEP + b64(provider) + SEP + b64(providerUserId) + SEP
                + UUID.randomUUID() + SEP + clock.instant().getEpochSecond();
        return payload + SEP + sign(payload);
    }

    /**
     * 토큰을 검증한다. 서명·형식·만료 중 하나라도 실패하면 null.
     *
     * @param token 헤더 값
     * @return 검증된 내용 또는 null
     */
    public Claims verify(String token) {
        if (derivedKey == null || !StringUtils.hasText(token)) {
            return null;
        }
        String[] p = token.trim().split("\\.", -1);
        if (p.length != SEGMENT_COUNT) {
            return null;
        }
        for (String part : p) {
            if (part.isEmpty()) {
                return null;
            }
        }
        String payload = p[0] + SEP + p[1] + SEP + p[2] + SEP + p[3] + SEP + p[4];
        if (!MessageDigest.isEqual(sign(payload).getBytes(StandardCharsets.US_ASCII),
                p[5].getBytes(StandardCharsets.US_ASCII))) {
            return null;
        }
        long issuedAt;
        try {
            issuedAt = Long.parseLong(p[4]);
        } catch (NumberFormatException e) {
            return null;
        }
        long now = clock.instant().getEpochSecond();
        if (issuedAt > now + CLOCK_SKEW_SECONDS || now - issuedAt > OAuthStateSigner.STATE_TTL_SECONDS) {
            return null;
        }
        try {
            String tenantId = unb64(p[0]);
            String provider = unb64(p[1]);
            String providerUserId = unb64(p[2]);
            if (tenantId.isEmpty() || provider.isEmpty() || providerUserId.isEmpty()) {
                return null;
            }
            return new Claims(tenantId, provider, providerUserId, p[3],
                    issuedAt + OAuthStateSigner.STATE_TTL_SECONDS + CLOCK_SKEW_SECONDS);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String b64(String v) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(v.getBytes(StandardCharsets.UTF_8));
    }

    private static String unb64(String v) {
        return new String(Base64.getUrlDecoder().decode(v), StandardCharsets.UTF_8).trim();
    }

    private String sign(String payload) {
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(hmac(derivedKey, payload.getBytes(StandardCharsets.UTF_8)));
    }

    private static byte[] hmac(byte[] key, byte[] message) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(key, HMAC_ALGORITHM));
            return mac.doFinal(message);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC 계산 실패", e);
        }
    }
}
