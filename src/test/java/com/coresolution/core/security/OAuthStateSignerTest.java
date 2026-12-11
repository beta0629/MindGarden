package com.coresolution.core.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link OAuthStateSigner} 서명·검증·만료·fail-closed.
 *
 * @author MindGarden
 * @since 2026-12-11
 */
@DisplayName("OAuthStateSigner")
class OAuthStateSignerTest {

    private static final String SECRET = "unit-test-jwt-secret-for-oauth-state-minimum-32-chars";
    private static final Instant T0 = Instant.parse("2026-12-11T00:00:00Z");

    private static OAuthStateSigner at(Instant now) {
        return new OAuthStateSigner(SECRET, Clock.fixed(now, ZoneOffset.UTC));
    }

    @Test
    @DisplayName("발급 직후 VALID, tenantId 복원")
    void mintThenVerify_valid() {
        OAuthStateSigner signer = at(T0);
        OAuthStateSigner.Verification v = signer.verify(signer.mint("tenant-1"));
        assertThat(v.status()).isEqualTo(OAuthStateSigner.Status.VALID);
        assertThat(v.tenantId()).isEqualTo("tenant-1");
        assertThat(v.nonce()).isNotBlank();
    }

    @Test
    @DisplayName("TTL 초과 state 는 INVALID")
    void expired_invalid() {
        String state = at(T0).mint("tenant-1");
        OAuthStateSigner later = at(T0.plusSeconds(OAuthStateSigner.STATE_TTL_SECONDS + 1));
        assertThat(later.verify(state).status()).isEqualTo(OAuthStateSigner.Status.INVALID);
    }

    @Test
    @DisplayName("TTL 이내 state 는 VALID")
    void withinTtl_valid() {
        String state = at(T0).mint("tenant-1");
        OAuthStateSigner later = at(T0.plusSeconds(OAuthStateSigner.STATE_TTL_SECONDS - 1));
        assertThat(later.verify(state).status()).isEqualTo(OAuthStateSigner.Status.VALID);
    }

    @Test
    @DisplayName("서명·nonce·발급시각 어느 구간이라도 바꾸면 INVALID")
    void tamperedSegments_invalid() {
        OAuthStateSigner signer = at(T0);
        String[] p = signer.mint("tenant-1").split("\\.");
        assertThat(signer.verify(p[0] + "." + p[1] + "x." + p[2] + "." + p[3]).status())
                .isEqualTo(OAuthStateSigner.Status.INVALID);
        assertThat(signer.verify(p[0] + "." + p[1] + "." + (Long.parseLong(p[2]) + 1) + "." + p[3]).status())
                .isEqualTo(OAuthStateSigner.Status.INVALID);
        assertThat(signer.verify(p[0] + "." + p[1] + "." + p[2] + ".AAAA").status())
                .isEqualTo(OAuthStateSigner.Status.INVALID);
        assertThat(signer.verify(p[0] + "." + p[1]).status())
                .isEqualTo(OAuthStateSigner.Status.INVALID);
    }

    @Test
    @DisplayName("단일 nonce state 는 NO_TENANT_SEGMENT")
    void plainNonce_noTenantSegment() {
        OAuthStateSigner.Verification v = at(T0).verify("plain-nonce-value");
        assertThat(v.status()).isEqualTo(OAuthStateSigner.Status.NO_TENANT_SEGMENT);
        assertThat(v.tenantId()).isNull();
        assertThat(v.nonce()).isEqualTo("plain-nonce-value");
    }

    @Test
    @DisplayName("키 없음(jwt.secret 미설정): 발급 실패, 검증 INVALID (fail-closed)")
    void noKey_failClosed() {
        OAuthStateSigner noKey = new OAuthStateSigner("", Clock.fixed(T0, ZoneOffset.UTC));
        assertThatThrownBy(() -> noKey.mint("tenant-1")).isInstanceOf(IllegalStateException.class);
        String valid = at(T0).mint("tenant-1");
        assertThat(noKey.verify(valid).status()).isEqualTo(OAuthStateSigner.Status.INVALID);
    }
}
