/**
 * MappingScheduleSidePeekContent — 통합일정 Side Peek 본문
 *
 * 상담사 in-place 수정: PUT /api/v1/admin/mappings/{id} body `{ consultantId }`
 * (스케줄 일괄 이전·/mappings/transfer 아님). CONSULTANT 역할은 fail-closed(disabled).
 *
 * 가계약 패키지 변경: POST pending-package SSOT. Side Peek는 CTA만 노출하고
 * PendingPackageEditModal은 부모가 소유. ACTIVE PUT 경로로 열지 않음.
 *
 * @author CoreSolution
 * @since 2026-07-01
 */

import React, { useCallback, useEffect, useMemo, useState } from 'react';
import PropTypes from 'prop-types';
import { useTranslation } from 'react-i18next';
import { toDisplayString, toErrorMessage } from '../../../../../utils/safeDisplay';
import { getMappingStatusKoreanNameSync } from '../../../../../utils/codeHelper';
import { parseCombinedPackageName } from '../../../../../utils/packagePricing';
import {
  formatUsagePeriod,
  isMappingRefundCompleted,
  isMonthlySubscription
} from '../../../../../utils/monthlySubscription';
import { MONTHLY_SUBSCRIPTION_UI } from '../../../../../constants/monthlySubscription';
import ActionButton from '../../../../common/ActionButton';
import CustomSelect from '../../../../common/CustomSelect';
import SafeText from '../../../../common/SafeText';
import StatusBadge from '../../../../common/StatusBadge';
import EngagementTypeBadge from '../../../../common/EngagementTypeBadge';
import MGButton from '../../../../common/MGButton';
import { buildErpMgButtonClassName, ERP_MG_BUTTON_LOADING_TEXT } from '../../../../erp/common/erpMgButtonProps';
import StandardizedApi from '../../../../../utils/standardizedApi';
import { API_ENDPOINTS } from '../../../../../constants/apiEndpoints';
import { USER_ROLES } from '../../../../../constants/roles';
import {
  MAPPING_STATUS,
  MAPPING_STATUS_CLOSE_HIDDEN_STATUSES,
  PAYMENT_STATUS
} from '../../../../../constants/mapping';
import { isInstitutionLinkEngagement } from '../../../../../constants/mappingEngagementType';
import {
  resolveClientCompletedConsultationCount,
  resolveConsultationSchedulesForSidePeek
} from '../utils/cardBillingProgressDisplay';
import {
  buildInstitutionLinkMonthBillingSummary,
  shouldShowInstitutionLinkInitialPaymentUi,
  shouldShowMonthEndInstitutionBillingReminder
} from '../utils/institutionLinkBillingDisplay';
import {
  INITIAL_PAYMENT_COMPLETED_BADGE_TEST_ID,
  MONTH_END_INSTITUTION_BILLING_REMINDER_TEST_ID
} from '../constants/institutionLinkBillingReminderConstants';
import { resolveMappingPackageDisplayName } from '../utils/mappingPackageDisplay';
import {
  MAPPING_DATE_LABEL,
  resolveFirstConsultationDate,
  resolveMappingStartDate
} from '../utils/mappingDateDisplay';
import notificationManager from '../../../../../utils/notification';
import { mapSessionSuccessionConsultantOptions } from '../../../../../utils/sessionSuccessionOptions';
import VehiclePlateQuickRegisterModal from './VehiclePlateQuickRegisterModal';
import PackageSessionAllocationFact from './PackageSessionAllocationFact';
import SidePeekRefundedAmountFact from './SidePeekRefundedAmountFact';
import MappingStatusCloseModal from './MappingStatusCloseModal';
import SidePeekBillingScheduleAccordion from './SidePeekBillingScheduleAccordion';
import SidePeekMonthlyBillingSummary from './SidePeekMonthlyBillingSummary';
import SessionTransferHistorySection from '../../../session-transfer-history/SessionTransferHistorySection';
import './MappingScheduleSidePeekContent.css';

// Side Peek 열 때마다 재호출되는 상담사 통계 API 결과를 세션 캐시로 재사용
const SIDE_PEEK_CONSULTANTS_WITH_STATS_CACHE_KEY = 'mg_side_peek_consultants_with_stats_v1';

