/**
 * CardActionGroup — 통합 스케줄 카드 하단 액션 (Clinic-OS v2.1 2행)
 * Face 「상세」 버튼 없음 — peek는 MappingScheduleCard body 클릭으로 처리.
 * SSOT: docs/design-system/clinic-os-sidebar-cards.md
 *
 * @author CoreSolution
 * @since 2026-04-30
 */

import React from 'react';
import PropTypes from 'prop-types';
import { CardActionGroup as CommonCardActionGroup } from '../../../../common';
import ActionBar from '../../../../common/ActionBar';
import ActionBarButton from '../../../../common/ActionBarButton';
import MappingMatchActions from '../../molecules/MappingMatchActions';
import { SESSION_EXTENSION_UI } from '../../../../../utils/sessionExtensionPending';
import { SESSION_SUCCESSION_UI } from '../../../../../constants/sessionSuccession';
import { PACKAGE_SESSION_ALLOCATION_UI } from '../../../../../constants/packageSessionAllocation';
import { PACKAGE_PAYMENT_HISTORY_UI } from '../../../../../constants/packagePaymentHistory';
import {
  MAPPING_DESYNC_CTA_TYPE,
  MAPPING_DESYNC_KIND,
  resolveMappingScheduleDesync
} from '../utils/mappingScheduleDesync';
import { toDisplayString } from '../../../../../utils/safeDisplay';
import { isActiveAssignableMapping } from '../../constants/integratedScheduleSidebarFilterConstants';
import { isMonthlySubscription } from '../../../../../utils/monthlySubscription';

const CardActionGroup = ({
  mapping,
  onOpenPeek: _onOpenPeek,
  onScheduleFromCard,
  onPayment,
  onDeposit,
  onApprove,
  onCheckoutSameDay,
  onCancelPendingMapping,
  onChangePendingPackage,
  onDesyncAction,
  onSessionExtension,
  onSessionSuccession,
  onSessionAllocation,
  onConfirmSessionExtensionPayment,
  onCancelSessionExtension,
  onPackagePaymentHistory,
  approveProcessing,
  cancelPendingProcessing,
  desyncProcessing
}) => {
  const pendingExtension = mapping?.pendingSessionExtension;
  const hasPendingExtension = Boolean(pendingExtension?.id);
  const desync = resolveMappingScheduleDesync(mapping);
  const showCleanupCta =
    desync.kind === MAPPING_DESYNC_KIND.CLEANUP
    && desync.ctaType === MAPPING_DESYNC_CTA_TYPE.CLEANUP
    && onDesyncAction;
  const showCompleteCta =
    desync.kind === MAPPING_DESYNC_KIND.STATUS
    && desync.ctaType === MAPPING_DESYNC_CTA_TYPE.COMPLETE
    && onDesyncAction;
  const emphasizeCancelDanger = desync.kind === MAPPING_DESYNC_KIND.CANCEL;
  const desyncCtaLabel = toDisplayString(desync.ctaLabel, '');
  const remainingSessions = Number(mapping?.remainingSessions);
  const assignable = isActiveAssignableMapping(mapping);
  const monthlySubscription = isMonthlySubscription(mapping);
  const canOfferSuccession =
    assignable
    && !monthlySubscription
    && !hasPendingExtension
    && onSessionSuccession
    && (Number.isFinite(remainingSessions) ? remainingSessions > 0 : true);
  const canOfferAllocation =
    assignable
    && !monthlySubscription
    && onSessionAllocation
    && Number.isFinite(remainingSessions)
    && remainingSessions > 0;

  return (
  <CommonCardActionGroup className="integrated-schedule__card-actions">
    <ActionBar align="start" gap="sm" className="integrated-schedule__card-actionbar">
      {onScheduleFromCard && (
        <ActionBarButton
          type="button"
          variant="ghost"
          size="sm"
          className="integrated-schedule__btn-schedule-from-card"
          onClick={onScheduleFromCard}
          aria-label="일정 등록"
        >
          일정 등록
        </ActionBarButton>
      )}
      {assignable && !monthlySubscription && !hasPendingExtension && onSessionExtension && (
        <ActionBarButton
          type="button"
          variant="ghost"
          size="sm"
          className="integrated-schedule__btn-add-sessions-from-card"
          onClick={() => onSessionExtension(mapping)}
          aria-label={SESSION_EXTENSION_UI.ADD_LABEL}
        >
          {SESSION_EXTENSION_UI.ADD_LABEL}
        </ActionBarButton>
      )}
      {canOfferSuccession && (
        <ActionBarButton
          type="button"
          variant="ghost"
          size="sm"
          className="integrated-schedule__btn-session-succession"
          onClick={(event) => {
            event.stopPropagation();
            onSessionSuccession(mapping);
          }}
          aria-label={SESSION_SUCCESSION_UI.ACTION_LABEL}
          data-testid={`mapping-session-succession-${mapping?.id ?? 'unknown'}`}
        >
          {SESSION_SUCCESSION_UI.ACTION_LABEL}
        </ActionBarButton>
      )}
      {canOfferAllocation && (
        <ActionBarButton
          type="button"
          variant="ghost"
          size="sm"
          className="integrated-schedule__btn-session-allocation"
          onClick={(event) => {
            event.stopPropagation();
            onSessionAllocation(mapping);
          }}
          aria-label={PACKAGE_SESSION_ALLOCATION_UI.ACTION_LABEL}
          data-testid={`mapping-session-allocation-${mapping?.id ?? 'unknown'}`}
        >
          {PACKAGE_SESSION_ALLOCATION_UI.ACTION_LABEL}
        </ActionBarButton>
      )}
      {assignable && onPackagePaymentHistory && (
        <ActionBarButton
          type="button"
          variant="ghost"
          size="sm"
          className="integrated-schedule__btn-package-payment-history"
          onClick={(event) => {
            event.stopPropagation();
            onPackagePaymentHistory(mapping);
          }}
          aria-label={PACKAGE_PAYMENT_HISTORY_UI.CARD_ACTION_LABEL}
          data-testid={`mapping-package-payment-history-${mapping?.id ?? 'unknown'}`}
        >
          {PACKAGE_PAYMENT_HISTORY_UI.CARD_ACTION_LABEL}
        </ActionBarButton>
      )}
      {assignable && hasPendingExtension && onConfirmSessionExtensionPayment && (
        <ActionBarButton
          type="button"
          variant="primary"
          size="sm"
          className="integrated-schedule__btn-confirm-session-extension"
          onClick={() => onConfirmSessionExtensionPayment(mapping)}
          aria-label={SESSION_EXTENSION_UI.CONFIRM_LABEL}
        >
          {SESSION_EXTENSION_UI.CONFIRM_LABEL}
        </ActionBarButton>
      )}
      {assignable && hasPendingExtension && onCancelSessionExtension && (
        <ActionBarButton
          type="button"
          variant="ghost"
          size="sm"
          className="integrated-schedule__btn-cancel-session-extension integrated-schedule__btn-cancel-pending"
          onClick={() => onCancelSessionExtension(mapping)}
          aria-label={SESSION_EXTENSION_UI.CANCEL_LABEL}
        >
          {SESSION_EXTENSION_UI.CANCEL_LABEL}
        </ActionBarButton>
      )}
      {showCleanupCta && (
        <ActionBarButton
          type="button"
          variant="danger"
          size="sm"
          className="integrated-schedule__action-danger integrated-schedule__btn-desync-cleanup"
          loading={desyncProcessing}
          disabled={desyncProcessing}
          onClick={() => onDesyncAction(mapping, desync)}
          aria-label={desyncCtaLabel}
          data-testid={`mapping-desync-cleanup-${mapping?.id ?? 'unknown'}`}
        >
          {desyncCtaLabel}
        </ActionBarButton>
      )}
      {showCompleteCta && (
        <ActionBarButton
          type="button"
          variant="danger"
          size="sm"
          className="integrated-schedule__action-danger integrated-schedule__btn-desync-complete"
          loading={desyncProcessing}
          disabled={desyncProcessing}
          onClick={() => onDesyncAction(mapping, desync)}
          aria-label={desyncCtaLabel}
          data-testid={`mapping-desync-complete-${mapping?.id ?? 'unknown'}`}
        >
          {desyncCtaLabel}
        </ActionBarButton>
      )}
      <MappingMatchActions
        mapping={mapping}
        onPayment={onPayment}
        onDeposit={onDeposit}
        onApprove={onApprove}
        onCheckoutSameDay={onCheckoutSameDay}
        onCancelPendingMapping={onCancelPendingMapping}
        onChangePendingPackage={onChangePendingPackage}
        cancelPendingProcessing={cancelPendingProcessing}
        emphasizeCancelDanger={emphasizeCancelDanger}
        disabled={approveProcessing}
        loading={approveProcessing}
      />
    </ActionBar>
  </CommonCardActionGroup>
  );
};

