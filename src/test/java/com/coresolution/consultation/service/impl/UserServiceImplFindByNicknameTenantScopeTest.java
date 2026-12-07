package com.coresolution.consultation.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.service.BranchService;
import com.coresolution.consultation.service.EmailService;
import com.coresolution.consultation.util.PersonalDataEncryptionUtil;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.core.security.PasswordService;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * {@link UserServiceImpl#findByNickname} 테넌트 스코프 회귀.
 *
 * @author MindGarden
 * @since 2026-12-07
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("UserServiceImpl.findByNickname — 테넌트 스코프")
class UserServiceImplFindByNicknameTenantScopeTest {

    private static final String TENANT_A = "tenant-nick-a-" + UUID.randomUUID();
    private static final String TENANT_B = "tenant-nick-b-" + UUID.randomUUID();
    private static final String NICK = "shared-nick";

    @Mock
    private UserRepository userRepository;
    @Mock
    private PasswordService passwordService;
    @Mock
    private PersonalDataEncryptionUtil encryptionUtil;
    @Mock
    private EmailService emailService;
    @Mock
    private BranchService branchService;

    @InjectMocks
    private UserServiceImpl userService;

    @BeforeEach
    void setTenantA() {
        TenantContextHolder.setTenantId(TENANT_A);
    }

    @AfterEach
    void clearTenant() {
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("테넌트 컨텍스트 없으면 IllegalStateException")
    void findByNickname_noTenant_throws() {
        TenantContextHolder.clear();
        assertThatThrownBy(() -> userService.findByNickname(NICK))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Tenant ID");
        verify(userRepository, never()).findByTenantIdAndNickname(anyString(), anyString());
        verify(userRepository, never()).findByNickname(anyString());
    }

    @Test
    @DisplayName("현재 테넌트 A만 조회 — 테넌트 B 동일 nickname 은 보이지 않음")
    void findByNickname_usesTenantScopedRepository() {
        User userA = baseUser("ua", NICK);
        userA.setTenantId(TENANT_A);
        when(userRepository.findByTenantIdAndNickname(eq(TENANT_A), eq(NICK)))
                .thenReturn(Optional.of(userA));

        Optional<User> result = userService.findByNickname(NICK);

        assertThat(result).contains(userA);
        verify(userRepository).findByTenantIdAndNickname(TENANT_A, NICK);
        verify(userRepository, never()).findByTenantIdAndNickname(eq(TENANT_B), anyString());
        verify(userRepository, never()).findByNickname(anyString());
    }

    @Test
    @DisplayName("테넌트 A 컨텍스트에서 미존재 시 empty (B에만 있어도)")
    void findByNickname_emptyWhenOnlyOtherTenantHasNickname() {
        when(userRepository.findByTenantIdAndNickname(TENANT_A, NICK))
                .thenReturn(Optional.empty());

        assertThat(userService.findByNickname(NICK)).isEmpty();
        verify(userRepository).findByTenantIdAndNickname(TENANT_A, NICK);
        verify(userRepository, never()).findByNickname(anyString());
    }

    private static User baseUser(String userId, String nickname) {
        User u = new User();
        u.setUserId(userId);
        u.setEmail(userId + "@example.com");
        u.setNickname(nickname);
        u.setName(nickname);
        u.setPassword("encoded");
        u.setRole(UserRole.CLIENT);
        return u;
    }
}
