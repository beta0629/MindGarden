package com.coresolution.consultation.constant;

/**
 * 알림 배치/이벤트 발송 트랙 A·B·C 8종 템플릿 코드 상수.
 *
 * <p>본 클래스의 값은 {@code ALIMTALK_BIZ_TEMPLATE_CODE} 공통코드 그룹의
 * {@code codeValue} 와 1:1 대응한다. 솔라피 콘솔 검수 통과 후
 * 실 {@code templateId(KA01TP…)} 가 발급되면 별도 Flyway 시드 PR 에서
 * 매핑 row 가 추가된다. 매핑이 없으면 호출자
 * ({@code BatchNotificationDispatchService}) 가 SMS 폴백으로 전환한다.
 *
 * <p>기획: docs/project-management/2026-05-23/NOTIFICATION_BATCH_MESSAGE_DESIGN.md (§11/§12 — 신규 3종)
 *
 * <p>본 상수는 비즈니스 도메인 식별자(템플릿 이름)이며, 정책·설정값이 아니다 —
 * 따라서 공통코드 동적 조회 대상에서 제외하고 컴파일 타임 상수로 유지한다.
 *
 * @author MindGarden
 * @since 2026-05-23
 */
public final class BatchNotificationTemplateCodes {

    /** 예약 2일 전 안내 (1회기 이상 잔여 client). 배치(D-2 09:00 KST). */
    public static final String RESERVATION_REMINDER_D2 = "RESERVATION_REMINDER_D2";

    /** 단회기(단발성 결제) 예약 즉시 안내. 스케줄 등록 이벤트. */
    public static final String RESERVATION_IMMEDIATE_SINGLE = "RESERVATION_IMMEDIATE_SINGLE";

    /** D-2 미만 예약 즉시 안내 (등록 시점 D-2 미만). 스케줄 등록 이벤트. */
    public static final String RESERVATION_IMMEDIATE_LATE = "RESERVATION_IMMEDIATE_LATE";

    /** 회기 종료 안내 (잔여 1회기 진입). 회기 차감 이벤트. */
    public static final String SESSION_ENDING_SOON = "SESSION_ENDING_SOON";

    /** 회기수 유도 (마지막 회기 종료 직후, 마케팅 동의 필요). 회기 차감 이벤트. */
    public static final String SESSION_RENEW_PROMPT = "SESSION_RENEW_PROMPT";

    /** 신규 매칭 환영 안내 (user 영구 1회). 매칭 생성 이벤트. */
    public static final String CLIENT_WELCOME_FIRST = "CLIENT_WELCOME_FIRST";

    /** 첫 상담 안내 — 오프라인 (user 영구 1회, ONLINE 과 멱등 공유). 스케줄 등록 이벤트. */
    public static final String INITIAL_GUIDE_OFFLINE = "INITIAL_GUIDE_OFFLINE";

    /** 첫 상담 안내 — 온라인 (user 영구 1회, OFFLINE 과 멱등 공유). 스케줄 등록 이벤트. */
    public static final String INITIAL_GUIDE_ONLINE = "INITIAL_GUIDE_ONLINE";

    /**
     * INITIAL_GUIDE 멱등 검사 시 비교 대상 코드 묶음 — OFFLINE/ONLINE 어느 한쪽이라도
     * 동일 user 에 대해 이미 발송 성공했으면 신규 발송을 차단한다(설계 §11/§12).
     */
    public static final java.util.List<String> INITIAL_GUIDE_CODES =
        java.util.List.of(INITIAL_GUIDE_OFFLINE, INITIAL_GUIDE_ONLINE);

    /**
     * 예약 일정(SCHEDULE) SMS 3종 — 동일 스케줄·수신자에 대해
     * <strong>같은 날(Asia/Seoul)</strong> 최종 1통만 허용할 때 교차 멱등 검사에 사용한다.
     *
     * <p>우선순위(충돌 시): 즉시예약확인({@link #RESERVATION_IMMEDIATE_SINGLE} /
     * {@link #RESERVATION_IMMEDIATE_LATE} / 등록 시점 D2) &gt; D-0/D-1 배치 LATE &gt; D-2 배치.
     * D-2→D-1→D-0 은 <em>상담일 기준 서로 다른 캘린더일</em>에 돌므로 일 단위 가드가
     * 정상 리마인더 시퀀스를 막지 않는다. 충돌은 주로 업무시간 외 지연(pending→09:00)과
     * 같은 시각 D-n 09:00 배치가 다른 템플릿 코드로 겹칠 때 발생한다.
     */
    public static final java.util.List<String> RESERVATION_SCHEDULE_SMS_CODES =
        java.util.List.of(
            RESERVATION_REMINDER_D2,
            RESERVATION_IMMEDIATE_SINGLE,
            RESERVATION_IMMEDIATE_LATE);

