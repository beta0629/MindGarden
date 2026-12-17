package com.coresolution.consultation.util;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;

/**
 * 서버 검증 소셜 신원 세션 바인딩 — 일치만 통과, 위조·누락은 거부.
 *
 * @author MindGarden
 * @since 2026-12-12
 */
@DisplayName("SocialSignupVerifiedIdentity")
class SocialSignupVerifiedIdentityTest {

    @Test
    @DisplayName("기록한 provider·providerUserId 와 같으면 통과(provider 대소문자 무관)")
    void matching_passes() {
        MockHttpSession session = new MockHttpSession();
        SocialSignupVerifiedIdentity.remember(session, "KAKAO", "1001");

        assertThat(SocialSignupVerifiedIdentity.matches(session, "KAKAO", "1001")).isTrue();
        assertThat(SocialSignupVerifiedIdentity.matches(session, "kakao", " 1001 ")).isTrue();
    }

    @Test
    @DisplayName("providerUserId 위조·provider 불일치는 거부")
    void forgedOrMismatched_rejected() {
        MockHttpSession session = new MockHttpSession();
        SocialSignupVerifiedIdentity.remember(session, "KAKAO", "1001");

        assertThat(SocialSignupVerifiedIdentity.matches(session, "KAKAO", "9999")).isFalse();
        assertThat(SocialSignupVerifiedIdentity.matches(session, "NAVER", "1001")).isFalse();
    }

    @Test
    @DisplayName("검증 기록이 없거나 요청 값이 비어 있으면 거부")
    void missingIdentity_rejected() {
        MockHttpSession session = new MockHttpSession();

        assertThat(SocialSignupVerifiedIdentity.matches(session, "KAKAO", "1001")).isFalse();
        assertThat(SocialSignupVerifiedIdentity.matches(null, "KAKAO", "1001")).isFalse();

        SocialSignupVerifiedIdentity.remember(session, "KAKAO", "1001");
        assertThat(SocialSignupVerifiedIdentity.matches(session, "KAKAO", null)).isFalse();
        assertThat(SocialSignupVerifiedIdentity.matches(session, "KAKAO", " ")).isFalse();
        assertThat(SocialSignupVerifiedIdentity.matches(session, null, "1001")).isFalse();
    }

    @Test
    @DisplayName("빈 값으로 remember 하면 기존 기록도 지운다 / clear 후에는 거부")
    void blankRemember_andClear_dropIdentity() {
        MockHttpSession session = new MockHttpSession();
        SocialSignupVerifiedIdentity.remember(session, "KAKAO", "1001");
        SocialSignupVerifiedIdentity.remember(session, "KAKAO", "");
        assertThat(SocialSignupVerifiedIdentity.matches(session, "KAKAO", "1001")).isFalse();

        SocialSignupVerifiedIdentity.remember(session, "KAKAO", "1001");
        SocialSignupVerifiedIdentity.clear(session);
        assertThat(SocialSignupVerifiedIdentity.matches(session, "KAKAO", "1001")).isFalse();
    }
}