const hasVehiclePlate = (value) => {
  if (value == null) {
    return false;
  }
  return String(value).trim() !== '';
};

const canEditMappingConsultant = (userRole) => {
  const role = userRole != null ? String(userRole) : '';
  return role === USER_ROLES.ADMIN || role === USER_ROLES.STAFF;
};

/**
 * 가계약(PENDING_PAYMENT + payment PENDING)만 패키지 변경 CTA 허용.
 * 지급·종료·취소·ACTIVE 등은 fail-closed. ADMIN/STAFF만.
 */
const canChangePendingPackage = (mapping, userRole) => {
  if (!canEditMappingConsultant(userRole) || !mapping) {
    return false;
  }
  if (mapping.status !== MAPPING_STATUS.PENDING_PAYMENT) {
    return false;
  }
  if (
    mapping.paymentStatus != null
    && String(mapping.paymentStatus).trim() !== ''
    && String(mapping.paymentStatus) !== PAYMENT_STATUS.PENDING
  ) {
    return false;
  }
  return true;
};

/**
 * Side Peek 「종료 처리」 — ADMIN + 열린 상태만 (TERMINATED/CANCELLED/SESSIONS_EXHAUSTED 숨김).
 * STAFF 비노출. 카드 CardActionGroup에는 두지 않음.
 */
const canCloseMappingStatus = (mapping, userRole) => {
  const role = userRole != null ? String(userRole) : '';
  if (role !== USER_ROLES.ADMIN || !mapping) {
    return false;
  }
  const status = mapping.status != null ? String(mapping.status) : '';
  if (!status) {
    return false;
  }
  return !MAPPING_STATUS_CLOSE_HIDDEN_STATUSES.includes(status);
};

