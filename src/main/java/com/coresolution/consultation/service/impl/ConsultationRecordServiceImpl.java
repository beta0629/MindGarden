package com.coresolution.consultation.service.impl;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.constant.consultation.ConsultationRecordAccessAudit;
import com.coresolution.consultation.dto.ConsultationLogClientPeriodResponse;
import com.coresolution.consultation.dto.ConsultationLogGroupSummaryResponse;
import com.coresolution.consultation.dto.ConsultationLogGroupedPage;
import com.coresolution.consultation.dto.ConsultationLogTimelineBoundaryResponse;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.ConsultationRecord;
import com.coresolution.consultation.exception.ConsultationRecordDuplicateException;
import com.coresolution.consultation.exception.ValidationException;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.ConsultationLogClientAggregate;
import com.coresolution.consultation.repository.ConsultationLogSortKey;
import com.coresolution.consultation.repository.ConsultationRecordRepository;
import com.coresolution.consultation.repository.ConsultationRepository;
import com.coresolution.consultation.repository.ScheduleRepository;
import com.coresolution.consultation.constant.ScheduleStatus;
import com.coresolution.consultation.entity.Schedule;
import com.coresolution.consultation.service.ConsultationLogExistenceSsot;
import com.coresolution.consultation.service.ConsultationRecordDraftService;
import com.coresolution.consultation.service.ConsultationRecordPersonNameResolver;
import com.coresolution.consultation.service.ConsultationRecordService;
import com.coresolution.consultation.service.PlSqlConsultationRecordAlertService;
import com.coresolution.consultation.service.SalaryLateSessionAutoSyncService;
import com.coresolution.consultation.service.ScheduleService;
import com.coresolution.consultation.service.support.ConsultationRecordEditAuditService;
import com.coresolution.consultation.service.support.ConsultationRecordWriter;
import com.coresolution.consultation.util.ConsultationLogGroupMode;
import com.coresolution.consultation.util.ConsultationLogGroupOrdering;
import com.coresolution.consultation.util.ConsultationLogListFilters;
import com.coresolution.consultation.util.ConsultationLogSortRow;
import com.coresolution.consultation.util.ConsultationLogTimelineOrdering;
import com.coresolution.consultation.util.ConsultationLogTimelineSort;
import com.coresolution.consultation.util.ConsultationRecordChangedFields;
import com.coresolution.consultation.util.ConsultationRecordLinkedScheduleCompletion;
import com.coresolution.consultation.util.ProvisionalConsultationLogSession;
import com.coresolution.consultation.utils.SessionUtils;
import com.coresolution.core.context.TenantContextHolder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import lombok.extern.slf4j.Slf4j;

/**
 * 상담일지 서비스 구현체
 * 
 * @author MindGarden
 * @version 1.0.0
 * @since 2024-12-19
 */
@Slf4j
@Service
@Transactional
public class ConsultationRecordServiceImpl implements ConsultationRecordService {

    /** 가드 판정 없이 쓰기 오버로드가 호출되거나, 판정 대상과 저장 대상이 다를 때의 거부 사유. */
    static final String DENIAL_WRITER_MISMATCH = "상담일지 쓰기 권한을 확인할 수 없습니다.";

    /** 일정 시작 전 세션 완료 요청 거부 사유. */
    static final String SESSION_NOT_STARTED_MESSAGE = "일정 시작 전에는 세션을 완료할 수 없습니다.";

    /** 같은 일정에 활성 일지가 이미 있을 때 생성 거부 사유. */
    static final String DUPLICATE_RECORD_MESSAGE = "이 일정에는 이미 상담일지가 있습니다. 기존 일지를 수정해 주세요.";

    @Autowired
    private ConsultationRecordRepository consultationRecordRepository;
    
    @Autowired
    private ConsultationRepository consultationRepository;
    
    @Autowired
    private PlSqlConsultationRecordAlertService consultationRecordAlertService;

    @Autowired
    private ScheduleRepository scheduleRepository;

    @Autowired
    private ConsultantClientMappingRepository mappingRepository;

    @Autowired
    private ConsultationLogExistenceSsot consultationLogExistenceSsot;

    @Autowired
    private ScheduleService scheduleService;

    @Autowired
    private SalaryLateSessionAutoSyncService salaryLateSessionAutoSyncService;

    /**
     * 확정 저장 후 서버 초안 정리용.
     *
     * <p>이 클래스의 다른 의존성과 같은 필드 주입을 쓴다. 생성자를 하나라도 선언하면
     * Mockito {@code @InjectMocks} 가 생성자 주입으로 전환되어 기존 단위 테스트의
     * {@code @Mock} 필드가 전부 null 이 된다.</p>
     */
    @Autowired
    private ConsultationRecordDraftService consultationRecordDraftService;

    /**
     * 작성·수정 감사 1행 기록 (일지 저장과 같은 트랜잭션).
     *
     * <p>{@link #consultationRecordDraftService} 와 같은 이유로 필드 주입을 쓴다. 운영 컨텍스트에서는
     * 필수 빈이라 null 이 될 수 없고, 목만 주입하는 기존 단위 테스트에서만 null 이다.</p>
     */
    @Autowired
    private ConsultationRecordEditAuditService consultationRecordEditAuditService;

    /**
     * 상담사 선택 묶음의 표시명 정렬. 목록 응답의 이름 해석과 같은 테넌트 범위다.
     */
    @Autowired
    private ConsultationRecordPersonNameResolver consultationRecordPersonNameResolver;

    @Override
    public Page<ConsultationRecord> getConsultationRecords(Long consultantId, Long clientId, Pageable pageable) {
        return getConsultationRecords(consultantId, clientId, null, null, pageable);
    }

    @Override
    public Page<ConsultationRecord> getConsultationRecords(Long consultantId, Long clientId,
                                                           LocalDate startDate, LocalDate endDate, Pageable pageable) {
        log.info("📝 상담일지 목록 조회 - 상담사 ID: {}, 내담자 ID: {}, 기간: {}~{}",
                consultantId, clientId, startDate, endDate);

        String tenantId = TenantContextHolder.getRequiredTenantId();
        boolean hasDateRange = startDate != null && endDate != null;

        if (consultantId != null && clientId != null) {
            if (hasDateRange) {
                return consultationRecordRepository
                    .findByTenantIdAndConsultantIdAndClientIdAndSessionDateBetweenAndIsDeletedFalseOrderBySessionDateDesc(
                        tenantId, consultantId, clientId, startDate, endDate, pageable);
            }
            return consultationRecordRepository.findByTenantIdAndConsultantIdAndClientIdAndIsDeletedFalseOrderBySessionDateDesc(
                tenantId, consultantId, clientId, pageable);
        } else if (consultantId != null) {
            if (hasDateRange) {
                return consultationRecordRepository
                    .findByTenantIdAndConsultantIdAndSessionDateBetweenAndIsDeletedFalseOrderBySessionDateDesc(
                        tenantId, consultantId, startDate, endDate, pageable);
            }
            return consultationRecordRepository.findByTenantIdAndConsultantIdAndIsDeletedFalseOrderBySessionDateDesc(
                tenantId, consultantId, pageable);
        } else if (clientId != null) {
            if (hasDateRange) {
                return consultationRecordRepository
                    .findByTenantIdAndClientIdAndSessionDateBetweenAndIsDeletedFalseOrderBySessionDateDesc(
                        tenantId, clientId, startDate, endDate, pageable);
            }
            return consultationRecordRepository.findByTenantIdAndClientIdAndIsDeletedFalseOrderBySessionDateDesc(
                tenantId, clientId, pageable);
        } else {
            if (hasDateRange) {
                return consultationRecordRepository
                    .findByTenantIdAndSessionDateBetweenAndIsDeletedFalseOrderBySessionDateDesc(
                        tenantId, startDate, endDate, pageable);
            }
            return consultationRecordRepository.findByTenantIdAndIsDeletedFalseOrderBySessionDateDesc(tenantId, pageable);
        }
    }

    @Override
    public Page<ConsultationRecord> getConsultationRecordsForLogView(Long consultantId, Long clientId,
            LocalDate startDate, LocalDate endDate, Boolean sessionCompleted, String keyword,
            String matchedClientIds, Pageable pageable) {
        boolean applyKeyword = ConsultationLogListFilters.hasText(keyword);
        if (!applyKeyword && sessionCompleted == null) {
            return getConsultationRecords(consultantId, clientId, startDate, endDate, pageable);
        }
        String tenantId = TenantContextHolder.getRequiredTenantId();
        List<Long> ids = ConsultationLogListFilters.parseMatchedClientIds(matchedClientIds);
        if (ids.isEmpty()) {
            ids = List.of(ConsultationLogListFilters.UNMATCHED_CLIENT_ID);
        }
        String pattern = applyKeyword ? ConsultationLogListFilters.likePattern(keyword) : "%";
        log.info("📝 상담일지 조회 필터 - 상태: {}, 검색어 적용: {}", sessionCompleted, applyKeyword);
        return consultationRecordRepository.findForConsultationLogView(
                tenantId, consultantId, clientId, startDate, endDate, sessionCompleted, applyKeyword, pattern,
                ids, pageable);
    }