    /**
     * D-2/D-1 배치 리마인드 코드 — 멱등 키에 예약 <strong>일시(슬롯)</strong> 를 포함하는 대상
     * ({@link #isSlotScopedReminder}), 슬롯 변경 시 지연 PENDING 취소 대상.
     *
     * <p>{@link #RESERVATION_SCHEDULE_SMS_CODES} 중 D2·LATE만.
     * {@link #RESERVATION_IMMEDIATE_SINGLE} · WELCOME · INITIAL_GUIDE 는 포함하지 않는다.
     *
     * @since 2026-08-19
     */
    public static final java.util.List<String> RESERVATION_REMINDER_DN_CODES =
        java.util.List.of(RESERVATION_REMINDER_D2, RESERVATION_IMMEDIATE_LATE);

    /**
     * 멱등 로그 {@code target_slot_key} — 슬롯 비적용(평생 1회 키) 템플릿 및 V20260930_001 이전 행.
     *
     * @since 2026-09-30
     */
    public static final String TARGET_SLOT_KEY_NONE = "";

    /** 멱등 로그 {@code target_slot_key} 포맷 — 일정 시작 일시(분 단위). */
    public static final String TARGET_SLOT_KEY_PATTERN = "yyyy-MM-dd'T'HH:mm";

    private static final java.time.format.DateTimeFormatter TARGET_SLOT_KEY_FORMATTER =
        java.time.format.DateTimeFormatter.ofPattern(TARGET_SLOT_KEY_PATTERN, java.util.Locale.ROOT);

    /**
     * 멱등 키를 (스케줄 + 시작 일시) 로 두는 예약 리마인드 템플릿인지.
     *
     * <p>{@link #RESERVATION_REMINDER_DN_CODES}(D2·LATE) 만 해당. 일정 일시가 바뀌면 새 일시의
     * D-2/D-1 리마인드가 다시 발송되고, 일시가 같으면(메모·상담사 변경 등) 재발송하지 않는다.
     *
     * @param templateCode 템플릿 코드
     * @return 슬롯 멱등 대상이면 {@code true}
     * @since 2026-09-30
     */
    public static boolean isSlotScopedReminder(String templateCode) {
        return templateCode != null && RESERVATION_REMINDER_DN_CODES.contains(templateCode);
    }

    /**
     * 예약 리마인드 멱등 슬롯 키 — 일정 시작 일시 {@value #TARGET_SLOT_KEY_PATTERN}.
     *
     * @param date      일정 일자
     * @param startTime 일정 시작 시각
     * @return 슬롯 키, 일자·시각 중 하나라도 없으면 {@link #TARGET_SLOT_KEY_NONE}
     * @since 2026-09-30
     */
    public static String buildReminderSlotKey(java.time.LocalDate date, java.time.LocalTime startTime) {
        if (date == null || startTime == null) {
            return TARGET_SLOT_KEY_NONE;
        }
        return TARGET_SLOT_KEY_FORMATTER.format(java.time.LocalDateTime.of(date, startTime));
    }

    /**
     * 동일 슬롯 재시도 행의 {@code target_slot_key} 구분자 — {@code {slotKey}#{attemptNo}} (2회차부터).
     * 실패 행은 수정하지 않고 재시도 행을 별도로 남겨 UNIQUE(…, target_slot_key) 멱등을 유지한다.
     *
     * @since 2026-09-30
     */
    public static final String TARGET_SLOT_KEY_RETRY_SEPARATOR = "#";

    /**
     * 동일 슬롯 재시도 행 슬롯 키.
     *
     * @param slotKey   {@link #buildReminderSlotKey} 결과
     * @param attemptNo 시도 회차 (2 이상)
     * @return {@code {slotKey}#{attemptNo}}
     * @since 2026-09-30
     */
    public static String buildReminderSlotRetryKey(String slotKey, int attemptNo) {
        return slotKey + TARGET_SLOT_KEY_RETRY_SEPARATOR + attemptNo;
    }

    /**
     * 마케팅성 템플릿 식별 — SMS 폴백 정책 F2 가드에 사용된다.
     * 마케팅 메시지(현재 {@link #SESSION_RENEW_PROMPT} 1종)는 알림톡 실패 시에도
     * SMS 폴백을 수행하지 않는다(수신동의/수신거부 구문 운영 복잡도 회피).
     *
     * @param templateCode 5종 템플릿 코드 중 하나
     * @return 마케팅성이면 {@code true}
     */
    public static boolean isMarketingTemplate(String templateCode) {
        return SESSION_RENEW_PROMPT.equals(templateCode);
    }

    /** 멱등성 로그 target_type — schedules.id. */
    public static final String TARGET_TYPE_SCHEDULE = "SCHEDULE";