const MappingScheduleSidePeekContent = ({
  mapping,
  mappingStatusInfo,
  onVehiclePlateRegistered,
  onConsultantUpdated,
  onChangePendingPackage,
  onMappingStatusClosed,
  userRole,
  allocationRefreshKey
}) => {
  const { t } = useTranslation(['admin']);
  const [registerOpen, setRegisterOpen] = useState(false);
  const [registerTarget, setRegisterTarget] = useState('client');
  const [consultantOptions, setConsultantOptions] = useState([]);
  const [listsLoading, setListsLoading] = useState(false);
  const [selectedConsultantId, setSelectedConsultantId] = useState('');
  const [savingConsultant, setSavingConsultant] = useState(false);
  const [consultantsReloadSeq, setConsultantsReloadSeq] = useState(0);
  const [statusCloseOpen, setStatusCloseOpen] = useState(false);

  const editable = canEditMappingConsultant(userRole);
  const showPendingPackageChange = canChangePendingPackage(mapping, userRole);
  const showStatusClose = canCloseMappingStatus(mapping, userRole);

  const handleChangePendingPackage = useCallback(() => {
    if (!showPendingPackageChange || typeof onChangePendingPackage !== 'function') {
      return;
    }
    onChangePendingPackage(mapping);
  }, [showPendingPackageChange, onChangePendingPackage, mapping]);

  useEffect(() => {
    if (!mapping) {
      return;
    }
    const currentId = mapping.consultantId ?? mapping.consultant?.id;
    setSelectedConsultantId(currentId != null ? String(currentId) : '');
  }, [mapping]);

  useEffect(() => {
    if (!mapping || !editable) {
      return undefined;
    }
    let cancelled = false;
    const loadConsultants = async() => {
      try {
        // 세션 캐시 우선 (Side Peek 재오픈 시 불필요한 재호출 방지)
        if (typeof window !== 'undefined' && window.sessionStorage) {
          const rawCache = window.sessionStorage.getItem(
            SIDE_PEEK_CONSULTANTS_WITH_STATS_CACHE_KEY
          );
          if (rawCache) {
            const cachedOptions = JSON.parse(rawCache);
            if (!cancelled && Array.isArray(cachedOptions)) {
              setConsultantOptions(cachedOptions);
              return;
            }
          }
        }
      } catch (error) {
        // ignore cache read/parse errors
      }

      setListsLoading(true);
      try {
        const raw = await StandardizedApi.get(API_ENDPOINTS.ADMIN.CONSULTANTS.WITH_STATS);
        const options = mapSessionSuccessionConsultantOptions(raw);
        if (!cancelled) {
          setConsultantOptions(options);
          try {
            if (typeof window !== 'undefined' && window.sessionStorage) {
              window.sessionStorage.setItem(
                SIDE_PEEK_CONSULTANTS_WITH_STATS_CACHE_KEY,
                JSON.stringify(options)
              );
            }
          } catch (e) {
            // ignore
          }
        }
      } catch (error) {
        console.error('Side Peek 상담사 목록 로드 실패:', error);
        if (!cancelled) {
          setConsultantOptions([]);
        }
      } finally {
        if (!cancelled) {
          setListsLoading(false);
        }
      }
    };
    loadConsultants();
    return () => {
      cancelled = true;
    };
  }, [mapping?.id, editable, consultantsReloadSeq]);

  const handleRegistered = useCallback((payload) => {
    if (typeof onVehiclePlateRegistered === 'function') {
      onVehiclePlateRegistered(payload);
    }
  }, [onVehiclePlateRegistered]);

  const currentConsultantId = mapping?.consultantId ?? mapping?.consultant?.id;
  const consultantDirty = selectedConsultantId
    && String(selectedConsultantId) !== String(currentConsultantId ?? '');

  const handleSaveConsultant = useCallback(async() => {
    if (!editable || !mapping?.id || !selectedConsultantId || !consultantDirty) {
      return;
    }
    setSavingConsultant(true);
    try {
      const response = await StandardizedApi.put(
        `/api/v1/admin/mappings/${mapping.id}`,
        { consultantId: Number(selectedConsultantId) }
      );
      if (response?.success === false) {
        throw new Error(response.message || t('admin:integratedSchedule.sidePeek.consultantSaveFailed'));
      }
      const payload = response?.data ?? response;
      const nextId = payload?.consultantId
        ?? payload?.consultant?.id
        ?? Number(selectedConsultantId);
      const nextName = payload?.consultantName
        ?? payload?.consultant?.name
        ?? consultantOptions.find((o) => o.value === String(selectedConsultantId))?.label
        ?? mapping.consultantName;
      const selectedOption = consultantOptions.find((o) => o.value === String(selectedConsultantId));
      const nextConsultantVehiclePlate = payload?.consultantVehiclePlate
        ?? payload?.consultant?.vehiclePlate
        ?? selectedOption?.vehiclePlate
        ?? null;
      notificationManager.success(t('admin:integratedSchedule.sidePeek.consultantSaveSuccess'));
      if (typeof onConsultantUpdated === 'function') {
        onConsultantUpdated({
          mappingId: mapping.id,
          consultantId: nextId,
          consultantName: nextName,
          consultantVehiclePlate: nextConsultantVehiclePlate
        });
      }

      // 저장 후 즉시 반영: cache 무효화 + with-stats 재로딩 유도
      try {
        if (typeof window !== 'undefined' && window.sessionStorage) {
          window.sessionStorage.removeItem(SIDE_PEEK_CONSULTANTS_WITH_STATS_CACHE_KEY);
        }
      } catch (e) {
        // ignore
      }
      setConsultantsReloadSeq((prev) => prev + 1);
    } catch (error) {
      console.error('Side Peek 상담사 저장 실패:', error);
      notificationManager.error(
        toErrorMessage(error, t('admin:integratedSchedule.sidePeek.consultantSaveFailed'))
      );
    } finally {
      setSavingConsultant(false);
    }
  }, [
    editable,
    mapping,
    selectedConsultantId,
    consultantDirty,
    consultantOptions,
    onConsultantUpdated,
    t
  ]);

  const consultantSelectOptions = useMemo(() => {
    if (consultantOptions.length > 0) {
      return consultantOptions;
    }
    if (currentConsultantId != null) {
      return [{
        value: String(currentConsultantId),
        label: toDisplayString(mapping?.consultantName, `상담사 #${currentConsultantId}`)
      }];
    }
    return [];
  }, [consultantOptions, currentConsultantId, mapping?.consultantName]);

  const openClientRegister = useCallback(() => {
    setRegisterTarget('client');
    setRegisterOpen(true);
  }, []);

  const openConsultantRegister = useCallback(() => {
    setRegisterTarget('consultant');
    setRegisterOpen(true);
  }, []);

  if (!mapping) {
    return null;
  }

  const clientName = toDisplayString(mapping.clientName, '—');
  const consultantName = toDisplayString(mapping.consultantName, '—');
  const statusCode = mapping.status || '';
  const statusLabel = mappingStatusInfo?.[statusCode]?.label
    ?? getMappingStatusKoreanNameSync(statusCode)
    ?? '—';
  const institutionLink = isInstitutionLinkEngagement(mapping.paymentTiming)
    || isInstitutionLinkEngagement(mapping.clientEngagementType)
    || isInstitutionLinkEngagement(mapping.engagementType)
    || isInstitutionLinkEngagement(mapping.mappingEngagementType);
  const remainingSessions = institutionLink
    ? resolveClientCompletedConsultationCount(mapping)
    : (mapping.remainingSessions ?? '—');
  const sessionsFactLabel = institutionLink
    ? t('admin:integratedSchedule.sidePeek.cumulativeSessionsLabel')
    : t('admin:integratedSchedule.sidePeek.remainingSessionsLabel');
  // IL Peek: 월 청구용 내담자 IL union. 카드는 resolveConsultationSchedulesForCard 유지.
  const billingSchedules = resolveConsultationSchedulesForSidePeek(mapping, institutionLink);
  const scheduleAccordionTitle = institutionLink
    ? t('admin:integratedSchedule.sidePeek.monthlyBillingScheduleAccordionTitle', {
      defaultValue: '월 청구 일정'
    })
    : undefined;
  // 초기 결제: SEPARATE + FT 있을 때 「초기 결제 완료」배지만 (금액 행 금지).
  const showInitialPaymentBadge = institutionLink
    && shouldShowInstitutionLinkInitialPaymentUi(mapping);
  const showMonthEndBillingReminder = shouldShowMonthEndInstitutionBillingReminder(mapping);
  const monthlyBillingSummary = institutionLink
    ? buildInstitutionLinkMonthBillingSummary(mapping)
    : null;
  const packageParts = parseCombinedPackageName(resolveMappingPackageDisplayName(mapping));
  const firstConsultationDate = resolveFirstConsultationDate(mapping);
  const mappingStartDateRaw = resolveMappingStartDate(mapping);
  const formatPeekDate = (value) => {
    if (!value) {
      return '—';
    }
    try {
      return new Date(value).toLocaleDateString('ko-KR', {
        year: 'numeric',
        month: '2-digit',
        day: '2-digit'
      });
    } catch (e) {
      return '—';
    }
  };
  const platePresent = hasVehiclePlate(mapping.vehiclePlate);
  const consultantPlatePresent = hasVehiclePlate(mapping.consultantVehiclePlate);
  const canRegisterClient = Boolean(mapping.clientId);
  const canRegisterConsultant = currentConsultantId != null && currentConsultantId !== '';

  return (
    <div className="integrated-schedule-side-peek-stub">
      <dl className="integrated-schedule-side-peek-stub__facts">
        <div className="integrated-schedule-side-peek-stub__fact">
          <dt>{t('admin:integratedSchedule.sidePeek.clientLabel')}</dt>
          <dd><SafeText>{clientName}</SafeText></dd>
        </div>
        <div className="integrated-schedule-side-peek-stub__fact">
          <dt id="side-peek-consultant-label">
            {t('admin:integratedSchedule.sidePeek.consultantLabel')}
          </dt>
          <dd>
            {editable ? (
              <div className="integrated-schedule-side-peek-stub__consultant-edit">
                <CustomSelect
                  options={consultantSelectOptions}
                  value={selectedConsultantId}
                  onChange={setSelectedConsultantId}
                  placeholder={t('admin:integratedSchedule.sidePeek.consultantPlaceholder')}
                  loading={listsLoading}
                  disabled={listsLoading || savingConsultant}
                  aria-labelledby="side-peek-consultant-label"
                />
                <p className="integrated-schedule-side-peek-stub__helper" role="note">
                  {t('admin:integratedSchedule.sidePeek.consultantHelper')}
                </p>
                <MGButton
                  type="button"
                  variant="primary"
                  size="small"
                  className={buildErpMgButtonClassName({
                    variant: 'primary',
                    size: 'sm',
                    loading: savingConsultant
                  })}
                  loading={savingConsultant}
                  loadingText={ERP_MG_BUTTON_LOADING_TEXT}
                  disabled={!consultantDirty || listsLoading || savingConsultant}
                  onClick={handleSaveConsultant}
                  preventDoubleClick
                  data-testid="side-peek-consultant-save"
                >
                  {t('admin:integratedSchedule.sidePeek.consultantSave')}
                </MGButton>
              </div>
            ) : (
              <SafeText>{consultantName}</SafeText>
            )}
          </dd>
        </div>
        <div className="integrated-schedule-side-peek-stub__fact">
          <dt>{t('admin:integratedSchedule.sidePeek.packageLabel')}</dt>
          <dd>
            <div className="integrated-schedule-side-peek-stub__package-row">
              {packageParts.length > 0 ? (
                <div className="integrated-schedule-side-peek-stub__package-chips">
                  {packageParts.map((pkg, idx) => (
                    <span key={idx} className="mg-v2-chip mg-v2-chip--neutral integrated-schedule-side-peek-stub__chip">
                      <SafeText>{pkg}</SafeText>
                    </span>
                  ))}
                </div>
              ) : (
                <SafeText>—</SafeText>
              )}
              {showPendingPackageChange && typeof onChangePendingPackage === 'function' ? (
                <MGButton
                  type="button"
                  variant="outline"
                  size="small"
                  className={buildErpMgButtonClassName({
                    variant: 'outline',
                    size: 'sm',
                    loading: false
                  })}
                  onClick={handleChangePendingPackage}
                  preventDoubleClick
                  data-testid="side-peek-change-pending-package"
                >
                  {t('admin:integratedSchedule.sidePeek.changePackage')}
                </MGButton>
              ) : null}
            </div>
          </dd>
        </div>
        {mapping.expiredSessions == null ? (
          <PackageSessionAllocationFact
            mappingId={mapping.id}
            refreshKey={`${mapping.remainingSessions ?? ''}:${allocationRefreshKey}`}
          />
        ) : null}
        <div className="integrated-schedule-side-peek-stub__fact">
          <dt>{t('admin:integratedSchedule.sidePeek.statusLabel')}</dt>
          <dd data-testid="side-peek-status-fact">
            {statusCode ? (
              <span className="integrated-schedule-side-peek-stub__status-row">
                <StatusBadge status={statusCode}>{statusLabel}</StatusBadge>
                {/* EngagementTypeBadge 는 상태 행에만 1회 — 이중 렌더 금지 */}
                <EngagementTypeBadge mapping={mapping} />
                {showInitialPaymentBadge ? (
                  <StatusBadge
                    variant="success"
                    data-testid={INITIAL_PAYMENT_COMPLETED_BADGE_TEST_ID}
                  >
                    {t('admin:integratedSchedule.sidePeek.initialPaymentCompleted')}
                  </StatusBadge>
                ) : null}
              </span>
            ) : (
              <SafeText>—</SafeText>
            )}
          </dd>
        </div>
        <div className="integrated-schedule-side-peek-stub__fact">
          <dt>{sessionsFactLabel}</dt>
          <dd data-testid="side-peek-sessions-fact"><SafeText>{remainingSessions}</SafeText></dd>
        </div>
        {mapping.expiredSessions > 0 ? (
          <div className="integrated-schedule-side-peek-stub__fact">
            <dt>{MONTHLY_SUBSCRIPTION_UI.EXPIRED_LABEL}</dt>
            <dd data-testid="side-peek-expired-sessions">
              <SafeText>{`${mapping.expiredSessions}${MONTHLY_SUBSCRIPTION_UI.EXPIRED_SUFFIX}`}</SafeText>
            </dd>
          </div>
        ) : null}
        {isMonthlySubscription(mapping) ? (
          <div className="integrated-schedule-side-peek-stub__fact">
            <dt>{MONTHLY_SUBSCRIPTION_UI.PERIOD_LABEL}</dt>
            <dd data-testid="side-peek-usage-period">
              <SafeText>{formatUsagePeriod(mapping) || '—'}</SafeText>
            </dd>
          </div>
        ) : null}
        {editable && mapping.id != null && isMappingRefundCompleted(mapping) ? (
          <SidePeekRefundedAmountFact key={mapping.id} mappingId={mapping.id} />
        ) : null}
        <div className="integrated-schedule-side-peek-stub__fact">
          <dt>{t('admin:integratedSchedule.sidePeek.firstConsultationDateLabel')}</dt>
          <dd data-testid="side-peek-first-consultation-date">
            <SafeText>{formatPeekDate(firstConsultationDate)}</SafeText>
          </dd>
        </div>
        <div className="integrated-schedule-side-peek-stub__fact">
          <dt>{t('admin:integratedSchedule.sidePeek.mappingStartDateLabel')}</dt>
          <dd data-testid="side-peek-mapping-start-date">
            <SafeText>{formatPeekDate(mappingStartDateRaw)}</SafeText>
          </dd>
        </div>
        <div className="integrated-schedule-side-peek-stub__fact">
          <dt>{t('admin:integratedSchedule.sidePeek.vehiclePlateLabel')}</dt>
          <dd>
            {platePresent ? (
              <SafeText>{toDisplayString(mapping.vehiclePlate)}</SafeText>
            ) : canRegisterClient ? (
              <ActionButton
                variant="outline"
                size="small"
                onClick={openClientRegister}
                data-testid="side-peek-client-vehicle-plate-register"
              >
                {t('admin:integratedSchedule.vehiclePlate.registerCta')}
              </ActionButton>
            ) : (
              <SafeText>{t('admin:integratedSchedule.sidePeek.vehiclePlateUnregistered')}</SafeText>
            )}
          </dd>
        </div>
        <div className="integrated-schedule-side-peek-stub__fact">
          <dt>{t('admin:integratedSchedule.sidePeek.consultantVehiclePlateLabel')}</dt>
          <dd>
            {consultantPlatePresent ? (
              <SafeText>{toDisplayString(mapping.consultantVehiclePlate)}</SafeText>
            ) : canRegisterConsultant ? (
              <ActionButton
                variant="outline"
                size="small"
                onClick={openConsultantRegister}
                data-testid="side-peek-consultant-vehicle-plate-register"
              >
                {t('admin:integratedSchedule.vehiclePlate.registerCta')}
              </ActionButton>
            ) : (
              <SafeText>{t('admin:integratedSchedule.sidePeek.vehiclePlateUnregistered')}</SafeText>
            )}
          </dd>
        </div>
      </dl>
      {monthlyBillingSummary ? (
        <SidePeekMonthlyBillingSummary
          summary={monthlyBillingSummary}
          showMonthEndReminder={showMonthEndBillingReminder}
        />
      ) : showMonthEndBillingReminder ? (
        <p
          className="integrated-schedule-side-peek-stub__billing-reminder"
          role="status"
          data-testid={MONTH_END_INSTITUTION_BILLING_REMINDER_TEST_ID}
        >
          <SafeText>
            {t('admin:integratedSchedule.sidePeek.monthEndInstitutionBillingReminder')}
          </SafeText>
        </p>
      ) : null}
      <SidePeekBillingScheduleAccordion
        consultationSchedules={billingSchedules}
        title={scheduleAccordionTitle}
      />
      {mapping.id != null ? (
        <SessionTransferHistorySection mappingId={mapping.id} clientId={mapping.clientId} />
      ) : null}
      {showStatusClose ? (
        <div className="integrated-schedule-side-peek-stub__actions">
          <MGButton
            type="button"
            variant="outline"
            size="small"
            className={buildErpMgButtonClassName({
              variant: 'outline',
              size: 'sm',
              loading: false
            })}
            onClick={() => setStatusCloseOpen(true)}
            preventDoubleClick
            data-testid="side-peek-status-close"
          >
            {t('admin:integratedSchedule.sidePeek.statusClose.cta')}
          </MGButton>
        </div>
      ) : null}
      <p className="integrated-schedule-side-peek-stub__placeholder" role="note">
        {t('admin:integratedSchedule.sidePeek.placeholderNote')}
      </p>
      <VehiclePlateQuickRegisterModal
        isOpen={registerOpen}
        onClose={() => setRegisterOpen(false)}
        target={registerTarget}
        clientId={mapping.clientId}
        clientName={mapping.clientName}
        consultantId={currentConsultantId}
        consultantName={mapping.consultantName}
        onRegistered={handleRegistered}
      />
      <MappingStatusCloseModal
        isOpen={statusCloseOpen}
        onClose={() => setStatusCloseOpen(false)}
        mapping={mapping}
        onClosed={onMappingStatusClosed}
      />
    </div>
  );
};

