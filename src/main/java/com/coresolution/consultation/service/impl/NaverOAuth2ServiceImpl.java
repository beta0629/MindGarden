package com.coresolution.consultation.service.impl;

import java.util.Map;
import com.coresolution.consultation.dto.SocialUserInfo;
import com.coresolution.consultation.entity.auth.OAuthProvider;
import com.coresolution.consultation.repository.ClientRepository;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.repository.UserSocialAccountRepository;
import com.coresolution.consultation.service.JwtService;
import com.coresolution.consultation.service.UserService;
import com.coresolution.consultation.util.PersonalDataEncryptionUtil;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.core.security.PasswordService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;
import org.springframework.util.StringUtils;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;

/**
 * 네이버 OAuth2 서비스 구현체
 * 통합 OAuth2 아키텍처를 사용하여 구현
 * 
 * @author MindGarden
 * @version 1.0.0
 * @since 2024-12-19
 */
@Slf4j
@Service
public class NaverOAuth2ServiceImpl extends AbstractOAuth2Service {

    private final RestTemplate restTemplate;

    /** 웹 OAuth 자격 증명 해석(테넌트 행 → 플랫폼 기본 행 → env 폴백). */
    private final com.coresolution.core.service.social.SocialOAuthCredentialResolver credentialResolver;

    @Value("${spring.security.oauth2.client.registration.naver.client-id:${NAVER_CLIENT_ID:dummy}}")
    private String clientId;

    @Value("${spring.security.oauth2.client.registration.naver.client-secret:${NAVER_CLIENT_SECRET:dummy}}")
    private String clientSecret;

    @Value("${spring.security.oauth2.client.registration.naver.redirect-uri:${NAVER_REDIRECT_URI:}}")
    private String redirectUri;
    
    public NaverOAuth2ServiceImpl(
            RestTemplate restTemplate,
            UserRepository userRepository,
            ClientRepository clientRepository,
            UserSocialAccountRepository userSocialAccountRepository,
            JwtService jwtService,
            com.coresolution.consultation.service.DynamicPermissionService dynamicPermissionService,
            PersonalDataEncryptionUtil encryptionUtil,
            PasswordService passwordService,
            UserService userService,
            com.coresolution.core.service.social.SocialOAuthCredentialResolver credentialResolver) {
        super(userRepository, clientRepository, userSocialAccountRepository, jwtService,
            dynamicPermissionService, encryptionUtil, passwordService, userService);
        this.restTemplate = restTemplate;
        this.credentialResolver = credentialResolver;
    }
    
    @PostConstruct
    public void init() {
        // 의존성 주입 완료 후 로깅으로 값 확인
        // 비밀값은 일부·길이도 로그에 남기지 않는다(설정 여부만).
        log.info("네이버 OAuth2 설정 로드: clientIdConfigured={}, clientSecretConfigured={}, redirectUri={}",
                StringUtils.hasText(clientId),
                StringUtils.hasText(clientSecret),
                redirectUri);
    }

    /**
     * 웹 OAuth(authorize·토큰 교환)에 쓸 자격 증명. 테넌트 행 → 플랫폼 기본 행 → env 폴백(전환기) 순.
     * 네이티브 SDK 경로는 단일 플랫폼 앱 키만 쓰므로 이 메서드를 쓰지 않는다.
     *
     * @param tenantId 서명 state·Host 로 확정된 테넌트(없으면 플랫폼 기본·env)
     * @return 자격 증명
     * @throws IllegalStateException 어느 단계에도 없거나 복호화 실패(fail-closed)
     */
    public com.coresolution.core.service.social.SocialOAuthClientCredential resolveWebCredential(String tenantId) {
        return credentialResolver.resolveWeb(tenantId,
                com.coresolution.core.domain.social.SocialOAuthProvider.NAVER, clientId, clientSecret)
                .orElseThrow(() -> new IllegalStateException("네이버 OAuth 자격 증명을 찾을 수 없습니다."));
    }

    @Override
    public String getProviderName() {
        return "NAVER";
    }

    /**
     * Naver OAuth 콜백 후 휴대폰 OTP 매칭을 강제한다.
     *
     * <p>2026-06-09 검수 거부 대응 (docs/project-management/2026-06-08/NAVER_LOGIN_REVIEW_REJECTION_RESPONSE_2026_06_05.md):
     * 네이버 휴대폰 scope 미사용 + 사용자 입력 + SMS OTP 본인 검증 정책. 콜백 분기 통합은 Phase 3C 에서 수행.</p>
     */
    @Override
    public boolean requiresPhoneOtp(OAuthProvider oauthProvider, SocialUserInfo socialUserInfo) {
        return true;
    }