    @Override
    public ConsultationLogGroupedPage getGroupedConsultationLogPage(Long consultantId, Long clientId,
            LocalDate startDate, LocalDate endDate, Boolean sessionCompleted, String keyword,
            String matchedClientIds, Pageable pageable, ConsultationLogTimelineSort timelineSort) {
        ConsultationLogGroupMode mode = ConsultationLogGroupMode.from(consultantId, clientId);
        if (mode == ConsultationLogGroupMode.NONE) {
            throw new IllegalArgumentException("묶음 조회는 내담자 또는 상담사 선택이 필요합니다.");
        }
        String tenantId = TenantContextHolder.getRequiredTenantId();
        LogViewQuery query = logViewQuery(keyword, matchedClientIds);
        ConsultationLogTimelineSort requested = timelineSort == null
                ? ConsultationLogTimelineSort.RECENT
                : timelineSort;
        log.info("상담일지 묶음 조회 - mode={}, sort={}, page={}, size={}",
                mode, requested, pageable.getPageNumber(), pageable.getPageSize());
        List<ConsultationLogClientAggregate> aggregates = consultationRecordRepository.aggregateConsultationLogByClient(
                tenantId, consultantId, clientId, startDate, endDate, sessionCompleted,
                query.applyKeyword(), query.pattern(), query.matchedClientIds());
        if (mode == ConsultationLogGroupMode.COUNSELOR) {
            return counselorGroupedPage(tenantId, consultantId, clientId, startDate, endDate, sessionCompleted,
                    query, aggregates, pageable);
        }
        return clientTimelinePage(tenantId, consultantId, clientId, startDate, endDate, sessionCompleted,
                query, aggregates, pageable, mode, requested);
    }

    private ConsultationLogGroupedPage clientTimelinePage(String tenantId, Long consultantId, Long clientId,
            LocalDate startDate, LocalDate endDate, Boolean sessionCompleted, LogViewQuery query,
            List<ConsultationLogClientAggregate> aggregates, Pageable pageable, ConsultationLogGroupMode mode,
            ConsultationLogTimelineSort timelineSort) {
        List<ConsultationLogSortRow> ordered = ConsultationLogTimelineOrdering.order(
                loadSortRows(tenantId, consultantId, clientId, startDate, endDate, sessionCompleted, query),
                timelineSort);
        OrderedPage orderedPage = cutPage(tenantId, ordered, pageable);
        return new ConsultationLogGroupedPage(
                orderedPage.page(),
                summaryForSelectedClient(mode, clientId, aggregates),
                boundary(tenantId, timelineSort, orderedPage.preceding()));
    }

    private ConsultationLogGroupedPage counselorGroupedPage(String tenantId, Long consultantId, Long clientId,
            LocalDate startDate, LocalDate endDate, Boolean sessionCompleted, LogViewQuery query,
            List<ConsultationLogClientAggregate> aggregates, Pageable pageable) {
        Map<Long, ConsultationLogClientAggregate> byClient = indexAggregates(aggregates);
        List<ConsultationLogSortRow> rows = loadSortRows(
                tenantId, consultantId, clientId, startDate, endDate, sessionCompleted, query);
        Set<Long> nameIds = new LinkedHashSet<>(byClient.keySet());
        for (ConsultationLogSortRow row : rows) {
            if (row.clientId() != null) {
                nameIds.add(row.clientId());
            }
        }
        Map<Long, String> names = consultationRecordPersonNameResolver == null
                ? Map.of()
                : consultationRecordPersonNameResolver.resolveDisplayNames(tenantId, nameIds);
        if (names == null) {
            names = Map.of();
        }
        Map<Long, LocalDate> lastDates = new HashMap<>();
        for (Map.Entry<Long, ConsultationLogClientAggregate> entry : byClient.entrySet()) {
            lastDates.put(entry.getKey(), entry.getValue().getLastSessionDate());
        }
        List<ConsultationLogSortRow> ordered = ConsultationLogGroupOrdering.orderByClientGroup(rows, lastDates, names);
        OrderedPage orderedPage = cutPage(tenantId, ordered, pageable);
        return new ConsultationLogGroupedPage(
                orderedPage.page(),
                summaryForCounselorPage(orderedPage.page().getContent(), byClient),
                boundary(tenantId, ConsultationLogTimelineSort.RECENT, orderedPage.preceding()));
    }

    private List<ConsultationLogSortRow> loadSortRows(String tenantId, Long consultantId, Long clientId,
            LocalDate startDate, LocalDate endDate, Boolean sessionCompleted, LogViewQuery query) {
        List<ConsultationLogSortKey> sortKeys = consultationRecordRepository.findConsultationLogSortKeys(
                tenantId, consultantId, clientId, startDate, endDate, sessionCompleted,
                query.applyKeyword(), query.pattern(), query.matchedClientIds());
        List<ConsultationLogSortRow> rows = new ArrayList<>();
        if (sortKeys == null) {
            return rows;
        }
        for (ConsultationLogSortKey key : sortKeys) {
            if (key == null || key.getId() == null) {
                continue;
            }
            rows.add(new ConsultationLogSortRow(
                    key.getId(), key.getClientId(), key.getConsultantId(), key.getSessionNumber(),
                    key.getSessionDate()));
        }
        return rows;
    }

    private OrderedPage cutPage(String tenantId, List<ConsultationLogSortRow> ordered, Pageable pageable) {
        ConsultationLogTimelineOrdering.Slice slice = ConsultationLogTimelineOrdering.page(
                ordered, pageable.getPageNumber(), pageable.getPageSize());
        List<Long> pageIds = slice.rows().stream().map(ConsultationLogSortRow::id).toList();
        List<ConsultationRecord> content = loadRecordsInIdOrder(tenantId, pageIds);
        Pageable safePageable = pageable.getPageSize() > 0
                ? pageable
                : PageRequest.of(Math.max(pageable.getPageNumber(), 0), 1);
        return new OrderedPage(new PageImpl<>(content, safePageable, slice.total()), slice.preceding());
    }

    private ConsultationLogTimelineBoundaryResponse boundary(String tenantId, ConsultationLogTimelineSort sort,
            ConsultationLogSortRow preceding) {
        if (preceding == null) {
            return ConsultationLogTimelineBoundaryResponse.of(sort, null, null, null);
        }
        return ConsultationLogTimelineBoundaryResponse.of(
                sort,
                preceding.consultantId(),
                resolveDisplayName(tenantId, preceding.consultantId()),
                preceding.clientId());
    }

    private String resolveDisplayName(String tenantId, Long userId) {
        if (userId == null || consultationRecordPersonNameResolver == null) {
            return null;
        }
        Map<Long, String> names = consultationRecordPersonNameResolver.resolveDisplayNames(tenantId, Set.of(userId));
        String name = ConsultationRecordPersonNameResolver.nameOrNull(names, userId);
        if (name == null || name.isBlank()) {
            return null;
        }
        return name.trim();
    }

    private record OrderedPage(Page<ConsultationRecord> page, ConsultationLogSortRow preceding) {
    }

    private List<ConsultationRecord> loadRecordsInIdOrder(String tenantId, List<Long> pageIds) {
        if (pageIds.isEmpty()) {
            return List.of();
        }
        List<ConsultationRecord> loaded = consultationRecordRepository
                .findByTenantIdAndIdInAndIsDeletedFalse(tenantId, pageIds);
        Map<Long, ConsultationRecord> byId = new HashMap<>();
        if (loaded != null) {
            for (ConsultationRecord record : loaded) {
                if (record != null && record.getId() != null) {
                    byId.put(record.getId(), record);
                }
            }
        }
        List<ConsultationRecord> ordered = new ArrayList<>();
        for (Long id : pageIds) {
            ConsultationRecord record = byId.get(id);
            if (record != null) {
                ordered.add(record);
            }
        }
        return ordered;
    }

    private static ConsultationLogGroupSummaryResponse summaryForSelectedClient(ConsultationLogGroupMode mode,
            Long clientId, List<ConsultationLogClientAggregate> aggregates) {
        ConsultationLogClientAggregate match = null;
        if (aggregates != null && clientId != null) {
            for (ConsultationLogClientAggregate aggregate : aggregates) {
                if (aggregate != null && clientId.equals(aggregate.getClientId())) {
                    match = aggregate;
                    break;
                }
            }
        }
        long count = match == null || match.getSessionCount() == null ? 0L : match.getSessionCount();
        List<ConsultationLogClientPeriodResponse> clients = match == null
                ? List.of()
                : List.of(periodOf(match));
        return ConsultationLogGroupSummaryResponse.builder()
                .mode(mode.name())
                .sessionCount(count)
                .firstSessionDate(match == null ? null : match.getFirstSessionDate())
                .lastSessionDate(match == null ? null : match.getLastSessionDate())
                .clients(clients)
                .build();
    }

    private static ConsultationLogGroupSummaryResponse summaryForCounselorPage(List<ConsultationRecord> content,
            Map<Long, ConsultationLogClientAggregate> byClient) {
        List<ConsultationLogClientPeriodResponse> clients = new ArrayList<>();
        Set<Long> seen = new LinkedHashSet<>();
        for (ConsultationRecord record : content) {
            if (record == null || record.getClientId() == null || !seen.add(record.getClientId())) {
                continue;
            }
            ConsultationLogClientAggregate aggregate = byClient.get(record.getClientId());
            if (aggregate == null || aggregate.getSessionCount() == null) {
                continue;
            }
            clients.add(periodOf(aggregate));
        }
        return ConsultationLogGroupSummaryResponse.builder()
                .mode(ConsultationLogGroupMode.COUNSELOR.name())
                .clients(clients)
                .build();
    }

