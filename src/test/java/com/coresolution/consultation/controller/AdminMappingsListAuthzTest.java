package com.coresolution.consultation.controller;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.constant.SessionConstants;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.dto.AdminListPageResult;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.service.AdminService;
import com.coresolution.consultation.service.ClientMappingListPayloadService;
import com.coresolution.consultation.service.DynamicPermissionService;
import com.coresolution.consultation.service.ScheduleClientReminderSmsStatusService;
import com.coresolution.consultation.service.support.ClientPathAccessGuard;
import com.coresolution.core.context.TenantContextHolder;
import java.util.Collections;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * GET /api/v1/admin/mappings · /mappings/stats · /pending-deposit-stats 인가.
 *
 * <p>CONSULTANT 는 MAPPING_VIEW 시드가 있어도 센터 전체 목록·집계는 manager-only 403.
 * self-scoped clients 엔드포인트와 분리한다.</p>
 *
 * @author CoreSolution
 * @since 2026-12-09
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("Admin mappings list/stats — manager-only authz")
class AdminMappingsListAuthzTest {

    private static final String TENANT_ID = "tenant-mappings-list-authz";

    @Mock private AdminService adminService;
    @Mock private DynamicPermissionService dynamicPermissionService;
    @Mock private ClientMappingListPayloadService clientMappingListPayloadService;
    @Mock private ScheduleClientReminderSmsStatusService scheduleClientReminderSmsStatusService;

    @Spy
    private ClientPathAccessGuard clientPathAccessGuard = new ClientPathAccessGuard(
            mock(ConsultantClientMappingRepository.class), mock(UserRepository.class));

    @InjectMocks
    private AdminController adminController;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        TenantContextHolder.setTenantId(TENANT_ID);
        when(dynamicPermissionService.hasPermission(any(User.class), eq("MAPPING_VIEW")))
                .thenReturn(true);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("CONSULTANT·CLIENT — getAllMappings/getMappingStats/getPendingDepositStats 403 DENIAL_MANAGER_READ_ONLY, 서비스 미호출")
    void consultantAndClient_deniedBeforeService() {
        for (UserRole denied : new UserRole[] {UserRole.CONSULTANT, UserRole.CLIENT}) {
            MockHttpSession session = sessionOf(denied);
            assertReadDenied(() -> adminController.getAllMappings(session, 0, 20));
            assertReadDenied(() -> adminController.getMappingStats(session));
            assertReadDenied(() -> adminController.getPendingDepositStats(session));
        }
        verifyNoInteractions(adminService);
    }

    @Test
    @DisplayName("STAFF·ADMIN — 세 엔드포인트 모두 서비스까지 도달")
    void staffAndAdmin_reachService() {
        when(adminService.getMappingsPage(any()))
                .thenReturn(new AdminListPageResult<>(Collections.emptyList(), 0L));
        when(adminService.getAllMappings()).thenReturn(Collections.emptyList());
        when(adminService.getPendingDepositMappings()).thenReturn(Collections.emptyList());
        when(clientMappingListPayloadService.buildPayloads(any())).thenReturn(Collections.emptyList());
        when(adminService.getConsultantClientKeysWithOccupyingSchedulesOnOrAfter(any(), any()))
                .thenReturn(Collections.emptySet());
        when(adminService.getMappingIdsWithOccupyingConsultationSchedules(any()))
                .thenReturn(Collections.emptySet());
        when(adminService.getConsultantClientKeysWithOccupyingConsultationSchedules(any()))
                .thenReturn(Collections.emptySet());
        when(adminService.getMappingIdsWithOpenOccupyingConsultationSchedules(any()))
                .thenReturn(Collections.emptySet());
        when(adminService.getNextConsultationDateByMappingId(any(), any()))
                .thenReturn(Collections.emptyMap());
        when(adminService.getConsultationSchedulesByMappingId(any(), any()))
                .thenReturn(Collections.emptyMap());
        when(scheduleClientReminderSmsStatusService
                .resolveForNextConsultationByMappingIds(any(), any(), any()))
                .thenReturn(Collections.emptyMap());
        when(adminService.resolveMergedPackageDisplayMap(any(), any()))
                .thenReturn(Collections.emptyMap());

        for (UserRole allowed : new UserRole[] {UserRole.STAFF, UserRole.ADMIN}) {
            MockHttpSession session = sessionOf(allowed);
            adminController.getAllMappings(session, 0, 20);
            adminController.getMappingStats(session);
            adminController.getPendingDepositStats(session);
        }

        verify(adminService, times(2)).getMappingsPage(any());
        verify(adminService, times(2)).getAllMappings();
        verify(adminService, times(2)).getPendingDepositMappings();
    }

    private static void assertReadDenied(Runnable call) {
        assertThatThrownBy(call::run)
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage(ClientPathAccessGuard.DENIAL_MANAGER_READ_ONLY);
    }

    private MockHttpSession sessionOf(UserRole role) {
        User user = new User();
        user.setId(role.isAdmin() ? 1L : 20L);
        user.setRole(role);
        user.setTenantId(TENANT_ID);
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(SessionConstants.USER_OBJECT, user);
        return session;
    }
}
