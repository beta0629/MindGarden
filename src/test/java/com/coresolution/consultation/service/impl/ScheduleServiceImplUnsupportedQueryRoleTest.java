package com.coresolution.consultation.service.impl;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.coresolution.consultation.repository.ScheduleRepository;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.core.context.TenantContextHolder;
import java.time.LocalDate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * date / date-range 조회에서 CLIENT·미지원 역할은 RuntimeException(500) 대신 IllegalArgumentException(400).
 *
 * @author CoreSolution
 * @since 2026-12-10
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ScheduleServiceImpl — unsupported query role → IllegalArgumentException")
class ScheduleServiceImplUnsupportedQueryRoleTest {

    private static final String TENANT_ID = "tenant-unsupported-query-role";
    private static final Long USER_ID = 7L;
    private static final LocalDate DAY = LocalDate.of(2026, 12, 10);

    @Mock
    private ScheduleRepository scheduleRepository;

    @Mock
    private UserRepository userRepository;

    @InjectMocks
    private ScheduleServiceImpl scheduleService;

    @BeforeEach
    void setUp() {
        TenantContextHolder.setTenantId(TENANT_ID);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("findSchedulesByUserRoleAndDate(CLIENT) → IllegalArgumentException")
    void date_clientRole_illegalArgument() {
        assertThatThrownBy(() -> scheduleService.findSchedulesByUserRoleAndDate(USER_ID, "CLIENT", DAY))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("지원하지 않는 조회 역할입니다.");
        verify(scheduleRepository, never()).findByTenantIdAndDate(anyString(), any());
        verify(scheduleRepository, never()).findByTenantIdAndConsultantIdAndDate(anyString(), anyLong(), any());
    }

    @Test
    @DisplayName("findSchedulesByUserRoleAndDateBetween(CLIENT) → IllegalArgumentException")
    void dateBetween_clientRole_illegalArgument() {
        assertThatThrownBy(() -> scheduleService.findSchedulesByUserRoleAndDateBetween(
                        USER_ID, "CLIENT", DAY, DAY))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("지원하지 않는 조회 역할입니다.");
        verify(scheduleRepository, never())
                .findByTenantIdAndDateBetween(anyString(), any(), any());
    }

    @Test
    @DisplayName("findSchedulesByUserRole(FOO) → IllegalArgumentException")
    void byRole_unknown_illegalArgument() {
        assertThatThrownBy(() -> scheduleService.findSchedulesByUserRole(USER_ID, "FOO"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("지원하지 않는 조회 역할입니다.");
    }
}
