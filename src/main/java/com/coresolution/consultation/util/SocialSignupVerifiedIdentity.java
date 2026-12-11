package com.coresolution.consultation.util;

import java.io.Serializable;
import jakarta.servlet.http.HttpSession;
import org.springframework.util.StringUtils;

/**
 * 소셜 간편 회원가입에서 서버가 직접 검증한 소셜 신원(provider + providerUserId)을 HTTP 세션에 묶어 둔다.
 *
 * <p>OAuth 콜백·네이티브 토큰 검증이 "신규 사용자(가입 필요)"로 끝났을 때만 기록하고,
 * {@code POST /api/v1/auth/social/signup} 은 요청 본문의 값이 이 기록과 같을 때만 통과시킨다.
 * 본문의 providerUserId 는 클라이언트가 조작할 수 있으므로 단독으로 신뢰하지 않는다.</p>
 *
 * <p>세션에는 provider·providerUserId 만 저장한다(토큰·이메일 등 다른 값은 저장하지 않는다).</p>
 *
 * @author MindGarden
 * @since 2026-12-12
 */
public final class SocialSignupVerifiedIdentity implements Serializable {

    private static final long serialVersionUID = 1L;

    /** 세션 속성 키. */
    public static final String SESSION_ATTR = "social_signup_verified_identity";

    private final String provider;
    private final String providerUserId;

    private SocialSignupVerifiedIdentity(String provider, String providerUserId) {
        this.provider = provider;
        this.providerUserId = providerUserId;
    }

    /**
     * 서버 검증을 마친 신원을 세션에 기록한다. provider 또는 providerUserId 가 비어 있으면 기록하지 않고 기존 기록을 지운다.
     *
     * @param session HTTP 세션(null 이면 무시)
     * @param provider 소셜 제공자(KAKAO 등)
     * @param providerUserId 서버 검증 결과로 얻은 제공자 사용자 ID
     */
    public static void remember(HttpSession session, String provider, String providerUserId) {
        if (session == null) {
            return;
        }
        if (!StringUtils.hasText(provider) || !StringUtils.hasText(providerUserId)) {
            session.removeAttribute(SESSION_ATTR);
            return;
        }
        session.setAttribute(SESSION_ATTR,
                new SocialSignupVerifiedIdentity(normalizeProvider(provider), providerUserId.trim()));
    }

    /**
     * 요청 본문의 신원이 세션에 기록된 서버 검증 신원과 일치하는지 확인한다.
     *
     * @param session HTTP 세션
     * @param provider 요청 본문 provider
     * @param providerUserId 요청 본문 providerUserId
     * @return 기록이 있고 provider·providerUserId 가 모두 일치하면 true (기록이 없거나 값이 비어 있으면 false)
     */
    public static boolean matches(HttpSession session, String provider, String providerUserId) {
        if (session == null || !StringUtils.hasText(provider) || !StringUtils.hasText(providerUserId)) {
            return false;
        }
        Object stored = session.getAttribute(SESSION_ATTR);
        if (!(stored instanceof SocialSignupVerifiedIdentity verified)) {
            return false;
        }
        return verified.provider.equals(normalizeProvider(provider))
                && verified.providerUserId.equals(providerUserId.trim());
    }

    /**
     * 가입 완료 후 기록을 제거한다.
     *
     * @param session HTTP 세션(null 이면 무시)
     */
    public static void clear(HttpSession session) {
        if (session != null) {
            session.removeAttribute(SESSION_ATTR);
        }
    }

    private static String normalizeProvider(String provider) {
        return provider.trim().toUpperCase(java.util.Locale.ROOT);
    }
}
