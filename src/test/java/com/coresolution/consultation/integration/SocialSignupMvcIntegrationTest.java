package com.coresolution.consultation.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.coresolution.consultation.ConsultationManagementApplication;
import com.coresolution.consultation.constant.oauth.OAuth2UserFacingMessages;
import com.coresolution.consultation.dto.SocialSignupRequest;
import com.coresolution.consultation.dto.SocialSignupResponse;
import com.coresolution.consultation.service.SocialAuthService;
import com.coresolution.consultation.util.SocialSignupVerifiedIdentity;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.core.domain.Tenant;
import com.coresolution.core.repository.TenantRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * {@link com.coresolution.consultation.controller.SocialAuthController} 소셜 회원가입 MockMvc 검증.
 * <p>
 * 실제 {@code User} 영속화는 Lombok {@code @Builder} 하위 타입에서 상위 {@code is_deleted} 등이 비어
 * H2 배치 INSERT가 실패할 수 있어(코더 쪽 엔티티 빌더 정합 과제), 여기서는 서비스를 목으로 두고
 * 공개 API 분기에서 Host 서브도메인 테넌트가 컨트롤러 호출 시점까지 컨텍스트에 잡히는지·HTTP 계약을 검증한다.
 * 클라이언트가 보낸 query {@code tenantId}·{@code X-Tenant-Id} 로 다른 테넌트에 가입시키는 우회는 막혀야 한다.
 */