CardActionGroup.propTypes = {
  mapping: PropTypes.shape({
    id: PropTypes.oneOfType([PropTypes.string, PropTypes.number]),
    status: PropTypes.string,
    paymentTiming: PropTypes.string,
    clientName: PropTypes.string,
    remainingSessions: PropTypes.number,
    hasConsultationSchedule: PropTypes.bool,
    nextConsultationDate: PropTypes.string,
    pendingSessionExtension: PropTypes.object
  }),
  onOpenPeek: PropTypes.func,
  onScheduleFromCard: PropTypes.func,
  onPayment: PropTypes.func,
  onDeposit: PropTypes.func,
  onApprove: PropTypes.func,
  onCheckoutSameDay: PropTypes.func,
  onCancelPendingMapping: PropTypes.func,
  onChangePendingPackage: PropTypes.func,
  onDesyncAction: PropTypes.func,
  onSessionExtension: PropTypes.func,
  onSessionSuccession: PropTypes.func,
  onSessionAllocation: PropTypes.func,
  onConfirmSessionExtensionPayment: PropTypes.func,
  onCancelSessionExtension: PropTypes.func,
  onPackagePaymentHistory: PropTypes.func,
  approveProcessing: PropTypes.bool,
  cancelPendingProcessing: PropTypes.bool,
  desyncProcessing: PropTypes.bool
};

CardActionGroup.defaultProps = {
  mapping: null,
  onOpenPeek: null,
  onScheduleFromCard: null,
  onPayment: null,
  onDeposit: null,
  onApprove: null,
  onCheckoutSameDay: null,
  onCancelPendingMapping: null,
  onChangePendingPackage: null,
  onDesyncAction: null,
  onSessionExtension: null,
  onSessionSuccession: null,
  onSessionAllocation: null,
  onConfirmSessionExtensionPayment: null,
  onCancelSessionExtension: null,
  onPackagePaymentHistory: null,
  approveProcessing: false,
  cancelPendingProcessing: false,
  desyncProcessing: false
};

export default CardActionGroup;
