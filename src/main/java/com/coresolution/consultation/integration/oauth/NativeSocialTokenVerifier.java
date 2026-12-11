package com.coresolution.consultation.integration.oauth;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import lombok.extern.slf4j.Slf4j;

/**
 * 네이티브 SDK 가 넘긴 소셜 토큰이 우리 앱(클라이언트)에 발급된 것인지 공급자에 확인한다.
 *
 * <ul>
 *   <li>Kakao: {@code /v1/user/access_token_info} 의 {@code app_id} 가 허용 목록에 있어야 한다.</li>
 *   <li>Google: {@code tokeninfo} 의 {@code aud}(access token 은 {@code aud}/{@code azp}) 가 허용 client id 여야 한다.</li>
 * </ul>
 * 범위 밖(의도된 현재 상태):
 * <ul>
 *   <li>Naver: 공급자에 토큰 발급 앱(소유권)을 확인하는 API 가 없어 앱 소유권은 검증하지 않는다.</li>
 *   <li>Google: aud 를 서버 {@code GOOGLE_CLIENT_ID}(+선택 추가 audience)와만 대조한다.
 *       앱 {@code webClientId} 가 서버 {@code GOOGLE_CLIENT_ID} 와 같다고 가정한다.</li>
 *   <li>Apple: 이 클래스·{@code /social-login} 을 거치지 않는다(400). 전용 Apple 라우트에서만 처리한다.</li>
 * </ul>
 * 허용 값은 기존 설정(Google client id) 과 선택 설정(추가 audience·Kakao app id) 에서만 읽는다. 하드코딩 없음.
 *
 * @author MindGarden
 * @since 2026-12-11
 */
@Slf4j
@Component
public class NativeSocialTokenVerifier {

    static final String KAKAO_ACCESS_TOKEN_INFO_URL = "https://kapi.kakao.com/v1/user/access_token_info";
    static final String GOOGLE_TOKENINFO_URL = "https://oauth2.googleapis.com/tokeninfo";

    private static final String PARAM_ID_TOKEN = "id_token";
    private static final String PARAM_ACCESS_TOKEN = "access_token";
    private static final String CLAIM_AUD = "aud";
    private static final String CLAIM_AZP = "azp";
    private static final String CLAIM_SUB = "sub";
    private static final String KAKAO_APP_ID = "app_id";
    private static final String KAKAO_USER_ID = "id";
    private static final String LIST_SEPARATOR = ",";

    private final RestTemplate restTemplate;
    private final Set<String> googleAllowedAudiences;
    private final Set<String> kakaoAllowedAppIds;

    public NativeSocialTokenVerifier(
            RestTemplate restTemplate,
            @Value("${spring.security.oauth2.client.registration.google.client-id:${GOOGLE_CLIENT_ID:}}")
            String googleClientId,
            @Value("${oauth2.native.google.additional-audiences:${GOOGLE_NATIVE_ADDITIONAL_AUDIENCES:}}")
            String googleAdditionalAudiences,
            @Value("${oauth2.native.kakao.allowed-app-ids:${KAKAO_NATIVE_ALLOWED_APP_IDS:}}")
            String kakaoAllowedAppIds) {
        this.restTemplate = restTemplate;
        Set<String> google = new LinkedHashSet<>(parseList(googleAdditionalAudiences));
        if (StringUtils.hasText(googleClientId)) {
            google.add(googleClientId.trim());
        }
        this.googleAllowedAudiences = Collections.unmodifiableSet(google);
        this.kakaoAllowedAppIds = Collections.unmodifiableSet(parseList(kakaoAllowedAppIds));
    }

    /**
     * Kakao access token 이 허용된 앱에서 발급됐는지 검증한다.
     * 허용 app id 설정이 비어 있으면 앱 검증은 건너뛰고(WARN) 토큰 유효성만 확인한다 — 운영 설정 추가 전 단계.
     *
     * @param accessToken Kakao access token
     * @return Kakao 회원번호(id)
     * @throws NativeSocialTokenRejectedException 토큰 무효·앱 불일치
     */
    public String verifyKakaoAccessToken(String accessToken) {
        Map<String, Object> info = getJson(KAKAO_ACCESS_TOKEN_INFO_URL, accessToken);
        Object userId = info.get(KAKAO_USER_ID);
        if (userId == null) {
            throw new NativeSocialTokenRejectedException("KAKAO", "token_info_missing_id");
        }
        Object appId = info.get(KAKAO_APP_ID);
        if (kakaoAllowedAppIds.isEmpty()) {
            log.warn("Kakao 네이티브 토큰 app_id 검증 미설정(KAKAO_NATIVE_ALLOWED_APP_IDS 비어 있음) — 토큰 유효성만 확인");
        } else if (appId == null || !kakaoAllowedAppIds.contains(String.valueOf(appId))) {
            throw new NativeSocialTokenRejectedException("KAKAO", "app_id_mismatch");
        }
        return String.valueOf(userId);
    }

