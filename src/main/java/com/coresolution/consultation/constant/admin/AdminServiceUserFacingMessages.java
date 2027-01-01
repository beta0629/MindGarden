package com.coresolution.consultation.constant.admin;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * {@code AdminService}에서 사용자에게 노출될 수 있는 메시지·표시명 문자열.
 *
 * @author CoreSolution
 * @since 2026-04-21
 */
public final class AdminServiceUserFacingMessages {

    public static final String MSG_EMAIL_REQUIRED = "이메일은 필수입니다.";

    /** 관리자 전문가 등록 시 role 값이 상담사·놀이·언어 외인 경우 (레거시 API) */
    public static final String MSG_INVALID_PROFESSIONAL_REGISTRATION_ROLE =
            "등록 가능한 역할은 상담사(CONSULTANT), 놀이치료(PLAY_THERAPIST), 언어치료(SPEECH_THERAPIST)만 허용됩니다.";

    /** professionalTypeCode 가 테넌트 PROFESSIONAL_PROVIDER_TYPE 에 없거나 비활성인 경우 */
    public static final String MSG_INVALID_PROFESSIONAL_PROVIDER_TYPE_CODE =
            "유효한 전문가 유형(professionalTypeCode)이 아닙니다. 테넌트 공통코드 PROFESSIONAL_PROVIDER_TYPE의 활성 행만 선택할 수 있습니다.";

    /** 상담 겸직 플래그를 ADMIN이 아닌 사용자에 설정하려 한 경우 */
    public static final String MSG_COUNSELING_ENABLED_ADMIN_ONLY =
            "상담 겸직 설정은 관리자(ADMIN) 계정에만 적용할 수 있습니다.";

    public static final String MSG_TENANT_INFO_MISSING = "테넌트 정보가 없습니다. 관리자에게 문의하세요.";

    /** 이메일 로컬 파트가 비었을 때 상담사 등록 시 사용하는 기본 표시명. */
    public static final String DEFAULT_CONSULTANT_DISPLAY_NAME = "상담사";

    public static final String MSG_TENANT_REQUIRED_CONSULTATION_INCOME_FMT =
            "테넌트는 필수입니다. tenantId 없이 상담료 수입 거래를 생성할 수 없습니다. MappingID=%d";

    /** 추가 회기 INCOME — 금액이 없어 입금 확인을 롤백할 때. */
    public static final String MSG_ADDITIONAL_INCOME_AMOUNT_MISSING_FMT =
            "유효한 추가 결제 금액이 없습니다: MappingID=%d";

    /** 추가 회기 INCOME — 중복 조회가 실패해 입금 확인을 롤백할 때. */
    public static final String MSG_ADDITIONAL_INCOME_DUP_CHECK_FAILED_FMT =
            "추가 회기 중복 거래 확인 중 오류: MappingID=%d";

    /** 추가 회기 INCOME — 생성 응답이 없어 입금 확인을 롤백할 때. */
    public static final String MSG_ADDITIONAL_INCOME_CREATE_RESPONSE_MISSING_FMT =
            "추가 회기 INCOME createTransaction 응답 없음: MappingID=%d";

    /** 추가 회기 INCOME — 생성 행 재조회가 실패해 입금 확인을 롤백할 때. */
    public static final String MSG_ADDITIONAL_INCOME_RELOAD_FAILED_FMT =
            "추가 회기 INCOME 재조회 실패: MappingID=%d, txId=%s";

    public static final String MSG_TENANT_REQUIRED_MAPPING_ID_FMT =
            "테넌트는 필수입니다. MappingID=%d";

    public static final String MSG_TENANT_REQUIRED_ERP_MAPPING_SYNC_FMT =
            "테넌트는 필수입니다. ERP 배정 정보 동기화를 수행할 수 없습니다. MappingID=%d";

    public static final String MSG_REQUEST_BODY_MISSING = "요청 본문이 없습니다.";

    public static final String MSG_USER_NOT_CONSULTANT = "해당 사용자는 상담사가 아닙니다.";

    public static final String MSG_USER_NOT_CLIENT = "해당 사용자는 내담자가 아닙니다.";

    public static final String MSG_REQUESTER_NOT_FOUND_FMT = "요청자를 찾을 수 없습니다: %d";

    public static final String MSG_SESSION_STATS_QUERY_FAILED = "회기관리 통계 조회에 실패했습니다.";

    public static final String MSG_SESSION_LIST_QUERY_FAILED = "회기관리 목록 조회에 실패했습니다.";

    public static final String MSG_INTEGRATED_CLIENT_DATA_QUERY_FAILED_FMT =
            "통합 내담자 데이터 조회에 실패했습니다: %s";

    public static final String MSG_ERP_REFUND_SEND_FAILED_FMT = "ERP 환불 데이터 전송 실패: %s";

    public static final String MSG_SCHEDULE_STATS_QUERY_FAILED_FMT =
            "스케줄 통계 조회 중 오류가 발생했습니다: %s";

    public static final String MSG_USER_ROLE_CHANGE_FAILED_FMT = "사용자 역할 변경에 실패했습니다: %s";

    public static final String MSG_CANNOT_DELETE_NON_CONSULTANT = "상담사가 아닌 사용자는 삭제할 수 없습니다.";

    public static final String MSG_CONSULTANT_ACTIVE_MAPPINGS_TRANSFER_FMT =
            "상담사에게 %d 개의 활성 배정이 있습니다. 먼저 다른 상담사로 이전 처리해주세요.";

    public static final String MSG_CONSULTANT_FUTURE_SCHEDULES_TRANSFER_FMT =
            "상담사에게 %d 개의 예정된 스케줄이 있습니다. 먼저 다른 상담사로 이전 처리해주세요.";

    // --- 어드민 삭제 가드 (AdminDeleteBlockedException) 사유 코드 ---
    // 운영 대시보드·프론트엔드가 본 코드로 분기·국제화를 결정한다. 코드 추가 시 본 목록에도 등록할 것.

    /** 내담자: 결제 대기(PENDING_PAYMENT) 매칭이 존재해 삭제 차단. */
    public static final String DELETE_BLOCKED_CODE_PENDING_PAYMENT_MAPPING = "PENDING_PAYMENT_MAPPING";

    /** 내담자: 잔여 회기(remainingSessions > 0) 가 있어 삭제 차단. */
    public static final String DELETE_BLOCKED_CODE_REMAINING_SESSIONS = "REMAINING_SESSIONS";

    /** 내담자: 예정 스케줄(BOOKED/CONFIRMED) 이 존재해 삭제 차단. */
    public static final String DELETE_BLOCKED_CODE_FUTURE_SCHEDULES = "FUTURE_SCHEDULES";

    /** 상담사: 활성 매칭이 존재해 이관 없이 삭제 차단. */
    public static final String DELETE_BLOCKED_CODE_CONSULTANT_ACTIVE_MAPPINGS = "CONSULTANT_ACTIVE_MAPPINGS";