    private static Map<Long, ConsultationLogClientAggregate> indexAggregates(
            List<ConsultationLogClientAggregate> aggregates) {
        Map<Long, ConsultationLogClientAggregate> byClient = new HashMap<>();
        if (aggregates == null) {
            return byClient;
        }
        for (ConsultationLogClientAggregate aggregate : aggregates) {
            if (aggregate != null && aggregate.getClientId() != null) {
                byClient.put(aggregate.getClientId(), aggregate);
            }
        }
        return byClient;
    }

    private static ConsultationLogClientPeriodResponse periodOf(ConsultationLogClientAggregate aggregate) {
        return ConsultationLogClientPeriodResponse.builder()
                .clientId(aggregate.getClientId())
                .sessionCount(aggregate.getSessionCount())
                .firstSessionDate(aggregate.getFirstSessionDate())
                .lastSessionDate(aggregate.getLastSessionDate())
                .build();
    }

    private static LogViewQuery logViewQuery(String keyword, String matchedClientIds) {
        boolean applyKeyword = ConsultationLogListFilters.hasText(keyword);
        List<Long> ids = applyKeyword
                ? ConsultationLogListFilters.parseMatchedClientIds(matchedClientIds)
                : List.of();
        if (ids.isEmpty()) {
            ids = List.of(ConsultationLogListFilters.UNMATCHED_CLIENT_ID);
        }
        String pattern = applyKeyword ? ConsultationLogListFilters.likePattern(keyword) : "%";
        return new LogViewQuery(applyKeyword, pattern, ids);
    }

    private record LogViewQuery(boolean applyKeyword, String pattern, List<Long> matchedClientIds) {
    }

    @Override
    public ConsultationRecord getConsultationRecordById(Long recordId) {
        log.info("📝 상담일지 상세 조회 - 기록 ID: {}", recordId);
        String tenantId = TenantContextHolder.getRequiredTenantId();
        Optional<ConsultationRecord> record = consultationRecordRepository.findByTenantIdAndId(tenantId, recordId);
        if (record.isPresent() && !record.get().getIsDeleted()) {
            return record.get();
        }
        return null;
    }

    private void validateUserAccess(Long targetConsultantId) {
        com.coresolution.consultation.entity.User currentUser = com.coresolution.consultation.utils.SessionUtils.getCurrentUser(null);
        if (currentUser == null) {
            throw new org.springframework.security.access.AccessDeniedException("로그인이 필요합니다.");
        }
        
        boolean isAdmin = currentUser.getRole() != null && currentUser.getRole().isAdmin();
        
        if (!isAdmin && !currentUser.getId().equals(targetConsultantId)) {
            log.warn("❌ 타인 기록 접근 시도 차단: currentUser={}, targetConsultantId={}", currentUser.getId(), targetConsultantId);
            throw new org.springframework.security.access.AccessDeniedException("본인의 상담일지만 접근/수정할 수 있습니다.");
        }
    }

    @Override
    public ConsultationRecord createConsultationRecord(Map<String, Object> recordData) {
        return createRecord(recordData, null);
    }

    @Override
    public ConsultationRecord createConsultationRecord(Map<String, Object> recordData,
                                                       ConsultationRecordWriter writer) {
        if (writer == null) {
            throw new AccessDeniedException(DENIAL_WRITER_MISMATCH);
        }
        return createRecord(recordData, writer);
    }

    /**
     * 상담일지 작성 공통 구현.
     *
     * @param recordData    요청 본문
     * @param guardedWriter 공용 가드를 통과한 작성자 (null 이면 내부 경로 — 기존 본인 검증 적용)
     * @return 저장된 상담일지
     */
    private ConsultationRecord createRecord(Map<String, Object> recordData, ConsultationRecordWriter guardedWriter) {
        // 상담일지 본문은 로그에 남기지 않는다.
        log.info("📝 상담일지 작성 - 본문 필드 수: {}", recordData != null ? recordData.size() : 0);
        String tenantId = TenantContextHolder.getRequiredTenantId();
        try {
            ConsultationRecord record = new ConsultationRecord();
            record.setTenantId(tenantId);
            
            // 필수 정보 설정 (null 체크 강화)
            Long consultationIdInput = recordData.get("consultationId") != null ? 
                Long.valueOf(recordData.get("consultationId").toString()) : null;
            Long clientId = recordData.get("clientId") != null ? 
                Long.valueOf(recordData.get("clientId").toString()) : null;
            Long consultantId = recordData.get("consultantId") != null ? 
                Long.valueOf(recordData.get("consultantId").toString()) : null;
            Integer requestedSessionNumber = parseOptionalSessionNumber(recordData);

            if (guardedWriter != null && consultationIdInput != null) {
                // 가드가 판정한 일정과 같은 일정이어야 한다. 일지 귀속(consultant_id·client_id)은 요청이 아니라 일정 기준.
                if (!guardedWriter.matchesSchedule(consultationIdInput)) {
                    throw new AccessDeniedException(DENIAL_WRITER_MISMATCH);
                }
                Schedule guardedSchedule = scheduleRepository.findByTenantIdAndId(tenantId, consultationIdInput)
                        .orElseThrow(() -> new AccessDeniedException(DENIAL_WRITER_MISMATCH));
                consultantId = guardedSchedule.getConsultantId();
                if (guardedSchedule.getClientId() != null) {
                    clientId = guardedSchedule.getClientId();
                }
            }
            
            if (consultationIdInput == null || clientId == null || consultantId == null) {
                throw new ValidationException(
                        "필수 필드가 누락되었습니다: consultationId, clientId, consultantId");
            }
            
            ConsultationRecordWriter writer = guardedWriter;
            if (writer == null) {
                // 내부 경로 권한 검증: 본인 기록만 생성 가능
                validateUserAccess(consultantId);
                writer = ConsultationRecordWriter.ofInternal(SessionUtils.getCurrentUser(null));
            }
            
            // 읽기 SSOT(r.consultationId = s.id)와 맞추기 위해 입력 ID를 Schedule.id 로 정규화
            Long consultationId = resolveScheduleIdForConsultationRecord(
                    consultationIdInput, clientId, consultantId);

            // sessionDate 는 Schedule.date 강제 — LocalDate.now() 폴백 금지 (과거 일정 쓰기 드리프트 방지)
            Schedule scheduleForSessionDate = scheduleRepository.findByTenantIdAndId(tenantId, consultationId)
                    .orElseThrow(() -> new RuntimeException("상담 일정을 찾을 수 없습니다: " + consultationId));
            LocalDate scheduleDate = scheduleForSessionDate.getDate();
            if (scheduleDate == null) {
                throw new RuntimeException("일정 일자가 없습니다: " + consultationId);
            }
            rejectIfActiveRecordExists(tenantId, consultationId);
            
            record.setConsultationId(consultationId);
            record.setClientId(clientId);
            record.setConsultantId(consultantId);

            if (recordData.get("sessionDate") != null) {
                LocalDate requestedSessionDate = LocalDate.parse(recordData.get("sessionDate").toString());
                if (!scheduleDate.equals(requestedSessionDate)) {
                    log.warn("⚠️ sessionDate 불일치 — Schedule.date 로 강제: requested={}, scheduleDate={}, scheduleId={}",
                            requestedSessionDate, scheduleDate, consultationId);
                }
            }
            record.setSessionDate(scheduleDate);
            
            // sessionNumber = Schedule.sessionSequence SSOT. null→1 폴백 금지.
            // 가예약(SAME_DAY_CARD/PENDING_PAYMENT)은 remaining=0 이어도 잔여 미차감 회차 부여.
            Integer sessionSequence = ensureScheduleSessionSequence(scheduleForSessionDate);
            if (requestedSessionNumber == null) {
                requestedSessionNumber = sessionSequence;
            } else {
                assertSessionNumberMatchesSchedule(requestedSessionNumber, scheduleForSessionDate);
            }
            record.setSessionNumber(requestedSessionNumber);
            
            // 상담 내용 설정
            record.setClientCondition((String) recordData.get("clientCondition"));
            record.setMainIssues((String) recordData.get("mainIssues"));
            record.setInterventionMethods((String) recordData.get("interventionMethods"));
            record.setClientResponse((String) recordData.get("clientResponse"));
            record.setNextSessionPlan((String) recordData.get("nextSessionPlan"));
            
            // 과제 관련 설정
            record.setHomeworkAssigned((String) recordData.get("homeworkAssigned"));
            if (recordData.get("homeworkDueDate") != null) {
                String homeworkDueDateStr = recordData.get("homeworkDueDate").toString();
                if (!homeworkDueDateStr.isEmpty()) {
                    record.setHomeworkDueDate(LocalDate.parse(homeworkDueDateStr));
                }
            }
            
            // 위험도 평가 설정
            record.setRiskAssessment((String) recordData.get("riskAssessment"));
            record.setRiskFactors((String) recordData.get("riskFactors"));
            record.setEmergencyResponsePlan((String) recordData.get("emergencyResponsePlan"));
            
            // 진행도 평가 설정
            record.setProgressEvaluation((String) recordData.get("progressEvaluation"));
            if (recordData.get("progressScore") != null) {
                record.setProgressScore(Integer.valueOf(recordData.get("progressScore").toString()));
            }
            record.setGoalAchievement((String) recordData.get("goalAchievement"));
            record.setGoalAchievementDetails((String) recordData.get("goalAchievementDetails"));
            
            // 상담사 관찰사항 설정
            record.setConsultantObservations((String) recordData.get("consultantObservations"));
            record.setConsultantAssessment((String) recordData.get("consultantAssessment"));
            
            // 특별 고려사항 설정
            record.setSpecialConsiderations((String) recordData.get("specialConsiderations"));
            record.setMedicalInformation((String) recordData.get("medicalInformation"));
            record.setMedicationInfo((String) recordData.get("medicationInfo"));
            record.setFamilyRelationships((String) recordData.get("familyRelationships"));
            record.setSocialSupport((String) recordData.get("socialSupport"));
            record.setEnvironmentalFactors((String) recordData.get("environmentalFactors"));
            
            // 세션 정보 설정
            if (recordData.get("sessionDurationMinutes") != null) {
                record.setSessionDurationMinutes(Integer.valueOf(recordData.get("sessionDurationMinutes").toString()));
            }
            
            // 세션 완료 여부 설정
            if (recordData.get("isSessionCompleted") != null) {
                boolean requestedCompleted = Boolean.parseBoolean(recordData.get("isSessionCompleted").toString());
                if (requestedCompleted && isBeforeLinkedSessionStart(scheduleForSessionDate)) {
                    record.setIsSessionCompleted(false);
                } else {
                    record.setIsSessionCompleted(requestedCompleted);
                    if (requestedCompleted) {
                        record.completeSession();
                    }
                }
            }
            
            // 미완료 사유 설정
            record.setIncompletionReason((String) recordData.get("incompletionReason"));
            
            // 다음 세션 일정 설정 (관리자가 설정하므로 여기서는 설정하지 않음)
            // record.setNextSessionDate(...);
            
            // 후속 조치사항 설정
            record.setFollowUpActions((String) recordData.get("followUpActions"));
            if (recordData.get("followUpDueDate") != null) {
                String followUpDueDateStr = recordData.get("followUpDueDate").toString();
                if (!followUpDueDateStr.isEmpty()) {
                    record.setFollowUpDueDate(LocalDate.parse(followUpDueDateStr));
                }
            }
            
            record.setCreatedByUserId(writer.userId());
            record.setCreatedByRole(writer.role());
            
            ConsultationRecord savedRecord;
            try {
                savedRecord = consultationRecordRepository.save(record);
            } catch (DataIntegrityViolationException e) {
                // 동시 생성 경합: DB 유니크(uk_consultation_records_active_schedule)가 두 번째 행을 거부
                throw new ConsultationRecordDuplicateException(consultationId,
                        findActiveRecordId(tenantId, consultationId), DUPLICATE_RECORD_MESSAGE);
            }
            deleteServerDraftQuietly(tenantId, savedRecord.getConsultationId(),
                    resolveDraftOwnerId(guardedWriter, savedRecord));
            recordEditAudit(tenantId, savedRecord, ConsultationRecordAccessAudit.ACTION_CREATE, writer,
                    ConsultationRecordChangedFields.diff(Map.of(),
                            ConsultationRecordChangedFields.snapshot(savedRecord)));

            if (Boolean.TRUE.equals(savedRecord.getIsSessionCompleted())) {
                completeLinkedScheduleSessionIfNeeded(tenantId, savedRecord.getConsultationId());
            }
            
            // 상담일지 작성 완료시 미작성 알림 자동 해제
            try {
                String resolvedBy = recordData.get("resolvedBy") != null ? 
                    recordData.get("resolvedBy").toString() : "SYSTEM";
                
                Map<String, Object> alertResult = consultationRecordAlertService.resolveConsultationRecordAlert(
                    consultationId, resolvedBy);
                
                Boolean alertSuccess = (Boolean) alertResult.get("success");
                if (alertSuccess) {
                    log.info("✅ 상담일지 작성 완료로 인한 알림 해제 성공: 상담ID={}", consultationId);
                } else {
                    log.warn("⚠️ 상담일지 작성 완료로 인한 알림 해제 실패: 상담ID={}, 메시지={}", 
                            consultationId, alertResult.get("message"));
                }
                
            } catch (Exception alertException) {
                log.error("❌ 상담일지 작성 완료로 인한 알림 해제 중 오류: {}", alertException.getMessage(), alertException);
                // 알림 해제 실패해도 상담일지 작성은 성공으로 처리
            }
            
            return savedRecord;
            
        } catch (ValidationException | IllegalArgumentException | AccessDeniedException
                | ConsultationRecordDuplicateException e) {
            throw e;
        } catch (Exception e) {
            log.error("상담일지 작성 오류:", e);
            throw new RuntimeException("상담일지 작성 중 오류가 발생했습니다: " + e.getMessage());
        }
    }

