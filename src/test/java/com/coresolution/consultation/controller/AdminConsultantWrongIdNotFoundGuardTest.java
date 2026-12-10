package com.coresolution.consultation.controller;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.constant.SessionConstants;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.constant.admin.AdminServiceUserFacingMessages;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.exception.EntityNotFoundException;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.service.AdminService;
import com.coresolution.consultation.service.ConsultantStatsService;
import com.coresolution.consultation.service.support.ClientPathAccessGuard;
import com.coresolution.consultation.service.support.ResourceOwnerAccessGuard;
import com.coresolution.core.context.TenantContextHolder;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Answers;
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
 * PR-N — consultants with-stats/{id} · deletion-status 없는 id 시 ADMIN 404 / 비관리자 403.
 *
 * @author CoreSolution
 * @since 2026-12-09
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("PR-N consultant wrong-id ADMIN 404 / non-admin 403")
class AdminConsultantWrongIdNotFoundGuardTest {

    private static final String TENANT_ID = "tenant-pr-n-wrong-id";
    private static final Long MISSING_ID = 404_404L;

    @Mock private AdminService adminService;
    @Mock private ConsultantStatsService consultantStatsService;
    @Mock private UserRepository userRepository;
    @Mock private ConsultantClientMappingRepository mappingRepository;

    @Spy
    private ClientPathAccessGuard clientPathAccessGuard =
            new ClientPathAccessGuard(mock(ConsultantClientMappingRepository.class), mock(UserRepository.class));

    @Mock(answer = Answers.CALLS_REAL_METHODS)
    private ResourceOwnerAccessGuard resourceOwnerAccessGuard;

    @InjectMocks private AdminController adminController;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        TenantContextHolder.setTenantId(TENANT_ID);
        ReflectionTestUtils.setField(clientPathAccessGuard, "userRepository", userRepository);
        ReflectionTestUtils.setField(clientPathAccessGuard, "consultantClientMappingRepository", mappingRepository);
        ReflectionTestUtils.setField(resourceOwnerAccessGuard, "clientPathAccessGuard", clientPathAccessGuard);
        ReflectionTestUtils.setField(adminController, "clientPathAccessGuard", clientPathAccessGuard);
        ReflectionTestUtils.setField(adminController, "resourceOwnerAccessGuard", resourceOwnerAccessGuard);
        ReflectionTestUtils.setField(adminController, "consultantStatsService", consultantStatsService);
        ReflectionTestUtils.setField(adminController, "adminService", adminService);

        when(userRepository.findByTenantIdAndId(eq(TENANT_ID), eq(MISSING_ID)))
                .thenReturn(Optional.empty());
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("ADMIN 없는 id — with-stats · deletion-status 모두 EntityNotFoundException")
    void adminMissingId_entityNotFoundOnBoth() {
        MockHttpSession admin = sessionOf(1L, UserRole.ADMIN);

        assertThatThrownBy(() -> adminController.getConsultantWithStats(MISSING_ID, admin))
                .isInstanceOf(EntityNotFoundException.class)
                .hasMessage(AdminServiceUserFacingMessages.MSG_CONSULTANT_NOT_FOUND);
        assertThatThrownBy(() -> adminController.checkConsultantDeletionStatus(MISSING_ID, admin))
                .isInstanceOf(EntityNotFoundException.class)
                .hasMessage(AdminServiceUserFacingMessages.MSG_CONSULTANT_NOT_FOUND);

        verify(consultantStatsService, never()).getConsultantWithStats(any());
        verify(adminService, never()).checkConsultantDeletionStatus(any());
    }

    @Test
    @DisplayName("STAFF 없는 id — 403 resource unavailable (서비스 미호출)")
    void staffMissingId_forbidden() {
        MockHttpSession staff = sessionOf(2L, UserRole.STAFF);

        assertThatThrownBy(() -> adminController.getConsultantWithStats(MISSING_ID, staff))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage(ResourceOwnerAccessGuard.DENIAL_RESOURCE_UNAVAILABLE);
        assertThatThrownBy(() -> adminController.checkConsultantDeletionStatus(MISSING_ID, staff))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage(ResourceOwnerAccessGuard.DENIAL_RESOURCE_UNAVAILABLE);

        verify(consultantStatsService, never()).getConsultantWithStats(any());
        verify(adminService, never()).checkConsultantDeletionStatus(any());
    }

    @Test
    @DisplayName("CONSULTANT·CLIENT — 존재 여부 무관 403")
    void nonManagers_forbidden() {
        MockHttpSession consultant = sessionOf(3L, UserRole.CONSULTANT);
        MockHttpSession client = sessionOf(4L, UserRole.CLIENT);

        assertThatThrownBy(() -> adminController.getConsultantWithStats(MISSING_ID, consultant))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> adminController.checkConsultantDeletionStatus(MISSING_ID, consultant))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> adminController.getConsultantWithStats(MISSING_ID, client))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> adminController.checkConsultantDeletionStatus(MISSING_ID, client))
                .isInstanceOf(AccessDeniedException.class);

        verify(consultantStatsService, never()).getConsultantWithStats(any());
        verify(adminService, never()).checkConsultantDeletionStatus(any());
    }

    private static MockHttpSession sessionOf(Long id, UserRole role) {
        User user = new User();
        user.setId(id);
        user.setRole(role);
        user.setTenantId(TENANT_ID);
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(SessionConstants.USER_OBJECT, user);
        return session;
    }
}