    /** 멱등성 로그 target_type — consultant_client_mappings.id. */
    public static final String TARGET_TYPE_MAPPING = "MAPPING";

    /** 멱등성 로그 target_type — users.id (WELCOME/INITIAL_GUIDE 영구 1회 보장). */
    public static final String TARGET_TYPE_USER = "USER";

    /** 이벤트 발송 로그 target_type — NotificationService 경로(알림 유형·수신자 단위, 멱등 키 아님). */
    public static final String TARGET_TYPE_NOTIFICATION = "NOTIFICATION";

    /** 이벤트 발송 로그 target_type / template_code — 인증번호(OTP) 발송 경로. */
    public static final String TARGET_TYPE_OTP = "OTP";

    /** 이벤트 발송 로그 template_code — 인증번호(OTP). 본문·코드는 기록하지 않는다. */
    public static final String TEMPLATE_CODE_OTP = "OTP";

    /** 이벤트 발송 로그 recipient_user_id — 비로그인(사용자 미식별) 수신자. */
    public static final long ANONYMOUS_RECIPIENT_USER_ID = 0L;

    /** 이벤트 발송 로그 tenant_id — 테넌트 미식별 흐름. */
    public static final String TENANT_ID_UNKNOWN = "_unknown";

    /** 멱등성 로그 error_code — INITIAL_GUIDE 발송 조건 미충족(첫 상담 아님). */
    public static final String ERROR_CODE_NOT_FIRST_SCHEDULE = "NOT_FIRST_SCHEDULE";

    /** 멱등성 로그 channel_used — 알림톡. */
    public static final String CHANNEL_ALIMTALK = "ALIMTALK";

    /** 멱등성 로그 channel_used — SMS 폴백. */
    public static final String CHANNEL_SMS = "SMS";

    /** 멱등성 로그 channel_used — 발송 직전 INSERT 후 결과 미반영(진행 중·결과 불명). */
    public static final String CHANNEL_PENDING = "PENDING";

    /** 멱등성 로그 error_code — 알림톡 매핑이 없어 SMS 폴백만 시도. */
    public static final String ERROR_CODE_TEMPLATE_NOT_MAPPED = "TEMPLATE_NOT_MAPPED";

    /**
     * 멱등 로그 error_message 표식 — SMS 본문이 비어 폴백을 의도적으로 건너뛴 경우
     * 문장 조립에 사용한다.
     * 운영 로그 {@code SMS_TEMPLATE 시드 비활성/미발견 → SMS 폴백 skip | alimtalk=}
     * 의 표식과 같다.
     *
     * <p>사이드바 배지 판정은 이 표식을 보지 않는다. 현재 종목
     * {@code dispatch_enabled} 가 OFF 인 템플릿 코드만 집계에서 제외한다.
     */
    public static final String SMS_FALLBACK_SKIP_NOTE_MARKER = "SMS 폴백 skip";

    /** 멱등성 로그 error_code — SMS 폴백까지 모두 실패. */
    public static final String ERROR_CODE_SEND_FAILED = "SEND_FAILED";

    /**
     * 멱등성 로그 error_code — SMS 테스트 모드라 실제로 보내지 않음(성공으로 기록하지 않는다).
     *
     * @since 2026-11-11
     */
    public static final String ERROR_CODE_SMS_TEST_MODE_NOT_SENT = "SMS_TEST_MODE_NOT_SENT";

    /** 멱등성 로그 error_code — 수신자 전화번호 없음 (검증 실패). */
    public static final String ERROR_CODE_RECIPIENT_PHONE_MISSING = "RECIPIENT_PHONE_MISSING";

    /** 멱등성 로그 error_code — 마케팅 동의 미획득 (SESSION_RENEW_PROMPT 한정). */
    public static final String ERROR_CODE_MARKETING_CONSENT_REQUIRED = "MARKETING_CONSENT_REQUIRED";

    /** 멱등성 로그 error_code — 마지막 회기 종료가 첫 실행 cutoff 이전. */
    public static final String ERROR_CODE_DEPLOY_CUTOFF_BEFORE = "DEPLOY_CUTOFF_BEFORE";

    /** 멱등성 로그 error_code — 발송 대상 엔티티 부재. */
    public static final String ERROR_CODE_TARGET_NOT_FOUND = "TARGET_NOT_FOUND";

    /** 사전 검증 실패 — 예약 리마인드 대상 일정의 시작 일시가 이미 지남(과거로 이동 포함). */
    public static final String ERROR_CODE_SCHEDULE_SLOT_PAST = "SCHEDULE_SLOT_PAST";

    /** 단발성(1회기) 패키지 총 회기 — SESSION_RENEW_PROMPT 대상 제외 기준(도메인 상수). */
    public static final int SINGLE_SESSION_PACKAGE_TOTAL = 1;

