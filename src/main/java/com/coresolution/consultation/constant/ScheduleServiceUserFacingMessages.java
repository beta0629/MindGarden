package com.coresolution.consultation.constant;

/**
 * {@code ScheduleService}·스케줄 API에서 사용자에게 노출하는 메시지.
 *
 * @author CoreSolution
 * @since 2026-08-25
 */
public final class ScheduleServiceUserFacingMessages {

    /** 완료(COMPLETED) 스케줄의 date/startTime/endTime 변경 거부 */
    public static final String MSG_COMPLETED_SLOT_CHANGE_DENIED =
            "완료된 스케줄은 일시를 변경할 수 없습니다.";

    /** 취소(CANCELLED) 스케줄의 date/startTime/endTime 변경 거부 */
    public static final String MSG_CANCELLED_SLOT_CHANGE_DENIED =
            "취소된 스케줄은 일시를 변경할 수 없습니다.";

    /** 과거 스케줄(날짜가 오늘 이전, 또는 당일이지만 종료 시각이 지남)의 슬롯 변경 거부 */
    public static final String MSG_PAST_SLOT_CHANGE_DENIED =
            "과거 스케줄은 일시를 변경할 수 없습니다.";

    /** 원래 시작 시각이 이미 지난 일정을 다른 시각으로 옮길 때 */
    public static final String MSG_SCHEDULE_MOVE_FROM_PAST =
            "이미 시작 시각이 지난 일정은 옮길 수 없습니다. 완료·취소 등 상태 변경으로 처리해 주세요.";

    /** 이동 후 시각이 현재(서울)보다 이전일 때 */
    public static final String MSG_SCHEDULE_MOVE_TO_PAST =
            "현재 시각 이전으로는 일정을 옮길 수 없습니다. 지금 이후의 시간을 선택해 주세요.";

    /** 생성할 시작 시각이 현재(서울)보다 이전일 때 */
    public static final String MSG_SCHEDULE_CREATE_IN_PAST =
            "현재 시각 이전에는 일정을 등록할 수 없습니다. 지금 이후의 시간을 선택해 주세요.";

    /**
     * 가예약(TENTATIVE) 경로에서 매핑에 이미 점유 일정
     * (BOOKED/TENTATIVE_PENDING_PAYMENT/CONFIRMED/COMPLETED/IN_PROGRESS)이
     * 있고 remainingSessions &lt;= 0 일 때 재등록 거부.
     */
    public static final String MSG_PROVISIONAL_ALREADY_HAS_SCHEDULE =
            "이미 등록된 가예약(또는 상담) 일정이 있어 다시 등록할 수 없습니다.";

    /** 기관연계 배정은 가예약(TENTATIVE) 경로로 저장하지 않는다. */
    public static final String MSG_INSTITUTION_LINK_NOT_PROVISIONAL =
            "기관연계 일정은 가예약으로 등록할 수 없습니다.";

    /** 같은 상담사·날짜에 이미 점유 중인 시간과 겹칠 때. */
    public static final String MSG_TIME_SLOT_ALREADY_OCCUPIED =
            "해당 시간대에 이미 스케줄이 존재합니다.";

    /** 점유 시간과 겹치거나 최소 간격(휴식)을 지키지 못할 때. */
    public static final String MSG_TIME_SLOT_CONFLICT_OR_TOO_CLOSE =
            "해당 시간대에 이미 스케줄이 존재하거나 시간이 충돌합니다.";

    /**
     * 같은 테넌트에서 연결 매칭을 찾을 수 없는 가예약 일정은 확정·점유 전환하지 않는다.
     * 결제 대기 매칭의 가예약 확정은 허용한다(회기 차감은 결제 후).
     */
    public static final String MSG_TENTATIVE_WITHOUT_MAPPING_CONFIRM_DENIED =
            "연결된 매칭을 찾을 수 없어 가예약 일정을 확정할 수 없습니다. 매칭을 확인한 뒤 다시 시도해 주세요.";

    /** 취소·휴가·완료·진행 중 등 확정할 수 없는 상태의 일정에 확정을 요청한 경우 (회기 변경 없음). */
    public static final String MSG_SCHEDULE_STATUS_NOT_CONFIRMABLE =
            "현재 상태에서는 일정을 확정할 수 없습니다. 예약됨 또는 가예약 일정만 확정할 수 있습니다.";

    /**
     * 일반 일정 수정(PUT /schedules/{id})으로 CONFIRMED 전이를 요청한 경우.
     * 확정은 예약 확정 API({@code PUT /schedules/{id}/confirm})만 허용한다.
     */
    public static final String MSG_CONFIRM_VIA_CONFIRM_ENDPOINT_ONLY =
            "일정 확정은 예약 확정 기능으로만 처리할 수 있습니다. 일반 수정으로는 확정할 수 없습니다.";

