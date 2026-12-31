package com.coresolution.consultation.service.impl;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import com.coresolution.consultation.constant.ConsultationPackageUsageType;
import com.coresolution.consultation.constant.MonthlySubscriptionConstants;
import com.coresolution.consultation.constant.MonthlySubscriptionMessages;
import com.coresolution.consultation.constant.ScheduleStatus;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.ConsultantClientMapping.MappingStatus;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.ScheduleRepository;
import com.coresolution.consultation.service.MonthlySubscriptionDeferredStartService;
import com.coresolution.consultation.service.MonthlySubscriptionExpiryService;
import com.coresolution.consultation.service.support.ClientEventWriteSupport;
import com.coresolution.consultation.service.support.MonthlySubscriptionTransferFamily;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.core.service.TenantService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

/**
 * {@link MonthlySubscriptionExpiryService} 구현.
 *
 * <p>끝나지 않은 상담(예약·확정·진행 중·가예약)이 이용 기간 안에 남은 매핑은 통째로 미룬다. 그 상담이 완료되거나
 * 취소되면 다음 실행에서 남은 회기를 소멸시킨다.</p>
 *
 * @author CoreSolution
 * @since 2026-12-29
 */
@Slf4j
@Service
public class MonthlySubscriptionExpiryServiceImpl implements MonthlySubscriptionExpiryService {

    /**
     * 회기를 쓸 수 있거나 잠시 멈췄거나 모두 쓴 상태. 결제·승인 대기와 이미 종료된 매핑은 제외한다.
     *
     * <p>모두 쓴 매핑도 지난 상담이 뒤늦게 취소되면 회기가 돌아오므로, 기간이 끝나면 함께 종료해 되살아나지 않게 한다.</p>
     */
    private static final Set<MappingStatus> EXPIRABLE_STATUSES = Set.of(
            MappingStatus.ACTIVE, MappingStatus.INACTIVE, MappingStatus.SUSPENDED, MappingStatus.SESSIONS_EXHAUSTED);

    private final ConsultantClientMappingRepository mappingRepository;
    private final ScheduleRepository scheduleRepository;
    private final TenantService tenantService;
    private final ClientEventWriteSupport clientEventWriteSupport;
    private final TransactionTemplate requiresNewTransaction;

    @Autowired(required = false)
    private MonthlySubscriptionDeferredStartService deferredStartService;