    /** 상담사: 예정 스케줄이 존재해 이관 없이 삭제 차단. */
    public static final String DELETE_BLOCKED_CODE_CONSULTANT_FUTURE_SCHEDULES = "CONSULTANT_FUTURE_SCHEDULES";

    /** 내담자: 이미 DELETED_BY_ADMIN(삭제 대기) 상태. */
    public static final String DELETE_BLOCKED_CODE_ALREADY_DELETED_BY_ADMIN = "ALREADY_DELETED_BY_ADMIN";

    /** 내담자: 현재 lifecycle 상태에서 ACTIVE 브릿지 전이 불가. */
    public static final String DELETE_BLOCKED_CODE_LIFECYCLE_TRANSITION_NOT_ALLOWED =
            "LIFECYCLE_TRANSITION_NOT_ALLOWED";

    public static final String MSG_DELETE_TARGET_NOT_CONSULTANT = "삭제 대상이 상담사가 아닙니다.";

    public static final String MSG_TRANSFER_TARGET_NOT_CONSULTANT = "이전 대상이 상담사가 아닙니다.";

    public static final String MSG_TRANSFER_TARGET_CONSULTANT_INACTIVE = "이전 대상 상담사가 비활성 상태입니다.";

    public static final String MSG_NOT_CONSULTANT_USER = "상담사가 아닌 사용자입니다.";

    public static final String MSG_CANNOT_DELETE_NON_CLIENT = "내담자가 아닌 사용자는 삭제할 수 없습니다.";

    public static final String MSG_CLIENT_ACTIVE_MAPPINGS_REMAINING_SESSIONS_FMT =
            "내담자에게 %d 개의 활성 배정에서 총 %d 회기가 남아있습니다. "
                    + "회기 소진 또는 환불 처리 후 삭제해주세요.";

    public static final String MSG_CLIENT_PENDING_PAYMENT_MAPPINGS_FMT =
            "내담자에게 %d 개의 결제 대기 중인 배정이 있습니다. 결제 처리 완료 후 삭제해주세요.";

    public static final String MSG_CLIENT_ALREADY_DELETED_BY_ADMIN =
            "이미 삭제 대기(어드민 강제 종료) 상태입니다.";

    public static final String MSG_CLIENT_DELETE_LIFECYCLE_BLOCKED_FMT =
            "현재 lifecycle 상태(%s)에서는 삭제할 수 없습니다.";

    public static final String MSG_CLIENT_FUTURE_SCHEDULES_FMT =
            "내담자에게 %d 개의 예정된 스케줄이 있습니다. "
                    + "회기 소진, 환불 처리, 또는 스케줄 완료 후 다시 시도해주세요.";

    public static final String MSG_NOT_CLIENT_USER = "내담자가 아닌 사용자입니다.";

    public static final String MSG_MAPPING_ALREADY_TERMINATED = "이미 종료된 배정입니다.";

    /** 부분·전액 환불 재요청 — 결제 상태가 이미 REFUNDED */
    public static final String MSG_MAPPING_ALREADY_REFUNDED = "이미 환불이 완료된 배정입니다.";

    /** 일괄 결제 확인·취소 — mappingIds 누락·빈 목록 */
    public static final String MSG_BULK_MAPPING_IDS_REQUIRED = "처리할 배정을 하나 이상 선택해 주세요.";

    /** 일괄 결제 확인·취소 — 숫자가 아닌·0 이하·범위를 넘는 id */
    public static final String MSG_BULK_MAPPING_IDS_INVALID = "배정 ID 형식이 올바르지 않습니다.";

    /** 일괄 결제 확인·취소 — 한 번에 처리할 수 있는 개수 초과 (인자: 최대 개수) */
    public static final String MSG_BULK_MAPPING_IDS_TOO_MANY_FMT = "한 번에 최대 %d건까지 처리할 수 있습니다.";

    /** 일괄 결제 취소 — 쇼핑 주문(PG) 결제 매칭은 주문 환불 화면에서만 */
    public static final String MSG_BULK_CANCEL_SHOP_ORDER_REFUND_REQUIRED =
            "쇼핑 주문으로 결제된 배정이 포함되어 있습니다. 주문 환불에서 처리해 주세요.";

    /** 일괄 결제 확인 — 결제 대기가 아닌 매칭 포함 */
    public static final String MSG_BULK_CONFIRM_NOT_PENDING_PAYMENT = "결제 대기 상태가 아닌 배정이 포함되어 있습니다.";

    /** 일괄 결제 확인 — 결제 수단 누락 */
    public static final String MSG_BULK_CONFIRM_PAYMENT_METHOD_REQUIRED = "결제 수단을 선택해 주세요.";

    /** 일괄 결제 확인 — 금액 누락·형식 오류·0 이하 */
    public static final String MSG_BULK_CONFIRM_AMOUNT_INVALID = "결제 금액을 올바르게 입력해 주세요.";

    /** 일괄 결제 확인(2건 이상) — 금액이 선택한 매칭 패키지 금액 합계와 다르거나 패키지 금액이 없는 매칭 포함 */
    public static final String MSG_BULK_CONFIRM_AMOUNT_MISMATCH =
            "여러 배정을 함께 확인할 때는 결제 금액이 선택한 배정 패키지 금액 합계와 같아야 합니다.";

    /** 일괄 처리 — 일부 매칭만 처리됨(처리된 매칭은 반영 유지, 실패 매칭은 롤백) */
    public static final String MSG_BULK_MAPPING_PARTIAL_FAILURE =
            "일부 배정을 처리하지 못했습니다. 처리된 배정은 반영되었으니 배정별 결과를 확인해 주세요.";

    /** 일괄 처리 — 이번 요청으로 처리된 매칭이 없음(모든 매칭 실패, 변경 없음) */
    public static final String MSG_BULK_MAPPING_ALL_FAILED =
            "선택한 배정을 처리하지 못했습니다. 변경된 내용은 없으니 배정별 결과를 확인해 주세요.";

    /** 일괄 처리 매칭별 결과 — 원인을 안내할 수 없는 처리 실패(그 매칭 변경은 롤백) */
    public static final String MSG_BULK_MAPPING_ITEM_FAILED =
            "이 배정은 처리하지 못해 변경 없이 그대로 두었습니다. 잠시 후 다시 시도해 주세요.";

    /** 환불 전표 기록 실패 — 기관 세율 공통코드 미설정 (매칭 변경 롤백). */
    public static final String MSG_REFUND_LEDGER_TAX_RATE_NOT_CONFIGURED =
            "환불 전표를 만들 수 없어 처리를 취소했습니다. 기관 세율 공통코드(SALARY_TAX_RATE)를 설정한 뒤 다시 시도해 주세요.";

    /** 환불 전표 기록 실패 — 그 밖의 원인 (매칭 변경 롤백). */
    public static final String MSG_REFUND_LEDGER_NOT_RECORDED =
            "환불 전표를 기록하지 못해 처리를 취소했습니다. 잠시 후 다시 시도해 주세요.";

