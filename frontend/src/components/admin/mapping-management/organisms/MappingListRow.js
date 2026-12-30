/**
 * MappingListRow - 매칭 목록 행 (카드 뷰)
 * Primary: 행 클릭 → 상세. Overflow: EntityRowActions ⋮
 *
 * @author Core Solution
 * @since 2025-02-22
 */

import React, { useCallback } from 'react';
import { useNavigate } from 'react-router-dom';
import MGButton from '../../../common/MGButton';
import { buildErpMgButtonClassName, ERP_MG_BUTTON_LOADING_TEXT } from '../../../erp/common/erpMgButtonProps';
import { StatusBadge, ENTITY_ROW_ACTIONS_LAYOUT } from '../../../common';
import EngagementTypeBadge from '../../../common/EngagementTypeBadge';
import MappingEntityRowActions from '../molecules/MappingEntityRowActions';
import SessionProgressIndicator from '../molecules/SessionProgressIndicator';
import { renderCompactPackageName, resolveMappingPackageDisplayName } from '../../../../utils/packagePricing';
import './MappingListRow.css';
import { useTranslation } from 'react-i18next';
import { ADMIN_ROUTES } from '../../../../constants/adminRoutes';
import {
  MAPPING_DATE_KIND,
  MAPPING_DATE_LABEL,
  resolveMappingPrimaryDateDisplay
} from '../integrated-schedule/utils/mappingDateDisplay';
import { MAPPING_STATUS_LABELS } from '../../../../constants/mapping';
import { MONTHLY_SUBSCRIPTION_UI } from '../../../../constants/monthlySubscription';
import { formatUsagePeriod, isMonthlySubscription } from '../../../../utils/monthlySubscription';
import SafeText from '../../../common/SafeText';

const formatDate = (dateString) => {
  if (!dateString) return 'N/A';
  try {
    return new Date(dateString).toLocaleDateString('ko-KR', {
      year: 'numeric',
      month: '2-digit',
      day: '2-digit'
    });
  } catch {
    return 'N/A';
  }
};


/**
 * @param {object} mapping
 * @returns {{ text: string, title: string }}
 */
const resolveListDatePresentation = (mapping) => {
  const primary = resolveMappingPrimaryDateDisplay(mapping);
  const text = formatDate(primary.date);
  if (primary.kind === MAPPING_DATE_KIND.FIRST_CONSULTATION) {
    const startLabel = primary.mappingStartDate
      ? ` · ${MAPPING_DATE_LABEL.MAPPING_START} ${formatDate(primary.mappingStartDate)}`
      : '';
    return {
      text,
      title: `${primary.label} ${text}${startLabel}`
    };
  }
  if (primary.kind === MAPPING_DATE_KIND.MAPPING_START) {
    return {
      text,
      title: `${primary.label} ${text}`
    };
  }
  return { text: 'N/A', title: '' };
};

const formatAmount = (amount) => {
  if (amount == null || amount === '') return 'N/A';
  const value = Number(amount);
  if (!Number.isFinite(value)) return 'N/A';
  return `${value.toLocaleString()}원`;
};