@SpringBootTest(classes = ConsultationManagementApplication.class)
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@DisplayName("POST /api/v1/auth/social/signup MockMvc (서비스 목)")
class SocialSignupMvcIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private TenantRepository tenantRepository;

    @MockBean
    private SocialAuthService socialAuthService;

    private static final String HOST_SUFFIX = ".dev.core-solution.co.kr";
    private static final String HOST_WITHOUT_TENANT = "dev.core-solution.co.kr";

    private String tenantId;
    private String tenantHost;
    private String otherTenantId;

    @BeforeEach
    void createTenant() {
        tenantId = UUID.randomUUID().toString();
        String subdomain = "smvc" + UUID.randomUUID().toString().replace("-", "").substring(0, 10);
        tenantHost = subdomain + HOST_SUFFIX;
        tenantRepository.save(Tenant.builder()
            .tenantId(tenantId)
            .name("소셜 MockMvc 테넌트")
            .businessType("CONSULTATION")
            .status(Tenant.TenantStatus.ACTIVE)
            .subdomain(subdomain)
            .contactEmail("social-mvc+" + tenantId + "@example.com")
            .build());
        otherTenantId = UUID.randomUUID().toString();
        tenantRepository.save(Tenant.builder()
            .tenantId(otherTenantId)
            .name("소셜 MockMvc 다른 테넌트")
            .businessType("CONSULTATION")
            .status(Tenant.TenantStatus.ACTIVE)
            .contactEmail("social-mvc+" + otherTenantId + "@example.com")
            .build());
    }

    @Test
    @DisplayName("해피 패스: 테넌트 서브도메인 Host + 비밀번호 포함 본문 → 200, 서비스 호출 시 테넌트 컨텍스트 일치")
    void socialSignup_withPassword_andTenantHost_returns200() throws Exception {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String email = "mvc-pw-" + suffix + "@test.com";
        Map<String, Object> body = baseSignupBody(email);
        body.put("password", "ValidPass1!");

        when(socialAuthService.createUserFromSocial(any())).thenAnswer(invocation -> {
            assertThat(TenantContextHolder.getTenantId()).isEqualTo(tenantId);
            SocialSignupRequest req = invocation.getArgument(0);
            return SocialSignupResponse.builder()
                .success(true)
                .message("ok")
                .userId(1L)
                .email(req.getEmail())
                .name(req.getName())
                .build();
        });

        mockMvc.perform(post("/api/v1/auth/social/signup")
                .session(verifiedSession(body))
                .header("Host", tenantHost)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.email").value(email));

        verify(socialAuthService).createUserFromSocial(any(SocialSignupRequest.class));
    }

    @Test
    @DisplayName("해피 패스(SNS A안): 비밀번호 필드 없이 테넌트 서브도메인 Host 로 200, 서비스에 요청 전달")
    void socialSignup_withoutPassword_andTenantHost_returns200() throws Exception {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String email = "mvc-nopw-" + suffix + "@test.com";
        Map<String, Object> body = baseSignupBody(email);

        when(socialAuthService.createUserFromSocial(any())).thenAnswer(invocation -> {
            assertThat(TenantContextHolder.getTenantId()).isEqualTo(tenantId);
            SocialSignupRequest req = invocation.getArgument(0);
            assertThat(req.getPassword()).isNull();
            return SocialSignupResponse.builder()
                .success(true)
                .message("ok")
                .userId(2L)
                .email(req.getEmail())
                .name(req.getName())
                .build();
        });

        mockMvc.perform(post("/api/v1/auth/social/signup")
                .session(verifiedSession(body))
                .header("Host", tenantHost)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.email").value(email));

        verify(socialAuthService).createUserFromSocial(any(SocialSignupRequest.class));
    }

    @Test
    @DisplayName("우회 차단: 서브도메인 A 에서 query tenantId·X-Tenant-Id 로 테넌트 B 를 지정해도 A 로 처리")
    void socialSignup_queryAndHeaderTenantOfOtherTenant_isIgnored() throws Exception {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String email = "mvc-bypass-" + suffix + "@test.com";
        Map<String, Object> body = baseSignupBody(email);

        when(socialAuthService.createUserFromSocial(any())).thenAnswer(invocation -> {
            assertThat(TenantContextHolder.getTenantId()).isEqualTo(tenantId).isNotEqualTo(otherTenantId);
            SocialSignupRequest req = invocation.getArgument(0);
            return SocialSignupResponse.builder()
                .success(true)
                .message("ok")
                .userId(3L)
                .email(req.getEmail())
                .name(req.getName())
                .build();
        });

        mockMvc.perform(post("/api/v1/auth/social/signup")
                .session(verifiedSession(body))
                .param("tenantId", otherTenantId)
                .header("Host", tenantHost)
                .header("X-Tenant-Id", otherTenantId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true));

        verify(socialAuthService).createUserFromSocial(any(SocialSignupRequest.class));
    }

    @Test
    @DisplayName("우회 차단: 서브도메인 없는 Host 에서 query tenantId·X-Tenant-Id 만으로는 가입 불가(400, 서비스 미호출)")
    void socialSignup_withoutTenantHost_queryOrHeaderTenantRejected() throws Exception {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        Map<String, Object> body = baseSignupBody("mvc-nohost-" + suffix + "@test.com");

        mockMvc.perform(post("/api/v1/auth/social/signup")
                .param("tenantId", otherTenantId)
                .header("Host", HOST_WITHOUT_TENANT)
                .header("X-Tenant-Id", otherTenantId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.success").value(false))
            .andExpect(jsonPath("$.message").value(OAuth2UserFacingMessages.MSG_TENANT_INFO_MISSING_SUBDOMAIN));

        verify(socialAuthService, never()).createUserFromSocial(any());
    }

    @Test
    @DisplayName("신원 검증: 본문 providerUserId 가 서버 검증 신원과 다르면(위조) 403, 서비스 미호출")
    void socialSignup_forgedProviderUserId_rejected() throws Exception {
        Map<String, Object> body = baseSignupBody("mvc-forged@test.com");
        MockHttpSession session = verifiedSession(body);
        body.put("providerUserId", "kakao-victim-" + UUID.randomUUID());

        mockMvc.perform(post("/api/v1/auth/social/signup")
                .session(session)
                .header("Host", tenantHost)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.success").value(false))
            .andExpect(jsonPath("$.message")
                .value(OAuth2UserFacingMessages.MSG_SOCIAL_SIGNUP_IDENTITY_NOT_VERIFIED));

        verify(socialAuthService, never()).createUserFromSocial(any());
    }

    @Test
    @DisplayName("신원 검증: provider 가 서버 검증 신원과 다르면 403, 서비스 미호출")
    void socialSignup_providerMismatch_rejected() throws Exception {
        Map<String, Object> body = baseSignupBody("mvc-provider-mismatch@test.com");
        MockHttpSession session = verifiedSession(body);
        body.put("provider", "NAVER");

        mockMvc.perform(post("/api/v1/auth/social/signup")
                .session(session)
                .header("Host", tenantHost)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.success").value(false));

        verify(socialAuthService, never()).createUserFromSocial(any());
    }

    @Test
    @DisplayName("신원 검증: 서버 검증 기록이 없는 세션(OAuth 미경유)은 403, 서비스 미호출")
    void socialSignup_noVerifiedIdentity_rejected() throws Exception {
        Map<String, Object> body = baseSignupBody("mvc-no-verify@test.com");

        mockMvc.perform(post("/api/v1/auth/social/signup")
                .header("Host", tenantHost)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.success").value(false))
            .andExpect(jsonPath("$.message")
                .value(OAuth2UserFacingMessages.MSG_SOCIAL_SIGNUP_IDENTITY_NOT_VERIFIED));

        verify(socialAuthService, never()).createUserFromSocial(any());
    }

    @Test
    @DisplayName("신원 검증: 가입 성공 후 검증 기록은 소진되어 같은 세션으로 재사용할 수 없다")
    void socialSignup_success_consumesVerifiedIdentity() throws Exception {
        Map<String, Object> body = baseSignupBody("mvc-consume@test.com");
        MockHttpSession session = verifiedSession(body);
        when(socialAuthService.createUserFromSocial(any())).thenReturn(SocialSignupResponse.builder()
            .success(true).message("ok").userId(9L).email("mvc-consume@test.com").build());

        mockMvc.perform(post("/api/v1/auth/social/signup")
                .session(session)
                .header("Host", tenantHost)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)))
            .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/auth/social/signup")
                .session(session)
                .header("Host", tenantHost)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(body)))
            .andExpect(status().isForbidden());
    }

    /** 서버가 OAuth 콜백/토큰 검증으로 얻은 신원이 본문과 같은 세션(정상 흐름). */
    private static MockHttpSession verifiedSession(Map<String, Object> body) {
        MockHttpSession session = new MockHttpSession();
        SocialSignupVerifiedIdentity.remember(session, (String) body.get("provider"),
            (String) body.get("providerUserId"));
        return session;
    }

    private static Map<String, Object> baseSignupBody(String email) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("email", email);
        m.put("name", "MockMvc소셜");
        m.put("phone", "01012345678");
        m.put("provider", "KAKAO");
        m.put("providerUserId", "kakao-mvc-" + UUID.randomUUID());
        m.put("providerUsername", "mvc-nick");
        m.put("providerProfileImage", "https://example.com/p.png");
        m.put("privacyConsent", true);
        m.put("termsConsent", true);
        m.put("marketingConsent", false);
        return m;
    }
}
