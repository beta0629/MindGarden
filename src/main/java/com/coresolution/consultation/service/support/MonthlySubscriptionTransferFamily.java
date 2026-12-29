package com.coresolution.consultation.service.support;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;

/**
 * 상담사를 바꿔도 이어지는 같은 월 정액의 매핑 묶음.
 *
 * <p>상담사를 바꾸면 이전 매핑은 종료되고 남은 회기로 새 매핑이 생긴다. 주 1회·보충·환불·소멸은 이용 기간 하나를
 * 기준으로 하므로 이전 매핑의 일정과 사용 회기를 함께 봐야 한다.</p>
 *
 * @author CoreSolution
 * @since 2026-12-29
 */
public final class MonthlySubscriptionTransferFamily {

    private MonthlySubscriptionTransferFamily() {
    }

    /**
     * 같은 이용 기간으로 이어진 매핑.
     *
     * @param mappingRepository 매핑 저장소
     * @param tenantId          테넌트 ID
     * @param mapping           기준 매핑
     * @return 처음 매핑부터 마지막 매핑까지. 상담사를 바꾼 적이 없으면 기준 매핑 하나
     */
    public static List<ConsultantClientMapping> of(
            ConsultantClientMappingRepository mappingRepository,
            String tenantId,
            ConsultantClientMapping mapping) {
        Deque<ConsultantClientMapping> family = new ArrayDeque<>(List.of(mapping));
        if (!mapping.isMonthlySubscription() || mapping.getId() == null) {
            return List.copyOf(family);
        }
        Set<Long> visited = new HashSet<>(Set.of(mapping.getId()));
        Optional<ConsultantClientMapping> previous = previousOf(mappingRepository, tenantId, mapping);
        while (previous.isPresent() && visited.add(previous.get().getId())) {
            family.addFirst(previous.get());
            previous = previousOf(mappingRepository, tenantId, previous.get());
        }
        Optional<ConsultantClientMapping> next = nextOf(mappingRepository, tenantId, mapping);
        while (next.isPresent() && visited.add(next.get().getId())) {
            family.addLast(next.get());
            next = nextOf(mappingRepository, tenantId, next.get());
        }
        return List.copyOf(family);
    }

    /**
     * {@link #of} 의 매핑 ID.
     *
     * @param mappingRepository 매핑 저장소
     * @param tenantId          테넌트 ID
     * @param mapping           기준 매핑
     * @return 매핑 ID 목록
     */
    public static List<Long> idsOf(
            ConsultantClientMappingRepository mappingRepository,
            String tenantId,
            ConsultantClientMapping mapping) {
        return of(mappingRepository, tenantId, mapping).stream().map(ConsultantClientMapping::getId).toList();
    }

    private static Optional<ConsultantClientMapping> previousOf(
            ConsultantClientMappingRepository mappingRepository, String tenantId, ConsultantClientMapping mapping) {
        if (mapping.getTransferredFromMappingId() == null) {
            return Optional.empty();
        }
        return mappingRepository.findByTenantIdAndId(tenantId, mapping.getTransferredFromMappingId())
                .filter(other -> isSamePeriod(other, mapping));
    }

    private static Optional<ConsultantClientMapping> nextOf(
            ConsultantClientMappingRepository mappingRepository, String tenantId, ConsultantClientMapping mapping) {
        return mappingRepository
                .findFirstByTenantIdAndTransferredFromMappingIdOrderByIdDesc(tenantId, mapping.getId())
                .filter(other -> isSamePeriod(other, mapping));
    }

    private static boolean isSamePeriod(ConsultantClientMapping one, ConsultantClientMapping other) {
        return one.isMonthlySubscription()
                && Objects.equals(one.getUsagePeriodStart(), other.getUsagePeriodStart())
                && Objects.equals(one.getUsagePeriodEnd(), other.getUsagePeriodEnd());
    }
}