    /** 입금 확인 수입 전표 또는 매칭 패키지 ERP 동기화 실패 — 매칭 변경 없음(롤백). */
    public static final String MSG_MAPPING_ERP_SYNC_FAILED =
            "재무(ERP) 거래를 기록하지 못해 처리를 취소했습니다. 배정은 바뀌지 않았습니다. 잠시 후 다시 시도해 주세요.";

    /** 입금 확인된 쇼핑·타기관 연계·추가 패키지 매칭의 금액·회기 변경 — ERP 동기화 경로 없음. */
    public static final String MSG_MAPPING_ERP_SYNC_UNSUPPORTED =
            "입금 확인된 이 배정은 여기서 금액·회기를 바꾸면 재무(ERP) 거래와 맞출 수 없어 처리하지 않았습니다. 환불 또는 추가 패키지로 처리해 주세요.";

    /**
     * 옵션 B v2.0 멱등성 가드 (Q6 Carbon Copy, 2026-05-28).
     *
     * <p>{@code AdminServiceImpl.checkoutSameDayCard} 진입 시 매칭 status 가
     * {@code PENDING_PAYMENT} 가 아니거나 클라이언트 요청 ID 가 5분 이내 재사용된 경우
     * 사용자에게 노출되는 토스트/응답 메시지.</p>
     */
    public static final String MSG_MAPPING_ALREADY_PROCESSED =
            "이미 처리 중입니다. 새 배정 카드로 확인하세요.";

    /**
     * 원샷 결제+활성화 — 공통코드 PAYMENT_METHOD 에 없는 결제 방식.
     */
    public static final String MSG_PAYMENT_METHOD_NOT_ALLOWED =
            "등록되지 않은 결제 방식입니다. 결제 방식을 다시 선택해 주세요.";

    public static final String MSG_REFUND_SESSIONS_AT_LEAST_ONE = "환불 회기수는 1 이상이어야 합니다.";

    /**
     * 회기권 부분 환불 미리보기를 월 정액 매핑에 호출했을 때.
     * 월 정액은 {@code GET /api/v1/admin/mappings/monthly-subscription/{id}/refund-preview} 를 쓴다.
     */
    public static final String MSG_PARTIAL_REFUND_PREVIEW_NOT_SESSION_PASS =
            "회기권 패키지만 이 미리보기로 환불 금액을 확인할 수 있습니다. "
                    + "월 정액은 월 정액 환불 미리보기를 사용해 주세요.";

    public static final String MSG_REFUND_AMOUNT_CALCULATION_IMPOSSIBLE =
            "환불 금액을 계산할 수 없습니다. 패키지 가격 정보가 없습니다.";

    /** 결제액 전액이 이미 환불됨 (인자: 결제액, 기환불액) */
    public static final String MSG_REFUND_AMOUNT_EXHAUSTED_FMT =
            "환불 가능 금액이 없습니다. 결제액 %,d원 중 %,d원이 이미 환불되었습니다.";

    public static final String MSG_TRANSFER_CONSULTANT_ACTIVE_MAPPING_ONLY =
            "활성 상태의 배정만 상담사를 변경할 수 있습니다.";

    public static final String MSG_REFUND_SESSIONS_EXCEED_REMAINING_FMT =
            "환불 요청 회기수(%d)가 남은 회기수(%d)보다 많습니다.";

    public static final String MSG_COOLING_OFF_PERIOD_EXCEEDED_FMT =
            "청약 철회 기간이 초과되었습니다. 결제일로부터 %d일이 경과했습니다. (15일 이내만 환불 가능)";

    public static final String MSG_SYNTHETIC_EMAIL_ALLOCATION_FAILED =
            "합성 이메일을 할당하지 못했습니다. 관리자에게 문의하세요.";

    public static final String MSG_CLIENT_USER_SAVE_FAILED_NO_USER_ID =
            "내담자 사용자 저장에 실패했습니다. users.id가 없습니다.";

    public static final String MSG_CLIENT_SAVE_TENANT_ID_EMPTY = "내담자 저장 tenantId가 비어 있습니다.";

    public static final String MSG_USERS_TENANT_ID_EMPTY_CLIENT_SAVE_ABORT =
            "users.tenant_id가 비어 있어 clients 저장을 중단합니다.";

    public static final String MSG_MAPPING_NOT_FOUND_WITH_ID_FMT = "배정을 찾을 수 없습니다: %d";

    public static final String MSG_MAPPING_NOT_FOUND = "배정을 찾을 수 없습니다.";

    public static final String MSG_CONSULTANT_NOT_FOUND = "상담사를 찾을 수 없습니다.";

    public static final String MSG_CONSULTANT_NOT_FOUND_WITH_ID_FMT = "상담사를 찾을 수 없습니다: %d";

    public static final String MSG_CONSULTANT_TO_DELETE_NOT_FOUND = "삭제할 상담사를 찾을 수 없습니다.";

    public static final String MSG_TRANSFER_TARGET_CONSULTANT_NOT_FOUND = "이전 대상 상담사를 찾을 수 없습니다.";

    public static final String MSG_CLIENT_NOT_FOUND = "내담자를 찾을 수 없습니다.";

    public static final String MSG_EXISTING_MAPPING_NOT_FOUND = "기존 배정을 찾을 수 없습니다.";

    public static final String MSG_NEW_CONSULTANT_NOT_FOUND = "새 상담사를 찾을 수 없습니다.";

    /**
     * 동일 매핑 in-place 상담사 변경 시, 대상 상담사·내담자 쌍에 이미 ACTIVE 매칭이 있는 경우.
     */
    public static final String MSG_MAPPING_CONSULTANT_TARGET_CONFLICT =
            "선택한 상담사와 해당 내담자의 활성 배정이 이미 있습니다. 다른 상담사를 선택해 주세요.";

    /** EntityNotFoundException 등에서 사용하는 엔티티 유형 표시명(상담사) */
    public static final String ENTITY_LABEL_CONSULTANT = "상담사";

    /** EntityNotFoundException 등에서 사용하는 엔티티 유형 표시명(내담자) */
    public static final String ENTITY_LABEL_CLIENT = "내담자";

    /** 스태프 등록 시 이름 미입력·이메일 로컬 파트 비어 있을 때 기본 표시명 */
    public static final String DEFAULT_STAFF_DISPLAY_NAME = "사무원";

    /** 스태프 강제 종료 — 대상 사용자 없음. */
    public static final String MSG_STAFF_NOT_FOUND = "스태프를 찾을 수 없습니다.";

    /** 스태프 강제 종료 — 대상 사용자가 STAFF/ADMIN 이 아님. */
    public static final String MSG_CANNOT_DELETE_NON_STAFF = "스태프(사무원) 또는 관리자만 삭제할 수 있습니다.";

    /** 스태프 강제 종료 — 자기 자신 삭제 차단. */
    public static final String MSG_CANNOT_DELETE_SELF = "자기 자신은 삭제할 수 없습니다.";

    /** 스태프 강제 종료 — 테넌트 내 마지막 활성 관리자(ADMIN) 삭제 차단. */
    public static final String MSG_CANNOT_DELETE_LAST_ADMIN =
            "테넌트의 마지막 활성 관리자(ADMIN)는 삭제할 수 없습니다.";