    /** 사전 검증 실패 — 테넌트 컨텍스트 없음. */
    public static final String ERROR_CODE_TENANT_CONTEXT_MISSING = "TENANT_CONTEXT_MISSING";

    /** 사전 가드 skip — 환영 안내는 내담자의 테넌트 내 첫 매핑에서만 발송. */
    public static final String ERROR_CODE_NOT_FIRST_MAPPING = "NOT_FIRST_MAPPING";

    /** 사전 가드 skip — 일정 일자·시각이 비어 있어 문구를 만들 수 없음. */
    public static final String ERROR_CODE_SCHEDULE_DATETIME_MISSING = "SCHEDULE_DATETIME_MISSING";

    /** 회기 라이프사이클 skip — 실측 잔여 회기가 공통코드 임계값과 불일치. */
    public static final String ERROR_CODE_THRESHOLD_NOT_MET = "THRESHOLD_NOT_MET";

    /** 회기 라이프사이클 skip — {@code NOTIFICATION_BATCH_THRESHOLD} 공통코드 미존재/파싱 실패. */
    public static final String ERROR_CODE_THRESHOLD_CODE_MISSING = "THRESHOLD_CODE_MISSING";

    /** 회기 라이프사이클 skip — 패키지 총 회기가 최소 기준 미만. */
    public static final String ERROR_CODE_TOTAL_BELOW_MIN = "TOTAL_BELOW_MIN";

    /**
     * 멱등성 로그 error_code — 마케팅 템플릿 알림톡 실패 + F2 정책에 의해 SMS 폴백 미수행.
     * {@code error_message} 에는 직전 알림톡 실패 사유가 함께 보존된다.
     */
    public static final String ERROR_CODE_MARKETING_NO_FALLBACK = "MARKETING_NO_FALLBACK";

    /** 알림톡 본문 변수 — 내담자명. */
    public static final String VAR_CLIENT_NAME = "clientName";

    /** 알림톡 본문 변수 — 상담사명. */
    public static final String VAR_CONSULTANT_NAME = "consultantName";

    /**
     * SMS 본문 변수 — 상담사 직함(전문가 유형 라벨).
     * 테넌트 {@code PROFESSIONAL_PROVIDER_TYPE} 에서 해석. 없으면 빈 문자열.
     */
    public static final String VAR_CONSULTANT_TITLE = "consultantTitle";

    /**
     * SMS 본문 변수 — {@code 이름/직함} 또는 이름만.
     * {@link com.coresolution.consultation.util.ConsultantTitleFormatter#formatSlashDisplay} 결과.
     */
    public static final String VAR_CONSULTANT_SLASH_DISPLAY = "consultantSlashDisplay";

    /** 알림톡 본문 변수 — 예약일 (YYYY-MM-DD 또는 YYYY년 M월 D일 포맷). */
    public static final String VAR_SCHEDULE_DATE = "scheduleDate";

    /** 알림톡 본문 변수 — 예약 시각 (HH:mm). */
    public static final String VAR_SCHEDULE_TIME = "scheduleTime";

    /** 알림톡 본문 변수 — 잔여 회기 수. */
    public static final String VAR_REMAINING_SESSIONS = "remainingSessions";

    /** 알림톡 본문 변수 — 마지막 상담일 (SESSION_RENEW_PROMPT 한정). */
    public static final String VAR_LAST_SESSION_DATE = "lastSessionDate";

    /** 알림톡 본문 변수 — 고객센터/대표 번호 (CLIENT_WELCOME_FIRST 한정). */
    public static final String VAR_CONTACT_PHONE = "contactPhone";

    /** 알림톡 본문 변수 — 지점 주소 (INITIAL_GUIDE_OFFLINE 한정). */
    public static final String VAR_BRANCH_ADDRESS = "branchAddress";

    /** 알림톡 본문 변수 — 화상 상담 링크 (INITIAL_GUIDE_ONLINE 한정). */
    public static final String VAR_ONLINE_LINK = "onlineLink";

    /** 변수 누락 시 fallback 상담사명. */
    public static final String FALLBACK_CONSULTANT_NAME = "담당 상담사";

    /** 변수 누락 시 fallback 내담자명. */
    public static final String FALLBACK_CLIENT_NAME = "고객";

    /**
     * 변수 누락 시 fallback 고객센터/대표 번호.
     * {@link com.coresolution.core.domain.Tenant#getBusinessLandline()} (merchant legal SSOT) 이
     * 비어 있거나 테넌트를 조회하지 못할 때 사용.
     */
    public static final String FALLBACK_CONTACT_PHONE = "고객센터";

    /** 변수 누락 시 fallback 지점 주소. */
    public static final String FALLBACK_BRANCH_ADDRESS = "지점 안내는 별도로 연락드리겠습니다";

    private BatchNotificationTemplateCodes() {
    }
}
