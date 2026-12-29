package com.coresolution.consultation.service;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.coresolution.consultation.constant.MonthlySubscriptionMessages;
import com.coresolution.consultation.constant.ScheduleStatus;
import com.coresolution.consultation.constant.admin.AdminServiceUserFacingMessages;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.ScheduleRepository;
import com.coresolution.consultation.util.MappingSessionCountInvariant;
import com.coresolution.consultation.util.ReservationSmsBusinessHours;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 월 정액 환불액: {@code 결제 금액 - 사용 회기 × 1회 상담 금액 - 이미 환불한 금액}, 최소 0원.
 *
 * <p>회기권의 비례 환불과 결제 후 15일 제한은 적용하지 않는다. 대신 이용 기간이 끝나면 환불할 수 없다.</p>
 *
 * @author CoreSolution
 * @since 2026-12-29
 */
@Service
@RequiredArgsConstructor
public class MonthlySubscriptionRefundCalculator {

    private static final Pattern TRANSFER_SOURCE_PATTERN =
            Pattern.compile(AdminServiceUserFacingMessages.NOTES_CONSULTANT_TRANSFER_REGEX);

    private final ConsultantClientMappingRepository mappingRepository;
    private final ScheduleRepository scheduleRepository;
    private final TenantSingleSessionPriceResolver singleSessionPriceResolver;

    /**
     * 환불할 수 있는 상태인지 확인한다. 이용 시작 전에도 환불할 수 있다.
     *
     * <p>예약은 등록할 때 사용 회기로 차감된다. 오늘 이후 예약이 남아 있으면 받지 않은 상담까지 사용분으로 계산되므로
     * 먼저 정리하게 한다.</p>
     *
     * @param tenantId 테넌트 ID
     * @param mapping  월 정액 매핑
     * @throws IllegalStateException 이용 기간이 끝났거나 오늘 이후 예약이 남은 경우
     */
    @Transactional(readOnly = true)
    public void requireRefundable(String tenantId, ConsultantClientMapping mapping) {
        LocalDate today = LocalDate.now(ReservationSmsBusinessHours.ZONE_SEOUL);
        if (mapping.getUsagePeriodEnd() == null || today.isAfter(mapping.getUsagePeriodEnd())) {
            throw new IllegalStateException(MonthlySubscriptionMessages.MSG_REFUND_PERIOD_ENDED);
        }
        long openBookings = scheduleRepository.findByTenantIdAndMappingIdAndStatusIn(
                        tenantId, mapping.getId(), ScheduleStatus.occupyingStatusesForProvisionalMapping())
                .stream()
                .filter(schedule -> !schedule.getDate().isBefore(today))
                .count();
        if (openBookings > 0) {
            throw new IllegalStateException(String.format(
                    MonthlySubscriptionMessages.MSG_REFUND_OPEN_BOOKING_EXISTS_FMT, openBookings));
        }
    }

    /**
     * 환불액을 계산한다.
     *
     * @param tenantId        테넌트 ID
     * @param mapping         월 정액 매핑
     * @param alreadyRefunded 이미 환불한 금액
     * @return 환불액 (0 이상, 결제 금액 이하)
     * @throws IllegalArgumentException 사용 회기가 있는데 1회 상담 금액을 정할 수 없는 경우
     */
    @Transactional(readOnly = true)
    public long calculate(String tenantId, ConsultantClientMapping mapping, long alreadyRefunded) {
        long paid = paidAmountOf(mapping);
        long used = usedSessionsIncludingTransfers(tenantId, mapping);
        long usedValue = used > 0
                ? Math.multiplyExact(used, singleSessionPriceResolver.resolveSingleSessionPrice(tenantId))
                : 0L;
        return Math.max(0L, paid - usedValue - Math.max(0L, alreadyRefunded));
    }

    /**
     * 이용 기간 전체의 사용 회기. 상담사를 바꾸면 새 매핑의 사용 회기가 0 부터 시작하므로 이전 매핑의 사용분을 더한다.
     *
     * @param tenantId 테넌트 ID
     * @param mapping  월 정액 매핑
     * @return 사용 회기 수
     */
    @Transactional(readOnly = true)
    public int usedSessionsIncludingTransfers(String tenantId, ConsultantClientMapping mapping) {
        int used = 0;
        Set<Long> visited = new HashSet<>();
        Optional<ConsultantClientMapping> current = Optional.of(mapping);
        while (current.isPresent() && visited.add(current.get().getId())) {
            used += MappingSessionCountInvariant.nullToZero(current.get().getUsedSessions());
            current = findTransferSource(tenantId, current.get());
        }
        return used;
    }

    private Optional<ConsultantClientMapping> findTransferSource(String tenantId, ConsultantClientMapping mapping) {
        Matcher matcher = TRANSFER_SOURCE_PATTERN.matcher(Objects.toString(mapping.getNotes(), ""));
        if (!matcher.find()) {
            return Optional.empty();
        }
        return mappingRepository.findByTenantIdAndId(tenantId, Long.valueOf(matcher.group(1)))
                .filter(ConsultantClientMapping::isMonthlySubscription)
                .filter(source -> Objects.equals(source.getUsagePeriodStart(), mapping.getUsagePeriodStart()));
    }

    private static long paidAmountOf(ConsultantClientMapping mapping) {
        Long paid = mapping.getPaymentAmount() != null && mapping.getPaymentAmount() > 0
                ? mapping.getPaymentAmount()
                : mapping.getPackagePrice();
        return paid == null ? 0L : paid;
    }
}
