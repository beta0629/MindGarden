package com.coresolution.consultation.scheduler;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

import com.coresolution.consultation.service.MonthlySubscriptionExpiryService;
import com.coresolution.consultation.service.MonthlySubscriptionExpiryService.ExpiryResult;
import com.coresolution.consultation.util.ReservationSmsBusinessHours;
import com.coresolution.core.service.SchedulerAlertService;
import com.coresolution.core.service.SchedulerExecutionLogService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 월 정액 이용 기간 만료 배치. 매일 02:00(Asia/Seoul)에 남은 회기를 환불 없이 소멸시킨다.
 *
 * @author CoreSolution
 * @since 2026-12-29
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(
        name = "scheduler.monthly-subscription-expiry.enabled",
        havingValue = "true",
        matchIfMissing = true)
public class MonthlySubscriptionExpiryScheduler {

    private static final String SCHEDULER_NAME = "MonthlySubscriptionExpiry";
    private static final String ALL_TENANTS = "ALL";
    private static final String STATUS_SUCCESS = "SUCCESS";
    private static final String STATUS_FAILED = "FAILED";

    private final MonthlySubscriptionExpiryService expiryService;
    private final SchedulerExecutionLogService logService;
    private final SchedulerAlertService alertService;

    /**
     * 기간이 끝난 월 정액을 소멸시킨다. 일부가 실패하면 알림을 보내고, 실패한 매핑은 다음 실행에서 다시 처리된다.
     */
    @Scheduled(cron = "${scheduler.monthly-subscription-expiry.cron:0 0 2 * * *}",
            zone = "Asia/Seoul")
    @SchedulerLock(name = SCHEDULER_NAME, lockAtMostFor = "PT30M", lockAtLeastFor = "PT30S")
    public void expireEndedSubscriptions() {
        String executionId = UUID.randomUUID().toString();
        LocalDateTime startTime = LocalDateTime.now();
        try {
            ExpiryResult result = expiryService.expireForAllActiveTenants(
                    LocalDate.now(ReservationSmsBusinessHours.ZONE_SEOUL));
            log.info("[{}] 완료: executionId={}, durationMs={}, result={}", SCHEDULER_NAME, executionId,
                    Duration.between(startTime, LocalDateTime.now()).toMillis(), result);
            String resultData = String.format(
                    "{\"expiredMappings\":%d,\"expiredSessions\":%d,\"postponed\":%d,\"failed\":%d}",
                    result.expiredMappings(), result.expiredSessions(), result.postponed(), result.failed());
            boolean failed = result.failed() > 0;
            logService.saveExecutionLog(executionId, ALL_TENANTS, SCHEDULER_NAME,
                    failed ? STATUS_FAILED : STATUS_SUCCESS, resultData);
            if (failed) {
                alertService.sendFailureAlert(SCHEDULER_NAME, executionId, result.failed(), resultData);
            }
        } catch (Exception e) {
            log.error("[{}] 실패: executionId={}, error={}", SCHEDULER_NAME, executionId, e.getMessage(), e);
            logService.saveExecutionLog(
                    executionId, ALL_TENANTS, SCHEDULER_NAME, STATUS_FAILED, null, e.getMessage());
            alertService.sendFailureAlert(SCHEDULER_NAME, executionId, 1, e.getMessage());
        }
    }
}