const MappingListRow = ({
  mapping,
  statusInfo = {},
  getStatusIconComponent,
  onView,
  onEdit,
  onRefund,
  onConfirmPayment,
  onConfirmDeposit,
  onApprove,
  onChangePendingPackage,
  onCancelPendingMapping,
  cancelPendingProcessing
}) => {
  const { t } = useTranslation();
  const navigate = useNavigate();

  const handleRowClick = useCallback(() => {
    if (onView) {
      onView(mapping);
    }
  }, [onView, mapping]);

  const handleRowKeyDown = useCallback(
    (event) => {
      if ((event.key === 'Enter' || event.key === ' ') && onView) {
        event.preventDefault();
        onView(mapping);
      }
    },
    [onView, mapping]
  );

  const isErpIntegrated =
    mapping.status === 'ACTIVE' ||
    mapping.status === 'DEPOSIT_PENDING' ||
    mapping.depositConfirmed === true ||
    mapping.erpIntegrated === true ||
    mapping.erpSyncStatus === 'SYNCED' ||
    mapping.erpTransactionId ||
    mapping.paymentConfirmed === true;

  const statusLabel = statusInfo.label
    || MAPPING_STATUS_LABELS[mapping.status]
    || mapping.status
    || 'N/A';
  const badgeVariant = statusInfo.variant === 'secondary' ? 'neutral' : (statusInfo.variant || undefined);
  const primaryDate = resolveMappingPrimaryDateDisplay(mapping);
  const listDate = resolveListDatePresentation(mapping);
  const usagePeriodLabel = isMonthlySubscription(mapping) ? formatUsagePeriod(mapping) : '';

  return (
    <div
      className="mg-v2-mapping-list-row"
      role={onView ? 'button' : undefined}
      tabIndex={onView ? 0 : undefined}
      onClick={handleRowClick}
      onKeyDown={handleRowKeyDown}
    >
      <div className="mg-v2-mapping-list-row__content">
        <div className="mg-v2-mapping-list-row__primary">
          <div className="mg-v2-mapping-list-row__participants">
            <div className="mg-v2-mapping-list-row__party">
              <span>{mapping.consultantName || 'N/A'}</span>
            </div>
            <span className="mg-v2-mapping-list-row__arrow">→</span>
            <div className="mg-v2-mapping-list-row__party">
              <span>{mapping.clientName || 'N/A'}</span>
            </div>
          </div>
          <div className="mg-v2-mapping-list-row__package">
            {resolveMappingPackageDisplayName(mapping) ? renderCompactPackageName(resolveMappingPackageDisplayName(mapping)) : <span>N/A</span>}
          </div>
        </div>

        <div className="mg-v2-mapping-list-row__meta">
          <div className="mg-v2-mapping-list-row__status-col">
            <StatusBadge
              status={mapping.status}
              variant={badgeVariant}
              className="mg-v2-mapping-list-row__status"
            >
              {statusLabel}
            </StatusBadge>
            <EngagementTypeBadge mapping={mapping} />
            {isErpIntegrated && (
              <span className="mg-v2-mapping-list-row__erp">
                ERP
              </span>
            )}
          </div>
          <div className="mg-v2-mapping-list-row__amount">
            {formatAmount(mapping.packagePrice ?? mapping.paymentAmount)}
          </div>
          <div className="mg-v2-mapping-list-row__sessions">
            <SessionProgressIndicator 
              used={mapping.usedSessions} 
              total={mapping.totalSessions}
              remaining={mapping.remainingSessions}
              hasCancelHistory={
                mapping.hasCancelHistory === true
                || Number(mapping.cancelledScheduleCount) > 0
              }
            />
          </div>
          <div
            className="mg-v2-mapping-list-row__date"
            data-testid="mapping-list-row-date"
            title={listDate.title}
          >
            <span className="mg-v2-mapping-list-row__date-label">
              {primaryDate.label}
            </span>
            {' '}
            {listDate.text}
          </div>
          {usagePeriodLabel ? (
            <div
              className="mg-v2-mapping-list-row__usage-period"
              data-testid="mapping-list-row-usage-period"
              title={`${MONTHLY_SUBSCRIPTION_UI.PERIOD_LABEL} ${usagePeriodLabel}`}
            >
              <span className="mg-v2-mapping-list-row__date-label">
                {MONTHLY_SUBSCRIPTION_UI.PERIOD_LABEL}
              </span>
              {' '}
              <SafeText>{usagePeriodLabel}</SafeText>
            </div>
          ) : null}
          {mapping.totalSessions > 0 && (
            <div className="mg-v2-mapping-list-row__schedule">
              <MGButton
                type="button"
                variant="outline"
                size="small"
                className={buildErpMgButtonClassName({
                  variant: 'outline',
                  size: 'sm',
                  loading: false,
                  className: 'mg-v2-mapping-list-row__schedule-link'
                })}
                loading={false}
                loadingText={ERP_MG_BUTTON_LOADING_TEXT}
                onClick={(event) => {
                  event.stopPropagation();
                  navigate(`${ADMIN_ROUTES.INTEGRATED_SCHEDULE}?consultantId=${mapping.consultantId}&clientId=${mapping.clientId}`);
                }}
                title="스케줄 보기"
                preventDoubleClick={false}
              >
                {t('common.labels.schedule')}
              </MGButton>
            </div>
          )}
        </div>
      </div>
      <div className="mg-v2-mapping-list-row__actions">
        <MappingEntityRowActions
          mapping={mapping}
          layout={ENTITY_ROW_ACTIONS_LAYOUT.CARD}
          menuId={`mapping-row-actions-${mapping.id}`}
          onView={onView}
          onEdit={onEdit}
          onRefund={onRefund}
          onConfirmPayment={onConfirmPayment}
          onConfirmDeposit={onConfirmDeposit}
          onApprove={onApprove}
          onChangePendingPackage={onChangePendingPackage}
          onCancelPendingMapping={onCancelPendingMapping}
          cancelPendingProcessing={cancelPendingProcessing}
        />
      </div>
    </div>
  );
};

export default MappingListRow;
