package com.coresolution.core.controller;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.coresolution.core.controller.dto.OnboardingDecisionRequest;
import com.coresolution.core.controller.dto.OnboardingUpdateRequest;
import com.coresolution.core.controller.ops.OpsOnboardingController;
import com.coresolution.core.domain.onboarding.OnboardingStatus;
import com.coresolution.core.service.OnboardingService;
import com.coresolution.consultation.repository.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * OpsOnboardingController 민감 엔드포인트 fail-closed 권한 가드 단위 테스트.
 *
 * <p>공개 prefix 분리 후 OPS 전용 컨트롤러의 {@code requireOps()} 를 검증한다.</p>
 *
 * @author CoreSolution
 * @since 2026-09-08
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("OpsOnboardingController — 민감 API OPS fail-closed")
class OnboardingControllerAuthzTest {

    @Mock
    private OnboardingService onboardingService;

    @Mock
    private UserRepository userRepository;

    @Mock
    private ObjectMapper objectMapper;

    private OpsOnboardingController opsOnboardingController;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
        opsOnboardingController = new OpsOnboardingController(
                onboardingService, userRepository, objectMapper, validator);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("미인증 decide → AuthenticationCredentialsNotFoundException (서비스 미호출)")
    void decide_unauthenticated_throws401Equivalent() {
        OnboardingDecisionRequest payload =
                new OnboardingDecisionRequest(OnboardingStatus.APPROVED, "actor-1", "note");

        assertThatThrownBy(() -> opsOnboardingController.decide(1L, payload))
                .isInstanceOf(AuthenticationCredentialsNotFoundException.class);

        verifyNoInteractions(onboardingService);
    }

    @Test
    @DisplayName("미인증 getPendingRequests → AuthenticationCredentialsNotFoundException")
    void getPendingRequests_unauthenticated_throws() {
        assertThatThrownBy(() -> opsOnboardingController.getPendingRequests())
                .isInstanceOf(AuthenticationCredentialsNotFoundException.class);

        verifyNoInteractions(onboardingService);
    }

    @Test
    @DisplayName("미인증 getRequest → AuthenticationCredentialsNotFoundException")
    void getRequest_unauthenticated_throws() {
        assertThatThrownBy(() -> opsOnboardingController.getRequest(99L))
                .isInstanceOf(AuthenticationCredentialsNotFoundException.class);

        verify(onboardingService, never()).getById(99L);
    }

    @Test
    @DisplayName("ROLE_ADMIN 만으로는 decide 거부 (403 상당 AccessDeniedException)")
    void decide_adminWithoutOps_throwsAccessDenied() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        "admin-user",
                        "n/a",
                        List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));

        OnboardingDecisionRequest payload =
                new OnboardingDecisionRequest(OnboardingStatus.REJECTED, "actor-1", "no");

        assertThatThrownBy(() -> opsOnboardingController.decide(1L, payload))
                .isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(onboardingService);
    }

    @Test
    @DisplayName("미인증 update → 자격 증명 예외, 서비스 미호출(저장 이름 불변)")
    void update_unauthenticated_doesNotChangeStoredName() {
        OnboardingUpdateRequest payload =
                new OnboardingUpdateRequest("changed-name-must-not-persist", null, null, null, null);

        assertThatThrownBy(() -> opsOnboardingController.update(910_001L, payload))
                .isInstanceOf(AuthenticationCredentialsNotFoundException.class);

        verify(onboardingService, never()).update(any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("미인증 retryApproval → AuthenticationCredentialsNotFoundException")
    void retryApproval_unauthenticated_throws() {
        assertThatThrownBy(() -> opsOnboardingController.retryApproval(1L, null))
                .isInstanceOf(AuthenticationCredentialsNotFoundException.class);

        verifyNoInteractions(onboardingService);
    }

    @Test
    @DisplayName("ROLE_ADMIN 만으로는 retry-initialization 거부 (바디 없어도 서비스 미호출)")
    void retryInitialization_adminWithoutOps_throwsAccessDenied() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        "admin-user",
                        "n/a",
                        List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));

        assertThatThrownBy(() -> opsOnboardingController.retryInitialization(1L, null))
                .isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(onboardingService);
    }

    @Test
    @DisplayName("ROLE_ADMIN 만으로는 retry-initialization 거부 (empty map)")
    void retryInitialization_adminEmptyBody_throwsAccessDenied() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        "admin-user",
                        "n/a",
                        List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));

        assertThatThrownBy(() -> opsOnboardingController.retryInitialization(1L, Map.of()))
                .isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(onboardingService);
    }

    @Test
    @DisplayName("ROLE_ADMIN — PUT update 바디 null → AccessDenied (400 아님, 서비스 미호출)")
    void update_adminWithoutBody_throwsAccessDenied() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        "admin-user",
                        "n/a",
                        List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))));

        assertThatThrownBy(() -> opsOnboardingController.update(1L, null))
                .isInstanceOf(AccessDeniedException.class);

        verify(onboardingService, never()).update(any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("ROLE_STAFF — PUT update 바디 null → AccessDenied")
    void update_staffWithoutBody_throwsAccessDenied() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        "staff-user",
                        "n/a",
                        List.of(new SimpleGrantedAuthority("ROLE_STAFF"))));

        assertThatThrownBy(() -> opsOnboardingController.update(1L, null))
                .isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(onboardingService);
    }

    @Test
    @DisplayName("ROLE_CLIENT — PUT update 바디 null → AccessDenied")
    void update_clientWithoutBody_throwsAccessDenied() {
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                        "client-user",
                        "n/a",
                        List.of(new SimpleGrantedAuthority("ROLE_CLIENT"))));

        assertThatThrownBy(() -> opsOnboardingController.update(1L, null))
                .isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(onboardingService);
    }
}