    @Override
    public ConsultationRecord updateConsultationRecord(Long recordId, Map<String, Object> recordData) {
        return updateRecord(recordId, recordData, null);
    }

    @Override
    public ConsultationRecord updateConsultationRecord(Long recordId, Map<String, Object> recordData,
                                                       ConsultationRecordWriter writer) {
        if (writer == null) {
            throw new AccessDeniedException(DENIAL_WRITER_MISMATCH);
        }
        return updateRecord(recordId, recordData, writer);
    }

    /**
     * 상담일지 수정 공통 구현.
     *
     * @param recordId      상담일지 ID
     * @param recordData    요청 본문
     * @param guardedWriter 공용 가드를 통과한 수정자 (null 이면 내부 경로 — 기존 본인 검증 적용)
     * @return 저장된 상담일지
     */
    private ConsultationRecord updateRecord(Long recordId, Map<String, Object> recordData,
                                            ConsultationRecordWriter guardedWriter) {
        // 상담일지 본문은 로그에 남기지 않는다.
        log.info("📝 상담일지 수정 - 기록 ID: {}, 본문 필드 수: {}",
                recordId, recordData != null ? recordData.size() : 0);
        String tenantId = TenantContextHolder.getRequiredTenantId();
        Optional<ConsultationRecord> recordOpt = consultationRecordRepository.findByTenantIdAndId(tenantId, recordId);
        if (recordOpt.isEmpty() || recordOpt.get().getIsDeleted()) {
            throw new RuntimeException("상담일지를 찾을 수 없습니다: " + recordId);
        }
        ConsultationRecord record = recordOpt.get();
        
        ConsultationRecordWriter writer = guardedWriter;
        if (writer != null) {
            if (!writer.matchesRecord(record.getId())) {
                throw new AccessDeniedException(DENIAL_WRITER_MISMATCH);
            }
        } else {
            // 내부 경로 권한 검증: 본인 기록만 수정 가능
            validateUserAccess(record.getConsultantId());
            writer = ConsultationRecordWriter.ofInternal(SessionUtils.getCurrentUser(null));
        }
        
        try {
            Map<String, Object> before = ConsultationRecordChangedFields.snapshot(record);
            Integer requestedSessionNumber = requireSessionNumber(recordData);
            Long intendedConsultationId = requireConsultationId(recordData);
            assertRecordMatchesIntendedTarget(record, intendedConsultationId, requestedSessionNumber);

            Optional<Schedule> linkedOpt =
                    scheduleRepository.findByTenantIdAndId(tenantId, intendedConsultationId);
            if (linkedOpt.isPresent()) {
                assertSessionNumberMatchesSchedule(requestedSessionNumber, linkedOpt.get());
            }
            
            record.setClientCondition((String) recordData.get("clientCondition"));
            record.setMainIssues((String) recordData.get("mainIssues"));
            record.setInterventionMethods((String) recordData.get("interventionMethods"));
            record.setClientResponse((String) recordData.get("clientResponse"));
            record.setNextSessionPlan((String) recordData.get("nextSessionPlan"));
            
            record.setHomeworkAssigned((String) recordData.get("homeworkAssigned"));
            if (recordData.get("homeworkDueDate") != null) {
                String homeworkDueDateStr = recordData.get("homeworkDueDate").toString();
                if (!homeworkDueDateStr.isEmpty()) {
                    record.setHomeworkDueDate(LocalDate.parse(homeworkDueDateStr));
                }
            }
            
            record.setRiskAssessment((String) recordData.get("riskAssessment"));
            record.setRiskFactors((String) recordData.get("riskFactors"));
            record.setEmergencyResponsePlan((String) recordData.get("emergencyResponsePlan"));
            
            record.setProgressEvaluation((String) recordData.get("progressEvaluation"));
            if (recordData.get("progressScore") != null) {
                record.setProgressScore(Integer.valueOf(recordData.get("progressScore").toString()));
            }
            record.setGoalAchievement((String) recordData.get("goalAchievement"));
            record.setGoalAchievementDetails((String) recordData.get("goalAchievementDetails"));
            
            record.setConsultantObservations((String) recordData.get("consultantObservations"));
            record.setConsultantAssessment((String) recordData.get("consultantAssessment"));
            
            record.setSpecialConsiderations((String) recordData.get("specialConsiderations"));
            record.setMedicalInformation((String) recordData.get("medicalInformation"));
            record.setMedicationInfo((String) recordData.get("medicationInfo"));
            record.setFamilyRelationships((String) recordData.get("familyRelationships"));
            record.setSocialSupport((String) recordData.get("socialSupport"));
            record.setEnvironmentalFactors((String) recordData.get("environmentalFactors"));
            
            if (recordData.get("sessionDurationMinutes") != null) {
                record.setSessionDurationMinutes(Integer.valueOf(recordData.get("sessionDurationMinutes").toString()));
            }
            
            if (recordData.get("isSessionCompleted") != null) {
                boolean isCompleted = Boolean.parseBoolean(recordData.get("isSessionCompleted").toString());
                boolean blockedBeforeStart = isCompleted
                        && !Boolean.TRUE.equals(record.getIsSessionCompleted())
                        && isBeforeLinkedSessionStart(linkedOpt.orElse(null));
                if (!blockedBeforeStart) {
                    record.setIsSessionCompleted(isCompleted);
                    if (isCompleted && record.getCompletionTime() == null) {
                        record.completeSession();
                    }
                }
            }
            
            record.setIncompletionReason((String) recordData.get("incompletionReason"));
            record.setFollowUpActions((String) recordData.get("followUpActions"));
            
            if (recordData.get("followUpDueDate") != null) {
                String followUpDueDateStr = recordData.get("followUpDueDate").toString();
                if (!followUpDueDateStr.isEmpty()) {
                    record.setFollowUpDueDate(LocalDate.parse(followUpDueDateStr));
                }
            }
            
            List<String> changedFields = ConsultationRecordChangedFields.diff(
                    before, ConsultationRecordChangedFields.snapshot(record));
            if (writer.userId() != null) {
                record.setUpdatedByUserId(writer.userId());
                record.setUpdatedByRole(writer.role());
            }
            
            ConsultationRecord saved = consultationRecordRepository.save(record);
            deleteServerDraftQuietly(tenantId, saved.getConsultationId(), resolveDraftOwnerId(guardedWriter, saved));
            recordEditAudit(tenantId, saved, ConsultationRecordAccessAudit.ACTION_EDIT, writer, changedFields);
            if (Boolean.TRUE.equals(saved.getIsSessionCompleted())) {
                completeLinkedScheduleSessionIfNeeded(tenantId, saved.getConsultationId());
            }
            return saved;
            
        } catch (ValidationException | IllegalArgumentException | AccessDeniedException e) {
            throw e;
        } catch (Exception e) {
            log.error("상담일지 수정 오류:", e);
            throw new RuntimeException("상담일지 수정 중 오류가 발생했습니다: " + e.getMessage());
        }
    }

