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
 * OAuth2 authorize → callback 사이 state 에 실은 tenantId 를 HMAC 으로 서명·검증한다.
 *
 * <p>형식: {@code base64url(tenantId).nonce.issuedAtEpochSeconds.base64url(HMAC-SHA256)}.
 * 서명 키는 새 Secret 없이 기존 {@code jwt.secret} 에서 용도 라벨로 파생한 별도 키를 쓴다(JWT 서명 키를 그대로 재사용하지 않음).
 * 키가 없으면 발급은 실패하고 검증은 항상 INVALID(fail-closed)다.</p>
 *
 * @author MindGarden
 * @since 2026-12-11
 */
@Component
public class OAuthStateSigner {

    /** 파생 키 용도 라벨(도메인 분리). */
    static final String KEY_DERIVATION_LABEL = "clinic-os.oauth2-state.v1";

    /** state 유효 시간(초). authorize 이후 콜백까지 허용 시간. */
    public static final long STATE_TTL_SECONDS = 900L;

    /** 시계 오차 허용(초). */
    static final long CLOCK_SKEW_SECONDS = 60L;

    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final String SEGMENT_SEPARATOR = ".";
    private static final String SEGMENT_SPLIT_REGEX = "\\.";
    private static final int SIGNED_SEGMENT_COUNT = 4;

    /** 검증 결과 상태. */
    public enum Status {
        /** tenant 구간이 없는 단순 nonce state(테넌트 정보 없음). */
        NO_TENANT_SEGMENT,
        /** 서명·만료 검증 통과. */
        VALID,
        /** tenant 구간이 있으나 형식·서명·만료 검증 실패(위변조·구형식 포함). */
        INVALID
    }

    /**
     * 검증 결과.
     *
     * @param status   상태
     * @param tenantId VALID 일 때만 값, 그 외 null
     * @param nonce    nonce 구간(NO_TENANT_SEGMENT 는 state 전체), INVALID 는 null
     */
    public record Verification(Status status, String tenantId, String nonce) {
    }

    private final byte[] derivedKey;
    private final Clock clock;

    @Autowired
    public OAuthStateSigner(@Value("${jwt.secret:}") String jwtSecret) {
        this(jwtSecret, Clock.systemUTC());
    }

    OAuthStateSigner(String jwtSecret, Clock clock) {
        this.derivedKey = StringUtils.hasText(jwtSecret)
                ? hmac(jwtSecret.getBytes(StandardCharsets.UTF_8),
                        KEY_DERIVATION_LABEL.getBytes(StandardCharsets.UTF_8))
                : null;
        this.clock = clock;
    }

    /**
     * tenantId 를 담은 서명 state 를 발급한다.
     *
     * @param tenantId 서버가 확정한 테넌트 ID
     * @return 서명된 state
     * @throws IllegalStateException 서명 키가 없거나 tenantId 가 비었을 때
     */
    public String mint(String tenantId) {
        if (derivedKey == null) {
            throw new IllegalStateException("OAuth state 서명 키를 사용할 수 없습니다.");
        }
        if (!StringUtils.hasText(tenantId)) {
            throw new IllegalStateException("OAuth state 에 넣을 tenantId 가 없습니다.");
        }
        String tenantSegment = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(tenantId.getBytes(StandardCharsets.UTF_8));
        String payload = tenantSegment + SEGMENT_SEPARATOR + UUID.randomUUID()
                + SEGMENT_SEPARATOR + clock.instant().getEpochSecond();
        return payload + SEGMENT_SEPARATOR + sign(payload);
    }

    /**
     * state 를 검증한다. tenant 구간(첫 '.')이 있으면 반드시 서명·만료가 맞아야 VALID.
     *
     * @param state 콜백 state(trim 된 값)
     * @return 검증 결과(null/빈 값은 NO_TENANT_SEGMENT + nonce null)
     */
    public Verification verify(String state) {
        if (!StringUtils.hasText(state)) {
            return new Verification(Status.NO_TENANT_SEGMENT, null, null);
        }
        if (!state.contains(SEGMENT_SEPARATOR)) {
            return new Verification(Status.NO_TENANT_SEGMENT, null, state);
        }
        String[] parts = state.split(SEGMENT_SPLIT_REGEX, -1);
        if (derivedKey == null || parts.length != SIGNED_SEGMENT_COUNT) {
            return invalid();
        }
        for (String part : parts) {
            if (part.isEmpty()) {
                return invalid();
            }
        }
        String payload = parts[0] + SEGMENT_SEPARATOR + parts[1] + SEGMENT_SEPARATOR + parts[2];
        byte[] expected = sign(payload).getBytes(StandardCharsets.US_ASCII);
        byte[] actual = parts[3].getBytes(StandardCharsets.US_ASCII);
        if (!MessageDigest.isEqual(expected, actual)) {
            return invalid();
        }
        long issuedAt;
        try {
            issuedAt = Long.parseLong(parts[2]);
        } catch (NumberFormatException e) {
            return invalid();
        }
        long now = clock.instant().getEpochSecond();
        if (issuedAt > now + CLOCK_SKEW_SECONDS || now - issuedAt > STATE_TTL_SECONDS) {
            return invalid();
        }
        String tenantId;
        try {
            tenantId = new String(Base64.getUrlDecoder().decode(parts[0]), StandardCharsets.UTF_8).trim();
        } catch (IllegalArgumentException e) {
            return invalid();
        }
        if (tenantId.isEmpty()) {
            return invalid();
        }
        return new Verification(Status.VALID, tenantId, parts[1]);
    }

    private static Verification invalid() {
        return new Verification(Status.INVALID, null, null);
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
