import React, { useState, useEffect, useCallback, useRef, useMemo } from 'react';
import StandardizedApi from '../../utils/standardizedApi';
import { getCommonCodes } from '../../utils/commonCodeApi';
import notificationManager from '../../utils/notification';
import { useSession } from '../../contexts/SessionContext';
import { RoleUtils } from '../../constants/roles';
import { canAccessConsultationLogBody } from '../../utils/consultationLogBodyAccess';
import UnifiedModal from '../common/modals/UnifiedModal';
import '../admin/AdminDashboard/AdminDashboardB0KlA.css';
import './ScheduleB0KlA.css';
import '../../styles/main.css';
import SafeText from '../common/SafeText';
import ActionBarButton from '../common/ActionBarButton';
import { toDisplayString, toSafeNumber } from '../../utils/safeDisplay';
import { resolveServerFailureMessage } from '../../utils/serverFailureMessage';
import { useNavigate } from 'react-router-dom';
import { ADMIN_ROUTES } from '../../constants/adminRoutes';
import {
    CALENDAR_EXTENDED_TYPE_VACATION,
    SCHEDULE_REMAINING_SESSIONS_FIELD,
    SCHEDULE_SESSION_SEQUENCE_FIELD,
    SCHEDULE_TOTAL_SESSIONS_FIELD,
    SCHEDULE_USED_SESSIONS_FIELD,
    formatSessionSequenceLabel,
    parseScheduleSessionCount
} from '../../constants/schedule';
import ClientSummaryField from '../consultant/molecules/ClientSummaryField';
import { resolveMappingPackageDisplayName } from '../../utils/packagePricing';
import StatusBadge from '../common/StatusBadge';
import BadgeSelect from '../common/BadgeSelect';
import EngagementTypeBadge from '../common/EngagementTypeBadge';
import SegmentedTabs from '../common/SegmentedTabs';
import ActionBar from '../common/ActionBar';
import ScheduleClientNotesSection from './ScheduleClientNotesSection';
import SchedulePartyQuickViewModal from './molecules/SchedulePartyQuickViewModal';
import ScheduleReassignMappingPanel from './ScheduleReassignMappingPanel';
import './ScheduleReassignMapping.css';
import VehiclePlateQuickRegisterModal from '../admin/mapping-management/integrated-schedule/molecules/VehiclePlateQuickRegisterModal';
import { REASSIGN_UI } from '../../constants/scheduleReassignMapping';
import { useMonthlySubscriptionMapping } from '../../hooks/useMonthlySubscriptionMapping';
import { SCHEDULE_CANCELLATION_CATEGORY_OPTIONS, SCHEDULE_CANCELLATION_UI } from '../../constants/scheduleCancellation';
import { ProfileCard } from '../ui/Card/index';
import {
    canShowScheduleConfirm,
    resolveScheduleDetailPaymentActions
} from '../../utils/scheduleDetailSameDayPaymentActions';
import { applyPartyPiiPolicy } from '../../utils/partyPiiDisplay';
import { getProfessionalProviderTypeLabel } from '../../constants/professionalProviderRoles';
import { useTranslation } from 'react-i18next';
import {
    buildInstitutionLinkLatestLogUrl,
    hasInstitutionLinkLatestLog,
    isInstitutionLinkConsultationLogContext,
    resolveScheduleConsultationLogEntry,
    CONSULTATION_LOG_ENTRY_MODE
} from '../../utils/consultationLogInstitutionContext';
import {
    canCompleteScheduleNow,
    isScheduleSessionNotStartedError
} from '../../utils/scheduleSessionStart';

    /** 일정 상세·중첩 요약·확인 모달 z-index (부모 < 요약 < 확인) */
const SCHEDULE_DETAIL_Z_INDEX_MAIN = 1040;
const SCHEDULE_DETAIL_Z_INDEX_PARTY_QUICK = 1140;
const SCHEDULE_DETAIL_Z_INDEX_CONFIRM = 1240;
/** 요약에서 비어 있음 표시 */
const SCHEDULE_DETAIL_DISPLAY_PLACEHOLDER = '\u2014';

/** 예약 변경(날짜·시간) 액션 가능 상태 — status 유지, date/start/end 만 PUT */
const RESCHEDULE_ACTION_ELIGIBLE_STATUSES = Object.freeze([
    'BOOKED',
    'TENTATIVE_PENDING_PAYMENT',
    'CONFIRMED',
    'IN_PROGRESS'
]);

/**
 * 일정 상세 모달의 "누적 상담" 라벨용 lifetime 합산 정보 산출.
 *
 * <p>백엔드 SSOT ({@code clientLifetimeSessionCount}) 가 있으면 우선 사용.
 * 없으면 ({@code pastSessionCount ?? 0}) 단독 fallback.</p>
 *
 * @param {object} schedule
 * @returns {{ past: number, current: number, total: number|null }}
 *   past = 외부 과거 회기수 (0 처리), current = lifetime - past, total = 합산 (null = 비표시)
 */
function resolveModalLifetimeSessionInfo(schedule) {
    if (!schedule) {
        return { past: 0, current: 0, total: null };
    }
    const past = parseScheduleSessionCount(schedule.pastSessionCount);
    const pastSafe = past !== null && past > 0 ? past : 0;
    const backendLifetime = parseScheduleSessionCount(schedule.clientLifetimeSessionCount);
    if (backendLifetime !== null && backendLifetime >= 0) {
        return {
            past: pastSafe,
            current: Math.max(0, backendLifetime - pastSafe),
            total: backendLifetime
        };
    }
    if (pastSafe > 0) {
        return { past: pastSafe, current: 0, total: pastSafe };
    }
    return { past: 0, current: 0, total: null };
}

/**
 * 모달의 사용/잔여 회기 라벨. 매핑 remainingSessions(및 usedSessions)가 SSOT.
 *
 * <p>{@code sessionSequence} 는 회기 회차 라벨 전용이며 잔여를 만들지 않는다.
 * remainingSessions 가 숫자(0 포함)이면 잔여로 쓰고, used 는 usedSessions 또는
 * (total - remaining) 이다. remaining 이 없을 때만 레거시 sequence fallback.</p>
 *
 * @param {object} schedule 모달에 표시중인 schedule 객체
 * @returns {{ used: number|null, total: number|null, remaining: number|null }}
 */
function resolveModalSessionInfo(schedule) {
    if (!schedule) {
        return { used: null, total: null, remaining: null };
    }
    const total = parseScheduleSessionCount(
        schedule[SCHEDULE_TOTAL_SESSIONS_FIELD] ?? schedule.totalSessions
    );
    if (total === null || total < 1) {
        return { used: null, total: null, remaining: null };
    }
    const remainingFromMapping = parseScheduleSessionCount(
        schedule[SCHEDULE_REMAINING_SESSIONS_FIELD] ?? schedule.remainingSessions
    );
    const usedFromMapping = parseScheduleSessionCount(
        schedule[SCHEDULE_USED_SESSIONS_FIELD] ?? schedule.usedSessions
    );
    if (remainingFromMapping !== null && remainingFromMapping <= total) {
        const remaining = remainingFromMapping;
        const used = usedFromMapping !== null && usedFromMapping <= total
            ? usedFromMapping
            : total - remaining;
        return { used, total, remaining };
    }
    if (usedFromMapping !== null && usedFromMapping <= total) {
        return {
            used: usedFromMapping,
            total,
            remaining: Math.max(0, total - usedFromMapping)
        };
    }
    const sequence = parseScheduleSessionCount(
        schedule[SCHEDULE_SESSION_SEQUENCE_FIELD] ?? schedule.sessionSequence
    );
    if (sequence !== null && sequence > 0) {
        const used = Math.min(sequence, total);
        return { used, total, remaining: Math.max(0, total - used) };
    }
    return { used: null, total: null, remaining: null };
}

/**
 * 이 일정의 회차(sessionSequence). 잔여·사용(매핑 차감)과 숫자를 섞지 않는다.
 *
 * @param {object} schedule
 * @returns {number|null}
 */
function resolveModalSessionSequence(schedule) {
    if (!schedule) {
        return null;
    }
    const sequence = parseScheduleSessionCount(
        schedule[SCHEDULE_SESSION_SEQUENCE_FIELD] ?? schedule.sessionSequence
    );
    if (sequence === null || sequence < 1) {
        return null;
    }
    const total = parseScheduleSessionCount(
        schedule[SCHEDULE_TOTAL_SESSIONS_FIELD] ?? schedule.totalSessions
    );
    if (total !== null && total >= 1) {
        return Math.min(sequence, total);
    }
    return sequence;
}

/**
 * yyyy-MM-dd 문자열로 정규화 (Date·문자열 모두 허용, 실패 시 null).
 *
 * @param {string|Date|undefined} raw
 * @returns {string|null}
 */
