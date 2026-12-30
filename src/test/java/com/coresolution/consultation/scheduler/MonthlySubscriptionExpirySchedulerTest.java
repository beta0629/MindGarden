package com.coresolution.consultation.scheduler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Method;
import java.time.LocalDate;

import com.coresolution.consultation.service.MonthlySubscriptionExpiryService;
import com.coresolution.consultation.service.MonthlySubscriptionExpiryService.ExpiryResult;
import com.coresolution.consultation.util.ReservationSmsBusinessHours;
import com.coresolution.core.service.SchedulerAlertService;
import com.coresolution.core.service.SchedulerExecutionLogService;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * {@link MonthlySubscriptionExpiryScheduler} 단위 테스트.
 *
 * @author CoreSolution
 * @since 2026-12-29
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("월 정액 기간 만료 스케줄러")
class MonthlySubscriptionExpirySchedulerTest {

    @Mock private MonthlySubscriptionExpiryService expiryService;
    @Mock private SchedulerExecutionLogService logService;
    @Mock private SchedulerAlertService alertService;

    @InjectMocks private MonthlySubscriptionExpiryScheduler scheduler;

    @Test
    @DisplayName("한국 시간 기준일로 실행하고 결과를 기록하며, 실패가 없으면 알림을 보내지 않는다")
    void runsWithSeoulDate() {
        LocalDate today = LocalDate.now(ReservationSmsBusinessHours.ZONE_SEOUL);
        when(expiryService.expireForAllActiveTenants(today)).thenReturn(new ExpiryResult(2, 3, 1, 0));

        scheduler.expireEndedSubscriptions();

        verify(logService).saveExecutionLog(anyString(), eq("ALL"), anyString(), eq("SUCCESS"),
                eq("{\"expiredMappings\":2,\"expiredSessions\":3,\"postponed\":1,\"failed\":0}"));
        verify(alertService, never()).sendFailureAlert(anyString(), anyString(), anyInt(), any());
    }

    @Test
    @DisplayName("일부 실패와 전체 예외 모두 실패로 기록하고 알린다")
    void alertsOnFailure() {
        when(expiryService.expireForAllActiveTenants(any()))
                .thenReturn(new ExpiryResult(1, 1, 0, 2))
                .thenThrow(new IllegalStateException("DB 연결 실패"));

        scheduler.expireEndedSubscriptions();
        scheduler.expireEndedSubscriptions();

        verify(alertService).sendFailureAlert(anyString(), anyString(), eq(2), anyString());
        verify(alertService).sendFailureAlert(anyString(), anyString(), eq(1), eq("DB 연결 실패"));
    }

    @Test
    @DisplayName("매일 02:00 Asia/Seoul 기본값, 설정키 재정의, ShedLock 을 쓴다")
    void scheduleContract() throws NoSuchMethodException {
        Method method = MonthlySubscriptionExpiryScheduler.class.getMethod("expireEndedSubscriptions");

        Scheduled scheduled = method.getAnnotation(Scheduled.class);
        assertThat(scheduled.cron()).isEqualTo("${scheduler.monthly-subscription-expiry.cron:0 0 2 * * *}");
        assertThat(scheduled.zone()).isEqualTo("Asia/Seoul");
        assertThat(method.getAnnotation(SchedulerLock.class).name()).isEqualTo("MonthlySubscriptionExpiry");
    }
}
