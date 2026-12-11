package com.coresolution.core.controller.social;

import com.coresolution.consultation.security.PermissionExpressionConstants;
import com.coresolution.consultation.util.OAuth2DomainUtil;
import com.coresolution.core.constant.SocialOAuthSetupMessages;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.core.controller.BaseApiController;
import com.coresolution.core.domain.social.SocialOAuthProvider;
import com.coresolution.core.dto.social.SocialOAuthConfigResponse;
import com.coresolution.core.dto.social.TenantSocialOAuthSetupResponse;
import com.coresolution.core.service.social.TenantSocialOAuthConfigService;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 어드민(현재 테넌트) — 소셜 로그인 자체 키 등록 안내(읽기 전용). 콜백 URL·hasSecret 만 내려주며 쓰기는 OPS 전용이다.
 *
 * @author CoreSolution
 * @since 2026-12-12
 */
@RestController
@RequestMapping("/api/v1/admin/social-oauth-settings")
@RequiredArgsConstructor
@PreAuthorize(PermissionExpressionConstants.HAS_SYSTEM_CONFIGURATION)
public class AdminSocialOAuthSetupController extends BaseApiController {

    private static final String HEADER_FORWARDED_PROTO = "X-Forwarded-Proto";
    private static final String HEADER_FORWARDED_HOST = "X-Forwarded-Host";
    private static final String HEADER_HOST = "Host";
    private static final String SCHEME_SEPARATOR = "://";
    private static final String PORT_SEPARATOR = ":";

    private final TenantSocialOAuthConfigService configService;
    private final OAuth2DomainUtil oauth2DomainUtil;

    @Value("${spring.security.oauth2.client.registration.kakao.redirect-uri:${KAKAO_REDIRECT_URI:}}")
    private String kakaoRedirectUri;

    @Value("${spring.security.oauth2.client.registration.naver.redirect-uri:${NAVER_REDIRECT_URI:}}")
    private String naverRedirectUri;

    @Value("${spring.security.oauth2.client.callback.kakao-path:/api/auth/kakao/callback}")
    private String kakaoCallbackPath;

    @Value("${spring.security.oauth2.client.callback.naver-path:/api/auth/naver/callback}")
    private String naverCallbackPath;

    @GetMapping
    public ResponseEntity<?> getSetup(HttpServletRequest request) {
        String tenantId = TenantContextHolder.getTenantId();
        if (!StringUtils.hasText(tenantId)) {
            return badRequest(SocialOAuthSetupMessages.MSG_TENANT_CONTEXT_MISSING, "TENANT_CONTEXT_MISSING");
        }
        List<TenantSocialOAuthSetupResponse.ProviderSetup> providers = new ArrayList<>();
        providers.add(setup(tenantId, SocialOAuthProvider.KAKAO,
                callbackUrl(request, kakaoRedirectUri, kakaoCallbackPath), SocialOAuthSetupMessages.KAKAO_SETUP_GUIDE));
        providers.add(setup(tenantId, SocialOAuthProvider.NAVER,
                callbackUrl(request, naverRedirectUri, naverCallbackPath), SocialOAuthSetupMessages.NAVER_SETUP_GUIDE));
        return success(new TenantSocialOAuthSetupResponse(providers));
    }

    private TenantSocialOAuthSetupResponse.ProviderSetup setup(String tenantId, SocialOAuthProvider provider,
            String callbackUrl, String guideFormat) {
        Optional<SocialOAuthConfigResponse> row = configService.findForTenant(tenantId, provider);
        return new TenantSocialOAuthSetupResponse.ProviderSetup(provider, callbackUrl, row.isPresent(),
                row.map(SocialOAuthConfigResponse::hasSecret).orElse(false),
                row.map(SocialOAuthConfigResponse::enabled).orElse(false),
                String.format(guideFormat, callbackUrl));
    }

    /** OAuth2Controller 와 같은 규칙: 설정된 redirect-uri 우선, 없으면 요청 호스트를 apex 로 변환한 콜백 경로. */
    private String callbackUrl(HttpServletRequest request, String configured, String path) {
        if (StringUtils.hasText(configured)) {
            return configured.trim();
        }
        String scheme = request.getHeader(HEADER_FORWARDED_PROTO);
        if (!StringUtils.hasText(scheme)) {
            scheme = request.getScheme();
        }
        String host = request.getHeader(HEADER_FORWARDED_HOST);
        if (!StringUtils.hasText(host)) {
            host = request.getHeader(HEADER_HOST);
        }
        if (!StringUtils.hasText(host)) {
            host = request.getServerName();
        }
        String hostWithoutPort = host.split(PORT_SEPARATOR)[0];
        return scheme + SCHEME_SEPARATOR + oauth2DomainUtil.convertToMainDomain(hostWithoutPort) + path;
    }
}
