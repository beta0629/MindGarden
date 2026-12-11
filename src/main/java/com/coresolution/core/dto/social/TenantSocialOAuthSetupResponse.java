package com.coresolution.core.dto.social;

import com.coresolution.core.domain.social.SocialOAuthProvider;
import java.util.List;

/**
 * 테넌트 관리자용 소셜 로그인 설정 안내(읽기 전용). 자체 키를 쓰는 센터가 공급자 콘솔에 등록할 콜백 URL 과
 * 현재 적용 출처·hasSecret 만 담는다.
 *
 * @author CoreSolution
 * @since 2026-12-12
 */
public record TenantSocialOAuthSetupResponse(List<ProviderSetup> providers) {

    /**
     * 공급자별 안내.
     *
     * @param provider         공급자
     * @param callbackUrl      공급자 콘솔에 등록할 Redirect URI
     * @param ownKeyConfigured 이 테넌트 전용 행이 있는지
     * @param hasSecret        전용 행에 secret 암호문이 있는지
     * @param enabled          전용 행 enabled
     * @param setupGuide       등록 안내 문구
     */
    public record ProviderSetup(SocialOAuthProvider provider, String callbackUrl, boolean ownKeyConfigured,
            boolean hasSecret, boolean enabled, String setupGuide) {
    }
}
