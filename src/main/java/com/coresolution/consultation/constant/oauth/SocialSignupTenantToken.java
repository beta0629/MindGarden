package com.coresolution.consultation.constant.oauth;

/**
 * 공용 모바일 앱(공용 호스트, 서브도메인 없음)의 소셜 가입 테넌트 전달 계약.
 *
 * <p>네이티브 {@code POST /api/v1/auth/social-login} 이 가입 필요 응답에 서버가 확정한 테넌트를
 * {@code OAuthStateSigner} 로 서명한 토큰({@link #RESPONSE_KEY})을 담고, 앱은 가입 요청 헤더 {@link #HEADER}
 * 로 그대로 돌려준다. 서명·만료 검증을 통과한 토큰만 가입 테넌트로 쓴다(무서명·위변조·만료·Host 테넌트와 불일치 거부).</p>
 *
 * @author CoreSolution
 * @since 2026-12-12
 */
public final class SocialSignupTenantToken {

    /** 가입 요청 헤더. */
    public static final String HEADER = "X-Social-Signup-Tenant-Token";

    /** social-login 가입 필요 응답 키. */
    public static final String RESPONSE_KEY = "signupTenantToken";

    /** 토큰 검증 실패 안내. */
    public static final String MSG_TOKEN_REJECTED =
            "가입 정보가 만료되었거나 올바르지 않습니다. 소셜 로그인부터 다시 시도해 주세요.";

    private SocialSignupTenantToken() {
    }
}