    public static final String MSG_TENANT_ID_REQUIRED_IN_CONTEXT =
            "현재 컨텍스트에 테넌트 ID가 설정되어 있지 않습니다.";

    /** Path B 쇼핑 환불 ERP — tenantId 필수 */
    public static final String MSG_TENANT_ID_REQUIRED_SHOP_MAPPING_REFUND =
            "테넌트 ID는 필수입니다. (쇼핑 주문 배정 환불 ERP)";

    /** Path B 쇼핑 환불 ERP — mappingId 필수 */
    public static final String MSG_MAPPING_ID_REQUIRED_SHOP_REFUND =
            "배정 ID는 필수입니다. (쇼핑 주문 환불 ERP)";

    /**
     * Path B 쇼핑 환불 ERP — posted INCOME 없이 EXPENSE 생성 금지 (fail-closed).
     * 인자: tenantId, mappingId
     */
    public static final String MSG_SHOP_REFUND_INCOME_REQUIRED_FMT =
            "쇼핑 환불 ERP: posted 입금 INCOME 없이 EXPENSE를 만들 수 없습니다: tenantId=%s, mappingId=%s";

    /**
     * Path B 쇼핑 환불 ERP — posted INCOME·매핑 금액 모두 없어 반대전표 금액 산출 불가 (fail-closed).
     * 인자: tenantId, mappingId
     */
    public static final String MSG_SHOP_REFUND_AMOUNT_REQUIRED_FMT =
            "쇼핑 환불 ERP 반대전표 금액이 없습니다(posted INCOME·배정 금액 없음): tenantId=%s, mappingId=%s";

    /**
     * Path B 쇼핑 환불 ERP — 주문 라인 titleSnapshot·회기 스냅샷 없이 EXPENSE 적요 산출 금지 (fail-closed).
     * mapping.packageName·reverse 후 0회기 fallback 금지. 인자: tenantId, mappingId
     */
    public static final String MSG_SHOP_REFUND_LINE_SNAPSHOT_REQUIRED_FMT =
            "쇼핑 환불 ERP: 주문 라인 titleSnapshot·회기 스냅샷 없이 EXPENSE를 만들 수 없습니다: "
                    + "tenantId=%s, mappingId=%s";

    /**
     * Path B 입금 INCOME — {@code uk_financial_transactions_dedupe} 슬롯(본전표·ADDITIONAL)이
     * 타주문 행으로 가득 차 현재 주문 INCOME 을 기표할 수 없음.
     * <p>레거시 매핑 슬롯 경로 전용. 신규 Path B 는 주문 스코프
     * ({@code SHOP_ORDER_CONSULTATION}) 키를 쓰므로 본 메시지를 던지지 않는다.</p>
     * 인자: tenantId, mappingId
     */
    public static final String MSG_SHOP_INCOME_UNIQUE_SLOTS_FULL_FMT =
            "Path B PAID ERP: 배정 INCOME·ADDITIONAL 슬롯이 이미 사용 중이라 "
                    + "현재 주문 입금 INCOME을 기표할 수 없습니다: tenantId=%s, mappingId=%s";

    /**
     * Path B 입금 INCOME — 주문 PK 를 해석할 수 없어 주문 스코프 기표 불가.
     * 인자: tenantId, mappingId, orderPublicId
     */
    public static final String MSG_SHOP_INCOME_ORDER_ENTITY_UNRESOLVED_FMT =
            "Path B PAID ERP: 주문 엔티티를 해석할 수 없어 입금 INCOME을 기표할 수 없습니다: "
                    + "tenantId=%s, mappingId=%s, orderPublicId=%s";

    /**
     * Path B 입금 INCOME 생성 시 DB unique 충돌 — 이메일 문구로 오매핑 금지.
     * 인자: mappingId, relatedEntityType
     */
    public static final String MSG_SHOP_INCOME_UNIQUE_CONFLICT_FMT =
            "Path B PAID ERP: 입금 INCOME unique 제약 충돌(MappingID=%s, relatedEntityType=%s). "
                    + "환불이면 재시도·reconcile-refund로 Clinic을 맞추세요.";

    /**
     * Path B 주문 스코프 INCOME — UK 레이스 후 재조회에도 행이 없음(재시도 가능).
     * 슬롯 heal·soft-delete 금지. 인자: mappingId, shopOrderId
     */
    public static final String MSG_SHOP_INCOME_ORDER_SCOPED_UK_RACE_RETRY_FMT =
            "Path B PAID ERP: 주문 스코프 INCOME unique 레이스 후 재조회에 행이 없습니다(재시도 가능): "
                    + "MappingID=%s, shopOrderId=%s";

    /** GET /api/v1/admin/duplicate-check/phone — 정규화 후 휴대폰 형식 불일치(빈 값 포함) */
    public static final String MSG_DUPLICATE_CHECK_PHONE_INVALID = "올바른 휴대폰 번호를 입력해주세요.";

    /** GET /api/v1/admin/duplicate-check/phone — 테넌트 내 이미 사용 중 */
    public static final String MSG_DUPLICATE_CHECK_PHONE_IN_USE = "이미 사용 중인 휴대폰 번호입니다.";

    /** GET /api/v1/admin/duplicate-check/phone — 사용 가능 */
    public static final String MSG_DUPLICATE_CHECK_PHONE_AVAILABLE = "사용 가능한 휴대폰 번호입니다.";

    // --- 삭제 가능 여부 안내 (checkConsultantDeletionStatus / checkClientDeletionStatus) ---

    public static final String MSG_CONSULTANT_CAN_DELETE_SAFELY = "해당 상담사는 안전하게 삭제할 수 있습니다.";

    public static final String MSG_CONSULTANT_DELETE_NEED_TRANSFER_INTRO =
            "다음 사유로 인해 다른 상담사로 이전이 필요합니다:\n";

    public static final String MSG_BULLET_CONSULTANT_ACTIVE_MAPPINGS_FMT = "• 활성 배정: %d개\n";

    public static final String MSG_BULLET_CONSULTANT_TODAY_SCHEDULE_FMT = "• 오늘 스케줄: %d개\n";

    public static final String MSG_BULLET_CONSULTANT_FUTURE_SCHEDULE_FMT = "• 향후 스케줄: %d개";

    public static final String MSG_CLIENT_CAN_DELETE_SAFELY = "해당 내담자는 안전하게 삭제할 수 있습니다.";

    public static final String MSG_CLIENT_DELETE_BLOCKED_INTRO = "다음 사유로 인해 삭제할 수 없습니다:\n";

    public static final String MSG_BULLET_CLIENT_REMAINING_SESSIONS_FMT = "• 남은 회기: %d회\n";

    public static final String MSG_BULLET_CLIENT_PENDING_PAYMENT_FMT = "• 결제 대기: %d개\n";

    public static final String MSG_BULLET_CLIENT_FUTURE_SCHEDULE_FMT = "• 예정 스케줄: %d개";