function toIsoDateString(raw) {
    if (!raw) {
        return null;
    }
    if (raw instanceof Date) {
        if (Number.isNaN(raw.getTime())) {
            return null;
        }
        const y = raw.getFullYear();
        const m = String(raw.getMonth() + 1).padStart(2, '0');
        const d = String(raw.getDate()).padStart(2, '0');
        return `${y}-${m}-${d}`;
    }
    if (typeof raw !== 'string') {
        return null;
    }
    const trimmed = raw.trim();
    const isoMatch = trimmed.match(/^(\d{4})-(\d{1,2})-(\d{1,2})/);
    if (!isoMatch) {
        return null;
    }
    const y = isoMatch[1];
    const m = String(isoMatch[2]).padStart(2, '0');
    const d = String(isoMatch[3]).padStart(2, '0');
    return `${y}-${m}-${d}`;
}

/**
 * 「상담일지 보기/수정」클릭 시 즉시 모달 오픈 vs 목록 deep link navigate 분기.
 * 부모에서 onConsultationLogOpen 을 넘기면 모달 우선 (목록 경유 없음).
 *
 * @param {Function|null|undefined} onConsultationLogOpen
 * @returns {'modal'|'navigate'}
 */
function resolveConsultationLogOpenStrategy(onConsultationLogOpen) {
    return typeof onConsultationLogOpen === 'function' ? 'modal' : 'navigate';
}

/**
 * 사용자 관리 deep link 경로 생성.
 * id가 있을 때만 `&id=`를 붙인다 (type-only 회귀 방지).
 *
 * @param {string} type client|consultant|staff|…
 * @param {string|number|null|undefined} id
 * @returns {string}
 */
function buildUserManagementOpenPath(type, id) {
    let path = `${ADMIN_ROUTES.USER_MANAGEMENT}?type=${type}`;
    if (id != null && id !== '') {
        path += `&id=${id}`;
    }
    return path;
}

/**
 * 일정 상세 푸터 "예약 변경" 버튼 노출 여부.
 * - BOOKED·가예약·CONFIRMED·IN_PROGRESS(상담 시작 후) 동일 — 취소 없이 date/time PUT
 * - ADMIN 만 (RescheduleScheduleModal·UnifiedSchedule admin-like 와 정합)
 * - 내담자·휴가 일정 제외
 *
 * @param {string} statusCode 정규화된 상태 코드
 * @param {boolean} canRescheduleByRole RoleUtils.isAdmin(user)
 * @param {boolean} isVacation
 * @param {boolean} isClient
 * @returns {boolean}
 */
function shouldShowRescheduleAction(statusCode, canRescheduleByRole, isVacation, isClient) {
    if (isVacation || isClient || !canRescheduleByRole) {
        return false;
    }
    return RESCHEDULE_ACTION_ELIGIBLE_STATUSES.includes(statusCode);
}

/**
 * 스케줄 상세 정보 및 관리 모달
/**
 * - 스케줄 정보 표시
/**
 * - 예약 취소 기능
/**
 * - 상태 변경 기능
/**
 * 
/**
 * @author Core Solution
/**
 * @version 1.0.0
/**
 * @since 2024-12-19
 */
