package com.coresolution.consultation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.constant.SessionConstants;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.service.AdminService;
import com.coresolution.consultation.service.support.ClientPathAccessGuard;
import com.coresolution.consultation.service.support.ResourceOwnerAccessGuard;
import com.coresolution.core.context.TenantContextHolder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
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
import org.springframework.test.util.ReflectionTestUtils;

/**
 * PR-O — STAFF 조회 권한·거부 문구·ADMIN-only 쓰기 회귀.
 *
 * @author CoreSolution
 * @since 2026-12-09
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("PR-O STAFF read authz / denial copy")
class AdminStaffReadAuthzPrOTest {

    private static final String TENANT_ID = "tenant-pr-o-staff-read";

    @Mock private AdminService adminService;
    @Mock private ResourceOwnerAccessGuard resourceOwnerAccessGuard;

    @Spy
    private ClientPathAccessGuard clientPathAccessGuard = new ClientPathAccessGuard(
            mock(ConsultantClientMappingRepository.class), mock(UserRepository.class));

    @InjectMocks
    private AdminController adminController;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        TenantContextHolder.setTenantId(TENANT_ID);
        ReflectionTestUtils.setField(adminController, "clientPathAccessGuard", clientPathAccessGuard);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("CONSULTANT·CLIENT — pending-deposit GET 거부 문구 DENIAL_MANAGER_READ_ONLY")
    void pendingDeposit_readDenialCopy() {
        for (UserRole denied : new UserRole[] {UserRole.CONSULTANT, UserRole.CLIENT}) {
            assertThatThrownBy(() -> adminController.getPendingDepositMappings(sessionOf(denied), null, null))
                    .isInstanceOf(AccessDeniedException.class)
                    .hasMessage(ClientPathAccessGuard.DENIAL_MANAGER_READ_ONLY);
        }
        verify(adminService, never()).getPendingDepositMappings();
    }

    @Test
    @DisplayName("STAFF — refund-statistics requireTenantAdminForRead 거부 (DENIAL_ADMIN_READ_ONLY)")
    void staff_refundStatistics_forbidden() {
        when(resourceOwnerAccessGuard.requireTenantAdminForRead(any()))
                .thenThrow(new AccessDeniedException(ClientPathAccessGuard.DENIAL_ADMIN_READ_ONLY));
        ReflectionTestUtils.setField(adminController, "resourceOwnerAccessGuard", resourceOwnerAccessGuard);

        assertThatThrownBy(() -> adminController.getRefundStatistics("month", sessionOf(UserRole.STAFF)))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage(ClientPathAccessGuard.DENIAL_ADMIN_READ_ONLY);
        verify(adminService, never()).getRefundStatistics(any(), any());
    }

    @Test
    @DisplayName("DENIAL_ADMIN_READ_ONLY 문구는 관리자만 조회 복사본")
    void denialAdminReadOnly_copy() {
        assertThat(ClientPathAccessGuard.DENIAL_ADMIN_READ_ONLY)
                .isEqualTo("관리자만 조회할 수 있습니다.");
    }

    @Test
    @DisplayName("DENIAL_UNMAPPED_CLIENT 문구는 배정된 내담자 복사본")
    void denialUnmappedClient_copy() {
        assertThat(ClientPathAccessGuard.DENIAL_UNMAPPED_CLIENT)
                .isEqualTo("배정된 내담자의 정보만 조회할 수 있습니다.");
    }

    @Test
    @DisplayName("PermissionInitializationServiceImpl staffPermissions 에 MAPPING_VIEW·STATISTICS_VIEW 포함")
    void staffPermissionsSeedIncludesMappingAndStatisticsView() throws Exception {
        Path source = Path.of(
                "src/main/java/com/coresolution/consultation/service/impl/PermissionInitializationServiceImpl.java");
        String content = Files.readString(source, StandardCharsets.UTF_8);
        int staffBlock = content.indexOf("List<String> staffPermissions = List.of(");
        assertThat(staffBlock).isGreaterThanOrEqualTo(0);
        int end = content.indexOf(");", staffBlock);
        String block = content.substring(staffBlock, end);
        assertThat(block).contains("MAPPING_VIEW");
        assertThat(block).contains("STATISTICS_VIEW");
        assertThat(block).doesNotContain("SYSTEM_CONFIGURATION");
        assertThat(block).doesNotContain("REFUND_MANAGE");
        assertThat(block).doesNotContain("MAPPING_MANAGE");
    }

    @Test
    @DisplayName("Flyway V20261209_103 시드 파일에 STAFF MAPPING_VIEW·STATISTICS_VIEW baseline 존재")
    void migrationSeedsStaffMappingAndStatisticsView() throws Exception {
        Path migration = Path.of(
                "src/main/resources/db/migration/V20261209_103__seed_staff_mapping_view_statistics_view.sql");
        String sql = Files.readString(migration, StandardCharsets.UTF_8);
        assertThat(sql).contains("MAPPING_VIEW");
        assertThat(sql).contains("STATISTICS_VIEW");
        assertThat(sql).contains("role_name = 'STAFF'");
        assertThat(sql).contains("tenant_id");
        assertThat(sql).doesNotContain("tenant-");
    }

    private MockHttpSession sessionOf(UserRole role) {
        User user = new User();
        user.setId(role.isAdmin() ? 1L : 20L + role.ordinal());
        user.setRole(role);
        user.setTenantId(TENANT_ID);
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(SessionConstants.USER_OBJECT, user);
        return session;
    }
}