    // --- API result message / 토스트 ---

    public static final String MSG_SCHEDULE_AUTO_COMPLETE_SUCCESS_FMT =
            "스케줄 %d개가 완료 처리되었고, 상담일지 미작성 상담사 %d명에게 알림이 발송되었습니다.";

    public static final String MSG_SCHEDULE_AUTO_COMPLETE_FAILED_FMT =
            "스케줄 자동 완료 처리에 실패했습니다: %s";

    /** 원시 예외 문구를 노출하지 않는 자동 완료 실패 문구 (traceId 로만 추적). */
    public static final String MSG_SCHEDULE_AUTO_COMPLETE_FAILED =
            "스케줄 자동 완료 처리에 실패했습니다. 잠시 후 다시 시도해 주세요.";

    public static final String MSG_DUPLICATE_MAPPING_MERGE_SUCCESS_FMT =
            "중복 배정 통합 완료: %d개 그룹 통합, %d개 배정 종료";

    public static final String MSG_VACATION_STATS_QUERY_FAILED_FMT = "휴가 통계 조회에 실패했습니다: %s";

    public static final String MSG_VACATION_STATS_BY_BRANCH_FAILED_FMT =
            "지점별 휴가 통계 조회에 실패했습니다: %s";

    // --- 상담일지 독려 메시지 ---

    public static final String MSG_CONSULTATION_DIARY_REMINDER_TITLE = "상담일지 작성 안내";

    public static final String MSG_CONSULTATION_DIARY_REMINDER_BODY_FMT =
            "안녕하세요. %s에 진행된 상담의 상담일지를 아직 작성하지 않으셨습니다.\n\n"
                    + "상담일지는 상담의 질 향상과 내담자 관리에 매우 중요합니다.\n"
                    + "빠른 시일 내에 상담일지를 작성해 주시기 바랍니다.\n\n"
                    + "상담 정보:\n"
                    + "- 상담일: %s\n"
                    + "- 상담시간: %s ~ %s\n"
                    + "- 내담자: %s\n\n"
                    + "감사합니다.";

    // --- ERP·재무 거래 설명·비고 (사용자·회계 열람용) ---

    public static final String DEFAULT_PACKAGE_NAME = "기본 패키지";

    public static final String FALLBACK_PACKAGE_DISPLAY_NAME = "상담 패키지";

    public static final String PAYMENT_METHOD_UNSPECIFIED = "미지정";

    public static final String DESC_INCOME_DEPOSIT_CONFIRM_FMT =
            "상담료 입금 확인 - %s (%s) [정확한금액: %,d원]";

    /**
     * 타기관 연계 선납 입금 확인 적요 (회기권 패키지 전표와 구분).
     */
    public static final String DESC_INSTITUTION_LINK_PREPAID_INCOME_FMT =
            "타기관 선납 입금 확인 - %s (%s) [정확한금액: %,d원]";

    /**
     * 타기관 월청구 RECEIVABLES 적요 (계약ID, 연월, 금액).
     */
    public static final String DESC_INSTITUTION_LINK_MONTHLY_RECEIVABLES_FMT =
            "타기관 월청구 - 계약#%d (%s) [금액: %,d원]";

    public static final String DESC_TAX_SPLIT_SUFFIX_FMT =
            " [부가세 분리: 공급가 %,d원, 부가세 %,d원]";

    public static final String DESC_WITHHOLDING_SUFFIX_FMT =
            " [사업소득 원천징수 3.3%% 예정 %,d원(부가세와 별개)]";

    public static final String REMARKS_WITHHOLDING_VS_VAT_NOTE =
            "원천징수(사업소득 3.3%) 예정액. 부가세(VAT) 금액과 혼동 금지.";

    public static final String AMOUNT_CHANGE_REASON_ERP_ACCURATE_PACKAGE =
            "ERP 연동 시 정확한 패키지 가격 적용";

    public static final String DESC_ADDITIONAL_SESSION_INCOME_FMT =
            "추가 회기 상담료 입금 확인 - %s (%d회 추가, %s) [추가금액: %,d원]";

    public static final String DESC_CONSULTATION_REFUND_FMT =
            "상담료 환불 - %s (%d회기 환불, 사유: %s)";

    /**
     * Path B 쇼핑 환불 EXPENSE 비고 — orderPublicId·paymentId 추적.
     * 인자: orderPublicId, paymentId(없으면 -)
     */
    public static final String REMARKS_SHOP_ORDER_REFUND_FMT =
            "orderPublicId=%s; paymentId=%s";

    /**
     * Path B 입금 INCOME 비고 — orderPublicId·paymentId 추적.
     * 인자: orderPublicId, paymentId(없으면 -)
     */
    public static final String REMARKS_SHOP_ORDER_INCOME_FMT =
            "orderPublicId=%s; paymentId=%s";

    /** Path B PortOne/ONLINE 결제수단 표시 (현금 오표기 금지) */
    public static final String PAYMENT_METHOD_DISPLAY_ONLINE_CARD = "온라인(카드)";

    public static final String DESC_CONSULTATION_PARTIAL_REFUND_FMT =
            "상담료 부분 환불 - %s (%d회기 부분 환불, 사유: %s) [남은회기: %d회]";

    public static final String DEFAULT_REFUND_REASON_ADMIN_PROCESS = "관리자 처리";

    public static final String DESC_RECEIVABLES_ON_PAYMENT_CONFIRM_FMT =
            "상담료 결제 확인 (미수금) - %s (%s) [금액: %,d원]";

    /** ERP 매핑 동기화 프로시저에 전달하는 처리 구분 표시 */
    public static final String ERP_MAPPING_PROCEDURE_ACTION_DEPOSIT_CONFIRMED = "입금확인";

    /** UpdateMappingInfo p_updated_by — 수정자 이름이 없을 때. */
    public static final String ERP_MAPPING_PROCEDURE_ACTOR_FALLBACK = "System";

    public static final String NOTES_DUPLICATE_MAPPING_MERGE_TERMINATED = "중복 배정 통합으로 종료됨";

    /** 신규 매칭 생성 시 기존 매칭 자동 종료로 매칭 notes에 append되는 문구 */
    public static final String NOTES_AUTO_TERMINATED_ON_NEW_MAPPING =
            "새로운 배정 생성으로 인한 자동 종료 - 회기 자동 소진";

    /**
     * 추가 패키지 결제용 매칭 notes 마커 (ERP 분기·병합 파서가 동일 문자열을 사용).
     * <p>PR-I: 파서 계약·레거시 notes 호환을 위해 「매칭」 표기 유지(배정 카피와 분리).</p>
     */
    public static final String NOTES_ADDITIONAL_MAPPING_MARKER = "[추가 매칭]";

    /**
     * 추가 패키지 notes 한 줄 (인자: 타깃 ACTIVE 매핑 ID, 추가 회기 수).
     * <p>예: {@code [추가 매칭] activeMappingId=42 10회}</p>
     */
    public static final String NOTES_ADDITIONAL_MAPPING_LINE_FMT =
            NOTES_ADDITIONAL_MAPPING_MARKER + " activeMappingId=%d %d회";