    @Override
    public SocialUserInfo getUserInfo(String accessToken) {
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setBearerAuth(accessToken);
            
            HttpEntity<String> entity = new HttpEntity<>(headers);
            
            ResponseEntity<Map> response = restTemplate.exchange(
                "https://openapi.naver.com/v1/nid/me",
                HttpMethod.GET,
                entity,
                Map.class
            );
            
            Map<String, Object> userInfo = response.getBody();
            
            if (userInfo == null) {
                throw new RuntimeException("네이버 사용자 정보를 가져올 수 없습니다.");
            }
            
            return convertToSocialUserInfo(userInfo);
                
        } catch (Exception e) {
            log.error("네이버 사용자 정보 조회 실패", e);
            throw new RuntimeException("네이버 사용자 정보를 가져올 수 없습니다.", e);
        }
    }
    
    @Override
    protected SocialUserInfo convertToSocialUserInfo(Map<String, Object> rawUserInfo) {
        Map<String, Object> response = (Map<String, Object>) rawUserInfo.get("response");
        
        // 2026-06-09 (docs/project-management/2026-06-08/NAVER_LOGIN_REVIEW_REJECTION_RESPONSE_2026_06_05.md,
        // docs/project-management/2026-06-09/OAUTH_PHONE_SSOT_OTP_UNIFICATION_HANDOFF.md):
        // 네이버 휴대폰 scope 미사용 정책으로 phone 매핑 제거. 휴대폰 본인 검증은
        // /api/v1/auth/oauth/phone/{send,verify} OTP 흐름으로 일원화한다.
        return SocialUserInfo.builder()
            .providerUserId((String) response.get("id"))
            .email((String) response.get("email"))
            .name((String) response.get("name"))
            .nickname((String) response.get("nickname"))
            .profileImageUrl((String) response.get("profile_image"))
            .gender((String) response.get("gender"))
            .birthday((String) response.get("birthday"))
            .ageRange((String) response.get("age"))
            .build();
    }

    @Override
    public String getAccessToken(String code) {
        return getAccessToken(code, redirectUri);
    }
    
    /**
     * 인증 코드로 액세스 토큰 획득 (redirectUri 지정 가능)
     * 
     * @param code 인증 코드
     * @param redirectUri 리다이렉트 URI (null이면 기본값 사용)
     * @return 액세스 토큰
     */
    public String getAccessToken(String code, String redirectUri) {
        String redirectUriToUse = (redirectUri != null && !redirectUri.isEmpty()) ? redirectUri : this.redirectUri;
        // 콜백 시점 TenantContextHolder 는 서명 state 로 복원된 테넌트다(authorize 와 같은 행을 쓴다).
        com.coresolution.core.service.social.SocialOAuthClientCredential credential =
                resolveWebCredential(com.coresolution.core.context.TenantContextHolder.getTenantId());
        
        try {
            HttpHeaders headers = new HttpHeaders();
            headers.set("Content-Type", "application/x-www-form-urlencoded");
            
            MultiValueMap<String, String> params = new LinkedMultiValueMap<>();
            params.add("grant_type", "authorization_code");
            params.add("client_id", credential.clientId());
            params.add("client_secret", credential.clientSecret());
            params.add("code", code);
            // 네이버 OAuth2 토큰 요청에는 state 파라미터가 필요 없음 (인증 요청 시에만 사용)
            params.add("redirect_uri", redirectUriToUse);
            
            // client_secret·인가 code·토큰은 일부·길이도 로그에 남기지 않는다.
            log.info("네이버 액세스 토큰 획득 시도: client_id={}, redirect_uri={}, codePresent={}",
                    credential.clientId(), redirectUriToUse, StringUtils.hasText(code));
            
            HttpEntity<MultiValueMap<String, String>> entity = new HttpEntity<>(params, headers);
            
            ResponseEntity<Map> response;
            try {
                response = restTemplate.exchange(
                    "https://nid.naver.com/oauth2.0/token",
                    HttpMethod.POST,
                    entity,
                    Map.class
                );
            } catch (org.springframework.web.client.HttpClientErrorException e) {
                log.error("⚠️ 네이버 토큰 요청 HTTP 에러: status={}, responseBody={}, redirect_uri={}", 
                        e.getStatusCode(), e.getResponseBodyAsString(), redirectUriToUse);
                throw new RuntimeException("네이버 액세스 토큰을 가져올 수 없습니다. HTTP 에러: " + e.getStatusCode() + " - " + e.getResponseBodyAsString(), e);
            } catch (org.springframework.web.client.RestClientException e) {
                log.error("⚠️ 네이버 토큰 요청 네트워크 에러: message={}, redirect_uri={}", 
                        e.getMessage(), redirectUriToUse, e);
                throw new RuntimeException("네이버 액세스 토큰을 가져올 수 없습니다. 네트워크 에러: " + e.getMessage(), e);
            }
            
            log.info("네이버 토큰 응답 상태: {}, redirect_uri={}", response.getStatusCode(), redirectUriToUse);
            
            // 응답 본문(access_token·refresh_token 포함)은 로그에 남기지 않는다.
            Map<String, Object> tokenInfo = response.getBody();
            
            if (tokenInfo == null) {
                log.error("네이버 토큰 응답이 null 입니다. status={}, headers={}", response.getStatusCode(), response.getHeaders());
                throw new RuntimeException("네이버 액세스 토큰을 가져올 수 없습니다.");
            }
            
            if (tokenInfo.containsKey("error")) {
                String error = (String) tokenInfo.getOrDefault("error", "");
                String errorDescription = (String) tokenInfo.getOrDefault("error_description", "");
                log.error("네이버 OAuth2 에러 응답: error={}, description={}, redirect_uri={}",
                        error, errorDescription, redirectUriToUse);
                throw new RuntimeException("네이버 액세스 토큰을 가져올 수 없습니다. (" + error + ": " + errorDescription + ")");
            }
            
            if (!tokenInfo.containsKey("access_token")) {
                log.error("네이버 토큰 응답에 access_token이 없습니다: keys={}", tokenInfo.keySet());
                throw new RuntimeException("네이버 액세스 토큰을 가져올 수 없습니다.");
            }
            
            return (String) tokenInfo.get("access_token");
            
        } catch (Exception e) {
            log.error("네이버 액세스 토큰 획득 실패", e);
            throw new RuntimeException("네이버 액세스 토큰을 가져올 수 없습니다.", e);
        }
    }
}
