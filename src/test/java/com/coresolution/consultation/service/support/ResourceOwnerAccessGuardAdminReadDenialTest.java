package com.coresolution.consultation.service.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

import com.coresolution.consultation.constant.SessionConstants;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.core.context.TenantContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Answers;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * PR-P — {@link ResourceOwnerAccessGuard#requireTenantAdminForRead} 거부 문구 회귀.
 *
 * @author CoreSolution
 * @since 2026-12-09
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("PR-P requireTenantAdminForRead — DENIAL_ADMIN_READ_ONLY")
class ResourceOwnerAccessGuardAdminReadDenialTest {

    private static final String TENANT_ID = "tenant-pr-p-admin-read";

    @Spy
    private ClientPathAccessGuard clientPathAccessGuard = new ClientPathAccessGuard(
            mock(ConsultantClientMappingRepository.class), mock(UserRepository.class));

    @Mock(answer = Answers.CALLS_REAL_METHODS)
    private ResourceOwnerAccessGuard resourceOwnerAccessGuard;

    @BeforeEach
    void setUp() {
        TenantContextHolder.setTenantId(TENANT_ID);
        ReflectionTestUtils.setField(resourceOwnerAccessGuard, "clientPathAccessGuard", clientPathAccessGuard);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("상수 DENIAL_ADMIN_READ_ONLY 문구")
    void denialAdminReadOnly_copy() {
        assertThat(ClientPathAccessGuard.DENIAL_ADMIN_READ_ONLY)
                .isEqualTo("관리자만 조회할 수 있습니다.");
    }

    @Test
    @DisplayName("STAFF·CONSULTANT·CLIENT — requireTenantAdminForRead 거부 문구 DENIAL_ADMIN_READ_ONLY")
    void nonAdmin_deniedWithAdminReadOnlyCopy() {
        for (UserRole denied : new UserRole[] {UserRole.STAFF, UserRole.CONSULTANT, UserRole.CLIENT}) {
            assertThatThrownBy(() -> resourceOwnerAccessGuard.requireTenantAdminForRead(sessionOf(denied)))
                    .isInstanceOf(AccessDeniedException.class)
                    .hasMessage(ClientPathAccessGuard.DENIAL_ADMIN_READ_ONLY);
        }
    }

    @Test
    @DisplayName("ADMIN — requireTenantAdminForRead 통과")
    void admin_allowed() {
        User admin = resourceOwnerAccessGuard.requireTenantAdminForRead(sessionOf(UserRole.ADMIN));
        assertThat(admin.getRole()).isEqualTo(UserRole.ADMIN);
    }

    @Test
    @DisplayName("STAFF — requireTenantAdminAccess(쓰기) 는 DENIAL_RESOURCE_UNAVAILABLE 유지")
    void staff_writePath_keepsResourceUnavailable() {
        assertThatThrownBy(() -> resourceOwnerAccessGuard.requireTenantAdminAccess(sessionOf(UserRole.STAFF)))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage(ResourceOwnerAccessGuard.DENIAL_RESOURCE_UNAVAILABLE);
    }

    private MockHttpSession sessionOf(UserRole role) {
        User user = new User();
        user.setId(role.isAdmin() ? 1L : 20L + role.ordinal());
        user.setRole(role);
        user.setTenantId(TENANT_ID);
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(SessionConstants.USER_OBJECT, user);
        session.setAttribute(SessionConstants.TENANT_ID, TENANT_ID);
        return session;
    }
}
