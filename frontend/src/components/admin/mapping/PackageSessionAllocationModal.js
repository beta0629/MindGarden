/**
 * 패키지 회기 배분 모달 — 원 상담사·남은 회기 미리 채움, 상담사 추가 시 균등 재분배,
 * 상담사별 회기 드롭다운(0..남은 회기−다른 상담사 합), 저장 1회.
 *
 * @author CoreSolution
 * @since 2026-12-16
 */

import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import PropTypes from 'prop-types';
import UnifiedModal from '../../common/modals/UnifiedModal';
import MGButton from '../../common/MGButton';
import CustomSelect from '../../common/CustomSelect';
import SafeErrorDisplay from '../../common/SafeErrorDisplay';
import { API_ENDPOINTS } from '../../../constants/apiEndpoints';
import { adminConsultantsWithStatsGet } from '../../../api/adminListFetch';
import { PACKAGE_SESSION_ALLOCATION_UI as UI } from '../../../constants/packageSessionAllocation';
import { buildErpMgButtonClassName, ERP_MG_BUTTON_LOADING_TEXT } from '../../erp/common/erpMgButtonProps';
import notificationManager from '../../../utils/notification';
import StandardizedApi from '../../../utils/standardizedApi';
import { toDisplayString, toErrorMessage, toSafeNumber } from '../../../utils/safeDisplay';
import { mapSessionSuccessionConsultantOptions } from '../../../utils/sessionSuccessionOptions';
import {
  addConsultantRow,
  buildInitialRows,
  buildSavePayload,
  filterAllocatableConsultants,
  hasSavedSumMismatch,
  isSumValid,
  removeConsultantRow,
  sessionOptionsFor,
  setRowSessions,
  sumSessions
} from '../../../utils/packageSessionAllocation';
import './PackageSessionAllocationModal.css';