    /**
     * Google ID token 을 공급자에서 검증하고 aud 가 허용 client id 인지 확인한다.
     *
     * @param idToken Google ID token
     * @return 검증된 claims
     * @throws NativeSocialTokenRejectedException 무효·aud 불일치·허용 목록 미설정
     */
    public Map<String, Object> verifyGoogleIdToken(String idToken) {
        Map<String, Object> claims = getTokenInfo(PARAM_ID_TOKEN, idToken);
        requireGoogleAudience(claims.get(CLAIM_AUD));
        requireSub(claims);
        return claims;
    }

    /**
     * Google access token 이 허용 client id 에 발급됐는지 확인한다.
     *
     * @param accessToken Google access token
     * @return 토큰 주체(sub)
     * @throws NativeSocialTokenRejectedException 무효·aud 불일치·허용 목록 미설정
     */
    public String verifyGoogleAccessToken(String accessToken) {
        Map<String, Object> info = getTokenInfo(PARAM_ACCESS_TOKEN, accessToken);
        Object aud = info.get(CLAIM_AUD) != null ? info.get(CLAIM_AUD) : info.get(CLAIM_AZP);
        requireGoogleAudience(aud);
        return requireSub(info);
    }

    private void requireGoogleAudience(Object aud) {
        if (googleAllowedAudiences.isEmpty()) {
            throw new NativeSocialTokenRejectedException("GOOGLE", "allowed_audience_not_configured");
        }
        if (aud == null || !googleAllowedAudiences.contains(String.valueOf(aud))) {
            throw new NativeSocialTokenRejectedException("GOOGLE", "aud_mismatch");
        }
    }

    private static String requireSub(Map<String, Object> claims) {
        Object sub = claims.get(CLAIM_SUB);
        if (sub == null || !StringUtils.hasText(String.valueOf(sub))) {
            throw new NativeSocialTokenRejectedException("GOOGLE", "sub_missing");
        }
        return String.valueOf(sub);
    }

    private Map<String, Object> getTokenInfo(String param, String token) {
        if (!StringUtils.hasText(token)) {
            throw new NativeSocialTokenRejectedException("GOOGLE", "token_missing");
        }
        String url = UriComponentsBuilder.fromHttpUrl(GOOGLE_TOKENINFO_URL)
                .queryParam(param, token).build().toUriString();
        try {
            @SuppressWarnings({"unchecked", "rawtypes"})
            ResponseEntity<Map<String, Object>> response = restTemplate.exchange(
                    url, HttpMethod.GET, HttpEntity.EMPTY, (Class<Map<String, Object>>) (Class) Map.class);
            Map<String, Object> body = response.getBody();
            if (body == null || body.isEmpty()) {
                throw new NativeSocialTokenRejectedException("GOOGLE", "tokeninfo_empty");
            }
            return body;
        } catch (RestClientException e) {
            log.warn("Google tokeninfo 검증 실패: type={}", e.getClass().getSimpleName());
            throw new NativeSocialTokenRejectedException("GOOGLE", "tokeninfo_rejected");
        }
    }

    private Map<String, Object> getJson(String url, String bearerToken) {
        if (!StringUtils.hasText(bearerToken)) {
            throw new NativeSocialTokenRejectedException("KAKAO", "token_missing");
        }
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(bearerToken);
        try {
            @SuppressWarnings({"unchecked", "rawtypes"})
            ResponseEntity<Map<String, Object>> response = restTemplate.exchange(
                    url, HttpMethod.GET, new HttpEntity<>(headers), (Class<Map<String, Object>>) (Class) Map.class);
            Map<String, Object> body = response.getBody();
            if (body == null || body.isEmpty()) {
                throw new NativeSocialTokenRejectedException("KAKAO", "token_info_empty");
            }
            return body;
        } catch (RestClientException e) {
            log.warn("Kakao access_token_info 검증 실패: type={}", e.getClass().getSimpleName());
            throw new NativeSocialTokenRejectedException("KAKAO", "token_info_rejected");
        }
    }

    private static Set<String> parseList(String raw) {
        if (!StringUtils.hasText(raw)) {
            return new LinkedHashSet<>();
        }
        return Arrays.stream(raw.split(LIST_SEPARATOR))
                .map(String::trim)
                .filter(StringUtils::hasText)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }
}