    public MonthlySubscriptionExpiryServiceImpl(
            ConsultantClientMappingRepository mappingRepository,
            ScheduleRepository scheduleRepository,
            TenantService tenantService,
            ClientEventWriteSupport clientEventWriteSupport,
            PlatformTransactionManager transactionManager) {
        this.mappingRepository = mappingRepository;
        this.scheduleRepository = scheduleRepository;
        this.tenantService = tenantService;
        this.clientEventWriteSupport = clientEventWriteSupport;
        this.requiresNewTransaction = new TransactionTemplate(transactionManager);
        this.requiresNewTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public ExpiryResult expireForAllActiveTenants(LocalDate today) {
        ExpiryResult total = ExpiryResult.EMPTY;
        for (String tenantId : tenantService.getAllActiveTenantIds()) {
            try {
                total = total.plus(expireForTenant(tenantId, today));
            } catch (Exception e) {
                log.error("월 정액 기간 만료 처리 실패: tenantId={}, error={}", tenantId, e.getMessage(), e);
                total = total.plus(new ExpiryResult(0, 0, 0, 1));
            }
        }
        return total;
    }

    @Override
    public ExpiryResult expireForTenant(String tenantId, LocalDate today) {
        if (!StringUtils.hasText(tenantId)) {
            throw new IllegalArgumentException(MonthlySubscriptionMessages.MSG_TENANT_REQUIRED);
        }
        String previousTenantId = TenantContextHolder.getTenantId();
        TenantContextHolder.setTenantId(tenantId);
        try {
            ExpiryResult total = reconcileDeferredStarts(tenantId);
            List<Long> mappingIds = mappingRepository.findIdsWithEndedUsagePeriod(
                    tenantId, ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION, EXPIRABLE_STATUSES, today);
            for (Long mappingId : mappingIds) {
                total = total.plus(expireIsolated(tenantId, mappingId, today));
            }
            return total;
        } finally {
            if (StringUtils.hasText(previousTenantId)) {
                TenantContextHolder.setTenantId(previousTenantId);
            } else {
                TenantContextHolder.clear();
            }
        }
    }

    /**
     * 회기권이 끝났는데 대기로 남은 월 정액의 기간을 확정한다. 실패 건수만 집계에 더한다.
     */
    private ExpiryResult reconcileDeferredStarts(String tenantId) {
        ExpiryResult total = ExpiryResult.EMPTY;
        if (deferredStartService == null) {
            return total;
        }
        for (Long clientId : deferredStartService.findClientIdsWithDeferred(tenantId)) {
            try {
                requiresNewTransaction.executeWithoutResult(
                        status -> deferredStartService.reconcile(tenantId, clientId));
            } catch (Exception e) {
                log.error("대기 월 정액 기간 확정 실패: tenantId={}, clientId={}, error={}",
                        tenantId, clientId, e.getMessage(), e);
                total = total.plus(new ExpiryResult(0, 0, 0, 1));
            }
        }
        return total;
    }

    private ExpiryResult expireIsolated(String tenantId, Long mappingId, LocalDate today) {
        try {
            return requiresNewTransaction.execute(status -> expireMapping(tenantId, mappingId, today));
        } catch (Exception e) {
            log.error("월 정액 기간 만료 처리 실패: tenantId={}, mappingId={}, error={}",
                    tenantId, mappingId, e.getMessage(), e);
            return new ExpiryResult(0, 0, 0, 1);
        }
    }

    private ExpiryResult expireMapping(String tenantId, Long mappingId, LocalDate today) {
        ConsultantClientMapping mapping =
                mappingRepository.findByTenantIdAndIdForUpdate(tenantId, mappingId).orElse(null);
        // 목록을 읽은 뒤 환불·종료·기간 변경이 먼저 반영됐을 수 있어 잠근 값으로 다시 확인한다.
        if (mapping == null || !mapping.isMonthlySubscription() || mapping.isExpirySettled()
                || mapping.getPaymentStatus() == ConsultantClientMapping.PaymentStatus.REFUNDED
                || MonthlySubscriptionConstants.TERMINATION_REASON_REFUNDED.equals(mapping.getTerminationReason())
                || !EXPIRABLE_STATUSES.contains(mapping.getStatus())
                || !mapping.getUsagePeriodEnd().isBefore(today)) {
            return ExpiryResult.EMPTY;
        }
        long unfinished = scheduleRepository.countConsultationSchedulesForMappingsBetween(
                tenantId, MonthlySubscriptionTransferFamily.idsOf(mappingRepository, tenantId, mapping),
                mapping.getConsultant().getId(), mapping.getClient().getId(),
                ScheduleStatus.occupyingStatusesForProvisionalMapping(),
                mapping.getUsagePeriodStart(), mapping.getUsagePeriodEnd());
        if (unfinished > 0) {
            log.info("월 정액 소멸 연기(완료되지 않은 상담 {}건): tenantId={}, mappingId={}, periodEnd={}",
                    unfinished, tenantId, mappingId, mapping.getUsagePeriodEnd());
            return new ExpiryResult(0, 0, 1, 0);
        }
        String previousStatus = mapping.getStatus().name();
        int expiredSessions = mapping.expireRemainingSessionsWithoutRefund();
        mapping.terminate(MonthlySubscriptionConstants.TERMINATION_REASON_PERIOD_EXPIRED,
                MonthlySubscriptionConstants.TERMINATED_BY_EXPIRY_BATCH);
        mappingRepository.save(mapping);
        clientEventWriteSupport.recordMappingStatusChanged(mapping, previousStatus);
        log.info("월 정액 소멸 완료: tenantId={}, mappingId={}, expiredSessions={}, periodEnd={}",
                tenantId, mappingId, expiredSessions, mapping.getUsagePeriodEnd());
        return new ExpiryResult(1, expiredSessions, 0, 0);
    }
}
