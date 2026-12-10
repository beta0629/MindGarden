package com.coresolution.consultation.service.impl;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.constant.admin.AdminServiceUserFacingMessages;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.exception.EntityNotFoundException;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.core.context.TenantContextHolder;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

/**
 * 상담사 삭제 상태 조회 시 CLIENT·비상담사 id 는 404({@link EntityNotFoundException}) 경로.
 *
 * @author CoreSolution
 * @since 2026-12-09
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("AdminServiceImpl.checkConsultantDeletionStatus — wrong-id 404")
class AdminServiceImplConsultantWrongIdNotFoundTest {

    private static final String TENANT_ID = "tenant-consultant-wrong-id";
    private static final Long CLIENT_ID = 9001L;

    @Mock private UserRepository userRepository;

    @InjectMocks private AdminServiceImpl adminService;

    @BeforeEach
    void setUp() {
        TenantContextHolder.setTenantId(TENANT_ID);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("없는 사용자 — EntityNotFoundException(MSG_CONSULTANT_NOT_FOUND)")
    void missingUser_entityNotFound() {
        when(userRepository.findByTenantIdAndId(eq(TENANT_ID), eq(CLIENT_ID)))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> adminService.checkConsultantDeletionStatus(CLIENT_ID))
                .isInstanceOf(EntityNotFoundException.class)
                .hasMessage(AdminServiceUserFacingMessages.MSG_CONSULTANT_NOT_FOUND);
    }

    @Test
    @DisplayName("CLIENT 역할 사용자 — EntityNotFoundException(MSG_CONSULTANT_NOT_FOUND)")
    void clientRole_entityNotFound() {
        User client = new User();
        client.setId(CLIENT_ID);
        client.setRole(UserRole.CLIENT);
        client.setTenantId(TENANT_ID);
        when(userRepository.findByTenantIdAndId(eq(TENANT_ID), eq(CLIENT_ID)))
                .thenReturn(Optional.of(client));

        assertThatThrownBy(() -> adminService.checkConsultantDeletionStatus(CLIENT_ID))
                .isInstanceOf(EntityNotFoundException.class)
                .hasMessage(AdminServiceUserFacingMessages.MSG_CONSULTANT_NOT_FOUND);
    }
}