    @Override
    public void deleteConsultationRecord(Long recordId, Long consultationId, Integer sessionNumber) {
        log.info("📝 상담일지 삭제 - 기록 ID: {}, consultationId={}, sessionNumber={}",
                recordId, consultationId, sessionNumber);
        if (consultationId == null) {
            throw new ValidationException("consultationId", null, "consultationId는 필수입니다.");
        }
        if (sessionNumber == null) {
            throw new ValidationException("sessionNumber", null, "회기수(sessionNumber)는 필수입니다.");
        }

        String tenantId = TenantContextHolder.getRequiredTenantId();
        Optional<ConsultationRecord> recordOpt =
                consultationRecordRepository.findByTenantIdAndId(tenantId, recordId);
        if (recordOpt.isEmpty() || Boolean.TRUE.equals(recordOpt.get().getIsDeleted())) {
            throw new RuntimeException("상담일지를 찾을 수 없습니다: " + recordId);
        }

        ConsultationRecord record = recordOpt.get();
        validateUserAccess(record.getConsultantId());
        assertRecordMatchesIntendedTarget(record, consultationId, sessionNumber);

        Optional<Schedule> linkedOpt = scheduleRepository.findByTenantIdAndId(tenantId, consultationId);
        if (linkedOpt.isPresent() && !isCancelledScheduleWithoutSequence(linkedOpt.get())) {
            assertSessionNumberMatchesSchedule(sessionNumber, linkedOpt.get());
        }
        // 취소 일정(sessionSequence 해제됨): 위 assertRecordMatchesIntendedTarget 로
        // record.consultationId == schedule.id, record.sessionNumber == 요청 sessionNumber 를 이미 검증했다.

        record.setIsDeleted(true);
        consultationRecordRepository.save(record);
    }

    /**
     * 요청 payload에서 회기수(sessionNumber)를 필수 추출한다. 기본값(1) 적용 금지.
     *
     * @param recordData 요청 본문
     * @return 회기수
     * @throws ValidationException 누락·형식 오류 시
     */
    private Integer requireSessionNumber(Map<String, Object> recordData) {
        Integer sessionNumber = parseOptionalSessionNumber(recordData);
        if (sessionNumber == null) {
            Object raw = recordData == null ? null : recordData.get("sessionNumber");
            throw new ValidationException("sessionNumber", raw, "회기수(sessionNumber)는 필수입니다.");
        }
        return sessionNumber;
    }

    /**
     * 요청 payload의 sessionNumber를 파싱한다. 누락이면 null. 기본값(1) 적용 금지.
     *
     * @param recordData 요청 본문
     * @return 회기수 또는 null
     * @throws ValidationException 형식 오류 시
     */
    private Integer parseOptionalSessionNumber(Map<String, Object> recordData) {
        Object raw = recordData == null ? null : recordData.get("sessionNumber");
        if (raw == null || raw.toString().trim().isEmpty()) {
            return null;
        }
        try {
            return Integer.valueOf(raw.toString().trim());
        } catch (NumberFormatException e) {
            throw new ValidationException(
                    "sessionNumber", raw, "회기수(sessionNumber) 형식이 올바르지 않습니다.", e);
        }
    }

    /**
     * 일정의 sessionSequence를 SSOT로 확보한다. 이미 있으면 그대로 반환.
     * 가예약이면 차감 없이 매핑 회차 재정렬로 번호를 부여한다.
     * 일반 매핑의 remaining=0·회차 없음은 부여하지 않는다.
     *
     * @param schedule 대상 일정
     * @return 일정 회차
     * @throws ValidationException 부여할 수 없으면
     */
    private Integer ensureScheduleSessionSequence(Schedule schedule) {
        Integer existing = schedule.getSessionSequence();
        if (existing != null) {
            return existing;
        }
        ConsultantClientMapping mapping = resolveMappingForSessionGrant(schedule);
        if (!ProvisionalConsultationLogSession.isProvisionalWithoutDeduction(mapping)) {
            throw new ValidationException(
                    "sessionSequence",
                    null,
                    "일정 회차(sessionSequence)가 없습니다: " + schedule.getId());
        }
        Integer granted = scheduleService.reorderOccupyingSessionSequences(mapping, schedule);
        if (granted == null) {
            throw new ValidationException(
                    "sessionSequence",
                    null,
                    "일정 회차(sessionSequence)가 없습니다: " + schedule.getId());
        }
        log.info("가예약 일지 회차 부여(잔여 미차감): scheduleId={}, mappingId={}, sessionSequence={}, remaining={}",
                schedule.getId(), mapping.getId(), granted, mapping.getRemainingSessions());
        return granted;
    }

    /**
     * 일정에 연결된 매핑을 조회한다. mappingId 우선, 없으면 상담사·내담자 후보.
     *
     * @param schedule 대상 일정
     * @return 매핑, 없으면 null
     */
    private ConsultantClientMapping resolveMappingForSessionGrant(Schedule schedule) {
        String tenantId = TenantContextHolder.getRequiredTenantId();
        Long mappingId = schedule.getMappingId();
        if (mappingId != null) {
            Optional<ConsultantClientMapping> byId = mappingRepository.findByTenantIdAndId(tenantId, mappingId);
            if (byId.isPresent()) {
                return byId.get();
            }
        }
        Long consultantId = schedule.getConsultantId();
        Long clientId = schedule.getClientId();
        if (consultantId == null || clientId == null) {
            return null;
        }
        List<ConsultantClientMapping> candidates = mappingRepository
                .findActiveExhaustedOrPendingPaymentListByTenantIdAndConsultantIdAndClientId(
                        tenantId, consultantId, clientId);
        if (candidates == null || candidates.isEmpty()) {
            return null;
        }
        for (ConsultantClientMapping candidate : candidates) {
            if (ProvisionalConsultationLogSession.isSameDayCardPendingPayment(candidate)) {
                return candidate;
            }
        }
        return candidates.get(0);
    }

    /**
     * 요청 payload에서 의도한 consultationId(Schedule.id)를 필수 추출한다.
     *
     * @param recordData 요청 본문
     * @return consultationId
     * @throws ValidationException 누락·형식 오류 시
     */
    private Long requireConsultationId(Map<String, Object> recordData) {
        Object raw = recordData == null ? null : recordData.get("consultationId");
        if (raw == null || raw.toString().trim().isEmpty()) {
            throw new ValidationException("consultationId", raw, "consultationId는 필수입니다.");
        }
        try {
            return Long.valueOf(raw.toString().trim());
        } catch (NumberFormatException e) {
            throw new ValidationException(
                    "consultationId", raw, "consultationId 형식이 올바르지 않습니다.", e);
        }
    }

