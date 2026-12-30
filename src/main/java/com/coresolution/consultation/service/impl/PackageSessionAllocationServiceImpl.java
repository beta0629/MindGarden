package com.coresolution.consultation.service.impl;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.coresolution.consultation.constant.PackageSessionAllocationConstants;
import com.coresolution.consultation.dto.ConsultantPackageAllocationResponse;
import com.coresolution.consultation.dto.PackageSessionAllocationItem;
import com.coresolution.consultation.dto.PackageSessionAllocationResponse;
import com.coresolution.consultation.dto.PackageSessionAllocationSaveRequest;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.PackageSessionAllocation;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.exception.EntityNotFoundException;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.PackageSessionAllocationRepository;
import com.coresolution.consultation.repository.ScheduleRepository;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.service.MonthlySubscriptionMappingResolver;
import com.coresolution.consultation.service.PackageSessionAllocationService;
import com.coresolution.consultation.util.PackageSessionAllocationRules;
import com.coresolution.core.service.impl.BaseTenantAwareService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 패키지 회기 배분 구현.
 *
 * <p>상담사 몫 사용 회기 = 원 매핑에 묶인 그 상담사의 점유·완료 일정 중 배분 저장 시각 이후 생성분.
 * 저장 시점 합계 == 매핑 남은 회기이므로 이후 차감과 상담사 몫 합이 같은 원장(일정)에서 나온다.
 * 정산은 schedules.consultant_id COMPLETED 기준 그대로다.</p>
 *
 * @author CoreSolution
 * @since 2026-12-16
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PackageSessionAllocationServiceImpl extends BaseTenantAwareService
        implements PackageSessionAllocationService {

    private final PackageSessionAllocationRepository allocationRepository;
    private final ConsultantClientMappingRepository mappingRepository;
    private final ScheduleRepository scheduleRepository;
    private final UserRepository userRepository;

    @Override
    @Transactional(readOnly = true)
    public PackageSessionAllocationResponse getAllocations(Long mappingId) {
        String tenantId = getTenantId();
        ConsultantClientMapping mapping = requireMapping(tenantId, mappingId);
        return buildResponse(tenantId, mapping);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PackageSessionAllocationResponse saveAllocations(
            Long mappingId, PackageSessionAllocationSaveRequest request) {
        String tenantId = getTenantId();
        ConsultantClientMapping mapping = requireMapping(tenantId, mappingId);
        if (mapping.isMonthlySubscription()) {
            throw new IllegalArgumentException(
                    PackageSessionAllocationConstants.MSG_MONTHLY_SUBSCRIPTION_NOT_ALLOCATABLE);
        }
        if (mapping.getStatus() != ConsultantClientMapping.MappingStatus.ACTIVE) {
            throw new IllegalStateException(PackageSessionAllocationConstants.MSG_MAPPING_NOT_ACTIVE);
        }
        List<PackageSessionAllocationSaveRequest.Entry> entries =
                request != null ? request.getAllocations() : null;
        if (entries == null || entries.isEmpty()) {
            throw new IllegalArgumentException(PackageSessionAllocationConstants.MSG_ENTRIES_REQUIRED);
        }
        LinkedHashMap<Long, Integer> ordered = new LinkedHashMap<>();
        List<Integer> counts = new ArrayList<>();
        for (PackageSessionAllocationSaveRequest.Entry entry : entries) {
            if (entry == null || entry.getConsultantId() == null) {
                throw new IllegalArgumentException(PackageSessionAllocationConstants.MSG_ENTRIES_REQUIRED);
            }
            Integer count = entry.getAssignedSessions();
            if (count == null || count < PackageSessionAllocationConstants.MIN_ASSIGNED_SESSIONS) {
                throw new IllegalArgumentException(PackageSessionAllocationConstants.MSG_INVALID_COUNT);
            }
            if (ordered.containsKey(entry.getConsultantId())) {
                throw new IllegalArgumentException(PackageSessionAllocationConstants.MSG_DUPLICATE_CONSULTANT);
            }
            ordered.put(entry.getConsultantId(), count);
            counts.add(count);
        }
        int remaining = safe(mapping.getRemainingSessions());
        if (!PackageSessionAllocationRules.sumMatches(counts, remaining)) {
            long sum = counts.stream().mapToLong(Integer::longValue).sum();
            throw new IllegalArgumentException(String.format(
                    PackageSessionAllocationConstants.MSG_SUM_MISMATCH_FORMAT, sum, remaining));
        }
        for (Map.Entry<Long, Integer> e : ordered.entrySet()) {
            requireConsultant(tenantId, e.getKey(), e.getValue());
        }
        Long ownerId = mapping.getConsultant() != null ? mapping.getConsultant().getId() : null;
        if (ownerId != null && !ordered.containsKey(ownerId)) {
            // 원 상담사 행이 없으면 원 상담사 일정이 다른 상담사 몫을 쓰게 되므로 0회로 명시한다.
            ordered.put(ownerId, PackageSessionAllocationConstants.MIN_ASSIGNED_SESSIONS);
        }

        LocalDateTime now = LocalDateTime.now();
        Map<Long, PackageSessionAllocation> existingByConsultant = new HashMap<>();
        for (PackageSessionAllocation row
                : allocationRepository.findByTenantIdAndMappingIdOrderByIdAsc(tenantId, mappingId)) {
            existingByConsultant.put(row.getConsultantId(), row);
        }
        Set<Long> kept = new HashSet<>();
        for (Map.Entry<Long, Integer> e : ordered.entrySet()) {
            PackageSessionAllocation row = existingByConsultant.get(e.getKey());
            if (row == null) {
                row = PackageSessionAllocation.builder()
                        .tenantId(tenantId)
                        .mappingId(mappingId)
                        .consultantId(e.getKey())
                        .createdAt(now)
                        .build();
            }
            row.setAssignedSessions(e.getValue());
            row.setUpdatedAt(now);
            row.setIsDeleted(Boolean.FALSE);
            allocationRepository.save(row);
            kept.add(e.getKey());
        }
        for (PackageSessionAllocation row : existingByConsultant.values()) {
            if (!kept.contains(row.getConsultantId()) && !Boolean.TRUE.equals(row.getIsDeleted())) {
                row.setIsDeleted(Boolean.TRUE);
                row.setUpdatedAt(now);
                allocationRepository.save(row);
            }
        }
        log.info("회기 배분 저장: mappingId={}, consultants={}, remaining={}",
                mappingId, ordered.size(), remaining);
        return buildResponse(tenantId, mapping);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public PackageSessionAllocationResponse clearAllocations(Long mappingId) {
        String tenantId = getTenantId();
        ConsultantClientMapping mapping = requireMapping(tenantId, mappingId);
        LocalDateTime now = LocalDateTime.now();
        for (PackageSessionAllocation row
                : allocationRepository.findByTenantIdAndMappingIdAndIsDeletedFalseOrderByIdAsc(tenantId, mappingId)) {
            row.setIsDeleted(Boolean.TRUE);
            row.setUpdatedAt(now);
            allocationRepository.save(row);
        }
        log.info("회기 배분 해제: mappingId={}", mappingId);
        return buildResponse(tenantId, mapping);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ConsultantPackageAllocationResponse> getAllocationsForConsultant(Long consultantId) {
        String tenantId = getTenantId();
        List<ConsultantPackageAllocationResponse> result = new ArrayList<>();
        if (consultantId == null) {
            return result;
        }
        for (PackageSessionAllocation row : allocationRepository.findActiveForConsultant(
                tenantId, consultantId, PackageSessionAllocationConstants.EFFECTIVE_MAPPING_STATUSES)) {
            Optional<ConsultantClientMapping> mappingOpt =
                    mappingRepository.findByTenantIdAndId(tenantId, row.getMappingId());
            if (mappingOpt.isEmpty()) {
                continue;
            }
            ConsultantClientMapping mapping = mappingOpt.get();
            int used = countUsed(tenantId, row);
            int assigned = safe(row.getAssignedSessions());
            User client = mapping.getClient();
            result.add(ConsultantPackageAllocationResponse.builder()
                    .mappingId(mapping.getId())
                    .clientId(client != null ? client.getId() : null)
                    .clientName(client != null ? client.getName() : null)
                    .packageName(mapping.getPackageName())
                    .originalConsultant(isOwner(mapping, consultantId))
                    .assignedSessions(assigned)
                    .usedSessions(used)
                    .remainingSessions(Math.max(0, assigned - used))
                    .build());
        }
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public List<PackageSessionAllocationResponse> getActiveAllocationSummaries() {
        String tenantId = getTenantId();
        List<PackageSessionAllocationResponse> result = new ArrayList<>();
        Map<Long, List<PackageSessionAllocation>> rowsByMapping = new LinkedHashMap<>();
        Set<Long> userIds = new HashSet<>();
        for (PackageSessionAllocation row : allocationRepository.findActiveForTenant(
                tenantId, PackageSessionAllocationConstants.EFFECTIVE_MAPPING_STATUSES)) {
            rowsByMapping.computeIfAbsent(row.getMappingId(), k -> new ArrayList<>()).add(row);
            userIds.add(row.getConsultantId());
        }
        if (rowsByMapping.isEmpty()) {
            return result;
        }
        Map<Long, ConsultantClientMapping> mappings = new HashMap<>();
        for (ConsultantClientMapping m : mappingRepository.findByTenantIdAndIdInAndIsDeletedFalse(
                tenantId, rowsByMapping.keySet())) {
            mappings.put(m.getId(), m);
        }
        Map<Long, String> names = new HashMap<>();
        for (User u : userRepository.findByTenantIdAndIdIn(tenantId, userIds)) {
            names.put(u.getId(), u.getName());
        }
        Map<Long, Integer> usedByAllocation = new HashMap<>();
        for (Object[] r : allocationRepository.countUsedPerActiveAllocation(
                tenantId, PackageSessionAllocationConstants.USED_SCHEDULE_STATUSES)) {
            usedByAllocation.put(((Number) r[0]).longValue(), ((Number) r[1]).intValue());
        }
        for (Map.Entry<Long, List<PackageSessionAllocation>> e : rowsByMapping.entrySet()) {
            ConsultantClientMapping mapping = mappings.get(e.getKey());
            if (mapping == null) {
                continue;
            }
            result.add(buildResponse(mapping, e.getValue(),
                    row -> usedByAllocation.getOrDefault(row.getId(), 0),
                    names::get));
        }
        return result;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Long> resolveBookingMappingId(
            String tenantId, Long consultantId, Long clientId, LocalDate consultationDate) {
        if (tenantId == null || tenantId.isBlank() || consultantId == null || clientId == null) {
            return Optional.empty();
        }
        List<PackageSessionAllocation> rows = allocationRepository.findActiveForConsultantAndClient(
                tenantId, consultantId, clientId, PackageSessionAllocationConstants.EFFECTIVE_MAPPING_STATUSES);
        if (rows == null || rows.isEmpty()) {
            return Optional.empty();
        }
        for (PackageSessionAllocation row : rows) {
            Optional<ConsultantClientMapping> mappingOpt =
                    mappingRepository.findByTenantIdAndId(tenantId, row.getMappingId());
            if (mappingOpt.isEmpty()) {
                continue;
            }
            ConsultantClientMapping mapping = mappingOpt.get();
            if (mapping.isMonthlySubscription()) {
                continue;
            }
            if (mapping.getStatus() != ConsultantClientMapping.MappingStatus.ACTIVE
                    || safe(mapping.getRemainingSessions()) <= 0
                    || !MonthlySubscriptionMappingResolver.isUsableOn(mapping, consultationDate)) {
                continue;
            }
            if (safe(row.getAssignedSessions()) - countUsed(tenantId, row) > 0) {
                return Optional.of(mapping.getId());
            }
        }
        // 배분 몫이 없을 때: 본인 소유이면서 배분되지 않은 다른 진행 중 패키지만 허용 (명시 바인딩).
        List<ConsultantClientMapping> own = mappingRepository
                .findActiveOrExhaustedListByTenantIdAndConsultantIdAndClientId(tenantId, consultantId, clientId);
        if (own != null) {
            for (ConsultantClientMapping m : own) {
                if (m.getStatus() == ConsultantClientMapping.MappingStatus.ACTIVE
                        && safe(m.getRemainingSessions()) > 0
                        && MonthlySubscriptionMappingResolver.isUsableOn(m, consultationDate)
                        && !allocationRepository.existsByTenantIdAndMappingIdAndIsDeletedFalse(tenantId, m.getId())) {
                    return Optional.of(m.getId());
                }
            }
        }
        throw new IllegalStateException(PackageSessionAllocationConstants.MSG_ALLOCATION_EXHAUSTED);
    }

    @Override
    @Transactional(readOnly = true)
    public void requireExplicitMappingShareAvailable(String tenantId, Long consultantId, Long mappingId) {
        if (tenantId == null || tenantId.isBlank() || consultantId == null || mappingId == null) {
            return;
        }
        if (!allocationRepository.existsByTenantIdAndMappingIdAndIsDeletedFalse(tenantId, mappingId)) {
            return;
        }
        Optional<ConsultantClientMapping> mappingOpt = mappingRepository.findByTenantIdAndId(tenantId, mappingId);
        if (mappingOpt.isEmpty() || mappingOpt.get().isMonthlySubscription()) {
            return;
        }
        Optional<PackageSessionAllocation> row = allocationRepository
                .findByTenantIdAndMappingIdAndConsultantIdAndIsDeletedFalse(tenantId, mappingId, consultantId);
        if (row.isEmpty() || safe(row.get().getAssignedSessions()) - countUsed(tenantId, row.get()) <= 0) {
            throw new IllegalStateException(PackageSessionAllocationConstants.MSG_ALLOCATION_EXHAUSTED);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public void requireRecipientShareAvailable(String tenantId, Long consultantId, Long mappingId) {
        if (tenantId == null || tenantId.isBlank() || consultantId == null || mappingId == null) {
            throw new IllegalStateException(PackageSessionAllocationConstants.MSG_ALLOCATION_EXHAUSTED);
        }
        Optional<ConsultantClientMapping> mappingOpt = mappingRepository.findByTenantIdAndId(tenantId, mappingId);
        if (mappingOpt.isEmpty() || mappingOpt.get().isMonthlySubscription()) {
            throw new IllegalStateException(PackageSessionAllocationConstants.MSG_ALLOCATION_EXHAUSTED);
        }
        Optional<PackageSessionAllocation> row = allocationRepository
                .findByTenantIdAndMappingIdAndConsultantIdAndIsDeletedFalse(tenantId, mappingId, consultantId);
        if (row.isEmpty() || safe(row.get().getAssignedSessions()) - countUsed(tenantId, row.get()) <= 0) {
            throw new IllegalStateException(PackageSessionAllocationConstants.MSG_ALLOCATION_EXHAUSTED);
        }
    }

    private PackageSessionAllocationResponse buildResponse(String tenantId, ConsultantClientMapping mapping) {
        List<PackageSessionAllocation> rows =
                allocationRepository.findByTenantIdAndMappingIdAndIsDeletedFalseOrderByIdAsc(tenantId, mapping.getId());
        return buildResponse(mapping, rows, row -> countUsed(tenantId, row),
                userId -> resolveUserName(tenantId, userId));
    }

    private PackageSessionAllocationResponse buildResponse(ConsultantClientMapping mapping,
            List<PackageSessionAllocation> rows,
            java.util.function.ToIntFunction<PackageSessionAllocation> usedOf,
            java.util.function.Function<Long, String> nameOf) {
        Long ownerId = mapping.getConsultant() != null ? mapping.getConsultant().getId() : null;
        List<PackageSessionAllocationItem> items = new ArrayList<>();
        boolean allocated = rows != null && !rows.isEmpty();
        if (allocated) {
            List<PackageSessionAllocation> sorted = new ArrayList<>(rows);
            // 원 상담사를 맨 앞(먼저 고른 상담사)으로 둔다.
            sorted.sort((a, b) -> Boolean.compare(!a.getConsultantId().equals(ownerId),
                    !b.getConsultantId().equals(ownerId)));
            for (PackageSessionAllocation row : sorted) {
                int used = usedOf.applyAsInt(row);
                int assigned = safe(row.getAssignedSessions());
                items.add(PackageSessionAllocationItem.builder()
                        .consultantId(row.getConsultantId())
                        .consultantName(nameOf.apply(row.getConsultantId()))
                        .originalConsultant(row.getConsultantId().equals(ownerId))
                        .assignedSessions(assigned)
                        .usedSessions(used)
                        .remainingSessions(Math.max(0, assigned - used))
                        .build());
            }
        } else if (ownerId != null) {
            int remaining = safe(mapping.getRemainingSessions());
            items.add(PackageSessionAllocationItem.builder()
                    .consultantId(ownerId)
                    .consultantName(mapping.getConsultant().getName())
                    .originalConsultant(true)
                    .assignedSessions(remaining)
                    .usedSessions(0)
                    .remainingSessions(remaining)
                    .build());
        }
        User client = mapping.getClient();
        return PackageSessionAllocationResponse.builder()
                .mappingId(mapping.getId())
                .clientId(client != null ? client.getId() : null)
                .clientName(client != null ? client.getName() : null)
                .consultantId(ownerId)
                .consultantName(mapping.getConsultant() != null ? mapping.getConsultant().getName() : null)
                .packageName(mapping.getPackageName())
                .totalSessions(safe(mapping.getTotalSessions()))
                .usedSessions(safe(mapping.getUsedSessions()))
                .remainingSessions(safe(mapping.getRemainingSessions()))
                .allocated(allocated)
                .allocations(items)
                .build();
    }

    private int countUsed(String tenantId, PackageSessionAllocation row) {
        if (row.getUpdatedAt() == null) {
            return 0;
        }
        return (int) scheduleRepository.countAllocationUsedSchedules(
                tenantId,
                row.getMappingId(),
                row.getConsultantId(),
                PackageSessionAllocationConstants.USED_SCHEDULE_STATUSES,
                row.getUpdatedAt());
    }

    private ConsultantClientMapping requireMapping(String tenantId, Long mappingId) {
        if (mappingId == null) {
            throw new IllegalArgumentException(PackageSessionAllocationConstants.MSG_MAPPING_NOT_FOUND);
        }
        return mappingRepository.findByTenantIdAndId(tenantId, mappingId)
                .orElseThrow(() -> new EntityNotFoundException(
                        PackageSessionAllocationConstants.MSG_MAPPING_NOT_FOUND));
    }

    /**
     * 배분 대상 상담사 검증.
     *
     * <p>같은 테넌트 사용자여야 한다. 회기를 1회 이상 받는 상담사는 상담 제공자
     * ({@link User#resolvesAsProfessionalProvider()}: CONSULTANT 또는 상담 겸직 ADMIN)이면서
     * 활성·미삭제여야 한다. 0회 행(퇴사·비활성 원 상담사를 0으로 비우는 경우)은 몫이 없으므로
     * 테넌트 소속만 확인한다.</p>
     */
    private User requireConsultant(String tenantId, Long consultantId, int assignedSessions) {
        User user = userRepository.findByTenantIdAndId(tenantId, consultantId)
                .orElseThrow(() -> new IllegalArgumentException(
                        PackageSessionAllocationConstants.MSG_CONSULTANT_NOT_FOUND));
        if (assignedSessions <= PackageSessionAllocationConstants.MIN_ASSIGNED_SESSIONS) {
            return user;
        }
        if (Boolean.TRUE.equals(user.getIsDeleted()) || !Boolean.TRUE.equals(user.getIsActive())) {
            throw new IllegalArgumentException(PackageSessionAllocationConstants.MSG_CONSULTANT_INACTIVE);
        }
        if (!user.resolvesAsProfessionalProvider()) {
            throw new IllegalArgumentException(PackageSessionAllocationConstants.MSG_NOT_CONSULTANT);
        }
        return user;
    }

    private String resolveUserName(String tenantId, Long userId) {
        return userRepository.findByTenantIdAndId(tenantId, userId).map(User::getName).orElse(null);
    }

    private static boolean isOwner(ConsultantClientMapping mapping, Long consultantId) {
        return mapping.getConsultant() != null && consultantId.equals(mapping.getConsultant().getId());
    }

    private static int safe(Integer value) {
        return value == null ? 0 : value;
    }
}
