import React, { useState, useEffect, useCallback } from 'react';
import { ICONS } from '../../constants/icons';

// T5 표준화 2026-05-21: API 경로 리터럴 → 로컬 상수 (운영 게이트 P0)
const API_SCHEDULES_CONSULTANT = '/api/v1/schedules/consultant';
const API_SCHEDULES_CLIENT_MAPPING_CHECK = '/api/v1/schedules/client/mapping/check';
const MAPPING_CHOICE_REQUIRED = '회기권과 월 정액이 함께 있습니다. 예약에 쓸 배정을 선택해 주세요.';
const MAPPING_CHOICE_LABEL = '차감할 배정';
const USAGE_TYPE_MONTHLY = 'MONTHLY_SUBSCRIPTION';

/** 월 정액과 회기권이 함께 있을 때만 선택을 강제한다. 회기권만 여러 개면 기존처럼 자동. */
const requiresMappingChoice = (candidates) => {
    if (!Array.isArray(candidates) || candidates.length < 2) {
        return false;
    }
    const hasMonthly = candidates.some((row) => row?.usageType === USAGE_TYPE_MONTHLY);
    const hasSessionPass = candidates.some((row) => row?.usageType !== USAGE_TYPE_MONTHLY);
    return hasMonthly && hasSessionPass;
};


const CheckIcon = ICONS.CHECK;
import CustomSelect from '../common/CustomSelect';
import ConsultantSelectionStep from './steps/ConsultantSelectionStep';
import ClientSelectionStep from './steps/ClientSelectionStep';
import ScheduleTimeSelectionPanel from './ScheduleTimeSelectionPanel';
import UnifiedModal from '../common/modals/UnifiedModal';
import ActionBar from '../common/ActionBar';
import ActionBarButton from '../common/ActionBarButton';
import notificationManager from '../../utils/notification';
import { useSession } from '../../contexts/SessionContext';
import StandardizedApi from '../../utils/standardizedApi';
import {
  getScheduleCreateInPastMessage,
  isScheduleMoveTargetKeyInPast,
  isSchedulePastTimeError,
  resolveScheduleMoveFailureMessage
} from '../../utils/scheduleMoveGuard';
import { resolveServerFailureMessage } from '../../utils/serverFailureMessage';
import '../../styles/modules/schedule-modal.css';
import '../admin/AdminDashboard/AdminDashboardB0KlA.css';
import './ScheduleB0KlA.css';
import SafeText from '../common/SafeText';
import EngagementTypeBadge from '../common/EngagementTypeBadge';
import { toDisplayString } from '../../utils/safeDisplay';
import { canRegisterSchedulerByRoleString } from '../../utils/scheduleRoleGuards';
import {
  MAPPING_STATUS_DEPOSIT_PENDING,
  MAPPING_STATUS_ACTIVE,
  isInstitutionLinkPaymentTiming,
  isSameDayCardPending
} from '../admin/mapping-management/constants/integratedScheduleSidebarFilterConstants';
import { assertExternalMappingDropAllowed, notifyExternalMappingDropBlocked } from '../../utils/scheduleExternalDropGuards';
import { useTranslation } from 'react-i18next';

/**
 * 새로운 디자인의 스케줄 생성 모달 컴포넌트
 * - CSS 클래스 상수 사용
 * - JavaScript 상수 사용
 * - 컴포넌트화 적용
 * - 현대적인 디자인
 * 
 * @author Core Solution
 * @version 2.0.0
 * @since 2025-01-05
 */
/**
 * @param {Object} [preFilledMapping] - 매칭 통합 화면에서 전달 시 상담사/내담자 자동 채움. { consultantId, clientId, consultantName?, clientName? }
 * @param {() => void} [onScheduleCreateFailed] - 생성 실패 시(통합 화면 등) 부모 목록 갱신용
 * @param {Array} [calendarEvents] - 월간 캘린더 이벤트. 동일 상담사·당일만 슬롯 점유 보강
 */