    /**
     * 대상 레코드의 consultationId·sessionNumber가 의도한 값과 일치하는지 검증한다.
     * 동일일자 다른 일정 행을 갱신/삭제하지 않도록 fail-closed.
     *
     * @param record 대상 상담일지
     * @param intendedConsultationId 의도한 Schedule.id
     * @param intendedSessionNumber 의도한 회기수
     * @throws ValidationException 불일치 시
     */
    private void assertRecordMatchesIntendedTarget(ConsultationRecord record,
                                                   Long intendedConsultationId,
                                                   Integer intendedSessionNumber) {
        if (intendedConsultationId == null) {
            throw new ValidationException("consultationId", null, "consultationId는 필수입니다.");
        }
        if (intendedSessionNumber == null) {
            throw new ValidationException("sessionNumber", null, "회기수(sessionNumber)는 필수입니다.");
        }
        if (record.getConsultationId() == null
                || !intendedConsultationId.equals(record.getConsultationId())) {
            throw new ValidationException(
                    "consultationId",
                    intendedConsultationId,
                    "대상 상담일지의 consultationId가 요청과 일치하지 않습니다.");
        }
        if (record.getSessionNumber() == null
                || !intendedSessionNumber.equals(record.getSessionNumber())) {
            throw new ValidationException(
                    "sessionNumber",
                    intendedSessionNumber,
                    "대상 상담일지의 sessionNumber가 요청과 일치하지 않습니다.");
        }
    }

    /**
     * 일정 취소 시 회차(sessionSequence)는 해제(null)된다. 그 일정의 기존 일지 삭제는
     * 일지 행의 consultationId·sessionNumber 일치로만 검증한다(삭제 전용).
     *
     * @param schedule 연계 일정
     * @return CANCELLED 이고 sessionSequence 가 null 이면 true
     */
    private static boolean isCancelledScheduleWithoutSequence(Schedule schedule) {
        return schedule.getStatus() == ScheduleStatus.CANCELLED && schedule.getSessionSequence() == null;
    }

    /**
     * 요청 sessionNumber가 Schedule.sessionSequence와 일치하는지 검증한다. silent overwrite 금지.
     *
     * @param requestedSessionNumber 요청 회기수
     * @param schedule 연계 일정
     * @throws ValidationException sessionSequence 없음 또는 불일치 시
     */
    private void assertSessionNumberMatchesSchedule(Integer requestedSessionNumber, Schedule schedule) {
        Integer sessionSequence = schedule.getSessionSequence();
        if (sessionSequence == null) {
            throw new ValidationException(
                    "sessionSequence",
                    null,
                    "일정 회차(sessionSequence)가 없습니다: " + schedule.getId());
        }
        if (!sessionSequence.equals(requestedSessionNumber)) {
            throw new ValidationException(
                    "sessionNumber",
                    requestedSessionNumber,
                    "회기수(sessionNumber)가 일정의 sessionSequence와 일치하지 않습니다.");
        }
    }

    @Override
    public List<ConsultationRecord> getConsultationRecordsByConsultationId(Long consultationId) {
        log.info("📝 상담 ID로 상담일지 조회 - 상담 ID: {}", consultationId);
        String tenantId = TenantContextHolder.getRequiredTenantId();
        Optional<Schedule> scheduleOpt = scheduleRepository.findByTenantIdAndId(tenantId, consultationId);
        if (scheduleOpt.isPresent()) {
            Schedule schedule = scheduleOpt.get();
            return consultationRecordRepository.findActiveForScheduleSsot(
                    tenantId,
                    schedule.getId());
        }
        // 스케줄이 없으면 A-only 폴백 (레거시 consultation PK 조회 호환)
        return consultationRecordRepository.findByTenantIdAndConsultationIdAndIsDeletedFalse(
                tenantId, consultationId);
    }

    @Override
    public Page<ConsultationRecord> getConsultationRecordsByConsultantId(Long consultantId, Pageable pageable) {
        log.info("📝 상담사별 상담일지 목록 조회 - 상담사 ID: {}", consultantId);
        String tenantId = TenantContextHolder.getRequiredTenantId();
        return consultationRecordRepository.findByTenantIdAndConsultantIdAndIsDeletedFalseOrderBySessionDateDesc(tenantId, consultantId, pageable);
    }

    @Override
    public Page<ConsultationRecord> getConsultationRecordsByClientId(Long clientId, Pageable pageable) {
        log.info("📝 내담자별 상담일지 목록 조회 - 내담자 ID: {}", clientId);
        String tenantId = TenantContextHolder.getRequiredTenantId();
        return consultationRecordRepository.findByTenantIdAndClientIdAndIsDeletedFalseOrderBySessionDateDesc(tenantId, clientId, pageable);
    }

    @Override
    public ConsultationRecord completeSession(Long recordId) {
        log.info("📝 세션 완료 처리 - 기록 ID: {}", recordId);
        String tenantId = TenantContextHolder.getRequiredTenantId();
        Optional<ConsultationRecord> record = consultationRecordRepository.findByTenantIdAndId(tenantId, recordId);
        if (record.isPresent() && !record.get().getIsDeleted()) {
            validateUserAccess(record.get().getConsultantId());
            Schedule linked = record.get().getConsultationId() == null ? null
                    : scheduleRepository.findByTenantIdAndId(tenantId, record.get().getConsultationId()).orElse(null);
            if (isBeforeLinkedSessionStart(linked)) {
                throw new ValidationException(SESSION_NOT_STARTED_MESSAGE);
            }
            record.get().completeSession();
            ConsultationRecord saved = consultationRecordRepository.save(record.get());
            completeLinkedScheduleSessionIfNeeded(tenantId, saved.getConsultationId());
            return saved;
        } else {
            throw new RuntimeException("상담일지를 찾을 수 없습니다: " + recordId);
        }
    }

    @Override
    public ConsultationRecord incompleteSession(Long recordId, String reason) {
        log.info("📝 세션 미완료 처리 - 기록 ID: {}, 사유: {}", recordId, reason);
        String tenantId = TenantContextHolder.getRequiredTenantId();
        Optional<ConsultationRecord> record = consultationRecordRepository.findByTenantIdAndId(tenantId, recordId);
        if (record.isPresent() && !record.get().getIsDeleted()) {
            validateUserAccess(record.get().getConsultantId());
            record.get().setIsSessionCompleted(false);
            record.get().setIncompletionReason(reason);
            return consultationRecordRepository.save(record.get());
        } else {
            throw new RuntimeException("상담일지를 찾을 수 없습니다: " + recordId);
        }
    }

    /**
     * 확정 저장 후 정리할 서버 초안 소유자. 초안은 작성자 본인 키라서, 가드를 통과한 쓰기면 실제
     * 작성자(관리자면 관리자 본인) 초안을, 내부 경로면 기존처럼 일지 귀속 상담사 초안을 지운다.
     *
     * @param guardedWriter 가드 통과 작성자 (null 이면 내부 경로)
     * @param saved         저장된 일지
     * @return 초안 소유자 users.id
     */
    private static Long resolveDraftOwnerId(ConsultationRecordWriter guardedWriter, ConsultationRecord saved) {
        if (guardedWriter != null && guardedWriter.userId() != null) {
            return guardedWriter.userId();
        }
        return saved.getConsultantId();
    }

    /**
     * 작성·수정 감사 1행 기록 (필드명만). 저장과 같은 트랜잭션이라 실패하면 저장도 롤백된다.
     *
     * @param tenantId      테넌트 ID
     * @param saved         저장된 일지
     * @param action        CREATE·EDIT
     * @param writer        실제 작성·수정자
     * @param changedFields 바뀐 필드명
     */
    private void recordEditAudit(String tenantId, ConsultationRecord saved, String action,
                                 ConsultationRecordWriter writer, List<String> changedFields) {
        if (consultationRecordEditAuditService == null) {
            return;
        }
        consultationRecordEditAuditService.record(tenantId, saved.getId(), action, writer, changedFields);
    }

    /**
     * 확정 저장 후 해당 상담·상담사의 서버 초안을 정리한다. 실패해도 저장은 성공으로 본다.
     *
     * @param tenantId 테넌트 ID
     * @param consultationId 상담(스케줄) ID
     * @param consultantId 상담사 ID
     */
    private void deleteServerDraftQuietly(String tenantId, Long consultationId, Long consultantId) {
        if (consultationRecordDraftService == null) return;
        try {
            consultationRecordDraftService.deleteDraft(tenantId, consultationId, consultantId);
        } catch (Exception e) {
            log.warn("⚠️ 확정 저장 후 서버 초안 삭제 실패(무시): consultationId={}, consultantId={}, reason={}",
                    consultationId, consultantId, e.getMessage());
        }
    }