const ScheduleDetailModal = ({ 
    isOpen, 
    onClose, 
    scheduleData, 
    onScheduleUpdated,
    onConsultationLogOpen,
    /** 가예약 과거 슬롯 — 「당일 결제 + 활성화」(옵션 B). 부모(통합 스케줄)만 전달. */
    onCheckoutSameDay
}) => {
    const { t } = useTranslation();
    const { user } = useSession();
    const navigate = useNavigate();
    const [loading, setLoading] = useState(false);
    const [showCancelConfirm, setShowCancelConfirm] = useState(false);
    /** 취소 구분. 고르지 않으면 빈 값이며 서버에 보내지 않는다 */
    const [cancellationCategory, setCancellationCategory] = useState('');
    const [showConfirmModal, setShowConfirmModal] = useState(false);
    const [adminNote, setAdminNote] = useState('');
    const [scheduleStatusOptions, setScheduleStatusOptions] = useState([]);
    const [loadingCodes, setLoadingCodes] = useState(false);
    /** 상태 변경 성공 시 API 응답으로 갱신한 데이터 (모달이 닫히지 않을 때 최신 상태 표시) */
    const [localScheduleOverride, setLocalScheduleOverride] = useState(null);
    /** 상세 | 특이사항 (통합 스케줄 SSOT, 휴가·내담자 포털에서는 탭 미노출) */
    const [activeDetailTab, setActiveDetailTab] = useState('detail');
    /** 특이사항 미해소 건수(탭 배지) — ScheduleClientNotesSection 콜백 */
    const [clientNotesUnresolvedCount, setClientNotesUnresolvedCount] = useState(0);
    /** ADMIN/STAFF: 내담자·상담사 읽기 전용 요약(중첩 UnifiedModal 1겹) */
    const [partyQuickView, setPartyQuickView] = useState(null);
    /** 내담자 차량번호 빠른 등록 모달 */
    const [vehiclePlateRegisterOpen, setVehiclePlateRegisterOpen] = useState(false);
    /** 관리자 배정 변경(회기 정정) 패널 — 지난(완료) 일정도 허용 */
    const [reassignMappingOpen, setReassignMappingOpen] = useState(false);
    const clientPartyTriggerRef = useRef(null);
    const consultantPartyTriggerRef = useRef(null);
    const partyQuickViewRef = useRef(null);

    /** 상담일지 작성 여부 (null=미조회/로딩, true=작성됨, false=미작성).
     * SSOT 분기 — "상담일지 작성" 과 "상담일지 보기/수정" 버튼 상호배타:
     *   미작성 → 작성 버튼만 / 작성완료 → 보기/수정 버튼만. */
    const [hasConsultationRecord, setHasConsultationRecord] = useState(null);

    const isClient = RoleUtils.isClient(user);
    /** 취소 구분은 월 정액 보충에만 쓰이므로 취소 창을 열 때 일정의 매핑이 월 정액인지 확인한다 */
    const cancelMapping = useMonthlySubscriptionMapping(
        showCancelConfirm && (RoleUtils.isAdmin(user) || RoleUtils.isStaff(user))
            ? (localScheduleOverride ?? scheduleData)?.mappingId
            : null
    );
    const canOpenConsultationLog = canAccessConsultationLogBody(user);

    useEffect(() => {
        partyQuickViewRef.current = partyQuickView;
    }, [partyQuickView]);

    /** 모달 open + scheduleId 변화 시 상담일지 작성 여부 1회 조회.
     * - 타기관 IL 컨텍스트: `/api/v1/institution-link/consultation-records/latest` → id 있으면 작성됨.
     * - 회기권: `/api/v1/schedules/consultation-records?consultationId=` records[] 길이 > 0.
     * - 모달 close 시 null 로 reset → 다음 open 시 재조회 (작성 완료 후 재오픈 즉시 반영).
     * 실패 시 null 유지 (로딩 중 작성/보기 모두 비노출 — 상호배타 SSOT). */
    useEffect(() => {
        const scheduleId = scheduleData?.id;
        // 본문 권한이 없는 역할(내담자·사무원)은 작성/보기 액션이 없고 일지 조회 API 도 403 이므로 호출하지 않는다.
        if (!isOpen || !scheduleId || !canOpenConsultationLog) {
            setHasConsultationRecord(null);
            return undefined;
        }
        let cancelled = false;
        (async () => {
            try {
                const institutionContext = isInstitutionLinkConsultationLogContext(
                    scheduleData,
                    null,
                    null
                );
                if (institutionContext) {
                    const latestUrl = buildInstitutionLinkLatestLogUrl(scheduleData);
                    if (!latestUrl) {
                        if (!cancelled) setHasConsultationRecord(false);
                        return;
                    }
                    const institutionResponse = await StandardizedApi.get(latestUrl);
                    if (cancelled) return;
                    setHasConsultationRecord(
                        hasInstitutionLinkLatestLog(institutionResponse, scheduleData)
                    );
                    return;
                }
                const res = await StandardizedApi.get(
                    '/api/v1/schedules/consultation-records',
                    { consultationId: String(scheduleId) }
                );
                if (cancelled) return;
                const records = Array.isArray(res?.records) ? res.records : [];
                setHasConsultationRecord(records.length > 0);
            } catch (e) {
                if (cancelled) return;
                console.warn('상담일지 작성 여부 조회 실패:', e);
                setHasConsultationRecord(null);
            }
        })();
        return () => {
            cancelled = true;
        };
    }, [
        isOpen,
        canOpenConsultationLog,
        scheduleData?.id,
        scheduleData?.mappingId,
        scheduleData?.consultantClientMappingId,
        scheduleData?.paymentTiming,
        scheduleData?.mappingPaymentTiming,
        scheduleData?.clientEngagementType,
        scheduleData?.engagementType
    ]);

    useEffect(() => {
        if (!isOpen) {
            setPartyQuickView(null);
            setReassignMappingOpen(false);
        }
    }, [isOpen]);

    useEffect(() => {
        if (showCancelConfirm || showConfirmModal || loading) {
            setPartyQuickView(null);
        }
    }, [showCancelConfirm, showConfirmModal, loading]);

    useEffect(() => {
        if (!showCancelConfirm) {
            setCancellationCategory('');
        }
    }, [showCancelConfirm]);

    /** 코드값/한글 라벨 모두 고려해 공통코드 value로 정규화 */
    const getStatusCodeValue = (codeOrLabel) => {
        if (codeOrLabel == null || codeOrLabel === '') return codeOrLabel;
        const knownCodes = [
            'BOOKED',
            'CONFIRMED',
            'IN_PROGRESS',
            'COMPLETED',
            'CANCELLED',
            'VACATION',
            'AVAILABLE',
            'TENTATIVE_PENDING_PAYMENT'
        ];
        if (knownCodes.includes(String(codeOrLabel).trim())) return String(codeOrLabel).trim();
        const byValue = scheduleStatusOptions.find(opt => opt.value === codeOrLabel);
        if (byValue) return byValue.value;
        const byLabel = scheduleStatusOptions.find(opt => (opt.label && opt.label === codeOrLabel));
        if (byLabel) return byLabel.value;
        if (typeof codeOrLabel === 'string') {
            if (/취소|취소됨/.test(codeOrLabel)) return 'CANCELLED';
            if (/가예약|TENTATIVE_PENDING_PAYMENT|결제\s*대기\s*\(가예약\)/.test(codeOrLabel)) {
                return 'TENTATIVE_PENDING_PAYMENT';
            }
            if (/진행\s*중/.test(codeOrLabel)) return 'IN_PROGRESS';
            if (/예약|예약됨/.test(codeOrLabel)) return 'BOOKED';
            if (/완료|완료됨/.test(codeOrLabel)) return 'COMPLETED';
            if (/확정|확정됨/.test(codeOrLabel)) return 'CONFIRMED';
            if (/휴가/.test(codeOrLabel)) return 'VACATION';
        }
        return codeOrLabel;
    };

    const isStatus = (currentStatus, targetStatus) => {
        if (currentStatus == null) return false;
        const currentCode = getStatusCodeValue(currentStatus);
        const targetCode = getStatusCodeValue(targetStatus);
        return currentCode === targetCode || currentStatus === targetStatus;
    };

    /**
     * 액션 분기·배지용 상태 해석: API 코드(statusCode) 우선, 표시용 status는 유효할 때만 사용.
     * @param {object} data 스케줄 표시 데이터
     * @returns {string|null}
     */
    const resolveStatusForActions = (data) => {
        if (!data) return null;
        const codeStr =
            data.statusCode != null && String(data.statusCode).trim() !== ''
                ? String(data.statusCode).trim()
                : null;
        if (codeStr) return codeStr;

        const st = data.status;
        const statusInvalid =
            st == null ||
            st === '' ||
            (typeof st === 'string' && st.trim() === '') ||
            st === t('schedule:ScheduleDetailModal.t_8916b639');
        if (!statusInvalid) {
            return st;
        }

        return codeStr;
    };

    const loadScheduleStatusCodes = useCallback(async() => {
        try {
            setLoadingCodes(true);
            const codes = await getCommonCodes('SCHEDULE_STATUS');
            
            if (codes && Array.isArray(codes) && codes.length > 0) {
                setScheduleStatusOptions(codes.map(code => ({
                    value: code.codeValue,
                    label: code.koreanName || code.codeLabel,
                    icon: code.icon || '📋',
                    color: code.colorCode || 'var(--mg-gray-500)',
                    description: code.codeDescription
                })));
            } else {
                setScheduleStatusOptions([]); // 하드코딩된 fallback 제거
            }
        } catch (error) {
            console.error('일정 상태 코드 로드 실패:', error);
            setScheduleStatusOptions([]);
            notificationManager.error(t('schedule:ScheduleDetailModal.t_e72bdf24'));
        } finally {
            setLoadingCodes(false);
        }
    }, []);

    useEffect(() => {
        if (isOpen) {
            loadScheduleStatusCodes();
        }
    }, [isOpen, loadScheduleStatusCodes]);

    /** 모달이 열릴 때 또는 다른 스케줄을 선택했을 때 로컬 오버라이드 초기화 */
    useEffect(() => {
        if (!isOpen || !scheduleData) {
            setLocalScheduleOverride(null);
        }
    }, [isOpen, scheduleData?.id]);

    useEffect(() => {
        setActiveDetailTab('detail');
        setClientNotesUnresolvedCount(0);
    }, [isOpen, scheduleData?.id]);

    const handleClientNotesSummary = useCallback((summary) => {
        const n = summary?.unresolvedCount;
        setClientNotesUnresolvedCount(typeof n === 'number' && !Number.isNaN(n) ? n : 0);
    }, []);

    const handlePartyQuickViewClose = useCallback((opts) => {
        const skipFocusRestore = opts?.skipFocusRestore === true;
        const v = partyQuickViewRef.current;
        setPartyQuickView(null);
        if (!skipFocusRestore) {
            queueMicrotask(() => {
                if (v === 'client') {
                    clientPartyTriggerRef.current?.focus();
                } else if (v === 'consultant') {
                    consultantPartyTriggerRef.current?.focus();
                }
            });
        }
    }, []);

    const handleOpenUserManagementFromParty = useCallback((type) => {
        handlePartyQuickViewClose({ skipFocusRestore: true });
        const dd = localScheduleOverride ?? scheduleData;
        let id;
        if (type === 'client') {
            id = dd?.clientId;
        } else if (type === 'consultant') {
            id = dd?.consultantId;
        }
        navigate(buildUserManagementOpenPath(type, id));
    }, [handlePartyQuickViewClose, navigate, localScheduleOverride, scheduleData]);

    const partyNameParse = useMemo(() => {
        const dd = localScheduleOverride ?? scheduleData;
        if (!dd) {
            return { parsedClientName: '', parsedConsultantName: '' };
        }
        let parsedConsultantName = dd.consultantName;
        let parsedClientName = dd.clientName;

        if ((!parsedConsultantName || parsedConsultantName === t('schedule:ScheduleDetailModal.t_44b8c965') || parsedConsultantName === 'undefined') &&
            (!parsedClientName || parsedClientName === t('schedule:ScheduleDetailModal.t_032787e1') || parsedClientName === 'undefined')) {
            const titleStr = toDisplayString(dd.title, '');
            if (titleStr && titleStr.includes(' - ')) {
                const names = titleStr.split(' - ');
                if (names.length === 2) {
                    parsedConsultantName = names[0].trim();
                    parsedClientName = names[1].trim();
                }
            }
        }

        return { parsedClientName, parsedConsultantName };
    }, [localScheduleOverride, scheduleData]);

    /**
     * 예약 취소 처리 (TDZ 방지: renderCancelConfirm에서 참조)
     */
    const handleCancelSchedule = async() => {
        try {
            setLoading(true);
            console.log('❌ 스케줄 취소 요청:', scheduleData?.id);
            const cancelledStatusOption = scheduleStatusOptions.find(opt =>
                opt.value === 'CANCELLED' || opt.label?.includes(t('schedule:ScheduleDetailModal.t_19b2d19b'))
            );
            const statusCode = cancelledStatusOption?.value ?? 'CANCELLED';
            const response = await StandardizedApi.put(`/api/v1/schedules/${scheduleData.id}`, {
                status: statusCode,
                description: t('schedule:ScheduleDetailModal.t_4da34051'),
                ...(cancellationCategory && { cancellationCategory })
            });
            if (response != null) {
                notificationManager.success(t('schedule:ScheduleDetailModal.t_f70065ae'));
                onScheduleUpdated?.();
                onClose();
            } else {
                throw new Error(t('schedule:ScheduleDetailModal.t_4659e40d'));
            }
        } catch (error) {
            console.error('❌ 예약 취소 실패:', error);
            notificationManager.error(resolveServerFailureMessage(t, error,
                'schedule:ScheduleDetailModal.t_dc4ce696', 'schedule:ScheduleDetailModal.t_4659e40d'));
        } finally {
            setLoading(false);
            setShowCancelConfirm(false);
        }
    };

    /**
     * 예약 확정 처리 (TDZ 방지: renderConfirmModal에서 참조)
     */
    const handleConfirmSchedule = async() => {
        if (!scheduleData?.id) {
            notificationManager.error(t('schedule:ScheduleDetailModal.t_70e5dfa5'));
            return;
        }
        setLoading(true);
        try {
            console.log('✅ 예약 확정 요청:', scheduleData.id);
            const response = await StandardizedApi.put(
                `/api/v1/schedules/${scheduleData.id}/confirm`,
                { adminNote: adminNote || t('schedule:ScheduleDetailModal.t_2709bbf3') }
            );
            if (response != null) {
                notificationManager.success(t('schedule:ScheduleDetailModal.t_cb46263d'));
                onScheduleUpdated?.();
                try {
                  window.dispatchEvent(new CustomEvent('admin-dashboard-refresh-stats'));
                } catch (e) {
                  // CustomEvent 미지원 등 무시
                }
                onClose();
            } else {
                throw new Error(t('schedule:ScheduleDetailModal.t_6e90da17'));
            }
        } catch (error) {
            console.error('❌ 예약 확정 실패:', error);
            notificationManager.error(resolveServerFailureMessage(t, error,
                'schedule:ScheduleDetailModal.t_fd96349e', 'schedule:ScheduleDetailModal.t_6e90da17'));
        } finally {
            setLoading(false);
            setShowConfirmModal(false);
            setAdminNote('');
        }
    };

    /**
     * 취소 확인 모달 (TDZ 방지: loading early return 전에 정의)
     */
    const renderCancelConfirm = () => (
        <UnifiedModal
            isOpen={showCancelConfirm}
            onClose={() => setShowCancelConfirm(false)}
            title={t('schedule:ScheduleDetailModal.t_98f3fec9')}
            size="large"
            variant="confirm"
            zIndex={SCHEDULE_DETAIL_Z_INDEX_CONFIRM}
            backdropClick={!loading}
            showCloseButton={!loading}
            loading={loading}
            className="mg-v2-ad-b0kla"
            actions={(
                <ActionBar align="end" gap="md" className="schedule-detail-modal__footer-actions">
                    <ActionBarButton
                        variant="outline"
                        onClick={() => setShowCancelConfirm(false)}
                        disabled={loading}
                    >
                        {t('schedule:ScheduleDetailModal.t_cfef357d')}
                    </ActionBarButton>
                    <ActionBarButton
                        variant="danger"
                        onClick={handleCancelSchedule}
                        loading={loading}
                        disabled={cancelMapping.loading}
                    >
                        {t('schedule:ScheduleDetailModal.t_dd7bb7ae')}
                    </ActionBarButton>
                </ActionBar>
            )}
        >
            <p>{t('schedule:ScheduleDetailModal.t_e45e3fc9')}</p>
            {cancelMapping.isMonthly && (
                <div className="mg-form-group" data-testid="schedule-cancel-category">
                    <span className="mg-v2-label">{SCHEDULE_CANCELLATION_UI.CATEGORY_LABEL}</span>
                    <BadgeSelect
                        options={SCHEDULE_CANCELLATION_CATEGORY_OPTIONS}
                        value={cancellationCategory}
                        onChange={setCancellationCategory}
                        disabled={loading}
                        aria-label={SCHEDULE_CANCELLATION_UI.CATEGORY_LABEL}
                    />
                    <p>{SCHEDULE_CANCELLATION_UI.CATEGORY_HINT}</p>
                </div>
            )}
        </UnifiedModal>
    );

    /**
     * 예약 확정 확인 모달 (TDZ 방지: loading early return 전에 정의)
     */
    const renderConfirmModal = () => (
        <UnifiedModal
            isOpen={showConfirmModal}
            onClose={() => setShowConfirmModal(false)}
            title={t('schedule:ScheduleDetailModal.t_a64e8746')}
            size="large"
            variant="confirm"
            zIndex={SCHEDULE_DETAIL_Z_INDEX_CONFIRM}
            backdropClick={!loading}
            showCloseButton={!loading}
            loading={loading}
            className="mg-v2-ad-b0kla"
            actions={(
                <ActionBar align="end" gap="md" className="schedule-detail-modal__footer-actions">
                    <ActionBarButton
                        variant="outline"
                        onClick={() => setShowConfirmModal(false)}
                        disabled={loading}
                    >
                        {t('common.actions.cancel')}
                    </ActionBarButton>
                    <ActionBarButton
                        variant="primary"
                        onClick={handleConfirmSchedule}
                        loading={loading}
                    >
                        {t('schedule:ScheduleDetailModal.t_55536106')}
                    </ActionBarButton>
                </ActionBar>
            )}
        >
            <p>{t('schedule:ScheduleDetailModal.t_31b8f8ba')}</p>
            <div className="mg-form-group">
                <label className="mg-v2-label">{t('schedule:ScheduleDetailModal.t_ba4baffb')}</label>
                <textarea
                    value={adminNote}
                    onChange={(e) => setAdminNote(e.target.value)}
                    placeholder={t('schedule:ScheduleDetailModal.t_2709bbf3')}
                    className="mg-v2-textarea mg-v2-input schedule-detail-modal__admin-note-input"
                />
            </div>
        </UnifiedModal>
    );

    if (!isOpen || !scheduleData) {
        return null;
    }

    // 로딩 오버레이
    if (loading) {
        return (
            <>
                <UnifiedModal
                    isOpen={true}
                    onClose={onClose}
                    title={t('schedule:ScheduleDetailModal.t_bd04d7e4')}
                    size="large"
                    loading={true}
                    showCloseButton={false}
                    backdropClick={false}
                    zIndex={SCHEDULE_DETAIL_Z_INDEX_MAIN}
                    className="mg-v2-ad-b0kla"
                />
                {showCancelConfirm && renderCancelConfirm()}
                {showConfirmModal && renderConfirmModal()}
            </>
        );
    }

/**
     * 상담 유형을 한글로 변환
     */
    const convertConsultationTypeToKorean = (consultationType) => {
        const typeMap = {
            'INDIVIDUAL': t('schedule:ScheduleDetailModal.t_efda14c0'),
            'COUPLE': t('schedule:ScheduleDetailModal.t_62b69843'),
            'FAMILY': t('schedule:ScheduleDetailModal.t_aaa928a6'),
            'INITIAL': t('schedule:ScheduleDetailModal.t_d90982dc'),
            'GROUP': t('schedule:ScheduleDetailModal.t_607ecaca')
        };
        return typeMap[consultationType] || consultationType || t('schedule:ScheduleDetailModal.t_8916b639');
    };

/**
     * 상태값을 한글로 변환 (코드값/한글 라벨 모두 처리, fallback 포함)
     */
    const convertStatusToKorean = (status) => {
        if (status == null || status === '') return t('schedule:ScheduleDetailModal.t_8916b639');
        const byValue = scheduleStatusOptions.find(opt => opt.value === status);
        if (byValue && byValue.label) return byValue.label;
        const byLabel = scheduleStatusOptions.find(opt => opt.label === status);
        if (byLabel && byLabel.label) return byLabel.label;
        const code = getStatusCodeValue(status);
        const fallbackMap = {
            CANCELLED: t('schedule:ScheduleDetailModal.t_3aa9e7ee'),
            BOOKED: t('schedule:ScheduleDetailModal.t_69692a2a'),
            COMPLETED: t('schedule:ScheduleDetailModal.t_1f74613e'),
            CONFIRMED: t('schedule:ScheduleDetailModal.t_b8a98744'),
            IN_PROGRESS: t('schedule:ScheduleDetailModal.statusInProgress'),
            VACATION: t('schedule:ScheduleDetailModal.t_4cdf9ae5'),
            AVAILABLE: t('schedule:ScheduleDetailModal.t_9614672b'),
            TENTATIVE_PENDING_PAYMENT: t('schedule:ScheduleDetailModal.t_35205a43')
        };
        return fallbackMap[code] || status || t('schedule:ScheduleDetailModal.t_8916b639');
    };

/**
     * 휴가 이벤트 여부 — FullCalendar `extendedProps.type === 'vacation'` 와 동일 SSOT
     * (모달에는 extendedProps 없음 → `calendarEventType` 또는 레거시 `type` 필드로 전달)
     */
    const isVacationEvent = () => {
        const dd = localScheduleOverride ?? scheduleData;
        if (!dd) return false;
        if (dd.calendarEventType === CALENDAR_EXTENDED_TYPE_VACATION) return true;
        if (dd.type === CALENDAR_EXTENDED_TYPE_VACATION) return true;
        return false;
    };

/**
     * 휴가 유형을 표시용으로 변환
     */
    const getVacationTypeDisplay = (vacationType) => {
        const typeMap = {
            'ALL_DAY': t('schedule:ScheduleDetailModal.t_c59d51f5'),
            'FULL_DAY': t('schedule:ScheduleDetailModal.t_c59d51f5'),
            'MORNING': t('schedule:ScheduleDetailModal.t_31408297'),
            'MORNING_HALF_1': t('schedule:ScheduleDetailModal.t_64e76ae5'),
            'MORNING_HALF_2': t('schedule:ScheduleDetailModal.t_ebbd7667'),
            'AFTERNOON': t('schedule:ScheduleDetailModal.t_5a929057'),
            'AFTERNOON_HALF_1': t('schedule:ScheduleDetailModal.t_96dea9f3'),
            'AFTERNOON_HALF_2': t('schedule:ScheduleDetailModal.t_63c6a9c2'),
            'CUSTOM_TIME': t('schedule:ScheduleDetailModal.t_a5e8754f')
        };
        return typeMap[vacationType] || t('schedule:ScheduleDetailModal.t_81a22ad8');
    };

    /**
     * 상태 변경 처리
     * 성공 시 응답으로 모달 표시 데이터를 갱신해, 부모가 목록만 갱신해도 버튼/상태가 올바르게 보이도록 함.
     */
    const handleStatusChange = async(newStatus) => {
        try {
            setLoading(true);
            console.log('📝 스케줄 상태 변경:', scheduleData.id, newStatus);

            const response = await StandardizedApi.put(`/api/v1/schedules/${scheduleData.id}`, {
                status: newStatus
            });

            if (response != null) {
                notificationManager.success(t('schedule:ScheduleDetailModal.t_decb7579'));
                onScheduleUpdated?.();
                if (newStatus === 'CONFIRMED') {
                  try {
                    window.dispatchEvent(new CustomEvent('admin-dashboard-refresh-stats'));
                  } catch (e) {
                    // CustomEvent 미지원 등 무시
                  }
                }
                const merged = {
                    ...scheduleData,
                    ...(typeof response === 'object' && response !== null ? response : {}),
                    status: (response && response.status) || newStatus,
                    statusCode: (response && response.status) || newStatus
                };
                setLocalScheduleOverride(merged);
            } else {
                throw new Error(response?.message || t('schedule:ScheduleDetailModal.t_6a68eb67'));
            }
        } catch (error) {
            console.error('❌ 상태 변경 실패:', error);
            if (isScheduleSessionNotStartedError(error)) {
                notificationManager.error(t('schedule:ScheduleDetailModal.completeBeforeStartTooltip'));
                return;
            }
            notificationManager.error(resolveServerFailureMessage(t, error,
                'schedule:ScheduleDetailModal.t_d034ac4a', 'schedule:ScheduleDetailModal.t_6a68eb67'));
        } finally {
            setLoading(false);
        }
    };

/**
     * 상담일지 작성 처리
     */
    const handleWriteConsultationLog = () => {
        if (!scheduleData?.id) {
            notificationManager.error(t('schedule:ScheduleDetailModal.t_70e5dfa5'));
            return;
        }
        
        console.log('📝 상담일지 작성 요청:', scheduleData.id);
        onClose();
        onConsultationLogOpen?.(scheduleData);
    };

/**
     * 상담일지 보기/수정 — ConsultationLogModal 즉시 오픈 우선 (작성 버튼과 동일).
     * onConsultationLogOpen 이 없을 때만 목록 deep link navigate fallback.
     */
    const handleOpenConsultationLogView = () => {
        if (!scheduleData?.id) {
            notificationManager.error(t('schedule:ScheduleDetailModal.t_70e5dfa5'));
            return;
        }
        onClose();
        if (resolveConsultationLogOpenStrategy(onConsultationLogOpen) === 'modal') {
            onConsultationLogOpen(scheduleData);
            return;
        }
        const data = localScheduleOverride ?? scheduleData;
        const sessionDate = toIsoDateString(
            data.sessionDate || data.date || data.apiDate
        );
        const params = new URLSearchParams();
        if (data.id != null) {
            params.set('scheduleId', String(data.id));
        }
        if (sessionDate) {
            params.set('date', sessionDate);
        }
        if (data.clientId != null) {
            params.set('clientId', String(data.clientId));
        }
        const queryString = params.toString();
        const target = queryString
            ? `${ADMIN_ROUTES.CONSULTATION_LOGS}?${queryString}`
            : ADMIN_ROUTES.CONSULTATION_LOGS;
        navigate(target);
    };


/**
     * 예약 변경 — 부모에서 재예약 모달 오픈
     */
    const handleEditSchedule = () => {
        if (!scheduleData?.id) {
            notificationManager.error(t('schedule:ScheduleDetailModal.t_70e5dfa5'));
            return;
        }

        if (onScheduleUpdated) {
            onScheduleUpdated('edit', scheduleData);
        }

        onClose();
    };

    const canRescheduleByRole = RoleUtils.isAdmin(user);
    const canReassignMapping = RoleUtils.isAdmin(user);
    /** 완료·취소 → BOOKED 되돌리기: 관리자·사무원만 (상담사 숨김) */
    const canRevertToBookedByRole = RoleUtils.isAdmin(user) || RoleUtils.isStaff(user);

    if (!isOpen) return null;

    const displayData = localScheduleOverride ?? scheduleData;
    const statusForDisplay = resolveStatusForActions(displayData) ?? displayData.status;
    const statusCodeForActions = getStatusCodeValue(resolveStatusForActions(displayData));
    const paymentActions = resolveScheduleDetailPaymentActions(displayData, { user });
    const showConfirmFallback = canShowScheduleConfirm({ schedule: displayData, user });
    const showRescheduleAction = shouldShowRescheduleAction(
        statusCodeForActions,
        canRescheduleByRole,
        isVacationEvent(),
        isClient
    ) && paymentActions.showReschedule;
    const showNotesTab = !isVacationEvent() && (RoleUtils.isAdmin(user) || RoleUtils.isStaff(user));
    const canPartyQuickSummary = showNotesTab;
    const { parsedClientName, parsedConsultantName } = partyNameParse;
    const sessionInfo = resolveModalSessionInfo(displayData);
    const sessionSequence = resolveModalSessionSequence(displayData);
    const lifetimeSessionInfo = resolveModalLifetimeSessionInfo(displayData);
    const lifetimeSessionPast = lifetimeSessionInfo.past;
    const lifetimeSessionCurrent = lifetimeSessionInfo.current;
    const lifetimeSessionTotal = lifetimeSessionInfo.total;
    const consultationLogEntry = resolveScheduleConsultationLogEntry({
        statusCode: statusCodeForActions,
        hasConsultationRecord,
        isVacation: isVacationEvent(),
        canAccessBody: canOpenConsultationLog
    });
    const completeActionAllowed = canCompleteScheduleNow({
        date: displayData.apiDate ?? displayData.sessionDate ?? displayData.date,
        startTime: displayData.apiStartTime ?? displayData.startTime
    });

    const buildPartySummaryRows = (kind) => {
        const dash = SCHEDULE_DETAIL_DISPLAY_PLACEHOLDER;
        const datePart = toDisplayString(
            displayData.sessionDate || displayData.date || displayData.apiDate,
            ''
        ).trim();
        const timePart = `${toDisplayString(displayData.startTime, '').trim()}–${toDisplayString(displayData.endTime, '').trim()}`.trim();
        const dateTimeLine = [datePart, timePart].filter(Boolean).join(' ') || dash;
        const statusLine = toDisplayString(convertStatusToKorean(statusForDisplay), dash);
        const typeLine = displayData.consultationTypeCode
            ? toDisplayString(convertConsultationTypeToKorean(displayData.consultationTypeCode), dash)
            : toDisplayString(displayData.consultationType, dash);

        if (kind === 'client') {
            const clientPhoneRaw =
                displayData.clientPhone || displayData.clientMobile || displayData.phone;
            const clientEmailRaw = displayData.clientEmail || displayData.email;
            const plateRaw = displayData.vehiclePlate;
            const plateTrimmed = plateRaw != null ? String(plateRaw).trim() : '';
            const rows = [
                { label: t('schedule:ScheduleDetailModal.t_9aa18e50'), value: toDisplayString(parsedClientName, dash) },
                { label: t('schedule:ScheduleDetailModal.t_7db258e6'), value: toDisplayString(displayData.clientId, dash) },
                {
                    label: t('schedule:ScheduleDetailModal.t_4374db90'),
                    value: toDisplayString(
                        applyPartyPiiPolicy(clientPhoneRaw, 'phone', user),
                        dash
                    )
                },
                {
                    label: t('schedule:ScheduleDetailModal.t_3c37764a'),
                    value: toDisplayString(applyPartyPiiPolicy(clientEmailRaw, 'email', user), dash)
                },
                { label: t('schedule:ScheduleDetailModal.t_27e729aa'), value: statusLine },
                { label: t('schedule:ScheduleDetailModal.t_c6c6281f'), value: typeLine },
                { label: t('schedule:ScheduleDetailModal.t_abfcf6cf'), value: dateTimeLine }
            ];
            if (plateTrimmed) {
                rows.splice(4, 0, {
                    label: t('schedule:ScheduleDetailModal.vehiclePlateLabel'),
                    value: toDisplayString(plateTrimmed, dash)
                });
            }
            return rows;
        }

        const consultantPlateRaw = displayData.consultantVehiclePlate;
        const consultantPlateTrimmed =
            consultantPlateRaw != null ? String(consultantPlateRaw).trim() : '';
        const consultantRows = [
            { label: t('schedule:ScheduleDetailModal.t_9aa18e50'), value: toDisplayString(parsedConsultantName, dash) },
            { label: t('schedule:ScheduleDetailModal.t_7db258e6'), value: toDisplayString(displayData.consultantId, dash) },
            {
                label: t('schedule:ScheduleDetailModal.t_4374db90'),
                value: toDisplayString(
                    applyPartyPiiPolicy(displayData.consultantPhone, 'phone', user),
                    dash
                )
            },
            {
                label: t('schedule:ScheduleDetailModal.t_3c37764a'),
                value: toDisplayString(
                    applyPartyPiiPolicy(displayData.consultantEmail, 'email', user),
                    dash
                )
            },
            { label: t('schedule:ScheduleDetailModal.t_27e729aa'), value: statusLine },
            { label: t('schedule:ScheduleDetailModal.t_c6c6281f'), value: typeLine },
            { label: t('schedule:ScheduleDetailModal.t_abfcf6cf'), value: dateTimeLine }
        ];
        if (consultantPlateTrimmed) {
            consultantRows.splice(4, 0, {
                label: t('schedule:ScheduleDetailModal.consultantVehiclePlateLabel'),
                value: toDisplayString(consultantPlateTrimmed, dash)
            });
        }
        return consultantRows;
    };

    const effectiveTab = showNotesTab && activeDetailTab === 'notes' ? 'notes' : 'detail';

    /** 입금 전 가예약(TENTATIVE_PENDING_PAYMENT)은 예약됨(BOOKED)과 동일한 관리 액션(변경·확정·취소) */
    const isBookedOrTentativePending = () => {
        const s = resolveStatusForActions(displayData);
        return isStatus(s, 'BOOKED') || isStatus(s, 'TENTATIVE_PENDING_PAYMENT');
    };

    /** 확정(CONFIRMED)·상담 시작 후(IN_PROGRESS) 동일 푸터 액션(일지·완료·취소·예약변경) */
    const isConfirmedOrInProgress = () => {
        const s = resolveStatusForActions(displayData);
        return isStatus(s, 'CONFIRMED') || isStatus(s, 'IN_PROGRESS');
    };

    const renderMainActions = () => {
        if (isVacationEvent()) {
            return (
                <div className="schedule-detail-modal__footer-msg">
                    <p className="schedule-detail-modal__footer-msg-lead">
                        {t('schedule:ScheduleDetailModal.t_cb2cab8e')}
                    </p>
                    <p className="schedule-detail-modal__footer-msg-sub">
                        {t('schedule:ScheduleDetailModal.t_d403d748')}
                    </p>
                </div>
            );
        }
        if (isClient) {
            return (
                <div className="schedule-detail-modal__footer-msg schedule-detail-modal__footer-msg--client">
                    <p className="schedule-detail-modal__footer-msg-lead schedule-detail-modal__footer-msg-lead--neutral">
                        {t('schedule:ScheduleDetailModal.t_43407f7e')}
                    </p>
                    <p className="schedule-detail-modal__footer-msg-sub">
                        {t('schedule:ScheduleDetailModal.t_d8085f4b')}
                    </p>
                </div>
            );
        }

        /** 상담일지 진입 버튼 하나 — 일지 있으면 「보기/수정」, 없으면 「작성」(공통 규칙). */
        const renderConsultationLogEntryButton = (writeTestId) => {
            if (!consultationLogEntry.visible) {
                return null;
            }
            if (consultationLogEntry.mode === CONSULTATION_LOG_ENTRY_MODE.VIEW) {
                return (
                    <ActionBarButton
                        variant="outline"
                        className="schedule-detail-modal__btn--log-link"
                        onClick={handleOpenConsultationLogView}
                        disabled={loading}
                        aria-label={t(
                            'schedule:ScheduleDetailModal.openConsultationLogViewAria',
                            { date: toIsoDateString(displayData.sessionDate || displayData.date || displayData.apiDate) || '' }
                        )}
                        data-testid="schedule-detail-open-consultation-log"
                    >
                        {t('schedule:ScheduleDetailModal.openConsultationLogView')}
                    </ActionBarButton>
                );
            }
            return (
                <ActionBarButton
                    variant="outline"
                    onClick={handleWriteConsultationLog}
                    disabled={loading}
                    data-testid={writeTestId}
                >
                    {t('schedule:ScheduleDetailModal.t_a0658140')}
                </ActionBarButton>
            );
        };

        const renderRescheduleButton = () => (
            showRescheduleAction ? (
                <ActionBarButton
                    variant="outline"
                    onClick={handleEditSchedule}
                    disabled={loading}
                    data-testid="schedule-detail-reschedule"
                >
                    {t('schedule:ScheduleDetailModal.t_a8136a0a')}
                </ActionBarButton>
            ) : null
        );

        const handleCheckoutSameDayClick = () => {
            if (typeof onCheckoutSameDay !== 'function') {
                return;
            }
            onCheckoutSameDay(displayData);
            onClose();
        };

        return (
            <>
                {paymentActions.showSameDayPaymentActivation ? (
                    <>
                        {renderConsultationLogEntryButton('schedule-detail-write-consultation-log-tentative')}
                        {typeof onCheckoutSameDay === 'function' ? (
                            <ActionBarButton
                                variant="primary"
                                onClick={handleCheckoutSameDayClick}
                                disabled={loading}
                                data-testid="schedule-detail-checkout-same-day"
                            >
                                {t('admin:mapping.card.actions.checkoutSameDayPayment')}
                            </ActionBarButton>
                        ) : showConfirmFallback ? (
                            <ActionBarButton
                                variant="primary"
                                onClick={() => setShowConfirmModal(true)}
                                disabled={loading}
                                data-testid="schedule-detail-confirm-fallback"
                            >
                                {t('schedule:ScheduleDetailModal.t_a64e8746')}
                            </ActionBarButton>
                        ) : null}
                        {paymentActions.showCancel && (
                            <ActionBarButton
                                variant="danger"
                                onClick={() => setShowCancelConfirm(true)}
                                disabled={loading}
                            >
                                {t('schedule:ScheduleDetailModal.t_7f40dc74')}
                            </ActionBarButton>
                        )}
                    </>
                ) : isBookedOrTentativePending() && (
                    <>
                        {renderRescheduleButton()}
                        {renderConsultationLogEntryButton('schedule-detail-write-consultation-log-tentative')}
                        {paymentActions.showScheduleConfirm && (
                            <ActionBarButton
                                variant="primary"
                                onClick={() => setShowConfirmModal(true)}
                                disabled={loading}
                            >
                                {t('schedule:ScheduleDetailModal.t_a64e8746')}
                            </ActionBarButton>
                        )}
                        {paymentActions.showCancel && (
                            <ActionBarButton
                                variant="danger"
                                onClick={() => setShowCancelConfirm(true)}
                                disabled={loading}
                            >
                                {t('schedule:ScheduleDetailModal.t_7f40dc74')}
                            </ActionBarButton>
                        )}
                    </>
                )}
                {isConfirmedOrInProgress() && (() => {
                    const completedStatus = scheduleStatusOptions.find(opt =>
                        opt.value === 'COMPLETED' || opt.label?.includes(t('schedule:ScheduleDetailModal.t_8d868037'))
                    )?.value || 'COMPLETED';
                    return (
                        <>
                            {renderRescheduleButton()}
                            {renderConsultationLogEntryButton('schedule-detail-write-consultation-log')}
                            <ActionBarButton
                                variant="primary"
                                onClick={() => handleStatusChange(completedStatus)}
                                disabled={loading || !completeActionAllowed}
                                title={completeActionAllowed
                                    ? undefined
                                    : t('schedule:ScheduleDetailModal.completeBeforeStartTooltip')}
                                data-testid="schedule-detail-complete"
                            >
                                {t('schedule:ScheduleDetailModal.t_a9f9a032')}
                            </ActionBarButton>
                            <ActionBarButton
                                variant="danger"
                                onClick={() => setShowCancelConfirm(true)}
                                disabled={loading}
                            >
                                {t('schedule:ScheduleDetailModal.t_7f40dc74')}
                            </ActionBarButton>
                        </>
                    );
                })()}
                {isStatus(resolveStatusForActions(displayData), 'COMPLETED') && (() => {
                    const bookedStatus = scheduleStatusOptions.find(opt =>
                        opt.value === 'BOOKED' || opt.label?.includes(t('schedule:ScheduleDetailModal.t_17f4b478'))
                    )?.value || 'BOOKED';
                    return (
                        <>
                            {renderConsultationLogEntryButton('schedule-detail-write-consultation-log-completed')}
                            {canRevertToBookedByRole && (
                                <ActionBarButton
                                    variant="outline"
                                    onClick={() => handleStatusChange(bookedStatus)}
                                    disabled={loading}
                                    data-testid="schedule-detail-revert-to-booked"
                                >
                                    {t('schedule:ScheduleDetailModal.t_2b4049c1')}
                                </ActionBarButton>
                            )}
                        </>
                    );
                })()}
                {isStatus(resolveStatusForActions(displayData), 'CANCELLED') && canRevertToBookedByRole && (() => {
                    const bookedStatus = scheduleStatusOptions.find(opt =>
                        opt.value === 'BOOKED' || opt.label?.includes(t('schedule:ScheduleDetailModal.t_17f4b478'))
                    )?.value || 'BOOKED';
                    return (
                        <ActionBarButton
                            variant="outline"
                            onClick={() => handleStatusChange(bookedStatus)}
                            disabled={loading}
                            data-testid="schedule-detail-revert-to-booked"
                        >
                            {t('schedule:ScheduleDetailModal.t_2b4049c1')}
                        </ActionBarButton>
                    );
                })()}
            </>
        );
    };

    return (
        <>
            {/* 메인 스케줄 상세 모달 */}
            <UnifiedModal
                isOpen={isOpen}
                onClose={onClose}
                title={t('schedule:ScheduleDetailModal.t_9cd38a93')}
                size="large"
                backdropClick={true}
                showCloseButton={true}
                zIndex={SCHEDULE_DETAIL_Z_INDEX_MAIN}
                closeOnEscape={!partyQuickView && !reassignMappingOpen}
                className="mg-v2-ad-b0kla schedule-detail-modal"
                actions={(
                    <ActionBar
                        align="end"
                        gap="md"
                        className="schedule-detail-modal__footer-actions mg-v2-ad-b0kla__modal-actions"
                    >
                        {renderMainActions()}
                    </ActionBar>
                )}
            >
                {showNotesTab ? (
                    <SegmentedTabs
                        ariaLabel={t('schedule:ScheduleDetailModal.t_b07dbada')}
                        items={[
                            {
                                value: 'detail',
                                label: t('schedule:ScheduleDetailModal.t_bb446431')
                            },
                            {
                                value: 'notes',
                                label: '특이사항',
                                badge: clientNotesUnresolvedCount > 0 ? clientNotesUnresolvedCount : undefined
                            }
                        ]}
                        activeValue={activeDetailTab}
                        onChange={setActiveDetailTab}
                        size="sm"
                        className="schedule-detail-modal__tabs"
                    />
                ) : null}
                {effectiveTab === 'notes' ? (
                    <ScheduleClientNotesSection
                        scheduleData={displayData}
                        user={user}
                        onSummaryChange={handleClientNotesSummary}
                    />
                ) : (
                <div className="mg-v2-ad-modal__section">
                    {showNotesTab ? (
                        <div className="schedule-detail-modal__persist-note-hint" role="note">
                            <SafeText>
                                {toDisplayString(
                                    t('schedule:ScheduleDetailModal.t_a00dbe79'),
                                    ''
                                )}
                            </SafeText>
                        </div>
                    ) : null}
                    <div className="schedule-detail-modal__summary-strip">
                        <div className="schedule-detail-modal__summary-item">
                            <span className="schedule-detail-modal__summary-label">{t('common.labels.status')}</span>
                            <StatusBadge status={getStatusCodeValue(statusForDisplay)}>
                                {toDisplayString(convertStatusToKorean(statusForDisplay), SCHEDULE_DETAIL_DISPLAY_PLACEHOLDER)}
                            </StatusBadge>
                            <EngagementTypeBadge source={displayData} />
                        </div>
                        <div className="schedule-detail-modal__summary-item">
                            <span className="schedule-detail-modal__summary-label">{t('schedule:ScheduleDetailModal.t_80577c5f')}</span>
                            <span className="schedule-detail-modal__summary-value">
                                <SafeText>{isVacationEvent() ? getVacationTypeDisplay(displayData.vacationType) : convertConsultationTypeToKorean(displayData.consultationType)}</SafeText>
                            </span>
                        </div>
                        <div className="schedule-detail-modal__summary-item">
                            <span className="schedule-detail-modal__summary-label">{t('schedule:ScheduleDetailModal.t_6c35133c')}</span>
                            <span className="schedule-detail-modal__summary-value">
                                <SafeText>{displayData.startTime}</SafeText> - <SafeText>{displayData.endTime}</SafeText>
                            </span>
                        </div>
                        {!isVacationEvent() && sessionSequence !== null && (
                            <div
                                className="schedule-detail-modal__summary-item schedule-detail-modal__summary-item--session-sequence"
                                data-testid="schedule-detail-session-sequence"
                            >
                                <span className="schedule-detail-modal__summary-label">
                                    {t('schedule:ScheduleDetailModal.sessionSequenceLabel')}
                                </span>
                                <span className="schedule-detail-modal__summary-value">
                                    <SafeText>{formatSessionSequenceLabel(sessionSequence)}</SafeText>
                                </span>
                            </div>
                        )}
                        {!isVacationEvent() && sessionInfo.total !== null && sessionInfo.used !== null && (
                            <div
                                className="schedule-detail-modal__summary-item schedule-detail-modal__summary-item--sessions"
                                data-testid="schedule-detail-session-info"
                            >
                                <span className="schedule-detail-modal__summary-label">
                                    {t('schedule:ScheduleDetailModal.sessionInfoLabel')}
                                </span>
                                <span className="schedule-detail-modal__summary-value">
                                    <SafeText>
                                        {t('schedule:ScheduleDetailModal.sessionInfoValue', {
                                            used: sessionInfo.used,
                                            total: sessionInfo.total,
                                            remaining: sessionInfo.remaining
                                        })}
                                    </SafeText>
                                </span>
                            </div>
                        )}
                        {!isVacationEvent() && lifetimeSessionTotal !== null && (
                            <div
                                className="schedule-detail-modal__summary-item schedule-detail-modal__summary-item--lifetime-sessions"
                                data-testid="schedule-detail-lifetime-session-info"
                            >
                                <span className="schedule-detail-modal__summary-label">
                                    {t('schedule:ScheduleDetailModal.lifetimeSessionInfoLabel')}
                                </span>
                                <span className="schedule-detail-modal__summary-value">
                                    <SafeText>
                                        {t('schedule:ScheduleDetailModal.lifetimeSessionInfoValue', {
                                            past: lifetimeSessionPast,
                                            current: lifetimeSessionCurrent,
                                            total: lifetimeSessionTotal
                                        })}
                                    </SafeText>
                                </span>
                            </div>
                        )}
                        {showNotesTab && (
                            <div className="schedule-detail-modal__summary-item">
                                <span className="schedule-detail-modal__summary-label">{t('schedule:ScheduleDetailModal.t_e5261918')}</span>
                                <span className="schedule-detail-modal__summary-value">
                                    <SafeText>
                                        {toSafeNumber(clientNotesUnresolvedCount, 0) > 0
                                            ? t('schedule:ScheduleDetailModal.t_bb03a4c6', {
                                                unresolvedCount: toSafeNumber(clientNotesUnresolvedCount, 0)
                                            })
                                            : t('schedule:ScheduleDetailModal.t_d58fa73a')}
                                    </SafeText>
                                </span>
                            </div>
                        )}
                    </div>

                    {!isVacationEvent() && (
                            <div className="schedule-detail-modal__parties">
                                {canPartyQuickSummary && displayData.clientId ? (
                                    <ProfileCard
                                        ref={clientPartyTriggerRef}
                                        variant="compact"
                                        avatar={{ displayName: parsedClientName }}
                                        name={<SafeText fallback="내담자 정보 없음">{parsedClientName}</SafeText>}
                                        badges={<span className="schedule-detail-modal__party-role-label">{t('common.labels.client')}</span>}
                                        onClick={() => setPartyQuickView('client')}
                                        className="schedule-detail-modal__party-card--trigger"
                                        aria-haspopup="dialog"
                                        aria-expanded={partyQuickView === 'client'}
                                        aria-label={`내담자 요약 열기, ${toDisplayString(parsedClientName, '내담자')}`}
                                        renderActions={() => (
                                            <span className="schedule-detail-modal__party-card-hint">{t('schedule:ScheduleDetailModal.t_c72a6f07')}</span>
                                        )}
                                    />
                                ) : (
                                    <ProfileCard
                                        variant="compact"
                                        avatar={{ displayName: parsedClientName }}
                                        name={<SafeText fallback="내담자 정보 없음">{parsedClientName}</SafeText>}
                                        badges={<span className="schedule-detail-modal__party-role-label">{t('common.labels.client')}</span>}
                                        renderActions={canPartyQuickSummary ? () => (
                                            <span className="schedule-detail-modal__party-link--disabled">{t('schedule:ScheduleDetailModal.t_e870adbf')}</span>
                                        ) : undefined}
                                    />
                                )}
                                {canPartyQuickSummary && displayData.consultantId ? (
                                    <ProfileCard
                                        ref={consultantPartyTriggerRef}
                                        variant="compact"
                                        avatar={{ displayName: parsedConsultantName }}
                                        name={<SafeText fallback="상담사 정보 없음">{parsedConsultantName}</SafeText>}
                                        badges={
                                          <span className="schedule-detail-modal__party-role-label">
                                            {getProfessionalProviderTypeLabel(displayData.consultantProfessionalProviderTypeCode) || t('schedule:ScheduleDetailModal.t_293bb79c')}
                                          </span>
                                        }
                                        onClick={() => setPartyQuickView('consultant')}
                                        className="schedule-detail-modal__party-card--trigger"
                                        aria-haspopup="dialog"
                                        aria-expanded={partyQuickView === 'consultant'}
                                        aria-label={`상담사 요약 열기, ${toDisplayString(parsedConsultantName, '상담사')}`}
                                        renderActions={() => (
                                            <span className="schedule-detail-modal__party-card-hint">{t('schedule:ScheduleDetailModal.t_c72a6f07')}</span>
                                        )}
                                    />
                                ) : (
                                    <ProfileCard
                                        variant="compact"
                                        avatar={{ displayName: parsedConsultantName }}
                                        name={<SafeText fallback="상담사 정보 없음">{parsedConsultantName}</SafeText>}
                                        badges={
                                          <span className="schedule-detail-modal__party-role-label">
                                            {getProfessionalProviderTypeLabel(displayData.consultantProfessionalProviderTypeCode) || t('schedule:ScheduleDetailModal.t_293bb79c')}
                                          </span>
                                        }
                                        renderActions={canPartyQuickSummary ? () => (
                                            <span className="schedule-detail-modal__party-link--disabled">{t('schedule:ScheduleDetailModal.t_e870adbf')}</span>
                                        ) : undefined}
                                    />
                                )}
                                {canReassignMapping && (displayData.mappingId != null || displayData.consultationMappingId != null) ? (
                                    <div className="schedule-detail-modal__reassign-cta">
                                        <ActionBarButton
                                            variant="outline"
                                            onClick={() => setReassignMappingOpen(true)}
                                            disabled={loading}
                                            data-testid="schedule-detail-reassign-mapping"
                                        >
                                            {t('schedule:ScheduleDetailModal.reassignMappingCta', {
                                                defaultValue: REASSIGN_UI.CTA
                                            })}
                                        </ActionBarButton>
                                    </div>
                                ) : null}
                            </div>
                    )}

                    <div className="section-content schedule-detail-modal__detail-rows">
                        <ClientSummaryField label={t('schedule:ScheduleDetailModal.t_bff20dc3')} className="schedule-detail-modal__detail-row">
                            <SafeText>{displayData.title}</SafeText>
                        </ClientSummaryField>
                        {!isVacationEvent() && resolveMappingPackageDisplayName(displayData) ? (
                            <ClientSummaryField
                                label={t('schedule:ScheduleDetailModal.packageLabel')}
                                className="schedule-detail-modal__detail-row"
                            >
                                <span data-testid="schedule-detail-package-name">
                                    <SafeText>{resolveMappingPackageDisplayName(displayData)}</SafeText>
                                </span>
                            </ClientSummaryField>
                        ) : null}
                        {!isVacationEvent() && (() => {
                            const plateRaw = displayData.vehiclePlate;
                            const plateTrimmed = plateRaw != null ? String(plateRaw).trim() : '';
                            const consultantPlateRaw = displayData.consultantVehiclePlate;
                            const consultantPlateTrimmed =
                                consultantPlateRaw != null ? String(consultantPlateRaw).trim() : '';
                            return (
                                <>
                                    {plateTrimmed ? (
                                        <ClientSummaryField
                                            label={t('schedule:ScheduleDetailModal.vehiclePlateLabel')}
                                            className="schedule-detail-modal__detail-row"
                                        >
                                            <SafeText>{plateTrimmed}</SafeText>
                                        </ClientSummaryField>
                                    ) : canPartyQuickSummary && displayData.clientId ? (
                                        <ClientSummaryField
                                            label={t('schedule:ScheduleDetailModal.vehiclePlateLabel')}
                                            className="schedule-detail-modal__detail-row"
                                        >
                                            <ActionBarButton
                                                variant="outline"
                                                onClick={() => setVehiclePlateRegisterOpen(true)}
                                            >
                                                {t('schedule:ScheduleDetailModal.vehiclePlateRegisterCta')}
                                            </ActionBarButton>
                                        </ClientSummaryField>
                                    ) : null}
                                    {consultantPlateTrimmed ? (
                                        <ClientSummaryField
                                            label={t('schedule:ScheduleDetailModal.consultantVehiclePlateLabel')}
                                            className="schedule-detail-modal__detail-row"
                                        >
                                            <SafeText>{consultantPlateTrimmed}</SafeText>
                                        </ClientSummaryField>
                                    ) : canPartyQuickSummary && displayData.consultantId ? (
                                        <ClientSummaryField
                                            label={t('schedule:ScheduleDetailModal.consultantVehiclePlateLabel')}
                                            className="schedule-detail-modal__detail-row"
                                        >
                                            <SafeText>
                                                {t('schedule:ScheduleDetailModal.vehiclePlateUnregistered')}
                                            </SafeText>
                                        </ClientSummaryField>
                                    ) : null}
                                </>
                            );
                        })()}
                        {isVacationEvent() && (
                            <ClientSummaryField label={t('schedule:ScheduleDetailModal.t_772af33f')} className="schedule-detail-modal__detail-row">
                                <SafeText fallback="사유 없음">{displayData.description ?? displayData.reason}</SafeText>
                            </ClientSummaryField>
                        )}
                    </div>
                </div>
                )}
            </UnifiedModal>

            {showCancelConfirm && renderCancelConfirm()}
            {showConfirmModal && renderConfirmModal()}

            {canPartyQuickSummary && partyQuickView ? (
                <SchedulePartyQuickViewModal
                    isOpen
                    onClose={() => handlePartyQuickViewClose()}
                    title={partyQuickView === 'client' ? '내담자 요약' : t('schedule:ScheduleDetailModal.t_49b67be5')}
                    zIndex={SCHEDULE_DETAIL_Z_INDEX_PARTY_QUICK}
                    rows={buildPartySummaryRows(partyQuickView)}
                    userManagementType={partyQuickView}
                    onOpenInUserManagement={handleOpenUserManagementFromParty}
                />
            ) : null}

            {canPartyQuickSummary && displayData.clientId ? (
                <VehiclePlateQuickRegisterModal
                    isOpen={vehiclePlateRegisterOpen}
                    onClose={() => setVehiclePlateRegisterOpen(false)}
                    clientId={displayData.clientId}
                    clientName={parsedClientName}
                    zIndex={SCHEDULE_DETAIL_Z_INDEX_CONFIRM}
                    onRegistered={({ vehiclePlate }) => {
                        const base = localScheduleOverride ?? scheduleData;
                        setLocalScheduleOverride({
                            ...base,
                            vehiclePlate,
                            consultantVehiclePlate: base?.consultantVehiclePlate ?? null
                        });
                        if (typeof onScheduleUpdated === 'function') {
                            onScheduleUpdated();
                        }
                    }}
                />
            ) : null}

            {canReassignMapping ? (
                <ScheduleReassignMappingPanel
                    isOpen={reassignMappingOpen}
                    onClose={() => setReassignMappingOpen(false)}
                    schedule={displayData}
                    zIndex={SCHEDULE_DETAIL_Z_INDEX_CONFIRM}
                    onReassigned={(result) => {
                        if (result?.targetMappingId != null) {
                            const base = localScheduleOverride ?? scheduleData;
                            const nextPackageName =
                                result.targetPackageName
                                ?? result.packageName
                                ?? result.displayPackageName
                                ?? base?.packageName;
                            setLocalScheduleOverride({
                                ...base,
                                mappingId: result.targetMappingId,
                                totalSessions: result.targetTotalSessions ?? base?.totalSessions,
                                usedSessions: result.targetUsedSessions ?? base?.usedSessions,
                                remainingSessions:
                                    result.targetRemainingSessions ?? base?.remainingSessions,
                                sessionSequence: result.sessionSequence ?? base?.sessionSequence,
                                packageName: nextPackageName,
                                displayPackageName: nextPackageName
                            });
                        }
                        if (typeof onScheduleUpdated === 'function') {
                            onScheduleUpdated();
                        }
                    }}
                />
            ) : null}

            {/* 상담일지 작성 모달은 부모 컴포넌트에서 관리 */}
        </>
    );
};

export default ScheduleDetailModal;
export {
    resolveModalSessionInfo,
    resolveModalSessionSequence,
    resolveModalLifetimeSessionInfo,
    resolveConsultationLogOpenStrategy,
    shouldShowRescheduleAction,
    toIsoDateString,
    buildUserManagementOpenPath,
    RESCHEDULE_ACTION_ELIGIBLE_STATUSES
};
