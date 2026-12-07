package com.coresolution.consultation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.coresolution.consultation.constant.SessionConstants;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.exception.GlobalExceptionHandler;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.repository.UserSocialAccountRepository;
import com.coresolution.consultation.service.EmailOtpVerificationService;
import com.coresolution.consultation.service.EmailService;
import com.coresolution.consultation.service.MyPageService;
import com.coresolution.consultation.service.PasswordValidationService;
import com.coresolution.consultation.service.UserService;
import com.coresolution.core.security.PasswordService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * 삭제된 ClientProfileController GET /image 미매핑 회귀.
 *
 * @author MindGarden
 * @since 2026-12-07
 */
@DisplayName("ClientProfileController — 삭제된 GET /image")
class ClientProfileControllerDeletedImageMvcTest {

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        ClientProfileController controller = new ClientProfileController(
                mock(MyPageService.class),
                mock(UserRepository.class),
                mock(UserService.class),
                mock(UserSocialAccountRepository.class),
                mock(EmailOtpVerificationService.class),
                mock(EmailService.class),
                mock(PasswordValidationService.class),
                mock(PasswordService.class));
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    @DisplayName("GET /api/v1/clients/profile/image — 404/405")
    void deletedProfileImageGet_notFound() throws Exception {
        User caller = new User();
        caller.setId(1L);
        caller.setRole(UserRole.CLIENT);
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(SessionConstants.USER_OBJECT, caller);

        MvcResult result = mockMvc.perform(
                        MockMvcRequestBuilders.get("/api/v1/clients/profile/image").session(session))
                .andReturn();
        assertThat(result.getResponse().getStatus())
                .as("삭제된 clients/profile/image GET 은 404(또는 405)")
                .isIn(404, 405);
        if (result.getResponse().getStatus() == 404) {
            assertThat(result.getResolvedException())
                    .isInstanceOfAny(
                            NoResourceFoundException.class,
                            org.springframework.web.servlet.NoHandlerFoundException.class);
        }
    }
}