    /**
     * 상담일지 본문 키워드 검색.
     *
     * <p>2026-10-04: 본문 컬럼이 암호화되면서 DB LIKE 가 동작하지 않는다. 테넌트·대상자
     * 범위로 먼저 좁혀 읽은 뒤(복호화는 JPA 변환기가 수행) 애플리케이션에서 필터링하고
     * 수동 페이징한다. 평문·암호문 혼재 상태에서도 같은 결과를 준다.</p>
     *
     * @param userId 상담사 또는 내담자 ID
     * @param userType 사용자 유형
     * @param keyword 검색어
     * @param pageable 페이지 정보
     * @return 검색 결과 페이지
     */
    @Override
    public Page<ConsultationRecord> searchConsultationRecords(Long userId, String userType, String keyword, Pageable pageable) {
        log.info("📝 상담일지 검색 - 사용자 ID: {}, 유형: {}", userId, userType);
        String tenantId = TenantContextHolder.getRequiredTenantId();
        // 표준화 2025-12-05: enum 활용
        List<ConsultationRecord> candidates = UserRole.CONSULTANT.name().equals(userType)
                ? consultationRecordRepository
                    .findByTenantIdAndConsultantIdAndIsDeletedFalseOrderBySessionDateDesc(tenantId, userId)
                : consultationRecordRepository
                    .findByTenantIdAndClientIdAndIsDeletedFalseOrderBySessionDateDesc(tenantId, userId);
        List<ConsultationRecord> matched = candidates.stream()
                .filter(record -> matchesKeyword(record, keyword))
                .collect(Collectors.toList());
        int from = (int) Math.min(pageable.getOffset(), matched.size());
        int to = Math.min(from + pageable.getPageSize(), matched.size());
        return new PageImpl<>(matched.subList(from, to), pageable, matched.size());
    }

    /**
     * 복호화된 본문(주요 이슈·개입 방법·내담자 반응·다음 세션 계획)에 검색어가 포함되는지 확인한다.
     *
     * @param record 상담일지
     * @param keyword 검색어 (null·공백이면 전체 일치)
     * @return 포함하면 true
     */
    private boolean matchesKeyword(ConsultationRecord record, String keyword) {
        if (keyword == null || keyword.trim().isEmpty()) {
            return true;
        }
        String needle = keyword.trim().toLowerCase();
        return containsIgnoreCase(record.getMainIssues(), needle)
                || containsIgnoreCase(record.getInterventionMethods(), needle)
                || containsIgnoreCase(record.getClientResponse(), needle)
                || containsIgnoreCase(record.getNextSessionPlan(), needle);
    }

    private boolean containsIgnoreCase(String haystack, String lowerNeedle) {
        return haystack != null && haystack.toLowerCase().contains(lowerNeedle);
    }

    @Override
    public List<ConsultationRecord> getConsultationRecordsByRiskAssessment(String riskAssessment) {
        log.info("📝 위험도별 상담일지 조회 - 위험도: {}", riskAssessment);
        String tenantId = TenantContextHolder.getRequiredTenantId();
        return consultationRecordRepository.findByTenantIdAndRiskAssessmentAndIsDeletedFalseOrderBySessionDateDesc(tenantId, riskAssessment);
    }

    @Override
    public List<ConsultationRecord> getConsultationRecordsByProgressScoreRange(Integer minScore, Integer maxScore) {
        log.info("📝 진행도 점수 범위별 상담일지 조회 - 최소: {}, 최대: {}", minScore, maxScore);
        String tenantId = TenantContextHolder.getRequiredTenantId();
        return consultationRecordRepository.findByTenantIdAndProgressScoreBetweenAndIsDeletedFalseOrderBySessionDateDesc(tenantId, minScore, maxScore);
    }

    @Override
    public Map<String, Object> getConsultationStatistics(Long consultantId) {
        log.info("📝 상담사별 통계 조회 - 상담사 ID: {}", consultantId);
        String tenantId = TenantContextHolder.getRequiredTenantId();
        Map<String, Object> stats = new HashMap<>();
        stats.put("totalRecords", consultationRecordRepository.countByTenantIdAndConsultantIdAndIsDeletedFalse(tenantId, consultantId));
        stats.put("completedSessions", consultationRecordRepository.countByTenantIdAndConsultantIdAndIsSessionCompletedTrueAndIsDeletedFalse(tenantId, consultantId));
        stats.put("incompleteSessions", consultationRecordRepository.countByTenantIdAndConsultantIdAndIsSessionCompletedFalseAndIsDeletedFalse(tenantId, consultantId));
        return stats;
    }

    @Override
    public Map<String, Object> getClientStatistics(Long clientId) {
        log.info("📝 내담자별 통계 조회 - 내담자 ID: {}", clientId);
        String tenantId = TenantContextHolder.getRequiredTenantId();
        Map<String, Object> stats = new HashMap<>();
        stats.put("totalRecords", consultationRecordRepository.countByTenantIdAndClientIdAndIsDeletedFalse(tenantId, clientId));
        return stats;
    }

    @Override
    public List<ConsultationRecord> getRecentConsultationRecords(Long userId, String userType, int limit) {
        log.info("📝 최근 상담일지 조회 - 사용자 ID: {}, 유형: {}, 제한: {}", userId, userType, limit);
        String tenantId = TenantContextHolder.getRequiredTenantId();
        Pageable pageable = Pageable.ofSize(limit);
        // 표준화 2025-12-05: enum 활용
        if (UserRole.CONSULTANT.name().equals(userType)) {
            return consultationRecordRepository.findRecentByConsultantId(tenantId, userId, pageable);
        } else {
            return consultationRecordRepository.findRecentByClientId(tenantId, userId, pageable);
        }
    }

    @Override
    public boolean existsByConsultationId(Long consultationId) {
        log.info("📝 상담일지 존재 여부 확인 - 상담 ID: {}", consultationId);
        String tenantId = TenantContextHolder.getRequiredTenantId();
        return consultationRecordRepository.existsByTenantIdAndConsultationIdAndIsDeletedFalse(tenantId, consultationId);
    }

    @Override
    public List<ConsultationRecord> getConsultationRecordsByDate(Long userId, String userType, LocalDate sessionDate) {
        log.info("📝 특정 날짜의 상담일지 조회 - 사용자 ID: {}, 유형: {}, 날짜: {}", userId, userType, sessionDate);
        String tenantId = TenantContextHolder.getRequiredTenantId();
        if (UserRole.CONSULTANT.name().equals(userType)) {
            return consultationRecordRepository.findByTenantIdAndConsultantIdAndSessionDateAndIsDeletedFalse(tenantId, userId, sessionDate);
        } else {
            return consultationRecordRepository.findByTenantIdAndClientIdAndSessionDateAndIsDeletedFalse(tenantId, userId, sessionDate);
        }
    }

    @Override
    public Page<ConsultationRecord> getConsultationRecordsByClientAndSession(Long clientId, Integer sessionNumber, Pageable pageable) {
        log.info("👤 내담자별 특정 회기 상담일지 조회 - 내담자ID: {}, 회기: {}", clientId, sessionNumber);
        String tenantId = TenantContextHolder.getRequiredTenantId();
        try {
            return consultationRecordRepository.findByTenantIdAndClientIdAndSessionNumberAndIsDeletedFalseOrderBySessionDateDesc(tenantId, clientId, sessionNumber, pageable);
        } catch (Exception e) {
            log.error("❌ 내담자별 특정 회기 상담일지 조회 실패", e);
            throw new RuntimeException("내담자별 특정 회기 상담일지 조회 중 오류가 발생했습니다: " + e.getMessage());
        }
    }

    @Override
    public List<ConsultationRecord> getConsultationRecordsByClientOrderBySession(Long clientId) {
        log.info("👤 내담자별 전체 상담일지 조회 (회기순) - 내담자ID: {}", clientId);
        String tenantId = TenantContextHolder.getRequiredTenantId();
        try {
            return consultationRecordRepository.findByClientIdOrderBySession(tenantId, clientId);
        } catch (Exception e) {
            log.error("❌ 내담자별 전체 상담일지 조회 실패", e);
            throw new RuntimeException("내담자별 전체 상담일지 조회 중 오류가 발생했습니다: " + e.getMessage());
        }
    }

    @Override
    public Map<Integer, List<ConsultationRecord>> getConsultationRecordsGroupedBySession(Long clientId) {
        log.info("👤 내담자별 상담일지 회기별 그룹화 조회 - 내담자ID: {}", clientId);
        String tenantId = TenantContextHolder.getRequiredTenantId();
        try {
            List<ConsultationRecord> records = consultationRecordRepository.findByClientIdOrderBySession(tenantId, clientId);
            return records.stream()
                    .collect(Collectors.groupingBy(ConsultationRecord::getSessionNumber));
        } catch (Exception e) {
            log.error("❌ 내담자별 상담일지 회기별 그룹화 조회 실패", e);
            throw new RuntimeException("내담자별 상담일지 회기별 그룹화 조회 중 오류가 발생했습니다: " + e.getMessage());
        }
    }
    
