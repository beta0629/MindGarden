package com.coresolution.consultation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.constant.SessionConstants;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.controller.ClientProfileController.ClientProfilePasswordChangeRequest;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.repository.UserSocialAccountRepository;
import com.coresolution.consultation.service.EmailOtpVerificationService;
import com.coresolution.consultation.service.EmailService;
import com.coresolution.consultation.service.MyPageService;
import com.coresolution.consultation.service.PasswordValidationService;
import com.coresolution.consultation.service.UserService;
import com.coresolution.core.security.PasswordService;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpSession;

/**
 * ClientProfileController POST /password — DB 재조회·정책 검증·비밀 미노출.
 *
 * @author MindGarden
 * @since 2026-12-07
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ClientProfileController.changePassword")
class ClientProfileControllerPasswordTest {

    private static final String DB_HASH = "$2a$10$db-fresh-hash";
    private static final String SESSION_STALE_HASH = "$2a$10$session-stale-hash";

    @Mock
    private MyPageService myPageService;
    @Mock
    private UserRepository userRepository;
    @Mock
    private UserService userService;
    @Mock
    private UserSocialAccountRepository userSocialAccountRepository;
    @Mock
    private EmailOtpVerificationService emailOtpVerificationService;
    @Mock
    private EmailService emailService;
    @Mock
    private PasswordValidationService passwordValidationService;
    @Mock
    private PasswordService passwordService;

    @InjectMocks
    private ClientProfileController controller;

    @Test
    @DisplayName("미인증 → 401, changePassword 미호출")
    void changePassword_unauthenticated_unauthorized() {
        MockHttpSession session = new MockHttpSession();
        ClientProfilePasswordChangeRequest body =
                new ClientProfilePasswordChangeRequest("old", "NewPass1@");

        ResponseEntity<Map<String, Object>> response = controller.changePassword(session, body);

        assertThat(response.getStatusCode().value()).isEqualTo(401);
        assertThat(response.getBody()).containsEntry("success", false);
        assertNoSecretLeak(response.getBody(), "old", "NewPass1@");
        verify(userService, never()).changePassword(any(), anyString(), anyString());
    }

    @Test
    @DisplayName("현재 비밀번호 불일치 → 400, 서비스 미호출")
    void changePassword_wrongCurrent_badRequest() {
        MockHttpSession session = sessionWithClient();
        User dbUser = dbClient(DB_HASH);
        when(userService.findById(42L)).thenReturn(Optional.of(dbUser));
        when(passwordValidationService.validatePassword("NewPass1@"))
                .thenReturn(Map.of("isValid", true, "errors", Map.of()));
        when(passwordService.matches("WrongPass1@", DB_HASH)).thenReturn(false);

        ClientProfilePasswordChangeRequest body =
                new ClientProfilePasswordChangeRequest("WrongPass1@", "NewPass1@");
        ResponseEntity<Map<String, Object>> response = controller.changePassword(session, body);

        assertThat(response.getStatusCode().value()).isEqualTo(400);
        assertThat(response.getBody()).containsEntry("success", false);
        assertThat(response.getBody().get("message").toString()).contains("현재 비밀번호");
        assertNoSecretLeak(response.getBody(), "WrongPass1@", "NewPass1@", DB_HASH);
        verify(passwordService, never()).matches(eq("WrongPass1@"), eq(SESSION_STALE_HASH));
        verify(userService, never()).changePassword(any(), anyString(), anyString());
    }

    @Test
    @DisplayName("정책 위반 → 400, 서비스 미호출")
    void changePassword_policyViolation_badRequest() {
        MockHttpSession session = sessionWithClient();
        User dbUser = dbClient(DB_HASH);
        when(userService.findById(42L)).thenReturn(Optional.of(dbUser));
        when(passwordValidationService.validatePassword("weak"))
                .thenReturn(Map.of(
                        "isValid", false,
                        "errors", Map.of("length", "비밀번호는 8자 이상이어야 합니다.")));

        ClientProfilePasswordChangeRequest body =
                new ClientProfilePasswordChangeRequest("TempPass1@", "weak");
        ResponseEntity<Map<String, Object>> response = controller.changePassword(session, body);

        assertThat(response.getStatusCode().value()).isEqualTo(400);
        assertThat(response.getBody()).containsEntry("success", false);
        assertThat(response.getBody().get("message").toString()).contains("8자");
        assertNoSecretLeak(response.getBody(), "TempPass1@", "weak", DB_HASH);
        verify(userService, never()).changePassword(any(), anyString(), anyString());
    }

    @Test
    @DisplayName("정상 → 200, DB 해시 matches·비밀 미노출")
    void changePassword_ok() {
        MockHttpSession session = sessionWithClient();
        User dbUser = dbClient(DB_HASH);
        when(userService.findById(42L)).thenReturn(Optional.of(dbUser));
        when(passwordValidationService.validatePassword("NewPass1@"))
                .thenReturn(Map.of("isValid", true, "errors", Map.of()));
        when(passwordService.matches("TempPass1@", DB_HASH)).thenReturn(true);
        when(passwordService.matches("NewPass1@", DB_HASH)).thenReturn(false);

        ClientProfilePasswordChangeRequest body =
                new ClientProfilePasswordChangeRequest("  TempPass1@  ", "  NewPass1@  ");
        ResponseEntity<Map<String, Object>> response = controller.changePassword(session, body);

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody()).containsEntry("success", true);
        assertNoSecretLeak(response.getBody(), "TempPass1@", "NewPass1@", DB_HASH, SESSION_STALE_HASH);
        verify(passwordService).matches("TempPass1@", DB_HASH);
        verify(passwordService, never()).matches(anyString(), eq(SESSION_STALE_HASH));
        verify(userService).changePassword(42L, "TempPass1@", "NewPass1@");
    }

    private static MockHttpSession sessionWithClient() {
        User sessionUser = new User();
        sessionUser.setId(42L);
        sessionUser.setUserId("client-42");
        sessionUser.setEmail("client@example.com");
        sessionUser.setRole(UserRole.CLIENT);
        sessionUser.setPassword(SESSION_STALE_HASH);
        sessionUser.setIsPasswordChanged(true);
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(SessionConstants.USER_OBJECT, sessionUser);
        return session;
    }

    private static User dbClient(String hash) {
        User dbUser = new User();
        dbUser.setId(42L);
        dbUser.setUserId("client-42");
        dbUser.setEmail("client@example.com");
        dbUser.setRole(UserRole.CLIENT);
        dbUser.setPassword(hash);
        dbUser.setIsPasswordChanged(true);
        return dbUser;
    }

    private static void assertNoSecretLeak(Map<String, Object> body, String... secrets) {
        assertThat(body).isNotNull();
        String serialized = body.toString();
        for (String secret : secrets) {
            assertThat(serialized).doesNotContain(secret);
        }
    }
}
