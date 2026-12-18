package com.coresolution.core.constant;

/**
 * 소셜 로그인 자체 키 센터용 안내 문구(SSOT).
 *
 * @author CoreSolution
 * @since 2026-12-12
 */
public final class SocialOAuthSetupMessages {

    /** 카카오 콘솔 안내. %s=콜백 URL */
    public static final String KAKAO_SETUP_GUIDE =
            "카카오 디벨로퍼스 > 내 애플리케이션 > 카카오 로그인 > Redirect URI 에 다음 주소를 등록하세요: %s "
                    + "(Client Secret 사용 ON, 값은 운영팀에 전달하면 암호화 저장됩니다)";

    /** 네이버 콘솔 안내. %s=콜백 URL */
    public static final String NAVER_SETUP_GUIDE =
            "네이버 개발자센터 > 내 애플리케이션 > API 설정 > 서비스 URL·Callback URL 에 다음 주소를 등록하세요: %s "
                    + "(Client Secret 은 운영팀에 전달하면 암호화 저장됩니다)";

    /** 테넌트 컨텍스트 없음. */
    public static final String MSG_TENANT_CONTEXT_MISSING = "테넌트 컨텍스트가 없습니다.";

    /** 지원하지 않는 공급자 경로값. */
    public static final String MSG_UNSUPPORTED_PROVIDER = "지원하지 않는 소셜 로그인 공급자입니다.";

    private SocialOAuthSetupMessages() {
    }
}
