package com.coresolution.consultation.service.impl;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.coresolution.consultation.constant.ConsultationPackageUsageType;
import com.coresolution.consultation.constant.PackageSessionAllocationConstants;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.dto.PackageSessionAllocationResponse;
import com.coresolution.consultation.dto.PackageSessionAllocationSaveRequest;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.ConsultantClientMapping.MappingStatus;
import com.coresolution.consultation.entity.PackageSessionAllocation;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.exception.EntityNotFoundException;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.repository.PackageSessionAllocationRepository;
import com.coresolution.consultation.repository.ScheduleRepository;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.core.context.TenantContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("PackageSessionAllocationServiceImpl — 저장 검증·테넌트·예약 바인딩")
class PackageSessionAllocationServiceImplTest {

    private static final LocalDate CONSULTATION_DATE = LocalDate.of(2026, 12, 20);
    private static final String TENANT = "tenant-alloc-a";
    private static final Long MAPPING_ID = 900L;
    private static final Long OWNER = 11L;
    private static final Long B = 12L;
    private static final Long C = 13L;
    private static final Long CLIENT = 50L;

    @Mock
    private PackageSessionAllocationRepository allocationRepository;
    @Mock
    private ConsultantClientMappingRepository mappingRepository;
    @Mock
    private ScheduleRepository scheduleRepository;
    @Mock
    private UserRepository userRepository;
    @InjectMocks
    private PackageSessionAllocationServiceImpl service;

    private ConsultantClientMapping mapping;
    private final List<PackageSessionAllocation> store = new ArrayList<>();

    @BeforeEach
    void setUp() {
        TenantContextHolder.setTenantId(TENANT);
        mapping = mapping(MAPPING_ID, OWNER, 30);
        when(mappingRepository.findByTenantIdAndId(TENANT, MAPPING_ID)).thenReturn(Optional.of(mapping));
        for (Long id : List.of(OWNER, B, C)) {
            when(userRepository.findByTenantIdAndId(TENANT, id)).thenReturn(Optional.of(consultant(id)));
        }
        when(allocationRepository.findByTenantIdAndMappingIdOrderByIdAsc(TENANT, MAPPING_ID)).thenReturn(store);
        when(allocationRepository.findByTenantIdAndMappingIdAndIsDeletedFalseOrderByIdAsc(TENANT, MAPPING_ID))
                .thenAnswer(inv -> store.stream().filter(r -> !Boolean.TRUE.equals(r.getIsDeleted())).toList());
        when(allocationRepository.save(any(PackageSessionAllocation.class))).thenAnswer(inv -> {
            PackageSessionAllocation row = inv.getArgument(0);
            if (!store.contains(row)) {
                store.add(row);
            }
            return row;
        });
        when(scheduleRepository.countAllocationUsedSchedules(anyString(), anyLong(), anyLong(), any(), any()))
                .thenReturn(0L);
    }

    @AfterEach
    void tearDown() {
        TenantContextHolder.clear();
    }

    private static User consultant(Long id) {
        User u = new User();
        u.setId(id);
        u.setRole(UserRole.CONSULTANT);
        u.setName("상담사" + id);
        return u;
    }

    private static ConsultantClientMapping mapping(Long id, Long ownerId, int remaining) {
        User owner = consultant(ownerId);
        User client = new User();
        client.setId(CLIENT);
        ConsultantClientMapping m = new ConsultantClientMapping();
        m.setId(id);
        m.setConsultant(owner);
        m.setClient(client);
        m.setStatus(MappingStatus.ACTIVE);
        m.setTotalSessions(remaining);
        m.setUsedSessions(0);
        m.setRemainingSessions(remaining);
        m.setPackageName("사회적의사소통 30회기");
        return m;
    }

    private static PackageSessionAllocationSaveRequest request(Object... pairs) {
        List<PackageSessionAllocationSaveRequest.Entry> entries = new ArrayList<>();
        for (int i = 0; i < pairs.length; i += 2) {
            entries.add(new PackageSessionAllocationSaveRequest.Entry((Long) pairs[i], (Integer) pairs[i + 1]));
        }
        return new PackageSessionAllocationSaveRequest(entries);
    }