MappingScheduleSidePeekContent.propTypes = {
  mappingStatusInfo: PropTypes.object,
  mapping: PropTypes.shape({
    id: PropTypes.oneOfType([PropTypes.string, PropTypes.number]),
    clientId: PropTypes.oneOfType([PropTypes.string, PropTypes.number]),
    clientName: PropTypes.string,
    consultantId: PropTypes.oneOfType([PropTypes.string, PropTypes.number]),
    consultantName: PropTypes.string,
    consultant: PropTypes.object,
    packageName: PropTypes.string,
    displayPackageName: PropTypes.string,
    mergedPackageNames: PropTypes.arrayOf(PropTypes.string),
    packagePrice: PropTypes.oneOfType([PropTypes.string, PropTypes.number]),
    totalSessions: PropTypes.number,
    status: PropTypes.string,
    paymentStatus: PropTypes.string,
    remainingSessions: PropTypes.number,
    clientCompletedConsultationCount: PropTypes.oneOfType([
      PropTypes.number,
      PropTypes.string
    ]),
    consultationSchedules: PropTypes.arrayOf(PropTypes.object),
    clientConsultationSchedules: PropTypes.arrayOf(PropTypes.object),
    institutionLinkConsultationSchedules: PropTypes.arrayOf(PropTypes.object),
    hasInstitutionLinkInitialPayment: PropTypes.bool,
    initialConsultationPayment: PropTypes.shape({
      financialTransactionId: PropTypes.oneOfType([PropTypes.string, PropTypes.number]),
      amount: PropTypes.oneOfType([PropTypes.string, PropTypes.number]),
      transactionDate: PropTypes.string,
      status: PropTypes.string,
      relatedMappingId: PropTypes.oneOfType([PropTypes.string, PropTypes.number]),
      relatedEntityType: PropTypes.string
    }),
    institutionLinkInitialBillingMode: PropTypes.string,
    institutionLinkBillingComposition: PropTypes.string,
    institutionLinkMonthlyAmount: PropTypes.oneOfType([PropTypes.number, PropTypes.string]),
    startDate: PropTypes.oneOfType([PropTypes.string, PropTypes.object]),
    createdAt: PropTypes.oneOfType([PropTypes.string, PropTypes.object]),
    clientEngagementType: PropTypes.string,
    paymentTiming: PropTypes.string,
    vehiclePlate: PropTypes.string,
    consultantVehiclePlate: PropTypes.string
  }),
  onVehiclePlateRegistered: PropTypes.func,
  onConsultantUpdated: PropTypes.func,
  onChangePendingPackage: PropTypes.func,
  onMappingStatusClosed: PropTypes.func,
  userRole: PropTypes.string,
  allocationRefreshKey: PropTypes.number
};

MappingScheduleSidePeekContent.defaultProps = {
  mapping: null,
  mappingStatusInfo: {},
  onVehiclePlateRegistered: undefined,
  onConsultantUpdated: undefined,
  onChangePendingPackage: undefined,
  onMappingStatusClosed: undefined,
  userRole: USER_ROLES.ADMIN,
  allocationRefreshKey: 0
};

export default MappingScheduleSidePeekContent;
export { canEditMappingConsultant, canChangePendingPackage, canCloseMappingStatus };
