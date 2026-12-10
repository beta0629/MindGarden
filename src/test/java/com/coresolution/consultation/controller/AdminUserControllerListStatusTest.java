package com.coresolution.consultation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.service.BranchService;
import com.coresolution.consultation.service.DynamicPermissionService;
import com.coresolution.consultation.service.EmailService;
import com.coresolution.consultation.service.PasswordValidationService;
import com.coresolution.consultation.service.UserAddressService;
import com.coresolution.consultation.service.UserProfileService;
import com.coresolution.consultation.service.UserService;
import com.coresolution.consultation.util.PersonalDataEncryptionUtil;
import com.coresolution.consultation.utils.SessionUtils;
import jakarta.servlet.http.HttpSession;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/**
 * GET /api/v1/admin/user-management — isActive 는 users.is_active 실값,
 * 삭제 여부는 별도 isDeleted 필드로 반환한다.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AdminUserController — 목록 isActive/isDeleted 분리")
class AdminUserControllerListStatusTest {

    @Mock private UserProfileService userProfileService;
    @Mock private UserService userService;
    @Mock private EmailService emailService;
    @Mock private PersonalDataEncryptionUtil encryptionUtil;
    @Mock private UserAddressService userAddressService;
    @Mock private BranchService branchService;
    @Mock private DynamicPermissionService dynamicPermissionService;
    @Mock private PasswordValidationService passwordValidationService;
    @Mock private HttpSession session;

    private MockedStatic<SessionUtils> sessionUtilsStatic;
    private AdminUserController controller;

    @BeforeEach
    void setUp() {
        sessionUtilsStatic = mockStatic(SessionUtils.class);
        controller = new AdminUserController(
                userProfileService,
                userService,
                emailService,
                encryptionUtil,
                userAddressService,
                branchService,
                dynamicPermissionService,
                passwordValidationService);
        sessionUtilsStatic.when(() -> SessionUtils.getCurrentUser(session)).thenReturn(user(1L, true, false));
    }

    @AfterEach
    void tearDown() {
        sessionUtilsStatic.close();
    }

    private User user(Long id, boolean active, boolean deleted) {
        User user = new User();
        user.setId(id);
        user.setUserId("u" + id);
        user.setEmail("u" + id + "@example.com");
        user.setName("user" + id);
        user.setPassword("encoded");
        user.setRole(UserRole.ADMIN);
        user.setIsActive(active);
        user.setIsDeleted(deleted);
        return user;
    }

    @SuppressWarnings("unchecked")
    private Map<Long, Map<String, Object>> listById(boolean includeInactive) {
        ResponseEntity<Map<String, Object>> response = controller.getAllUsers(includeInactive, null, session);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        List<Map<String, Object>> data = (List<Map<String, Object>>) response.getBody().get("data");
        return data.stream().collect(java.util.stream.Collectors.toMap(m -> (Long) m.get("id"), m -> m));
    }

    @Test
    @DisplayName("활성·미삭제 → isActive=true, isDeleted=false")
    void activeNotDeleted() {
        when(userService.findAllActive()).thenReturn(List.of(user(10L, true, false)));

        Map<String, Object> row = listById(false).get(10L);

        assertThat(row).containsEntry("isActive", true).containsEntry("isDeleted", false);
    }

    @Test
    @DisplayName("비활성(is_active=false)·미삭제 → isActive=false, isDeleted=false")
    void inactiveNotDeleted() {
        when(userService.findAllByCurrentTenant()).thenReturn(List.of(user(11L, false, false)));

        Map<String, Object> row = listById(true).get(11L);

        assertThat(row).containsEntry("isActive", false).containsEntry("isDeleted", false);
    }

    @Test
    @DisplayName("삭제(is_deleted=true) → isDeleted=true, isActive 는 is_active 실값 유지")
    void deleted() {
        when(userService.findAllByCurrentTenant())
                .thenReturn(List.of(user(12L, true, true), user(13L, false, true)));

        Map<Long, Map<String, Object>> rows = listById(true);

        assertThat(rows.get(12L)).containsEntry("isActive", true).containsEntry("isDeleted", true);
        assertThat(rows.get(13L)).containsEntry("isActive", false).containsEntry("isDeleted", true);
    }

    @Test
    @DisplayName("혼합 목록 — 활성/비활성/삭제가 각각 독립 필드로 구분된다")
    void mixed() {
        when(userService.findAllByCurrentTenant()).thenReturn(List.of(
                user(20L, true, false),
                user(21L, false, false),
                user(22L, false, true)));

        Map<Long, Map<String, Object>> rows = listById(true);

        assertThat(rows.get(20L)).containsEntry("isActive", true).containsEntry("isDeleted", false);
        assertThat(rows.get(21L)).containsEntry("isActive", false).containsEntry("isDeleted", false);
        assertThat(rows.get(22L)).containsEntry("isActive", false).containsEntry("isDeleted", true);
    }
}