    /**
     * 상담일지 저장용 consultationId 를 {@code schedules.id} 로 정규화한다.
     *
     * <p>읽기 SSOT({@code ConsultationRecord.consultationId = Schedule.id})와 쓰기 경로를
     * 맞춘다. 입력이 Schedule 이면 그 id 를 쓰고, Consultation 만 있으면 링크된
     * Schedule 을 단일 건으로 해석한다. 0건/다건이면 검증 예외.</p>
     *
     * @param inputId 클라이언트 입력 ID (Schedule.id 또는 Consultation.id)
     * @param clientId 내담자 ID
     * @param consultantId 상담사 ID
     * @return 정규화된 {@code schedules.id}
     * @throws RuntimeException 일정/상담을 찾을 수 없거나 연결이 모호·불일치할 때
     */
    private Long resolveScheduleIdForConsultationRecord(Long inputId, Long clientId, Long consultantId) {
        log.info("🔍 상담일지 consultationId 정규화: inputId={}, clientId={}, consultantId={}",
                inputId, clientId, consultantId);

        String tenantId = TenantContextHolder.getRequiredTenantId();

        Optional<Schedule> scheduleOpt = scheduleRepository.findByTenantIdAndId(tenantId, inputId);
        if (scheduleOpt.isPresent()) {
            Schedule schedule = scheduleOpt.get();
            validateScheduleMatchesRecordActors(schedule, clientId, consultantId);
            log.info("✅ 상담일지 consultationId 정규화(Schedule 직접): {}", schedule.getId());
            return schedule.getId();
        }

        Optional<com.coresolution.consultation.entity.Consultation> consultationOpt =
                consultationRepository.findByTenantIdAndId(tenantId, inputId);
        if (consultationOpt.isEmpty()) {
            throw new RuntimeException("상담 예약을 찾을 수 없습니다: " + inputId);
        }

        com.coresolution.consultation.entity.Consultation consult = consultationOpt.get();
        if (!consult.getConsultantId().equals(consultantId)) {
            throw new RuntimeException("상담사 ID가 일치하지 않습니다. 예상: " + consultantId +
                    ", 실제: " + consult.getConsultantId());
        }
        if (!consult.getClientId().equals(clientId)) {
            throw new RuntimeException("내담자 ID가 일치하지 않습니다. 예상: " + clientId +
                    ", 실제: " + consult.getClientId());
        }
        if ("CANCELLED".equals(consult.getStatus())) {
            throw new RuntimeException("취소된 상담은 상담일지를 작성할 수 없습니다.");
        }

        List<Schedule> linked = scheduleRepository.findByTenantIdAndConsultationId(tenantId, inputId);
        List<Schedule> activeLinked = linked == null ? List.of() : linked.stream()
                .filter(s -> s != null && !Boolean.TRUE.equals(s.getIsDeleted()))
                .collect(Collectors.toList());

        if (activeLinked.isEmpty()) {
            throw new RuntimeException(
                    "상담에 연결된 일정을 찾을 수 없습니다. 센터 관리자에게 문의해 주세요.");
        }
        if (activeLinked.size() > 1) {
            throw new RuntimeException(
                    "상담에 연결된 일정이 여러 건입니다. 일정을 선택한 뒤 상담일지를 작성해 주세요.");
        }

        Schedule schedule = activeLinked.get(0);
        validateScheduleMatchesRecordActors(schedule, clientId, consultantId);
        log.info("✅ 상담일지 consultationId 정규화(Consultation→Schedule): inputId={} → scheduleId={}",
                inputId, schedule.getId());
        return schedule.getId();
    }

    /**
     * 같은 일정에 활성 일지가 있으면 생성을 거부한다 (일정당 일지 1건).
     *
     * @param tenantId   테넌트 ID
     * @param scheduleId 일정 ID (= consultationId)
     * @throws ConsultationRecordDuplicateException 활성 일지 존재
     */
    private void rejectIfActiveRecordExists(String tenantId, Long scheduleId) {
        if (consultationRecordRepository.existsByTenantIdAndConsultationIdAndIsDeletedFalse(tenantId, scheduleId)) {
            throw new ConsultationRecordDuplicateException(scheduleId,
                    findActiveRecordId(tenantId, scheduleId), DUPLICATE_RECORD_MESSAGE);
        }
    }

    /**
     * 일정의 활성 일지 ID (가장 먼저 생성된 1건, 없으면 null).
     */
    private Long findActiveRecordId(String tenantId, Long scheduleId) {
        List<ConsultationRecord> active =
                consultationRecordRepository.findByTenantIdAndConsultationIdAndIsDeletedFalse(tenantId, scheduleId);
        if (active == null) {
            return null;
        }
        return active.stream()
                .map(ConsultationRecord::getId)
                .filter(java.util.Objects::nonNull)
                .min(Long::compare)
                .orElse(null);
    }

    /**
     * 링크 일정이 시작 전인지 ({@link ScheduleService#isBeforeSessionStart} 위임).
     *
     * @param schedule 링크 일정 (null 이면 false)
     * @return 시작 전이면 true — 완료 처리(회기 차감·급여·COMPLETED) 보류
     */
    private boolean isBeforeLinkedSessionStart(Schedule schedule) {
        return schedule != null && scheduleService.isBeforeSessionStart(schedule);
    }

    /**
     * 일지 세션 완료 시 링크 스케줄 COMPLETED + 회기 차감.
     *
     * <p>tenantId·scheduleId 필수. 전면 swallow 금지.
     * {@link ScheduleService#deductSessionAtCompletionIfNeeded} 내부 멱등/스킵 정책은 존중한다.</p>
     *
     * @param tenantId 테넌트 ID
     * @param scheduleId 링크 Schedule.id (= ConsultationRecord.consultationId SSOT)
     * @throws IllegalStateException tenantId 없거나 스케줄 미존재
     * @throws IllegalArgumentException scheduleId 없음
     */
    private void completeLinkedScheduleSessionIfNeeded(String tenantId, Long scheduleId) {
        if (tenantId == null || tenantId.isBlank()) {
            throw new IllegalStateException("tenantId가 필요합니다.");
        }
        if (scheduleId == null) {
            throw new IllegalArgumentException("상담일지에 연결된 일정 ID가 없습니다.");
        }
        Schedule schedule = scheduleRepository.findByTenantIdAndId(tenantId, scheduleId)
                .orElseThrow(() -> new IllegalStateException(
                        "상담일지에 연결된 일정을 찾을 수 없습니다: " + scheduleId));
        if (isBeforeLinkedSessionStart(schedule)) {
            log.info("일지 세션 완료 — 일정 시작 전, 회기 차감·COMPLETED 보류: scheduleId={}", scheduleId);
            return;
        }

        ConsultationRecordLinkedScheduleCompletion.Action action =
                ConsultationRecordLinkedScheduleCompletion.resolveAction(schedule);
        switch (action) {
            case DEDUCT_ONLY -> {
                scheduleService.deductSessionAtCompletionIfNeeded(schedule);
                log.info("일지 세션 완료 — 스케줄 이미 COMPLETED, deduct 멱등: scheduleId={}", scheduleId);
            }
            case DEDUCT_AND_MARK_COMPLETED -> {
                scheduleService.deductSessionAtCompletionIfNeeded(schedule);
                schedule.setStatus(ScheduleStatus.COMPLETED);
                scheduleRepository.save(schedule);
                salaryLateSessionAutoSyncService.syncAfterScheduleCompleted(schedule);
                scheduleService.dispatchSessionLifecycleAfterCompletion(schedule);
                log.info("일지 세션 완료 — 스케줄 COMPLETED + 회기 차감: scheduleId={}", scheduleId);
            }
            case SKIP -> log.info(
                    "일지 세션 완료 — 스케줄 상태 전이 스킵: scheduleId={}, status={}",
                    scheduleId, schedule.getStatus());
            default -> throw new IllegalStateException("Unhandled linked-schedule action: " + action);
        }
    }

    /**
     * 정규화된 Schedule 이 상담일지 작성 주체(상담사·내담자)와 일치하는지 검증한다.
     *
     * @param schedule 대상 일정
     * @param clientId 요청 내담자 ID
     * @param consultantId 요청 상담사 ID
     */
    private void validateScheduleMatchesRecordActors(Schedule schedule, Long clientId, Long consultantId) {
        if (!schedule.getConsultantId().equals(consultantId)) {
            throw new RuntimeException("상담사 ID가 일치하지 않습니다. 예상: " + consultantId +
                    ", 실제: " + schedule.getConsultantId());
        }
        if (clientId != null && schedule.getClientId() != null
                && !schedule.getClientId().equals(clientId)) {
            throw new RuntimeException("내담자 ID가 일치하지 않습니다. 예상: " + clientId +
                    ", 실제: " + schedule.getClientId());
        }
        if (schedule.getStatus() == ScheduleStatus.CANCELLED) {
            throw new RuntimeException("취소된 일정은 상담일지를 작성할 수 없습니다.");
        }
    }
    
    @Override
    public boolean hasConsultationRecordForSchedule(Long scheduleId, Long consultantId, LocalDate sessionDate) {
        try {
            log.info("🔍 상담일지 작성 여부 확인: 스케줄 ID={}, 상담사 ID={}, 날짜={}", 
                    scheduleId, consultantId, sessionDate);
            if (scheduleId == null) {
                log.warn("⚠️ 스케줄 ID 없음 — 미작성으로 간주");
                return false;
            }
            String tenantId = TenantContextHolder.getRequiredTenantId();
            boolean hasRecord = consultationLogExistenceSsot.existsActiveForSchedule(tenantId, scheduleId);
            log.info("📝 상담일지 작성 여부(회기권+타기관 schedule id SSOT): {}", hasRecord ? "작성됨" : "미작성");
            
            return hasRecord;
            
        } catch (Exception e) {
            log.error("❌ 상담일지 작성 여부 확인 실패: {}", e.getMessage(), e);
            return false; // 오류 시 안전하게 미작성으로 간주
        }
    }
}