    /**
     * 상담사가 본인 일정 status-only 로 진행중·완료 외 상태(취소·예약복귀 등)를 요청한 경우.
     */
    public static final String MSG_CONSULTANT_STATUS_ONLY_IN_PROGRESS_OR_COMPLETED =
            "상담사는 일정 상태를 진행중 또는 완료로만 변경할 수 있습니다.";

    /**
     * 확정 메모 접두사. 역할 표시명은 {@link UserRole#getDisplayName()} 사용.
     *
     * @param confirmerRole 호출자 역할 (null 이면 ADMIN 표시명)
     * @return {@code [표시명 확정] } 접두사
     */
    public static String confirmNotePrefix(UserRole confirmerRole) {
        UserRole role = confirmerRole != null ? confirmerRole : UserRole.ADMIN;
        return "[" + role.getDisplayName() + " 확정] ";
    }

    /** 취소·완료된 일정을 예약·확정·진행 중으로 되돌리려 한 경우 (회기 변경 없음). */
    public static final String MSG_SCHEDULE_TERMINAL_REOCCUPY_DENIED =
            "취소되었거나 완료된 일정은 다시 예약·확정 상태로 바꿀 수 없습니다. 새 일정을 등록해 주세요.";

    /** 같은 테넌트에 없는 일정 id로 확정·당일 결제 대상을 지정한 경우. */
    public static final String MSG_SCHEDULE_NOT_FOUND = "일정을 찾을 수 없습니다.";

    /** ACTIVE 매핑에 소비 가능한 잔여 회기가 없을 때 일정 생성 거부. */
    public static final String MSG_NO_REMAINING_SESSIONS = "사용 가능한 회기가 없습니다.";

    /** 상담사·내담자 쌍에 일정 생성에 쓸 유효 매핑이 없을 때. */
    public static final String MSG_NO_VALID_MAPPING =
            "상담사와 내담자 간의 유효한 매칭이 없거나 승인되지 않았습니다.";

    /** 가예약 경로에서 ACTIVE 또는 당일카드 입금 대기 매핑이 없을 때. */
    public static final String MSG_NO_TENTATIVE_MAPPING =
            "상담사와 내담자 간 활성 또는 입금 대기 매칭이 없어 가예약을 등록할 수 없습니다.";

    /** 배정 변경(회기 정정) 사유가 비어 있을 때. */
    public static final String MSG_REASSIGN_MAPPING_REASON_REQUIRED =
            "배정 변경 사유를 입력해 주세요.";

    /** 배정 변경 대상 배정이 없거나 테넌트 범위 밖일 때. */
    public static final String MSG_REASSIGN_MAPPING_TARGET_NOT_FOUND =
            "대상 배정을 찾을 수 없습니다.";

    /** 대상 배정이 ACTIVE·잔여 1 이상·동일 상담사·내담자가 아닐 때. */
    public static final String MSG_REASSIGN_MAPPING_TARGET_INVALID =
            "대상 배정은 동일 상담사·내담자의 활성 배정이며 잔여 회기가 1 이상이어야 합니다.";

    /** 이미 같은 배정에 연결된 일정을 다시 같은 배정으로 옮길 때. */
    public static final String MSG_REASSIGN_MAPPING_SAME_TARGET =
            "이미 해당 배정에 배정된 일정입니다.";

    /** 취소된 일정은 배정 변경 불가. */
    public static final String MSG_REASSIGN_MAPPING_CANCELLED_DENIED =
            "취소된 일정은 배정 변경할 수 없습니다.";

    /** 후보 목록 — 지금 일정에 연결된 원 배정(선택 불가). */
    public static final String MSG_REASSIGN_CANDIDATE_CURRENT =
            "지금 이 일정이 연결된 배정입니다";

    /** 후보 목록 — 잔여 회기 없음(선택 불가). */
    public static final String MSG_REASSIGN_CANDIDATE_NO_REMAINING =
            "남은 회기가 없습니다";

    /** 후보 목록 — 결제대기(선택 불가). */
    public static final String MSG_REASSIGN_CANDIDATE_PENDING_PAYMENT =
            "결제 전 배정이라 고를 수 없습니다";

    /** 후보 목록 — 환불(선택 불가). */
    public static final String MSG_REASSIGN_CANDIDATE_REFUNDED =
            "환불된 배정이라 고를 수 없습니다";

    /** 후보 목록 — 일시중지(선택 불가). */
    public static final String MSG_REASSIGN_CANDIDATE_SUSPENDED =
            "일시중지된 배정이라 고를 수 없습니다";

    /** 후보 목록 — 회기 소진·사용 완료(선택 불가). */
    public static final String MSG_REASSIGN_CANDIDATE_EXHAUSTED =
            "사용이 끝난 배정입니다";

    private ScheduleServiceUserFacingMessages() {
    }
}