    /**
     * 추가 패키지 병합 완료 notes 마커 (이력 유형 판별·파서가 동일 문자열 사용).
     */
    public static final String NOTES_ADDITIONAL_MAPPING_MERGED_MARKER = "[추가 패키지 병합 완료]";

    /**
     * 추가 패키지 병합 완료 notes 한 줄 (인자: 타깃 ACTIVE ID, 합산 회기).
     */
    public static final String NOTES_ADDITIONAL_MAPPING_MERGED_FMT =
            NOTES_ADDITIONAL_MAPPING_MERGED_MARKER + " targetActiveMappingId=%d sessions=%d";

    /**
     * 0원 일반 배정을 결제·입금·승인 없이 활성화했을 때 notes 에 남기는 감사 한 줄.
     */
    public static final String NOTES_ZERO_CHARGE_ACTIVATED =
            "[0원 배정] 결제 없이 회기 부여 후 활성화";

    /**
     * 0원 배정 자동 활성화 시 approveBy/병합 처리자 표기.
     */
    public static final String ZERO_CHARGE_ACTIVATION_ACTOR = "ZERO_CHARGE_ACTIVATION";

    /**
     * 추가 패키지 확정 시 notes에서 타깃 ACTIVE ID를 파싱할 수 없을 때.
     */
    public static final String MSG_ADDITIONAL_MAPPING_TARGET_ID_MISSING =
            "추가 배정 notes에 타깃 활성 배정 ID(activeMappingId)가 없습니다. 관리자에게 문의하세요.";

    /**
     * 추가 패키지 확정 시 타깃 ACTIVE가 없거나 ACTIVE가 아닐 때 (인자: 타깃 매핑 ID).
     */
    public static final String MSG_ADDITIONAL_MAPPING_TARGET_ACTIVE_MISSING_FMT =
            "추가 패키지를 합산할 활성 배정을 찾을 수 없습니다 (배정 #%d). "
                    + "이중 활성 배정을 막기 위해 신규 활성화를 중단했습니다.";

    /**
     * 추가 패키지 타깃이 동일 상담사·내담자가 아닐 때.
     */
    public static final String MSG_ADDITIONAL_MAPPING_TARGET_PAIR_MISMATCH =
            "추가 패키지 타깃 활성 배정의 상담사·내담자가 일치하지 않습니다.";

    /** 추가 패키지 행의 totalSessions가 1 미만일 때. */
    public static final String MSG_ADDITIONAL_MAPPING_SESSIONS_INVALID =
            "추가 패키지 회기 수가 유효하지 않습니다.";

    /** 매핑 회기 불변식 — total/used/remaining 중 음수. */
    public static final String MSG_MAPPING_SESSION_COUNT_NEGATIVE_FMT =
            "회기 수는 0 이상이어야 합니다. total=%d, used=%d, remaining=%d";

    /** 매핑 회기 불변식 — total != used + remaining (mappingId 포함). */
    public static final String MSG_MAPPING_SESSION_COUNT_MISMATCH_WITH_ID_FMT =
            "회기 수 불일치입니다. mappingId=%d, total=%d, used=%d, remaining=%d "
                    + "(total = used + remaining 이어야 합니다).";

    /** 매핑 회기 불변식 — total != used + remaining. */
    public static final String MSG_MAPPING_SESSION_COUNT_MISMATCH_FMT =
            "회기 수 불일치입니다. total=%d, used=%d, remaining=%d "
                    + "(total = used + remaining 이어야 합니다).";

    /** 월 정액 회기 불변식 — total != used + remaining + expired. */
    public static final String MSG_MAPPING_SESSION_COUNT_MISMATCH_WITH_EXPIRED_FMT =
            "회기 수 불일치입니다. mappingId=%d, total=%d, used=%d, remaining=%d, expired=%d "
                    + "(total = used + remaining + expired 이어야 합니다).";

    /** 잔여 회기 단독 정정 — remaining &lt; 0. */
    public static final String MSG_MAPPING_REMAINING_SESSIONS_NEGATIVE =
            "잔여 회기 수는 0 이상이어야 합니다.";

    /** 잔여 회기 단독 정정 — remaining &gt; total (인자: remaining, total). */
    public static final String MSG_MAPPING_REMAINING_SESSIONS_EXCEEDS_TOTAL_FMT =
            "잔여 회기 수(%d)가 총 회기 수(%d)를 초과할 수 없습니다.";

    /** 총 회기만 변경 — total &lt; 0. */
    public static final String MSG_MAPPING_TOTAL_SESSIONS_NEGATIVE =
            "총 회기 수는 0 이상이어야 합니다.";

    /** 총 회기만 변경 — total &lt; used (인자: total, used). */
    public static final String MSG_MAPPING_TOTAL_SESSIONS_LESS_THAN_USED_FMT =
            "총 회기 수(%d)는 사용된 회기 수(%d) 이상이어야 합니다.";

    /** 사용 회기 음수. */
    public static final String MSG_MAPPING_USED_SESSIONS_NEGATIVE =
            "사용 회기 수는 0 이상이어야 합니다.";

    /**
     * 강제 종료 매칭 notes 한 줄 (인자: 일시 문자열, 사유, 환불 회기, 환불 금액).
     */
    public static final String NOTES_FORCE_TERMINATION_LINE_FMT =
            "[%s 강제 종료] %s (환불: %d회기, %,d원)";

    /** 강제 종료·부분 환불 노트 등에서 사유 미입력 시 기본 표시 */
    public static final String DEFAULT_MAPPING_NOTE_REASON_ADMIN_REQUEST = "관리자 요청";

    /**
     * 부분 환불 매칭 notes 한 줄 (인자: 일시, 사유, 환불 회기, 환불 금액, 남은 회기).
     */
    public static final String NOTES_PARTIAL_REFUND_LINE_FMT =
            "[부분 환불] %s - 사유: %s, 환불 회기: %d회, 환불 금액: %,d원, 남은 회기: %d회";

    /** 상담사 변경으로 만든 매핑의 notes (인자: 기존 매핑 ID). */
    public static final String NOTES_CONSULTANT_TRANSFER_FMT = "상담사 변경으로 생성된 매칭. 기존 매칭 ID: %d";

    /** {@link #NOTES_PARTIAL_REFUND_LINE_FMT} 한 줄 시작 표식 */
    public static final String NOTES_PARTIAL_REFUND_LINE_MARKER = "[부분 환불]";

    /** {@link #NOTES_PARTIAL_REFUND_LINE_FMT} 의 환불 회기 추출 정규식 (group 1 = 회기 수) */
    public static final String NOTES_PARTIAL_REFUND_SESSIONS_REGEX = "환불 회기: (\\d+)회";