    @Test
    @DisplayName("배분 전 조회: 원 상담사 1명에 남은 회기 전부 미리 채움")
    void get_unallocated_prefillsOwner() {
        PackageSessionAllocationResponse res = service.getAllocations(MAPPING_ID);
        assertThat(res.isAllocated()).isFalse();
        assertThat(res.getAllocations()).hasSize(1);
        assertThat(res.getAllocations().get(0).getConsultantId()).isEqualTo(OWNER);
        assertThat(res.getAllocations().get(0).getAssignedSessions()).isEqualTo(30);
    }

    @Test
    @DisplayName("월 정액 패키지는 회기 배분 저장을 거절한다")
    void save_monthlySubscription_rejected() {
        mapping.setUsageType(ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION);
        assertThatThrownBy(() -> service.saveAllocations(MAPPING_ID, request(OWNER, 20, B, 10)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(PackageSessionAllocationConstants.MSG_MONTHLY_SUBSCRIPTION_NOT_ALLOCATABLE);
        verify(allocationRepository, never()).save(any());
    }

    @Test
    @DisplayName("불균등 20/10 저장")
    void save_uneven_20_10() {
        PackageSessionAllocationResponse res = service.saveAllocations(MAPPING_ID, request(OWNER, 20, B, 10));
        assertThat(res.isAllocated()).isTrue();
        assertThat(res.getAllocations()).extracting("consultantId").containsExactly(OWNER, B);
        assertThat(res.getAllocations()).extracting("assignedSessions").containsExactly(20, 10);
        assertThat(store).allSatisfy(r -> assertThat(r.getTenantId()).isEqualTo(TENANT));
    }

    @Test
    @DisplayName("불균등 15/10/5 저장 + 원 매핑 행 미변경")
    void save_uneven_15_10_5() {
        service.saveAllocations(MAPPING_ID, request(OWNER, 15, B, 10, C, 5));
        assertThat(store).extracting("assignedSessions").containsExactly(15, 10, 5);
        assertThat(mapping.getRemainingSessions()).isEqualTo(30);
        verify(mappingRepository, never()).save(any());
    }

    @Test
    @DisplayName("합계 != 남은 회기 → 400(IllegalArgument) 명확한 메시지, 저장 없음")
    void save_sumMismatch_rejected() {
        assertThatThrownBy(() -> service.saveAllocations(MAPPING_ID, request(OWNER, 20, B, 9)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(String.format(PackageSessionAllocationConstants.MSG_SUM_MISMATCH_FORMAT, 29, 30));
        verify(allocationRepository, never()).save(any());
    }

    @Test
    @DisplayName("음수·중복 상담사 거부")
    void save_invalidEntries_rejected() {
        assertThatThrownBy(() -> service.saveAllocations(MAPPING_ID, request(OWNER, 31, B, -1)))
                .hasMessage(PackageSessionAllocationConstants.MSG_INVALID_COUNT);
        assertThatThrownBy(() -> service.saveAllocations(MAPPING_ID, request(B, 15, B, 15)))
                .hasMessage(PackageSessionAllocationConstants.MSG_DUPLICATE_CONSULTANT);
    }

    @Test
    @DisplayName("원 상담사를 빼고 저장하면 원 상담사 0회 행을 자동 추가")
    void save_ownerOmitted_addsZeroRow() {
        service.saveAllocations(MAPPING_ID, request(B, 30));
        assertThat(store).extracting("consultantId").containsExactly(B, OWNER);
        assertThat(store).extracting("assignedSessions").containsExactly(30, 0);
    }

    @Test
    @DisplayName("다른 테넌트 매핑 → 찾을 수 없음, 저장 없음")
    void otherTenant_blocked() {
        TenantContextHolder.setTenantId("tenant-other");
        when(mappingRepository.findByTenantIdAndId("tenant-other", MAPPING_ID)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.saveAllocations(MAPPING_ID, request(OWNER, 30)))
                .isInstanceOf(EntityNotFoundException.class)
                .hasMessage(PackageSessionAllocationConstants.MSG_MAPPING_NOT_FOUND);
        assertThatThrownBy(() -> service.getAllocations(MAPPING_ID))
                .isInstanceOf(EntityNotFoundException.class)
                .hasMessage(PackageSessionAllocationConstants.MSG_MAPPING_NOT_FOUND);
        verify(allocationRepository, never()).save(any());
    }

    @Test
    @DisplayName("다른 테넌트 상담사 → 찾을 수 없음")
    void otherTenantConsultant_blocked() {
        when(userRepository.findByTenantIdAndId(TENANT, 777L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.saveAllocations(MAPPING_ID, request(OWNER, 20, 777L, 10)))
                .hasMessage(PackageSessionAllocationConstants.MSG_CONSULTANT_NOT_FOUND);
    }

    private void stubUser(Long id, UserRole role, Boolean counselingEnabled, Boolean active, Boolean deleted) {
        User u = consultant(id);
        u.setRole(role);
        u.setCounselingEnabled(counselingEnabled);
        u.setIsActive(active);
        u.setIsDeleted(deleted);
        when(userRepository.findByTenantIdAndId(TENANT, id)).thenReturn(Optional.of(u));
    }

    @Test
    @DisplayName("상담 겸직 ADMIN(counselingEnabled=true)에게 배분 허용")
    void save_adminCounseling_allowed() {
        stubUser(901L, UserRole.ADMIN, Boolean.TRUE, Boolean.TRUE, Boolean.FALSE);
        PackageSessionAllocationResponse res = service.saveAllocations(MAPPING_ID, request(OWNER, 0, 901L, 30));
        assertThat(res.isAllocated()).isTrue();
        assertThat(store).extracting("consultantId").containsExactly(OWNER, 901L);
        assertThat(store).extracting("assignedSessions").containsExactly(0, 30);
    }

    @Test
    @DisplayName("상담 겸직 아닌 ADMIN·CLIENT·STAFF에게 배분 거부, 저장 없음")
    void save_nonProvider_rejected() {
        stubUser(902L, UserRole.ADMIN, Boolean.FALSE, Boolean.TRUE, Boolean.FALSE);
        stubUser(903L, UserRole.CLIENT, Boolean.FALSE, Boolean.TRUE, Boolean.FALSE);
        stubUser(904L, UserRole.STAFF, Boolean.FALSE, Boolean.TRUE, Boolean.FALSE);
        for (Long id : List.of(902L, 903L, 904L)) {
            assertThatThrownBy(() -> service.saveAllocations(MAPPING_ID, request(OWNER, 20, id, 10)))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage(PackageSessionAllocationConstants.MSG_NOT_CONSULTANT);
        }
        verify(allocationRepository, never()).save(any());
    }

    @Test
    @DisplayName("비활성·삭제 상담사에게 배분 거부, 저장 없음")
    void save_inactiveOrDeleted_rejected() {
        stubUser(905L, UserRole.CONSULTANT, Boolean.FALSE, Boolean.FALSE, Boolean.FALSE);
        stubUser(906L, UserRole.CONSULTANT, Boolean.FALSE, Boolean.TRUE, Boolean.TRUE);
        for (Long id : List.of(905L, 906L)) {
            assertThatThrownBy(() -> service.saveAllocations(MAPPING_ID, request(OWNER, 20, id, 10)))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage(PackageSessionAllocationConstants.MSG_CONSULTANT_INACTIVE);
        }
        verify(allocationRepository, never()).save(any());
    }

    @Test
    @DisplayName("비활성 원 상담사를 0회로 비우고 다른 상담사에게 전부 배분은 허용")
    void save_inactiveOwnerZero_allowed() {
        stubUser(OWNER, UserRole.CONSULTANT, Boolean.FALSE, Boolean.FALSE, Boolean.FALSE);
        service.saveAllocations(MAPPING_ID, request(OWNER, 0, B, 30));
        assertThat(store).extracting("assignedSessions").containsExactly(0, 30);
    }

    @Test
    @DisplayName("카드 요약: 배분 저장된 진행 중 패키지만 테넌트 범위로 반환")
    void summaries_onlyAllocatedMappings() {
        service.saveAllocations(MAPPING_ID, request(OWNER, 14, B, 16));
        long id = 1L;
        for (PackageSessionAllocation row : store) {
            row.setId(id++);
        }
        when(allocationRepository.findActiveForTenant(eq(TENANT), any())).thenReturn(new ArrayList<>(store));
        when(mappingRepository.findByTenantIdAndIdInAndIsDeletedFalse(eq(TENANT), any())).thenReturn(List.of(mapping));
        when(userRepository.findByTenantIdAndIdIn(eq(TENANT), any())).thenReturn(List.of(consultant(OWNER), consultant(B)));
        List<Object[]> used = new ArrayList<>();
        used.add(new Object[] {2L, 1L});
        when(allocationRepository.countUsedPerActiveAllocation(eq(TENANT), any())).thenReturn(used);
        List<PackageSessionAllocationResponse> res = service.getActiveAllocationSummaries();
        assertThat(res).hasSize(1);
        assertThat(res.get(0).getMappingId()).isEqualTo(MAPPING_ID);
        assertThat(res.get(0).getAllocations()).extracting("assignedSessions").containsExactly(14, 16);
        assertThat(res.get(0).getAllocations()).extracting("usedSessions").containsExactly(0, 1);
        assertThat(res.get(0).getAllocations()).extracting("remainingSessions").containsExactly(14, 15);
        assertThat(res.get(0).getAllocations()).extracting("consultantName").containsExactly("상담사" + OWNER, "상담사" + B);
    }

    @Test
    @DisplayName("카드 요약: 배분 없으면 빈 목록")
    void summaries_empty() {
        when(allocationRepository.findActiveForTenant(eq(TENANT), any())).thenReturn(List.of());
        assertThat(service.getActiveAllocationSummaries()).isEmpty();
    }

    @Test
    @DisplayName("예약 바인딩: 배분 없음 → empty (기존 경로)")
    void resolve_noAllocation_empty() {
        when(allocationRepository.findActiveForConsultantAndClient(eq(TENANT), eq(B), eq(CLIENT), any()))
                .thenReturn(List.of());
        assertThat(service.resolveBookingMappingId(TENANT, B, CLIENT, CONSULTATION_DATE)).isEmpty();
    }

    @Test
    @DisplayName("예약 바인딩: 상담사 몫 남음 → 원 패키지 매핑 ID, 사용 회기는 그 상담사 일정만")
    void resolve_shareRemaining_bindsOriginal() {
        PackageSessionAllocation row = PackageSessionAllocation.builder().tenantId(TENANT).mappingId(MAPPING_ID)
                .consultantId(B).assignedSessions(10).updatedAt(LocalDateTime.now()).isDeleted(false).build();
        when(allocationRepository.findActiveForConsultantAndClient(eq(TENANT), eq(B), eq(CLIENT), any()))
                .thenReturn(List.of(row));
        when(scheduleRepository.countAllocationUsedSchedules(eq(TENANT), eq(MAPPING_ID), eq(B), any(), any()))
                .thenReturn(9L);
        assertThat(service.resolveBookingMappingId(TENANT, B, CLIENT, CONSULTATION_DATE)).contains(MAPPING_ID);
        ArgumentCaptor<Long> consultantCaptor = ArgumentCaptor.forClass(Long.class);
        verify(scheduleRepository, atLeastOnce()).countAllocationUsedSchedules(
                eq(TENANT), eq(MAPPING_ID), consultantCaptor.capture(), any(), any());
        assertThat(consultantCaptor.getAllValues()).containsOnly(B);
    }

    @Test
    @DisplayName("예약 바인딩: 상담사 몫 소진 → 4xx(IllegalState)")
    void resolve_shareExhausted_blocked() {
        PackageSessionAllocation row = PackageSessionAllocation.builder().tenantId(TENANT).mappingId(MAPPING_ID)
                .consultantId(B).assignedSessions(10).updatedAt(LocalDateTime.now()).isDeleted(false).build();
        when(allocationRepository.findActiveForConsultantAndClient(eq(TENANT), eq(B), eq(CLIENT), any()))
                .thenReturn(List.of(row));
        when(scheduleRepository.countAllocationUsedSchedules(eq(TENANT), eq(MAPPING_ID), eq(B), any(), any()))
                .thenReturn(10L);
        when(mappingRepository.findActiveOrExhaustedListByTenantIdAndConsultantIdAndClientId(TENANT, B, CLIENT))
                .thenReturn(List.of());
        assertThatThrownBy(() -> service.resolveBookingMappingId(TENANT, B, CLIENT, CONSULTATION_DATE))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage(PackageSessionAllocationConstants.MSG_ALLOCATION_EXHAUSTED);
    }

    @Test
    @DisplayName("예약 바인딩: 월 정액 배분 행은 무시하고 본인 회기권으로 fallback")
    void resolve_ignoresMonthlyAllocationRows() {
        ConsultantClientMapping monthly = mapping(902L, OWNER, 4);
        monthly.setUsageType(ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION);
        PackageSessionAllocation monthlyRow = PackageSessionAllocation.builder().tenantId(TENANT).mappingId(902L)
                .consultantId(B).assignedSessions(4).updatedAt(LocalDateTime.now()).isDeleted(false).build();
        ConsultantClientMapping sessionPass = mapping(903L, B, 10);
        when(allocationRepository.findActiveForConsultantAndClient(eq(TENANT), eq(B), eq(CLIENT), any()))
                .thenReturn(List.of(monthlyRow));
        when(mappingRepository.findByTenantIdAndId(TENANT, 902L)).thenReturn(Optional.of(monthly));
        when(mappingRepository.findActiveOrExhaustedListByTenantIdAndConsultantIdAndClientId(TENANT, B, CLIENT))
                .thenReturn(List.of(sessionPass));
        when(allocationRepository.existsByTenantIdAndMappingIdAndIsDeletedFalse(TENANT, 903L)).thenReturn(false);
        assertThat(service.resolveBookingMappingId(TENANT, B, CLIENT, CONSULTATION_DATE)).contains(903L);
    }

    @Test
    @DisplayName("예약 바인딩: 원 상담사 몫 0이어도 배분 안 된 본인 다른 패키지는 그 매핑으로 명시 바인딩")
    void resolve_ownerShareZero_fallsBackToOwnUnallocatedPackage() {
        PackageSessionAllocation row = PackageSessionAllocation.builder().tenantId(TENANT).mappingId(MAPPING_ID)
                .consultantId(OWNER).assignedSessions(0).updatedAt(LocalDateTime.now()).isDeleted(false).build();
        ConsultantClientMapping other = mapping(901L, OWNER, 5);
        when(allocationRepository.findActiveForConsultantAndClient(eq(TENANT), eq(OWNER), eq(CLIENT), any()))
                .thenReturn(List.of(row));
        when(mappingRepository.findActiveOrExhaustedListByTenantIdAndConsultantIdAndClientId(TENANT, OWNER, CLIENT))
                .thenReturn(List.of(mapping, other));
        when(allocationRepository.existsByTenantIdAndMappingIdAndIsDeletedFalse(TENANT, MAPPING_ID)).thenReturn(true);
        when(allocationRepository.existsByTenantIdAndMappingIdAndIsDeletedFalse(TENANT, 901L)).thenReturn(false);
        assertThat(service.resolveBookingMappingId(TENANT, OWNER, CLIENT, CONSULTATION_DATE)).contains(901L);
    }
}
