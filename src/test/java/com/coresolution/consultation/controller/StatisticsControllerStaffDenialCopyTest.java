package com.coresolution.consultation.controller;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;

import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.service.DynamicPermissionService;
import com.coresolution.consultation.service.StatisticsService;
import com.coresolution.consultation.service.support.ClientPathAccessGuard;
import com.coresolution.consultation.constant.SessionConstants;
import java.util.function.Consumer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.access.AccessDeniedException;

/**
 * {@link StatisticsController} — 권한 없는 STAFF 의 조회 거부 문구가 관리자 전용 조회 문구로 통일되는지 확인한다.
 *
 * @author CoreSolution
 * @since 2026-12-10
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("StatisticsController — STAFF 거부 문구 DENIAL_ADMIN_READ_ONLY")
class StatisticsControllerStaffDenialCopyTest {

    private static final String TENANT_ID = "tenant-test-statistics";

    @Mock
    private StatisticsService statisticsService;

    @Mock
    private DynamicPermissionService dynamicPermissionService;

    @Test
    @DisplayName("overall·trends·chart-data·recent-activity — 권한 없음 → 관리자만 조회할 수 있습니다.")
    void staffWithoutReportView_getsAdminReadDenialCopy() {
        StatisticsController controller = new StatisticsController(statisticsService, dynamicPermissionService);
        MockHttpSession staff = staffSession();

        assertDenied(s -> controller.getOverallStatistics(s), staff);
        assertDenied(s -> controller.getTrendStatistics(s), staff);
        assertDenied(s -> controller.getChartData(s), staff);
        assertDenied(s -> controller.getRecentActivity(s), staff);
        verifyNoInteractions(statisticsService);
    }

    private static void assertDenied(Consumer<MockHttpSession> call, MockHttpSession session) {
        assertThatThrownBy(() -> call.accept(session))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage(ClientPathAccessGuard.DENIAL_ADMIN_READ_ONLY);
    }

    private static MockHttpSession staffSession() {
        User user = new User();
        user.setId(21L);
        user.setRole(UserRole.STAFF);
        user.setTenantId(TENANT_ID);
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(SessionConstants.USER_OBJECT, user);
        return session;
    }
}