    /**
     * 환불 처리로 스케줄 자동 취소 시 notes 접두 (뒤에 사유 문자열 연결).
     *
     * <p>2026-05-26 Phase 0 (Q3=3A) — 운영 정책 합의서 v2 결정에 따라 사유 코드
     * {@code REFUND_AUTO_CANCEL} 을 prefix 에 명시하여 grep/감사 추적이 용이하도록 한다.
     * 한국어 설명은 그대로 유지된다(기존 사용자 화면·운영 콘솔 검색 호환).</p>
     */
    public static final String SCHEDULE_NOTES_PREFIX_REFUND_AUTO_CANCEL =
            "[REFUND_AUTO_CANCEL 환불 처리로 인한 자동 취소] ";

    /** 회기관리 합의서 v2 Q3=3A — 환불 자동 취소 사유 코드(스케줄/매핑 audit 공통). */
    public static final String REFUND_AUTO_CANCEL_REASON_CODE = "REFUND_AUTO_CANCEL";

    /**
     * R4 (옵션 B 디러티 PENDING_PAYMENT 정리) — 관리자 취소로 TENTATIVE_PENDING_PAYMENT 가예약을
     * 자동 취소할 때 스케줄 notes 에 누적할 접두.
     *
     * <p>합의서: docs/project-management/2026-05-28/R4_PENDING_PAYMENT_CLEANUP_UI_PLAN.md.
     * REFUND_AUTO_CANCEL 과 구분되도록 별도 prefix/코드를 사용한다(환불 거래·회기 보호 트리거 없음).</p>
     */
    public static final String SCHEDULE_NOTES_PREFIX_PENDING_PAYMENT_CANCEL =
            "[PENDING_PAYMENT_CANCEL 결제 대기 배정 취소로 인한 가예약 자동 취소] ";

    /** R4 — 결제 대기(PENDING_PAYMENT) 매칭 관리자 취소 시 audit 사유 코드. */
    public static final String PENDING_PAYMENT_CANCEL_REASON_CODE = "PENDING_PAYMENT_CANCEL";

    /**
     * desync-cleanup — 종료·비활성·일시정지 매칭의 잔여 미래 점유 일정 정리(스케줄-only).
     * 매핑 terminate/환불과 무관.
     */
    public static final String SCHEDULE_NOTES_PREFIX_DESYNC_CLEANUP =
            "[DESYNC_CLEANUP 종료 배정 잔여 일정 정리] ";

    /** desync-cleanup audit 사유 코드. */
    public static final String DESYNC_CLEANUP_REASON_CODE = "DESYNC_CLEANUP";

    /**
     * 관리자 상태-only 종료 — 미래 점유 일정 자동 취소 notes 접두.
     * 환불/회기 차감 없음. {@link #NOTES_FORCE_TERMINATION_LINE_FMT} 와 구분.
     */
    public static final String SCHEDULE_NOTES_PREFIX_STATUS_CLOSE_AUTO_CANCEL =
            "[STATUS_CLOSE_AUTO_CANCEL 상태 종료로 인한 자동 취소] ";

    /** 관리자 상태-only 종료 시 스케줄 취소 audit 사유 코드. */
    public static final String STATUS_CLOSE_AUTO_CANCEL_REASON_CODE = "STATUS_CLOSE_AUTO_CANCEL";

    /**
     * 관리자 상태-only 종료 매핑 notes 한 줄 (인자: 일시, 사유, 종료자).
     * 환불 회기·금액 수치를 넣지 않는다.
     */
    public static final String NOTES_STATUS_CLOSE_LINE_FMT =
            "[%s 상태 종료] %s (by %s)";

    /** 상태-only 종료 사유 미입력. */
    public static final String MSG_STATUS_CLOSE_REASON_REQUIRED = "종료 사유를 입력해 주세요.";

    /** 상태-only 종료 성공 메시지. */
    public static final String MSG_STATUS_CLOSE_SUCCESS = "배정이 종료 처리되었습니다.";

    /**
     * R4 — 결제 대기 매칭 관리자 취소 매핑 notes 한 줄 (인자: 일시, 사유, 취소된 가예약 수).
     */
    public static final String NOTES_PENDING_PAYMENT_CANCEL_LINE_FMT =
            "[%s PENDING_PAYMENT 배정 취소] %s (취소 가예약 %d건)";

    /**
     * 일정 CANCELLED 전이 시 연결된 매칭 동기 취소 audit 사유 코드.
     *
     * @author MindGarden
     * @since 2026-09-08
     */
    public static final String SCHEDULE_CANCEL_LINKED_MAPPING_REASON_CODE =
            "SCHEDULE_CANCEL_LINKED_MAPPING";

    /**
     * 일정 취소로 연결된 점유 일정을 추가로 CANCELLED 할 때 스케줄 notes 접두.
     *
     * @author MindGarden
     * @since 2026-09-08
     */
    public static final String SCHEDULE_NOTES_PREFIX_SCHEDULE_CANCEL_LINKED_MAPPING =
            "[SCHEDULE_CANCEL_LINKED_MAPPING 일정 취소로 연결된 점유 일정 자동 취소] ";

    /**
     * 일정 취소 → 배정 동기 취소 notes 본문 마커.
     * rem&gt;0 잔여 배정 복구 판정에 사용한다.
     */
    public static final String NOTES_SCHEDULE_CANCEL_LINKED_MAPPING_MARKER =
            "일정 취소로 배정 동기 취소";

    /**
     * 레거시 notes 마커(「매칭」). DB에 옛 문자열이 남은 행 복구용 — 신규 기록에는 쓰지 않는다.
     */
    public static final String NOTES_SCHEDULE_CANCEL_LINKED_MAPPING_MARKER_LEGACY =
            "일정 취소로 매칭 동기 취소";

    /**
     * 일정 CANCELLED → 배정 동기 취소 매핑 notes 한 줄
     * (인자: 일시, scheduleId, 추가 취소 일정 수).
     *
     * @author MindGarden
     * @since 2026-09-08
     */
    public static final String NOTES_SCHEDULE_CANCEL_LINKED_MAPPING_LINE_FMT =
            "[%s " + NOTES_SCHEDULE_CANCEL_LINKED_MAPPING_MARKER + "] scheduleId=%d (추가 취소 일정 %d건)";

    /**
     * Phase 0 (Q3=3A·보조=C) 4채널 의무 알림 제목 (인앱·이메일·푸시·알림톡 공통).
     */
    public static final String REFUND_AUTO_CANCEL_NOTIFICATION_TITLE = "예약 취소 안내 (환불 처리)";

    /**
     * Phase 0 4채널 의무 알림 본문 포맷.
     * <p>인자: {@code cancelCount}(취소된 일정 수). 마이페이지 URL 안내는 본문에 포함되며 채널별 데이터로도 전달된다.</p>
     */
    public static final String REFUND_AUTO_CANCEL_NOTIFICATION_BODY_FMT =
            "환불 처리로 인해 %d건의 예약이 자동 취소되었습니다. 자세한 사항은 마이페이지에서 확인하세요.";

