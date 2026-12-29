package com.coresolution.consultation.constant;

import java.util.List;

import com.coresolution.consultation.entity.ConsultantClientMapping;

/**
 * 패키지 회기 배분 상수.
 *
 * @author CoreSolution
 * @since 2026-12-16
 */
public final class PackageSessionAllocationConstants {

    private PackageSessionAllocationConstants() {
    }

    /**
     * 상담사 몫 사용 회기로 세는 일정 상태. {@code SessionSyncServiceImpl} 의 used 정합 집합과 같다.
     */
    public static final List<ScheduleStatus> USED_SCHEDULE_STATUSES = List.of(
            ScheduleStatus.BOOKED,
            ScheduleStatus.CONFIRMED,
            ScheduleStatus.IN_PROGRESS,
            ScheduleStatus.COMPLETED);

    /** 배분이 유효한 원 매핑 상태. */
    public static final List<ConsultantClientMapping.MappingStatus> EFFECTIVE_MAPPING_STATUSES = List.of(
            ConsultantClientMapping.MappingStatus.ACTIVE,
            ConsultantClientMapping.MappingStatus.SESSIONS_EXHAUSTED);

    public static final int MIN_ASSIGNED_SESSIONS = 0;

    public static final String MSG_MAPPING_NOT_FOUND = "패키지를 찾을 수 없습니다.";
    public static final String MSG_MAPPING_NOT_ACTIVE = "회기 배분은 진행 중인 패키지에서만 할 수 있습니다.";
    public static final String MSG_ENTRIES_REQUIRED = "배분할 상담사를 한 명 이상 선택해 주세요.";
    public static final String MSG_DUPLICATE_CONSULTANT = "같은 상담사를 두 번 선택할 수 없습니다.";
    public static final String MSG_INVALID_COUNT = "상담사별 회기 수는 0 이상의 정수여야 합니다.";
    public static final String MSG_CONSULTANT_NOT_FOUND = "상담사를 찾을 수 없습니다.";
    public static final String MSG_NOT_CONSULTANT = "상담사 역할 사용자만 배분할 수 있습니다.";
    public static final String MSG_CONSULTANT_INACTIVE = "비활성 또는 삭제된 상담사에게는 회기를 배분할 수 없습니다.";
    /** %1$d 합계, %2$d 남은 회기 */
    public static final String MSG_SUM_MISMATCH_FORMAT = "배분 합계(%1$d회)가 남은 회기(%2$d회)와 같아야 합니다.";
    public static final String MSG_ALLOCATION_EXHAUSTED = "이 상담사에게 배분된 회기가 남아 있지 않습니다.";
    public static final String MSG_MONTHLY_SUBSCRIPTION_NOT_ALLOCATABLE =
            "월 정액 패키지는 회기 배분을 사용할 수 없습니다.";
    public static final String MSG_SAVED = "회기 배분을 저장했습니다.";
    public static final String MSG_CLEARED = "회기 배분을 해제했습니다.";
}
