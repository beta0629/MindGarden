package com.coresolution.consultation.util;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.constant.SessionConstants;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.service.DynamicPermissionService;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * {@link PermissionCheckUtils#checkPermission} STAFF 동적 권한 SSOT 단위 검증.
 *
 * <p>STAFF 는 비-ERP 권한도 DB/동적 권한 없이 자동 통과하지 않는다.
 * USER_MANAGE 미부여 시 403, 부여 mock 시 통과. ErpRestricted 는 fail-closed.</p>
 *
 * @author MindGarden
 * @since 2026-06-03
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("PermissionCheckUtils — STAFF 동적 권한 SSOT (ERP fail-closed)")
class PermissionCheckUtilsStaffEqualityTest {

    @Mock
    private HttpSession session;

    @Mock
    private DynamicPermissionService dynamicPermissionService;

    @BeforeEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    private User userWithRole(UserRole role, String userId) {
        User user = new User();
        user.setUserId(userId);
        user.setEmail(userId + "@example.com");
        user.setName(userId);
        user.setPassword("encoded-password-1234");
        user.setRole(role);
        return user;
    }

    @Test
    @DisplayName("STAFF + USER_MANAGE 미부여 → 403 (동적 권한 호출)")
    void staff_userManage_deniedWithoutGrant() {
        when(session.getAttribute(SessionConstants.USER_OBJECT))
                .thenReturn(userWithRole(UserRole.STAFF, "staff02"));
        when(dynamicPermissionService.hasPermission(any(User.class), eq("USER_MANAGE")))
                .thenReturn(false);

        ResponseEntity<?> response = PermissionCheckUtils.checkPermission(
                session, "USER_MANAGE", dynamicPermissionService);

        assertThat(response).isNotNull();
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        verify(dynamicPermissionService).hasPermission(any(User.class), eq("USER_MANAGE"));
    }

    @Test
    @DisplayName("STAFF + USER_MANAGE 부여 mock → 통과 (null)")
    void staff_userManage_passesWithGrant() {
        when(session.getAttribute(SessionConstants.USER_OBJECT))
                .thenReturn(userWithRole(UserRole.STAFF, "staff02b"));
        when(dynamicPermissionService.hasPermission(any(User.class), eq("USER_MANAGE")))
                .thenReturn(true);

        ResponseEntity<?> response = PermissionCheckUtils.checkPermission(
                session, "USER_MANAGE", dynamicPermissionService);

        assertThat(response).isNull();
        verify(dynamicPermissionService).hasPermission(any(User.class), eq("USER_MANAGE"));
    }

    @Test
    @DisplayName("STAFF + MAPPING_MANAGE 미부여 → 403")
    void staff_mappingManage_deniedWithoutGrant() {
        when(session.getAttribute(SessionConstants.USER_OBJECT))
                .thenReturn(userWithRole(UserRole.STAFF, "staff01"));
        when(dynamicPermissionService.hasPermission(any(User.class), eq("MAPPING_MANAGE")))
                .thenReturn(false);

        ResponseEntity<?> response = PermissionCheckUtils.checkPermission(
                session, "MAPPING_MANAGE", dynamicPermissionService);

        assertThat(response).isNotNull();
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    @DisplayName("STAFF + MAPPING_MANAGE 부여 → 통과")
    void staff_mappingManage_passesWithGrant() {
        when(session.getAttribute(SessionConstants.USER_OBJECT))
                .thenReturn(userWithRole(UserRole.STAFF, "staff01b"));
        when(dynamicPermissionService.hasPermission(any(User.class), eq("MAPPING_MANAGE")))
                .thenReturn(true);

        ResponseEntity<?> response = PermissionCheckUtils.checkPermission(
                session, "MAPPING_MANAGE", dynamicPermissionService);

        assertThat(response).isNull();
    }

    @Test
    @DisplayName("STAFF + SCHEDULE_MANAGE 미부여 → 403")
    void staff_scheduleManage_deniedWithoutGrant() {
        when(session.getAttribute(SessionConstants.USER_OBJECT))
                .thenReturn(userWithRole(UserRole.STAFF, "staff03"));
        when(dynamicPermissionService.hasPermission(any(User.class), eq("SCHEDULE_MANAGE")))
                .thenReturn(false);

        ResponseEntity<?> response = PermissionCheckUtils.checkPermission(
                session, "SCHEDULE_MANAGE", dynamicPermissionService);

        assertThat(response).isNotNull();
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    @DisplayName("STAFF + STATISTICS_VIEW 미부여 → 403")
    void staff_statisticsView_deniedWithoutGrant() {
        when(session.getAttribute(SessionConstants.USER_OBJECT))
                .thenReturn(userWithRole(UserRole.STAFF, "staff04"));
        when(dynamicPermissionService.hasPermission(any(User.class), eq("STATISTICS_VIEW")))
                .thenReturn(false);

        ResponseEntity<?> response = PermissionCheckUtils.checkPermission(
                session, "STATISTICS_VIEW", dynamicPermissionService);

        assertThat(response).isNotNull();
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    @DisplayName("STAFF + ERP_ACCESS — fail-closed 403 (동적 권한 미호출)")
    void staff_erpAccess_failsClosed() {
        when(session.getAttribute(SessionConstants.USER_OBJECT))
                .thenReturn(userWithRole(UserRole.STAFF, "staff05"));

        ResponseEntity<?> response = PermissionCheckUtils.checkPermission(
                session, "ERP_ACCESS", dynamicPermissionService);

        assertThat(response).isNotNull();
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        verify(dynamicPermissionService, never()).hasPermission(any(User.class), anyString());
    }

    @Test
    @DisplayName("STAFF + SALARY_MANAGE — fail-closed 403 (동적 권한 미호출)")
    void staff_salaryManage_failsClosed() {
        when(session.getAttribute(SessionConstants.USER_OBJECT))
                .thenReturn(userWithRole(UserRole.STAFF, "staff06"));

        ResponseEntity<?> response = PermissionCheckUtils.checkPermission(
                session, "SALARY_MANAGE", dynamicPermissionService);

        assertThat(response).isNotNull();
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        verify(dynamicPermissionService, never()).hasPermission(any(User.class), anyString());
    }

    @Test
    @DisplayName("STAFF + REFUND_MANAGE — fail-closed 403")
    void staff_refundManage_failsClosed() {
        when(session.getAttribute(SessionConstants.USER_OBJECT))
                .thenReturn(userWithRole(UserRole.STAFF, "staff07"));

        ResponseEntity<?> response = PermissionCheckUtils.checkPermission(
                session, "REFUND_MANAGE", dynamicPermissionService);

        assertThat(response).isNotNull();
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        verify(dynamicPermissionService, never()).hasPermission(any(User.class), anyString());
    }

    @Test
    @DisplayName("ADMIN + MAPPING_MANAGE — ADMIN 자동 통과(회귀)")
    void admin_mappingManage_passes() {
        when(session.getAttribute(SessionConstants.USER_OBJECT))
                .thenReturn(userWithRole(UserRole.ADMIN, "admin01"));

        ResponseEntity<?> response = PermissionCheckUtils.checkPermission(
                session, "MAPPING_MANAGE", dynamicPermissionService);

        assertThat(response).isNull();
    }

    @Test
    @DisplayName("ADMIN + ERP_ACCESS — ADMIN 단락 통과(ERP 컨트롤러는 별도 게이트 보유)")
    void admin_erpAccess_passes() {
        when(session.getAttribute(SessionConstants.USER_OBJECT))
                .thenReturn(userWithRole(UserRole.ADMIN, "admin02"));

        ResponseEntity<?> response = PermissionCheckUtils.checkPermission(
                session, "ERP_ACCESS", dynamicPermissionService);

        assertThat(response).isNull();
    }

    @Test
    @DisplayName("CONSULTANT + MAPPING_MANAGE — 동적 권한이 거부하면 403")
    void consultant_mappingManage_fallsThrough() {
        when(session.getAttribute(SessionConstants.USER_OBJECT))
                .thenReturn(userWithRole(UserRole.CONSULTANT, "consultant01"));
        lenient()
                .when(dynamicPermissionService.hasPermission(any(User.class), eq("MAPPING_MANAGE")))
                .thenReturn(false);

        ResponseEntity<?> response = PermissionCheckUtils.checkPermission(
                session, "MAPPING_MANAGE", dynamicPermissionService);

        assertThat(response).isNotNull();
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    @DisplayName("미인증 — 401")
    void unauthenticated_returns401() {
        when(session.getAttribute(SessionConstants.USER_OBJECT)).thenReturn(null);

        ResponseEntity<?> response = PermissionCheckUtils.checkPermission(
                session, "MAPPING_MANAGE", dynamicPermissionService);

        assertThat(response).isNotNull();
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    }

    @Test
    @DisplayName("STAFF SecurityContext authorities = ROLE_STAFF 만 (ROLE_ADMIN 없음)")
    void staff_authorities_areRoleStaffNotAdmin() {
        when(session.getAttribute(SessionConstants.USER_OBJECT))
                .thenReturn(userWithRole(UserRole.STAFF, "staff-authz"));
        when(dynamicPermissionService.hasPermission(any(User.class), eq("MAPPING_MANAGE")))
                .thenReturn(true);

        ResponseEntity<?> response = PermissionCheckUtils.checkPermission(
                session, "MAPPING_MANAGE", dynamicPermissionService);

        assertThat(response).isNull();
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        assertThat(authentication).isNotNull();
        assertThat(authentication.getAuthorities())
                .extracting(a -> a.getAuthority())
                .contains("ROLE_STAFF")
                .doesNotContain("ROLE_ADMIN");
    }
}