    /**
     * 4채널 의무 알림 감사 로그 (매핑 notes append) 한 줄 포맷.
     * <p>인자: 일시 문자열, 취소 일정 수, 채널 결과 JSON 문자열
     * (예: {@code {"inapp":"OK","email":"OK","push":"OK","alimtalk":"FAIL"}}).</p>
     */
    public static final String NOTES_AUTO_CANCEL_NOTIFY_LINE_FMT =
            "[AUTO_CANCEL_NOTIFY %s] cancelCount=%d channels=%s";

    /**
     * 4채널 의무 통지에서 안내하는 마이페이지 회기관리 진입 경로.
     * <p>현재는 정적 path. 향후 호스트 + locale 합성이 필요하면 {@code application.yml}
     * 의 {@code mindgarden.notification.refund-auto-cancel.mypage-url} 로 외부화한다.</p>
     */
    public static final String AUTO_CANCEL_MYPAGE_PATH = "/mypage/sessions";

    public static final String PACKAGE_NAME_ADDITIONAL_FALLBACK = "추가 패키지";

    public static final String PACKAGE_NAME_ESTIMATED_SESSIONS_FMT = "%d회 패키지 (추정)";

    /**
     * 가계약(PENDING_PAYMENT) 전용 패키지 변경 — 허용 상태가 아닐 때 사용자 메시지.
     * 회계/ERP 용어 금지. 1인 클리닉 카피.
     */
    public static final String MSG_PENDING_PACKAGE_STATUS_NOT_ALLOWED =
            "결제 대기 배정만 패키지를 변경할 수 있습니다.";

    /** 가계약 패키지 변경 — paymentStatus 가 PENDING 이 아닐 때. */
    public static final String MSG_PENDING_PACKAGE_PAYMENT_STATUS_NOT_ALLOWED =
            "아직 결제가 진행되지 않은 배정만 패키지를 변경할 수 있습니다.";

    /** 가계약 패키지 변경 — 요청 본문 누락. */
    public static final String MSG_PENDING_PACKAGE_REQUEST_REQUIRED =
            "패키지명·가격·회기 수를 모두 입력해 주세요.";

    /** 가계약 패키지 변경 성공 메시지 (컨트롤러). */
    public static final String MSG_PENDING_PACKAGE_UPDATED = "패키지가 수정되었습니다.";

    /**
     * 매칭 생성 짧은 시간창(ConsultantClientMappingCreateDuplicateWindow 참고) 내 동일 상담사·내담자·
     * 동일 패키지명 매칭 중복 생성 가드.
     *
     * @author MindGarden
     * @since 2026-10-14
     */
    public static final String MSG_MAPPING_CREATE_DUPLICATE_WINDOW =
            "짧은 시간 내 동일 상품으로 배정이 이미 생성되었습니다. 잠시 후 다시 시도해 주세요.";

    /**
     * ACTIVE 잔여 회기가 있는 상담사·내담자 쌍에 SAME_DAY_CARD(당일 카드) 매칭 생성을 막을 때.
     * 선납(ADVANCE) 추가 패키지는 허용한다.
     */
    public static final String MSG_MAPPING_CREATE_SAME_DAY_WHILE_ACTIVE_REMAINING =
            "잔여 회기가 있는 활성 배정이 있어 당일 카드(사후 결제) 배정을 만들 수 없습니다. "
                    + "잔여 회기를 사용하거나 선납 추가 패키지로 등록해 주세요.";


    /** 환불 설명 파싱·표시 기본값 */
    public static final String REFUND_REASON_FALLBACK_ETC = "기타";

    /** {@code extractRefundReasonFromDescription} 등에서 사용하는 접두사 (기존 설명 형식과 동일해야 함) */
    public static final String REFUND_DESCRIPTION_REASON_LABEL_PREFIX = "사유: ";

    /** 전문분야 코드가 비었을 때 API 표시명 */
    public static final String DISPLAY_SPECIALTY_NOT_SET = "미설정";

    /** 복호화 실패 시 API에 노출되는 전화번호 등 표시 */
    public static final String DISPLAY_DECRYPTION_FAILED = "복호화 실패";

    /** 이름 등을 알 수 없을 때 (환불·통계 응답 등) */
    public static final String DISPLAY_NAME_UNKNOWN = "알 수 없음";

    public static final String MSG_REFUND_MATCHING_INFO_MISSING = "배정 정보 없음";

    /** 통계 등에서 기간 미지정 시 레이블 */
    public static final String STATS_PERIOD_LABEL_ALL = "전체";

    /** 요일별 상담 집계 — ISO 1=월 … 7=일 표시 라벨 */
    public static final String DAY_OF_WEEK_MON = "월요일";
    public static final String DAY_OF_WEEK_TUE = "화요일";
    public static final String DAY_OF_WEEK_WED = "수요일";
    public static final String DAY_OF_WEEK_THU = "목요일";
    public static final String DAY_OF_WEEK_FRI = "금요일";
    public static final String DAY_OF_WEEK_SAT = "토요일";
    public static final String DAY_OF_WEEK_SUN = "일요일";

    /**
     * 영문 전문분야 코드 → 한글 표시명 (관리 화면·API 통일).
     */
    public static final Map<String, String> SPECIALTY_CODE_TO_KOREAN_DISPLAY_NAME;

    /** 휴가 유형 분류·통계 map 키 (API 응답과 동일) */
    public static final String VACATION_CATEGORY_ANNUAL = "연차";

    public static final String VACATION_CATEGORY_HALF_DAY = "반차";

    public static final String VACATION_CATEGORY_QUARTER_DAY = "반반차";

    public static final String VACATION_CATEGORY_PERSONAL = "개인사정";

    public static final String VACATION_CATEGORY_SICK = "병가";

    /** 스케줄 목록에서 비활성 상담사 표시 접미사 */
    public static final String SCHEDULE_CONSULTANT_NAME_DELETED_SUFFIX = " (삭제됨)";

    /** 환불 사유 표준화 시 테스트용 고정 라벨 */
    public static final String REFUND_REASON_TEST_LABEL = "환불테스트";

    static {
        Map<String, String> specialty = new HashMap<>();
        specialty.put("DEPRESSION", "우울증");
        specialty.put("ANXIETY", "불안장애");
        specialty.put("TRAUMA", "트라우마");
        specialty.put("STRESS", "스트레스");
        specialty.put("RELATIONSHIP", "관계상담");
        specialty.put("FAMILY", "가족상담");
        specialty.put("COUPLE", "부부상담");
        specialty.put("CHILD", "아동상담");
        specialty.put("TEEN", "청소년상담");
        specialty.put("ADOLESCENT", "청소년상담");
        specialty.put("ADDICTION", "중독");
        specialty.put("EATING", "섭식장애");
        specialty.put("SLEEP", "수면장애");
        specialty.put("ANGER", "분노조절");
        specialty.put("GRIEF", "상실");
        specialty.put("SELF_ESTEEM", "자존감");
        specialty.put("CAREER", "진로상담");
        specialty.put("FAMIL", "가족상담");
        SPECIALTY_CODE_TO_KOREAN_DISPLAY_NAME = Collections.unmodifiableMap(specialty);
    }

    private AdminServiceUserFacingMessages() {
    }
}
