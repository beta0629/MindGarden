package com.coresolution.consultation.controller;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.coresolution.consultation.constant.SessionConstants;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.exception.ForbiddenException;
import com.coresolution.consultation.repository.PermissionRepository;
import com.coresolution.consultation.service.DynamicPermissionService;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpSession;

/**
 * role-permissions POST 비관리자 → ForbiddenException(403) 회귀.
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("PermissionManagementController — role-permissions ForbiddenException")
class PermissionManagementRolePermissionsForbiddenTest {

    @Mock
    private DynamicPermissionService dynamicPermissionService;

    @Mock
    private PermissionRepository permissionRepository;

    @InjectMocks
    private PermissionManagementController controller;

    @Test
    @DisplayName("STAFF 가 role-permissions POST 시 ForbiddenException (500 아님)")
    void setRolePermissions_staff_throwsForbiddenException() {
        User staff = User.builder()
                .userId("staff-1")
                .email("staff@example.com")
                .role(UserRole.STAFF)
                .build();
        staff.setId(11L);
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(SessionConstants.USER_OBJECT, staff);

        Map<String, Object> body = Map.of(
                "roleName", "CLIENT",
                "permissionCodes", List.of("PAYMENT_VIEW_OWN"));

        assertThatThrownBy(() -> controller.setRolePermissions(body, session))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageContaining("권한이 없습니다");
    }

    @Test
    @DisplayName("STAFF 가 manageable GET 시 ForbiddenException")
    void getManageablePermissions_staff_throwsForbiddenException() {
        User staff = User.builder()
                .userId("staff-2")
                .email("staff2@example.com")
                .role(UserRole.STAFF)
                .build();
        staff.setId(12L);
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(SessionConstants.USER_OBJECT, staff);

        assertThatThrownBy(() -> controller.getManageablePermissions(session))
                .isInstanceOf(ForbiddenException.class)
                .hasMessageContaining("권한이 없습니다");
    }
}