const ScheduleModalNew = ({
    isOpen,
    onClose,
    selectedDate,
    selectedInfo,
    userRole,
    userId,
    onScheduleCreated,
    onScheduleCreateFailed,
    preFilledMapping,
    calendarEvents
}) => {
    const { t } = useTranslation();
    const [selectedConsultant, setSelectedConsultant] = useState(null);
    const [selectedClient, setSelectedClient] = useState(null);
    const [selectedTimeSlot, setSelectedTimeSlot] = useState(null);
    const [consultationType, setConsultationType] = useState('INDIVIDUAL');
    const [selectedDuration, setSelectedDuration] = useState('50_MIN');
    const [title, setTitle] = useState('');
    const [description, setDescription] = useState('');
    const [loading, setLoading] = useState(false);
    // 매칭 통합 화면 prefill(상담사·내담자 확정)로 열리면 첫 렌더부터 3단계.
    // 초기값 1이면 첫 렌더에 상담사 선택 단계가 잠깐 마운트되어 불필요한 상담사 목록 조회가 나간다.
    const openedFromPreFilledMapping = Boolean(preFilledMapping?.consultantId && preFilledMapping?.clientId);
    const [step, setStep] = useState(() => (openedFromPreFilledMapping ? 3 : 1)); // 1: 상담사 선택, 2: 내담자 선택, 3: 시간 선택, 4: 세부사항
    const [consultationTypeOptions, setConsultationTypeOptions] = useState([]);
    const [durationOptions, setDurationOptions] = useState([]);
    const [tentativeBeforeDeposit, setTentativeBeforeDeposit] = useState(false);
    const [bookingMappingId, setBookingMappingId] = useState(preFilledMapping?.mappingId ?? null);
    const [mappingCandidates, setMappingCandidates] = useState([]);

    const handleCodeOptionsLoaded = useCallback(({ consultationTypeOptions: c, durationOptions: d }) => {
        setConsultationTypeOptions(c);
        setDurationOptions(d);
    }, []);

    // 세션 컨텍스트에서 모달 상태 관리 함수 가져오기
    const { setModalOpen } = useSession();

    useEffect(() => {
        if (isOpen) {
            setModalOpen(true);
            console.log('📱 스케줄 모달 열림 - 세션 체크 일시 중단');
        } else {
            setModalOpen(false);
            console.log('📱 스케줄 모달 닫힘 - 세션 체크 재개');
        }

        return () => {
            setModalOpen(false);
            console.log('📱 스케줄 모달 언마운트 - 세션 체크 재개');
        };
    }, [isOpen, setModalOpen]);

    // 통합 화면에서 열 때 날짜 미전달 방지: 항상 유효한 Date 사용
    const effectiveSelectedDate = selectedDate instanceof Date
        ? selectedDate
        : (selectedDate ? new Date(selectedDate) : new Date());

    // 매칭 통합 화면에서 열 때 상담사/내담자 Pre-filled, 3단계(시간 선택)부터 표시
    useEffect(() => {
        if (!isOpen) return;
        if (preFilledMapping && preFilledMapping.consultantId && preFilledMapping.clientId) {
            setSelectedConsultant({
                id: preFilledMapping.consultantId,
                originalId: preFilledMapping.consultantId,
                name: preFilledMapping.consultantName || '상담사'
            });
            setSelectedClient({
                id: preFilledMapping.clientId,
                originalId: preFilledMapping.clientId,
                name: preFilledMapping.clientName || '내담자',
                paymentTiming: preFilledMapping.paymentTiming ?? null,
                engagementType: preFilledMapping.engagementType
                    ?? preFilledMapping.mappingEngagementType
                    ?? null
            });
            setStep(3);
            setBookingMappingId(preFilledMapping.mappingId ?? null);
        } else {
            setStep(1);
            setBookingMappingId(null);
        }
    }, [isOpen, preFilledMapping?.consultantId, preFilledMapping?.clientId, preFilledMapping?.mappingId]);

    useEffect(() => {
        if (!isOpen) {
            return;
        }
        if (!preFilledMapping?.consultantId) {
            setTentativeBeforeDeposit(false);
            return;
        }
        const st = preFilledMapping.mappingStatus;
        const rem = Number(preFilledMapping.remainingSessions);
        const remOk = Number.isFinite(rem) ? rem : 0;
        if (isInstitutionLinkPaymentTiming(preFilledMapping.paymentTiming)) {
            setTentativeBeforeDeposit(false);
            return;
        }
        const sameDayCardPending = isSameDayCardPending({
            status: st,
            paymentTiming: preFilledMapping.paymentTiming
        });
        if (sameDayCardPending
                || st === MAPPING_STATUS_DEPOSIT_PENDING
                || (st === MAPPING_STATUS_ACTIVE && remOk <= 0)) {
            setTentativeBeforeDeposit(true);
        } else {
            setTentativeBeforeDeposit(false);
        }
    }, [isOpen, preFilledMapping]);

    const getDurationFromCode = (durationCode) => {
        if (!durationCode) return 60;
        const durationOption = durationOptions.find(option => option.value === durationCode);
        if (durationOption) return durationOption.durationMinutes;
        return 60;
    };

    const convertConsultationTypeToKorean = (consultationType) => {
        const typeOption = consultationTypeOptions.find(option => option.value === consultationType);
        if (typeOption) return typeOption.label;
        return consultationType || "알 수 없음";
    };

    const handleConsultantDrop = (consultant) => {
        setSelectedConsultant(consultant);
        setStep(2);
    };

    const handleClientDrop = (client) => {
        setSelectedClient(client);
        setStep(3);
    };

    useEffect(() => {
        if (!isOpen || !selectedConsultant || !selectedClient) {
            setMappingCandidates([]);
            return undefined;
        }
        let cancelled = false;
        const loadCandidates = async() => {
            try {
                const year = effectiveSelectedDate.getFullYear();
                const month = String(effectiveSelectedDate.getMonth() + 1).padStart(2, '0');
                const day = String(effectiveSelectedDate.getDate()).padStart(2, '0');
                const response = await StandardizedApi.post(API_SCHEDULES_CLIENT_MAPPING_CHECK, {
                    consultantId: selectedConsultant.originalId || selectedConsultant.id,
                    clientId: selectedClient.originalId || selectedClient.id,
                    date: `${year}-${month}-${day}`
                });
                const data = response?.data ?? response ?? {};
                const candidates = Array.isArray(data.candidates) ? data.candidates : [];
                if (cancelled) {
                    return;
                }
                setMappingCandidates(candidates);
                if (bookingMappingId != null) {
                    return;
                }
                if (candidates.length === 1 && candidates[0]?.mappingId != null) {
                    setBookingMappingId(candidates[0].mappingId);
                } else if (requiresMappingChoice(candidates)) {
                    setBookingMappingId(null);
                }
            } catch (err) {
                if (!cancelled) {
                    setMappingCandidates([]);
                }
            }
        };
        loadCandidates();
        return () => {
            cancelled = true;
        };
    }, [isOpen, selectedConsultant, selectedClient, effectiveSelectedDate, bookingMappingId]);

    const handleTimeSlotSelect = (timeSlot) => {
        setSelectedTimeSlot(timeSlot);
        setStep(4);
    };

    const handleCreateSchedule = async() => {
        if (!selectedConsultant || !selectedClient || !selectedTimeSlot) {
            notificationManager.error('모든 항목을 선택해주세요.');
            return;
        }
        if (requiresMappingChoice(mappingCandidates) && bookingMappingId == null) {
            notificationManager.error(MAPPING_CHOICE_REQUIRED);
            return;
        }

        // 통합 스케줄 드롭·카드 진입 시 preFilledMapping 에 점유/회기 정보가 있으면 create 직전 재검증.
        if (preFilledMapping?.consultantId && preFilledMapping?.clientId) {
            const createGuard = assertExternalMappingDropAllowed({
                mappingId: preFilledMapping.mappingId ?? null,
                consultantId: preFilledMapping.consultantId,
                clientId: preFilledMapping.clientId,
                status: preFilledMapping.mappingStatus,
                remainingSessions: preFilledMapping.remainingSessions,
                paymentTiming: preFilledMapping.paymentTiming ?? null,
                hasConsultationSchedule: preFilledMapping.hasConsultationSchedule === true,
                hasOpenOccupyingConsultationSchedule:
                    preFilledMapping.hasOpenOccupyingConsultationSchedule === true
            }, {
                existingCalendarHasOccupyingSchedule:
                    preFilledMapping.existingCalendarHasOccupyingSchedule === true
            });
            if (!createGuard.ok) {
                notifyExternalMappingDropBlocked(createGuard, notificationManager);
                return;
            }
        }

        setLoading(true);
        try {
            const duration = getDurationFromCode(selectedDuration);
            if (!duration || isNaN(duration)) {
                notificationManager.error('상담 시간을 선택해주세요.');
                return;
            }
            
            const startTime = selectedTimeSlot.time;
            const [hour, minute] = startTime.split(':').map(Number);
            const endMinute = minute + duration;
            const endHour = hour + Math.floor(endMinute / 60);
            const finalMinute = endMinute % 60;
            const endTime = `${endHour.toString().padStart(2, '0')}:${finalMinute.toString().padStart(2, '0')}`;
            
            const year = effectiveSelectedDate.getFullYear();
            const month = String(effectiveSelectedDate.getMonth() + 1).padStart(2, '0');
            const day = String(effectiveSelectedDate.getDate()).padStart(2, '0');
            const dateString = `${year}-${month}-${day}`;
            if (isScheduleMoveTargetKeyInPast(dateString, startTime)) {
                notificationManager.warning(getScheduleCreateInPastMessage());
                return;
            }

            const scheduleData = {
                consultantId: selectedConsultant.originalId || selectedConsultant.id,
                clientId: selectedClient.originalId || selectedClient.id,
                date: dateString,
                startTime: startTime,
                endTime: endTime,
                title: title || `${toDisplayString(selectedConsultant?.name, '—')} - ${toDisplayString(selectedClient?.name, '—')}`,
                description: description,
                scheduleType: 'CONSULTATION',
                consultationType: consultationType
            };

            if (canRegisterSchedulerByRoleString(userRole)) {
                scheduleData.tentativeBeforeDeposit = Boolean(tentativeBeforeDeposit);
            }
            if (bookingMappingId != null) {
                scheduleData.mappingId = bookingMappingId;
            }

            const response = await StandardizedApi.post(API_SCHEDULES_CONSULTANT, scheduleData);

            notificationManager.success(response?.message || '스케줄이 성공적으로 생성되었습니다!');
            // 옵션 B: 부모에서 새로 생성된 schedule.id 를 사용해 후속 모달(CheckoutSameDayModal)
            // 자동 진입 흐름에 prefill 한다. 응답 형식에 따른 호환성: data 또는 schedule 또는 root 객체.
            const createdSchedule = response?.data ?? response?.schedule ?? response ?? null;
            onScheduleCreated(createdSchedule);
            handleClose();
        } catch (error) {
            console.error('스케줄 생성 오류:', error);
            const displayMessage = isSchedulePastTimeError(error)
                ? resolveScheduleMoveFailureMessage(error, t('schedule:ScheduleModal.createFailed'))
                : resolveServerFailureMessage(
                    t,
                    error,
                    'schedule:ScheduleModal.createFailedWithMessage',
                    'schedule:ScheduleModal.createFailed'
                );
            notificationManager.error(displayMessage);
            if (
                displayMessage.includes('회기') ||
                displayMessage.includes('매칭') ||
                displayMessage.includes('배정')
            ) {
                notificationManager.warning(
                    '목록을 새로고침한 뒤 다시 시도해 보세요.'
                );
            }
            if (preFilledMapping && typeof onScheduleCreateFailed === 'function') {
                try {
                    onScheduleCreateFailed();
                } catch (cbErr) {
                    console.error('onScheduleCreateFailed:', cbErr);
                }
            }
        } finally {
            setLoading(false);
        }
    };

    // 배분 상담사 카드에서 연 경우 상담사·내담자 고정(되돌아가 바꿀 수 없음)
    const consultantLocked = preFilledMapping?.consultantLocked === true
        && Boolean(preFilledMapping?.consultantId && preFilledMapping?.clientId);

    const handlePrevStep = () => {
        if (consultantLocked && step <= 3) {
            return;
        }
        if (step > 1) {
            setStep(step - 1);
            if (step === 2) {
                setSelectedConsultant(null);
                setBookingMappingId(null);
                setMappingCandidates([]);
            }
            if (step === 3) {
                setSelectedClient(null);
                setBookingMappingId(null);
                setMappingCandidates([]);
            }
            if (step === 4) setSelectedTimeSlot(null);
        }
    };

    const resetModal = () => {
        setStep(openedFromPreFilledMapping ? 3 : 1);
        setSelectedConsultant(null);
        setSelectedClient(null);
        setSelectedTimeSlot(null);
        setTitle('');
        setDescription('');
        setConsultationType('INDIVIDUAL');
        setTentativeBeforeDeposit(false);
    };

    const handleClose = () => {
        resetModal();
        onClose();
    };

    const formatSubtitle = () => {
      const d = effectiveSelectedDate;
      return d.toLocaleDateString('ko-KR', {
        year: 'numeric',
        month: 'long',
        day: 'numeric',
        weekday: 'long'
      });
    };

    const renderActions = () => (
      <ActionBar align="end" gap="md">
        {step > (consultantLocked ? 3 : 1) && (
          <ActionBarButton
            variant="outline"
            onClick={handlePrevStep}
            disabled={loading}
          >
            {t('common.actions.prev')}
          </ActionBarButton>
        )}
        {step < 4 ? (
          <ActionBarButton
            variant="primary"
            onClick={() => {
              if (step === 1 && selectedConsultant) setStep(2);
              else if (step === 2 && selectedClient) setStep(3);
              else if (step === 3 && selectedTimeSlot) setStep(4);
            }}
            disabled={
              (step === 1 && !selectedConsultant) ||
              (step === 2 && !selectedClient) ||
              (step === 3 && !selectedTimeSlot)
            }
          >
            다음
          </ActionBarButton>
        ) : (
          <ActionBarButton
            variant="primary"
            onClick={handleCreateSchedule}
            loading={loading}
          >
            스케줄 생성
          </ActionBarButton>
        )}
      </ActionBar>
    );

    const renderStepper = () => {
        const steps = [
            { id: 1, title: '상담사 선택', icon: ICONS.USER_SQUARE },
            { id: 2, title: '내담자 선택', icon: ICONS.USERS },
            { id: 3, title: '시간 선택', icon: ICONS.CLOCK },
            { id: 4, title: '세부사항', icon: ICONS.FILE_TEXT }
        ];

        return (
            <div className="mg-v2-ad-stepper">
                {steps.map((s, index) => {
                    const StepIcon = s.icon;
                    const isCompleted = step > s.id;
                    const isCurrent = step === s.id;
                    
                    let statusClass = 'pending';
                    if (isCompleted) statusClass = 'completed';
                    if (isCurrent) statusClass = 'current';

                    return (
                        <React.Fragment key={s.id}>
                            <div className={`mg-v2-ad-stepper__item ${statusClass}`}>
                                <div className="mg-v2-ad-stepper__icon">
                                    {isCompleted ? <CheckIcon size={18} strokeWidth={2.5} /> : <StepIcon size={18} strokeWidth={isCurrent ? 2.5 : 2} />}
                                </div>
                                <span className="mg-v2-ad-stepper__title"><SafeText>{s.title}</SafeText></span>
                            </div>
                            {index < steps.length - 1 && (
                                <div className={`mg-v2-ad-stepper__line ${isCompleted ? 'completed' : ''}`} />
                            )}
                        </React.Fragment>
                    );
                })}
            </div>
        );
    };

    return (
        <UnifiedModal
            isOpen={isOpen}
            onClose={handleClose}
            title="스케줄 생성"
            subtitle={formatSubtitle()}
            size="large"
            backdropClick={true}
            showCloseButton={true}
            loading={loading}
            className="mg-v2-ad-b0kla"
            actions={renderActions()}
        >
            <span data-testid="schedule-booking-mapping-id" hidden>
                {bookingMappingId == null ? '' : String(bookingMappingId)}
            </span>
            {/* 진행 단계 표시기 */}
            {renderStepper()}

            {/* 1단계: 상담사 선택 */}
                    {step === 1 && (
                        <div className="mg-v2-ad-section-block">
                            <div className="mg-v2-ad-section-block__header">
                                <h3 className="mg-v2-ad-section-block__title">상담사 선택</h3>
                            </div>
                            <div className="mg-v2-ad-section-block__content">
                                <ConsultantSelectionStep
                                    onConsultantSelect={handleConsultantDrop}
                                    selectedConsultant={selectedConsultant}
                                    selectedDate={effectiveSelectedDate}
                                />
                            </div>
                        </div>
                    )}

                    {/* 2단계: 내담자 선택 */}
                    {step === 2 && (
                        <div className="mg-v2-ad-section-block">
                            <div className="mg-v2-ad-section-block__header">
                                <h3 className="mg-v2-ad-section-block__title">내담자 선택</h3>
                            </div>
                            <div className="mg-v2-ad-section-block__content">
                                <ClientSelectionStep
                                    onClientSelect={handleClientDrop}
                                    selectedClient={selectedClient}
                                    selectedConsultant={selectedConsultant}
                                    selectedDate={effectiveSelectedDate}
                                />
                            </div>
                        </div>
                    )}

                    {/* 3단계: 시간 선택 (B0KlA 아토믹) */}
                    {step === 3 && (
                        <div className="mg-v2-ad-section-block">
                            <div className="mg-v2-ad-section-block__header">
                                <h3 className="mg-v2-ad-section-block__title">시간 선택</h3>
                            </div>
                            <div className="mg-v2-ad-section-block__content">
                                {requiresMappingChoice(mappingCandidates) && (
                                    <div className="mg-v2-ad-section-block__content">
                                        <p className="mg-v2-ad-section-block__title">{MAPPING_CHOICE_LABEL}</p>
                                        <CustomSelect
                                            value={bookingMappingId != null ? String(bookingMappingId) : ''}
                                            onChange={(next) => setBookingMappingId(next ? Number(next) : null)}
                                            options={mappingCandidates.map((row) => ({
                                                value: String(row.mappingId),
                                                label: row.packageName || String(row.mappingId)
                                            }))}
                                            placeholder={MAPPING_CHOICE_REQUIRED}
                                        />
                                    </div>
                                )}
                                <ScheduleTimeSelectionPanel
                                    isActive={isOpen && step === 3}
                                    date={effectiveSelectedDate}
                                    consultantId={selectedConsultant?.originalId || selectedConsultant?.id}
                                    consultationType={consultationType}
                                    onConsultationTypeChange={setConsultationType}
                                    selectedDuration={selectedDuration}
                                    onDurationChange={setSelectedDuration}
                                    selectedTimeSlot={selectedTimeSlot}
                                    onTimeSlotSelect={handleTimeSlotSelect}
                                    onCodeOptionsLoaded={handleCodeOptionsLoaded}
                                    calendarEvents={calendarEvents}
                                    onOccupancyLoadFailed={() => setSelectedTimeSlot(null)}
                                />
                            </div>
                        </div>
                    )}

                    {/* 4단계: 스케줄 세부사항 (B0KlA 아토믹) */}
                    {step === 4 && (
                        <div className="mg-v2-ad-section-block">
                            <div className="mg-v2-ad-section-block__header">
                                <h3 className="mg-v2-ad-section-block__title">스케줄 세부사항</h3>
                            </div>
                            <div className="mg-v2-ad-section-block__content">
                                <div className="mg-v2-ad-details-step">
                                    <div className="mg-v2-ad-details-summary">
                                        <div className="mg-v2-ad-details-summary__row">
                                            <span className="mg-v2-ad-details-summary__label">상담사:</span>
                                            <span className="mg-v2-ad-details-summary__value"><SafeText>{selectedConsultant?.name}</SafeText></span>
                                        </div>
                                        <div className="mg-v2-ad-details-summary__row">
                                            <span className="mg-v2-ad-details-summary__label">내담자:</span>
                                            <span className="mg-v2-ad-details-summary__value">
                                                <SafeText>{selectedClient?.name}</SafeText>
                                                <EngagementTypeBadge
                                                    mapping={preFilledMapping || selectedClient}
                                                />
                                            </span>
                                        </div>
                                        <div className="mg-v2-ad-details-summary__row">
                                            <span className="mg-v2-ad-details-summary__label">시간:</span>
                                            <span className="mg-v2-ad-details-summary__value">
                                                <SafeText>{selectedTimeSlot?.time}</SafeText> - <SafeText>{selectedTimeSlot?.endTime}</SafeText> ({getDurationFromCode(selectedDuration)}분)
                                            </span>
                                        </div>
                                        <div className="mg-v2-ad-details-summary__row mg-v2-ad-details-summary__row--highlight">
                                            <span className="mg-v2-ad-details-summary__label">유형:</span>
                                            <span className="mg-v2-ad-details-summary__value"><SafeText>{convertConsultationTypeToKorean(consultationType)}</SafeText></span>
                                        </div>
                                    </div>
                                    {canRegisterSchedulerByRoleString(userRole)
                                        && !isInstitutionLinkPaymentTiming(preFilledMapping?.paymentTiming) && (
                                        <div className="mg-v2-ad-details-step__tentative-row">
                                            <label
                                                className="mg-v2-ad-details-step__tentative-label"
                                                htmlFor="schedule-tentative-before-deposit"
                                            >
                                                <input
                                                    id="schedule-tentative-before-deposit"
                                                    type="checkbox"
                                                    checked={tentativeBeforeDeposit}
                                                    onChange={(e) => setTentativeBeforeDeposit(e.target.checked)}
                                                    disabled={loading}
                                                />
                                                <span>
                                                    <SafeText>입금 전 가예약 (회기 차감 없음)</SafeText>
                                                </span>
                                            </label>
                                            <p className="mg-v2-ad-details-step__tentative-hint" role="note">
                                                <SafeText>
                                                    활성 배정 또는 사후 카드 결제 대기에서 가능합니다.
                                                    선납 결제 대기는 입금 전에 가예약할 수 없습니다.
                                                    결제·입금이 확정되면 일정이 확정되고 회기가 차감됩니다.
                                                </SafeText>
                                            </p>
                                        </div>
                                    )}
                                    <div className="mg-v2-ad-details-step__form-group">
                                        <label className="mg-v2-ad-details-step__label" htmlFor="schedule-title">제목</label>
                                        <input
                                            id="schedule-title"
                                            type="text"
                                            value={title}
                                            onChange={(e) => setTitle(e.target.value)}
                                            placeholder="스케줄 제목 (선택사항)"
                                            className="mg-v2-ad-details-step__input"
                                        />
                                    </div>
                                    <div className="mg-v2-ad-details-step__form-group">
                                        <label className="mg-v2-ad-details-step__label" htmlFor="schedule-description">{t('common.labels.description')}</label>
                                        <textarea
                                            id="schedule-description"
                                            value={description}
                                            onChange={(e) => setDescription(e.target.value)}
                                            placeholder="추가 설명 (선택사항)"
                                            rows={3}
                                            className="mg-v2-ad-details-step__textarea"
                                        />
                                    </div>
                                </div>
                            </div>
                        </div>
                    )}
        </UnifiedModal>
    );
};

export default ScheduleModalNew;
