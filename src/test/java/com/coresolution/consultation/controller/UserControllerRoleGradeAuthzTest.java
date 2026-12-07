package com.coresolution.consultation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.constant.SessionConstants;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.service.DynamicPermissionService;
import com.coresolution.consultation.service.UserService;
import com.coresolution.consultation.service.support.ClientPathAccessGuard;
import com.coresolution.core.dto.ApiResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * UserController 역할·등급 변경 API ADMIN 전용 fail-closed 검증.
 * STAFF 가 운영에서 {@code USER_MANAGE} 를 가져도 {@code isAdmin()} 으로 차단한다.
 *
 * @author MindGarden
 * @since 2026-12-07
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("UserController — role/grade ADMIN 전용")
class UserControllerRoleGradeAuthzTest {

    private static final Long TARGET_USER_ID = 99L;

    @Mock
    private UserService userService;
    @Mock
    private DynamicPermissionService dynamicPermissionService;
    @Mock
    private ClientPathAccessGuard clientPathAccessGuard;

    private UserController controller;

    @BeforeEach
    void setUp() {
        controller = new UserController(userService, dynamicPermissionService, clientPathAccessGuard);
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("미인증 changeRole → AccessDeniedException")
    void changeRole_unauthenticated_denied() {
        assertThatThrownBy(() -> controller.changeRole(TARGET_USER_ID, "STAFF", new MockHttpSession()))
                .isInstanceOf(AccessDeniedException.class);
        verify(userService, never()).changeUserRole(anyLong(), anyString());
    }

    @Test
    @DisplayName("CONSULTANT → changeRole 403 (ADMIN 전용)")
    void changeRole_consultant_denied() {
        MockHttpSession session = sessionOf(10L, UserRole.CONSULTANT);

        assertThatThrownBy(() -> controller.changeRole(TARGET_USER_ID, "ADMIN", session))
                .isInstanceOf(AccessDeniedException.class);
        verify(userService, never()).changeUserRole(anyLong(), anyString());
        verify(dynamicPermissionService, never()).hasPermission(any(User.class), anyString());
    }

    @Test
    @DisplayName("STAFF + USER_MANAGE=true → changeRole 거부 (ADMIN 전용 fail-closed)")
    void changeRole_staffWithUserManage_denied() {
        MockHttpSession session = sessionOf(11L, UserRole.STAFF);

        assertThatThrownBy(() -> controller.changeRole(TARGET_USER_ID, "ADMIN", session))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("관리자");
        verify(userService, never()).changeUserRole(anyLong(), anyString());
        verify(dynamicPermissionService, never()).hasPermission(any(User.class), anyString());
    }

    @Test
    @DisplayName("STAFF + USER_MANAGE=true → changeGrade 거부 (ADMIN 전용 fail-closed)")
    void changeGrade_staffWithUserManage_denied() {
        MockHttpSession session = sessionOf(11L, UserRole.STAFF);

        assertThatThrownBy(() -> controller.changeGrade(TARGET_USER_ID, "GOLD", session))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("관리자");
        verify(userService, never()).changeUserGrade(anyLong(), anyString());
        verify(dynamicPermissionService, never()).hasPermission(any(User.class), anyString());
    }

    @Test
    @DisplayName("CLIENT → changeRole 403 (ADMIN 전용)")
    void changeRole_client_denied() {
        MockHttpSession session = sessionOf(12L, UserRole.CLIENT);

        assertThatThrownBy(() -> controller.changeRole(TARGET_USER_ID, "CONSULTANT", session))
                .isInstanceOf(AccessDeniedException.class);
        verify(userService, never()).changeUserRole(anyLong(), anyString());
        verify(dynamicPermissionService, never()).hasPermission(any(User.class), anyString());
    }

    @Test
    @DisplayName("ADMIN + USER_MANAGE → changeRole 성공")
    void changeRole_admin_success() {
        MockHttpSession session = sessionOf(1L, UserRole.ADMIN);
        when(dynamicPermissionService.hasPermission(any(User.class), eq("USER_MANAGE")))
                .thenReturn(true);

        ResponseEntity<ApiResponse<Void>> response =
                controller.changeRole(TARGET_USER_ID, "STAFF", session);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(userService).changeUserRole(TARGET_USER_ID, "STAFF");
    }

    @Test
    @DisplayName("ADMIN + USER_MANAGE → changeGrade 성공")
    void changeGrade_admin_success() {
        MockHttpSession session = sessionOf(1L, UserRole.ADMIN);
        when(dynamicPermissionService.hasPermission(any(User.class), eq("USER_MANAGE")))
                .thenReturn(true);

        ResponseEntity<ApiResponse<Void>> response =
                controller.changeGrade(TARGET_USER_ID, "SILVER", session);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        verify(userService).changeUserGrade(TARGET_USER_ID, "SILVER");
    }

    @Test
    @DisplayName("타 테넌트 대상 — 서비스 예외 전파(크로스 테넌트 fail-closed)")
    void changeRole_crossTenant_propagatesServiceFailure() {
        MockHttpSession session = sessionOf(1L, UserRole.ADMIN);
        when(dynamicPermissionService.hasPermission(any(User.class), eq("USER_MANAGE")))
                .thenReturn(true);
        doThrow(new RuntimeException("활성 사용자를 찾을 수 없습니다: " + TARGET_USER_ID))
                .when(userService).changeUserRole(eq(TARGET_USER_ID), anyString());

        assertThatThrownBy(() -> controller.changeRole(TARGET_USER_ID, "STAFF", session))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("찾을 수 없습니다");
    }

    private MockHttpSession sessionOf(Long userId, UserRole role) {
        User user = new User();
        user.setId(userId);
        user.setRole(role);
        user.setTenantId("tenant-role-grade-authz");
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(SessionConstants.USER_OBJECT, user);
        return session;
    }
}
