package com.coresolution.consultation.service.impl;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestTemplate;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 4개 OAuth2 서비스가 client_secret·인가 code·토큰의 일부(접두)·길이를 로그에 남기지 않는지 검증한다.
 *
 * @author MindGarden
 * @since 2026-12-11
 */
@DisplayName("OAuth2 서비스 — 비밀값 일부·길이 로그 출력 금지")
class OAuth2ServiceSecretLoggingTest {

    private static final String SECRET = "Zq9TestSecretValueForLogCheck01";
    private static final String CLIENT_ID = "test-client-id-for-log-check";
    private static final String AUTH_CODE = "Kx7AuthCodeValueForLogCheck";
    private static final String ACCESS_TOKEN = "At5AccessTokenValueForLogCheck";
    private static final String REFRESH_TOKEN = "Rf3RefreshTokenValueForLogCheck";
    private static final int PREFIX_PROBE_LENGTH = 4;

    private Logger attachedLogger;
    private ListAppender<ILoggingEvent> appender;

    @AfterEach
    void detach() {
        if (attachedLogger != null && appender != null) {
            attachedLogger.detachAppender(appender);
        }
    }

    static Stream<Arguments> services() {
        return Stream.of(
                Arguments.of(KakaoOAuth2ServiceImpl.class),
                Arguments.of(NaverOAuth2ServiceImpl.class),
                Arguments.of(GoogleOAuth2ServiceImpl.class),
                Arguments.of(AppleOAuth2ServiceImpl.class));
    }

    @ParameterizedTest(name = "{0}#init")
    @MethodSource("services")
    @DisplayName("init() 설정 로그에 client_secret 접두·길이가 없다")
    void init_doesNotLogSecretPrefixOrLength(Class<? extends AbstractOAuth2Service> type) throws Exception {
        AbstractOAuth2Service service = newService(type, mock(RestTemplate.class));
        capture(type);

        type.getMethod("init").invoke(service);

        List<String> messages = messages();
        assertThat(messages).isNotEmpty();
        assertNoSecretFragments(messages, SECRET);
        assertThat(String.join("\n", messages))
                .doesNotContain("길이")
                .doesNotContain(String.valueOf(SECRET.length()));
    }

    @Test
    @DisplayName("Naver getAccessToken — secret·code 접두, 응답 본문 토큰이 로그에 없다")
    void naverGetAccessToken_doesNotLogSecretCodeOrTokens() throws Exception {
        RestTemplate restTemplate = mock(RestTemplate.class);
        Map<String, Object> body = new HashMap<>();
        body.put("access_token", ACCESS_TOKEN);
        body.put("refresh_token", REFRESH_TOKEN);
        body.put("token_type", "bearer");
        @SuppressWarnings({"unchecked", "rawtypes"})
        Class<Map<String, Object>> mapClass = (Class<Map<String, Object>>) (Class) Map.class;
        when(restTemplate.exchange(eq("https://nid.naver.com/oauth2.0/token"), eq(HttpMethod.POST),
                any(HttpEntity.class), eq(mapClass)))
                .thenReturn(new ResponseEntity<>(body, HttpStatus.OK));
        NaverOAuth2ServiceImpl service =
                (NaverOAuth2ServiceImpl) newService(NaverOAuth2ServiceImpl.class, restTemplate);
        capture(NaverOAuth2ServiceImpl.class);

        String token = service.getAccessToken(AUTH_CODE, "https://example.test/callback");

        assertThat(token).isEqualTo(ACCESS_TOKEN);
        List<String> messages = messages();
        assertNoSecretFragments(messages, SECRET);
        assertNoSecretFragments(messages, AUTH_CODE);
        assertNoSecretFragments(messages, ACCESS_TOKEN);
        assertNoSecretFragments(messages, REFRESH_TOKEN);
    }

    @Test
    @DisplayName("Kakao getAccessToken — secret·code·토큰 접두·길이가 로그에 없다")
    void kakaoGetAccessToken_doesNotLogSecretCodeOrTokenLength() throws Exception {
        RestTemplate restTemplate = mock(RestTemplate.class);
        Map<String, Object> body = new HashMap<>();
        body.put("access_token", ACCESS_TOKEN);
        body.put("refresh_token", REFRESH_TOKEN);
        @SuppressWarnings({"unchecked", "rawtypes"})
        Class<Map<String, Object>> mapClass = (Class<Map<String, Object>>) (Class) Map.class;
        when(restTemplate.exchange(eq("https://kauth.kakao.com/oauth/token"), eq(HttpMethod.POST),
                any(HttpEntity.class), eq(mapClass)))
                .thenReturn(new ResponseEntity<>(body, HttpStatus.OK));
        KakaoOAuth2ServiceImpl service =
                (KakaoOAuth2ServiceImpl) newService(KakaoOAuth2ServiceImpl.class, restTemplate);
        capture(KakaoOAuth2ServiceImpl.class);

        String token = service.getAccessToken(AUTH_CODE, "https://example.test/callback");

        assertThat(token).isEqualTo(ACCESS_TOKEN);
        List<String> messages = messages();
        assertNoSecretFragments(messages, SECRET);
        assertNoSecretFragments(messages, AUTH_CODE);
        assertNoSecretFragments(messages, ACCESS_TOKEN);
        assertThat(String.join("\n", messages))
                .doesNotContain("Length")
                .doesNotContain(String.valueOf(ACCESS_TOKEN.length()))
                .doesNotContain(String.valueOf(AUTH_CODE.length()));
    }

    private AbstractOAuth2Service newService(Class<? extends AbstractOAuth2Service> type,
            RestTemplate restTemplate) throws Exception {
        Class<?>[] paramTypes = type.getConstructors()[0].getParameterTypes();
        Object[] args = new Object[paramTypes.length];
        args[0] = restTemplate;
        for (int i = 1; i < paramTypes.length; i++) {
            if (paramTypes[i] == com.coresolution.core.service.social.SocialOAuthCredentialResolver.class) {
                com.coresolution.core.service.social.SocialOAuthCredentialResolver resolver =
                        mock(com.coresolution.core.service.social.SocialOAuthCredentialResolver.class);
                when(resolver.resolveWeb(any(), any(), any(), any())).thenReturn(java.util.Optional.of(
                        new com.coresolution.core.service.social.SocialOAuthClientCredential(CLIENT_ID, SECRET,
                                com.coresolution.core.service.social.SocialOAuthClientCredential.Source.TENANT)));
                args[i] = resolver;
            }
        }
        AbstractOAuth2Service service =
                (AbstractOAuth2Service) type.getConstructors()[0].newInstance(args);
        ReflectionTestUtils.setField(service, "clientId", CLIENT_ID);
        ReflectionTestUtils.setField(service, "clientSecret", SECRET);
        ReflectionTestUtils.setField(service, "redirectUri", "https://example.test/callback");
        return service;
    }

    private void capture(Class<?> type) {
        attachedLogger = (Logger) LoggerFactory.getLogger(type);
        attachedLogger.setLevel(Level.TRACE);
        appender = new ListAppender<>();
        appender.start();
        attachedLogger.addAppender(appender);
    }

    private List<String> messages() {
        return appender.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
    }

    private static void assertNoSecretFragments(List<String> messages, String secret) {
        String joined = String.join("\n", messages);
        assertThat(joined).doesNotContain(secret.substring(0, PREFIX_PROBE_LENGTH));
    }
}
