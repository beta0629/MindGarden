package com.coresolution.consultation.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.exception.EntityNotFoundException;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.service.BranchService;
import com.coresolution.consultation.service.EmailService;
import com.coresolution.consultation.util.PersonalDataEncryptionUtil;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.core.security.PasswordService;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * {@link UserServiceImpl#changeUserGrade} 저장 경로 단위 검증.
 *
 * <p>with-stats 의 {@code consultant.grade} 는 동일 {@code users.grade} 를 읽는다.
 * 본 테스트는 PUT grade 후 persist 가 실제로 호출됨을 단언한다.</p>
 *
 * @author MindGarden
 * @since 2026-12-07
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("UserServiceImpl changeUserGrade 저장")
class UserServiceImplChangeUserGradeTest {

    private static final String TENANT_ID = "tenant-grade-persist";
    private static final Long USER_ID = 42L;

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
    void setUp() {
        TenantContextHolder.setTenantId(TENANT_ID);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("등급 변경 시 setGrade 후 repository.save 호출")
    void changeUserGrade_persistsNewGrade() {
        User existing = new User();
        existing.setId(USER_ID);
        existing.setTenantId(TENANT_ID);
        existing.setGrade("CONSULTANT_JUNIOR");
        existing.setVersion(1L);
        when(userRepository.findByTenantIdAndId(eq(TENANT_ID), eq(USER_ID)))
                .thenReturn(Optional.of(existing));
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));

        userService.changeUserGrade(USER_ID, "CONSULTANT_SENIOR");

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).save(captor.capture());
        assertThat(captor.getValue().getGrade()).isEqualTo("CONSULTANT_SENIOR");
        assertThat(captor.getValue().getLastGradeUpdate()).isNotNull();
    }

    @Test
    @DisplayName("동일 등급이면 save 생략 (멱등)")
    void changeUserGrade_sameGrade_skipsSave() {
        User existing = new User();
        existing.setId(USER_ID);
        existing.setTenantId(TENANT_ID);
        existing.setGrade("CONSULTANT_SENIOR");
        when(userRepository.findByTenantIdAndId(eq(TENANT_ID), eq(USER_ID)))
                .thenReturn(Optional.of(existing));

        userService.changeUserGrade(USER_ID, "CONSULTANT_SENIOR");

        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    @DisplayName("없는 사용자 → EntityNotFoundException")
    void findActiveByIdOrThrow_missing_entityNotFound() {
        when(userRepository.findByTenantIdAndId(eq(TENANT_ID), eq(999999999L)))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.findActiveByIdOrThrow(999999999L))
                .isInstanceOf(EntityNotFoundException.class)
                .hasMessageContaining("찾을 수 없습니다");
    }
}