const PackageSessionAllocationModal = ({ isOpen, mapping, onClose, onSaved }) => {
  const [info, setInfo] = useState(null);
  const [rows, setRows] = useState([]);
  const [consultantOptions, setConsultantOptions] = useState([]);
  const [loading, setLoading] = useState(false);
  const [loadError, setLoadError] = useState('');
  const [saving, setSaving] = useState(false);
  const [saveError, setSaveError] = useState('');
  const savingRef = useRef(false);
  const saveErrorRef = useRef(null);

  const mappingId = mapping?.id ?? null;
  const remaining = toSafeNumber(info?.remainingSessions, 0);

  const load = useCallback(async() => {
    if (mappingId == null) {
      return;
    }
    setLoading(true);
    setLoadError('');
    try {
      const [allocRaw, consultantsRaw] = await Promise.all([
        StandardizedApi.get(API_ENDPOINTS.ADMIN.MAPPINGS.SESSION_ALLOCATIONS(mappingId)),
        adminConsultantsWithStatsGet().catch(() => null)
      ]);
      const body = allocRaw?.data ?? allocRaw;
      setInfo(body);
      setRows(buildInitialRows(body));
      setConsultantOptions(consultantsRaw
        ? mapSessionSuccessionConsultantOptions(filterAllocatableConsultants(consultantsRaw))
        : []);
    } catch (error) {
      setLoadError(toErrorMessage(error, UI.LOAD_FAILED));
      setInfo(null);
      setRows([]);
    } finally {
      setLoading(false);
    }
  }, [mappingId]);

  useEffect(() => {
    if (isOpen) {
      setSaveError('');
      load();
    }
  }, [isOpen, load]);

  const addableOptions = useMemo(() => {
    const selected = new Set(rows.map((row) => row.consultantId));
    return consultantOptions.filter((opt) => !selected.has(String(opt.value)));
  }, [consultantOptions, rows]);

  const handleAdd = useCallback((value) => {
    const option = consultantOptions.find((opt) => String(opt.value) === String(value));
    if (!option) {
      return;
    }
    setRows((prev) => addConsultantRow(prev, option, remaining));
  }, [consultantOptions, remaining]);

  const handleRemove = useCallback((consultantId) => {
    setRows((prev) => removeConsultantRow(prev, consultantId, remaining));
  }, [remaining]);

  const handleCountChange = useCallback((index, value) => {
    setRows((prev) => setRowSessions(prev, index, value));
  }, []);

  const total = sumSessions(rows);
  const sumOk = rows.length > 0 && isSumValid(rows, remaining);
  const savedSumMismatch = hasSavedSumMismatch(rows, remaining);

  useEffect(() => {
    if (saveError && saveErrorRef.current && typeof saveErrorRef.current.scrollIntoView === 'function') {
      saveErrorRef.current.scrollIntoView({ block: 'nearest' });
    }
  }, [saveError]);

  const handleSave = useCallback(async() => {
    if (savingRef.current || !sumOk || mappingId == null) {
      return;
    }
    savingRef.current = true;
    setSaving(true);
    setSaveError('');
    try {
      const res = await StandardizedApi.put(
        API_ENDPOINTS.ADMIN.MAPPINGS.SESSION_ALLOCATIONS(mappingId),
        buildSavePayload(rows)
      );
      notificationManager.success(UI.SAVED);
      if (typeof onSaved === 'function') {
        await onSaved(res?.data ?? res);
      }
      onClose();
    } catch (error) {
      const message = toErrorMessage(error, UI.SAVE_FAILED);
      setSaveError(message);
      notificationManager.error(message);
    } finally {
      savingRef.current = false;
      setSaving(false);
    }
  }, [mappingId, onClose, onSaved, rows, sumOk]);

  const actions = (
    <>
      <MGButton
        type="button"
        variant="secondary"
        className={buildErpMgButtonClassName({ variant: 'secondary', size: 'md', loading: false })}
        loading={false}
        loadingText={ERP_MG_BUTTON_LOADING_TEXT}
        onClick={onClose}
        disabled={saving}
        preventDoubleClick={false}
      >
        {UI.CANCEL_LABEL}
      </MGButton>
      <MGButton
        type="button"
        variant="primary"
        className={buildErpMgButtonClassName({ variant: 'primary', size: 'md', loading: saving })}
        loading={saving}
        loadingText={ERP_MG_BUTTON_LOADING_TEXT}
        onClick={handleSave}
        disabled={saving || loading || Boolean(loadError) || !sumOk}
        preventDoubleClick
        data-testid="session-allocation-save"
      >
        {UI.SAVE_LABEL}
      </MGButton>
    </>
  );

  return (
    <UnifiedModal
      isOpen={isOpen}
      onClose={onClose}
      title={UI.MODAL_TITLE}
      size="medium"
      className="mg-v2-ad-b0kla mg-v2-ad-b0kla__modal session-allocation-modal"
      loading={loading}
      actions={actions}
      backdropClick={!saving}
    >
      <div className="session-allocation-modal__body">
        {saveError ? (
          <div
            ref={saveErrorRef}
            className="session-allocation-modal__alert"
            role="alert"
            data-testid="session-allocation-save-error"
          >
            <SafeErrorDisplay error={saveError} variant="inline" fallback={UI.SAVE_FAILED} />
          </div>
        ) : null}
        {loadError ? (
          <SafeErrorDisplay error={loadError} variant="inline" fallback={UI.LOAD_FAILED} />
        ) : (
          <>
            <dl className="session-allocation-modal__facts">
              <div className="session-allocation-modal__fact">
                <dt>{UI.CLIENT_LABEL}</dt>
                <dd data-testid="session-allocation-client">
                  {toDisplayString(info?.clientName ?? mapping?.clientName, '—')}
                </dd>
              </div>
              <div className="session-allocation-modal__fact">
                <dt>{UI.PACKAGE_LABEL}</dt>
                <dd data-testid="session-allocation-package">
                  {toDisplayString(info?.packageName ?? mapping?.packageName, '—')}
                </dd>
              </div>
              <div className="session-allocation-modal__fact">
                <dt>{UI.REMAINING_LABEL}</dt>
                <dd data-testid="session-allocation-remaining">
                  {remaining}
                  {UI.SESSIONS_SUFFIX}
                </dd>
              </div>
            </dl>

            <ul className="session-allocation-modal__rows" aria-label={UI.MODAL_TITLE}>
              {rows.map((row, index) => (
                <li
                  key={row.consultantId}
                  className="session-allocation-modal__row"
                  data-testid={`session-allocation-row-${row.consultantId}`}
                >
                  <div className="session-allocation-modal__who">
                    <span className="session-allocation-modal__name">
                      {toDisplayString(
                        row.consultantName
                          || consultantOptions.find((o) => String(o.value) === row.consultantId)?.label,
                        '상담사'
                      )}
                    </span>
                    {row.original ? (
                      <span className="mg-v2-chip session-allocation-modal__badge">{UI.CURRENT_BADGE}</span>
                    ) : null}
                    {row.saved && row.usedSessions > 0 ? (
                      <span className="session-allocation-modal__meta">
                        {UI.USED_PREFIX}
                        {' '}
                        {row.usedSessions}
                        {UI.SESSIONS_SUFFIX}
                      </span>
                    ) : null}
                  </div>
                  <div className="session-allocation-modal__controls">
                    <select
                      className="mg-v2-select session-allocation-modal__select"
                      aria-label={`${toDisplayString(row.consultantName, '상담사')} ${UI.SESSION_COUNT_ARIA}`}
                      data-testid={`session-allocation-count-${row.consultantId}`}
                      value={String(row.sessions)}
                      onChange={(e) => handleCountChange(index, e.target.value)}
                      disabled={saving}
                    >
                      {sessionOptionsFor(rows, index, remaining).map((n) => (
                        <option key={n} value={String(n)}>
                          {n}
                          {UI.SESSIONS_SUFFIX}
                        </option>
                      ))}
                    </select>
                    {!row.original ? (
                      <MGButton
                        type="button"
                        variant="outline"
                        size="small"
                        className={buildErpMgButtonClassName({ variant: 'outline', size: 'sm', loading: false }) + ' session-allocation-modal__remove'}
                        loading={false}
                        loadingText={ERP_MG_BUTTON_LOADING_TEXT}
                        onClick={() => handleRemove(row.consultantId)}
                        disabled={saving}
                        preventDoubleClick={false}
                        data-testid={`session-allocation-remove-${row.consultantId}`}
                      >
                        {UI.REMOVE_LABEL}
                      </MGButton>
                    ) : null}
                  </div>
                </li>
              ))}
            </ul>

            <div className="session-allocation-modal__add">
              <span className="session-allocation-modal__label" id="session-allocation-add-label">
                {UI.ADD_CONSULTANT_LABEL}
              </span>
              <CustomSelect
                options={addableOptions}
                value=""
                onChange={handleAdd}
                placeholder={UI.ADD_CONSULTANT_PLACEHOLDER}
                disabled={loading || saving}
              />
            </div>

            <p
              className={sumOk
                ? 'session-allocation-modal__sum'
                : 'session-allocation-modal__sum session-allocation-modal__sum--warn'}
              aria-live="polite"
              data-testid="session-allocation-sum"
            >
              {UI.SUM_LABEL}
              {' '}
              {total}
              {UI.SESSIONS_SUFFIX}
              {' / '}
              {remaining}
              {UI.SESSIONS_SUFFIX}
              {!sumOk ? (
                <span className="session-allocation-modal__sum-hint">{UI.SUM_MISMATCH}</span>
              ) : null}
            </p>
            {savedSumMismatch ? (
              <p className="session-allocation-modal__notice" role="status" data-testid="session-allocation-saved-sum-notice">
                {UI.SAVED_SUM_NOTICE}
              </p>
            ) : null}
          </>
        )}
      </div>
    </UnifiedModal>
  );
};

PackageSessionAllocationModal.propTypes = {
  isOpen: PropTypes.bool,
  mapping: PropTypes.shape({
    id: PropTypes.oneOfType([PropTypes.number, PropTypes.string]),
    clientName: PropTypes.string,
    packageName: PropTypes.string
  }),
  onClose: PropTypes.func.isRequired,
  onSaved: PropTypes.func
};

PackageSessionAllocationModal.defaultProps = {
  isOpen: false,
  mapping: null,
  onSaved: null
};

export default PackageSessionAllocationModal;
