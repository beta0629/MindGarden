import React, { useState, useEffect, useCallback, useRef, useMemo } from 'react';
import PropTypes from 'prop-types';
import { useNavigate, useParams } from 'react-router-dom';
import AdminCommonLayout from '../../../layout/AdminCommonLayout';
import ActionBar from '../../../common/ActionBar';
import ActionBarButton from '../../../common/ActionBarButton';
import SettingSwitchRow from '../../../common/molecules/SettingSwitchRow';
import SafeText from '../../../common/SafeText';
import StandardizedApi from '../../../../utils/standardizedApi';
import notificationManager from '../../../../utils/notification';
import { toDisplayString, toErrorMessage } from '../../../../utils/safeDisplay';
import ContentArea from '../../../dashboard-v2/content/ContentArea';
import ContentHeader from '../../../dashboard-v2/content/ContentHeader';
import {
  CODE_GROUP_CONSULTATION_PACKAGE,
  CODE_ISSUE_MODE,
  API,
  LABELS
} from '../../../../constants/packagePricingConstants';
import {
  MONTHLY_SUBSCRIPTION_UI,
  PACKAGE_USAGE_TYPE_OPTIONS
} from '../../../../constants/monthlySubscription';
import {
  parseExtraData,
  buildExtraDataString,
  isPublicVisible,
  resolvePackageUsageType,
  listRefundBasisPackageOptions,
  findLatestMonthlyRefundBasisCode,
  EXTRA_DATA_USAGE_TYPE
} from '../../../../utils/packagePricing';
import { isMonthlySubscription } from '../../../../utils/monthlySubscription';
import {
  calculateComposition,
  clampDiscountRate,
  mapPackageCodesToCompositionOptions
} from '../../../../utils/packageComposition';
import '../../../../styles/unified-design-tokens.css';
import '../../AdminDashboard/AdminDashboardB0KlA.css';
import '../PackagePricingPage.css';

const INITIAL_FORM = {
  codeValue: '',
  codeLabel: '',
  koreanName: '',
  sessions: '',
  price: '',
  remark: '',
  isActive: true,
  publicVisible: true,
  items: [],
  discountRate: 0,
  originalPrice: 0,
  category: null,
  usageType: EXTRA_DATA_USAGE_TYPE.SESSION_PASS,
  refundSingleSessionCode: ''
};

function PackagePricingDetailPage({ isNew: isNewProp }) {
  const navigate = useNavigate();
  const { id } = useParams();
  const isNew = isNewProp === true;
  const [loading, setLoading] = useState(!isNew);
  const [form, setForm] = useState(INITIAL_FORM);
  const [formErrors, setFormErrors] = useState({});
  const [submitLoading, setSubmitLoading] = useState(false);
  const [toggleBusyKind, setToggleBusyKind] = useState(null);
  const [listLength, setListLength] = useState(0);
  const [availableItems, setAvailableItems] = useState([]);
  const [codeIssueMode, setCodeIssueMode] = useState(CODE_ISSUE_MODE.AUTO);
  const [tenantPackageCodes, setTenantPackageCodes] = useState([]);
  const publicVisibleTouchedRef = useRef(false);
  const isMonthly = isMonthlySubscription(form);

  const refundBasisOptions = useMemo(
    () => listRefundBasisPackageOptions(tenantPackageCodes),
    [tenantPackageCodes]
  );

  const recalculatePricing = useCallback((newItems, discountRate, prevForm) => {
    if (!newItems || newItems.length === 0) {
      return {
        ...prevForm,
        items: [],
        sessions: prevForm.items?.length > 0 ? '' : prevForm.sessions,
        price: prevForm.items?.length > 0 ? '' : prevForm.price,
        originalPrice: 0,
        discountRate: 0
      };
    }
    const { sessions, originalPrice, price } = calculateComposition(newItems, discountRate);

    return {
      ...prevForm,
      items: newItems,
      sessions: String(sessions),
      price: String(price),
      originalPrice,
      discountRate
    };
  }, []);

  const loadData = useCallback(async () => {
    setLoading(true);
    try {
      const data = await StandardizedApi.get(API.TENANT_CODES_LIST, {
        codeGroup: CODE_GROUP_CONSULTATION_PACKAGE,
        includeInactive: true
      });
      const codes = data?.codes ?? (Array.isArray(data) ? data : []);
      setTenantPackageCodes(codes);
      setListLength(codes.length);

      // 구성 후보: 활성·미삭제·월 정액 제외. 판매 중지만 편집 대상 로드용으로 codes 에 남긴다.
      const parsedItems = mapPackageCodesToCompositionOptions(
        codes.filter((row) => row
          && row.isActive !== false
          && !row.isDeleted
          && resolvePackageUsageType(row?.extraData) !== EXTRA_DATA_USAGE_TYPE.MONTHLY_SUBSCRIPTION)
      );
      setAvailableItems(parsedItems);

      if (!isNew) {
        const row = codes.find((r) => String(r.id) === String(id));
        if (!row) {
          notificationManager.show('패키지를 찾을 수 없습니다.', 'error');
          navigate('/admin/package-pricing');
          return;
        }
        const extra = parseExtraData(row.extraData);
        setForm({
          codeValue: row.codeValue || '',
          codeLabel: row.codeLabel || '',
          koreanName: row.koreanName || row.codeLabel || '',
          sessions: (extra.sessions !== null && extra.sessions !== undefined) ? String(extra.sessions) : '',
          price: (extra.price !== null && extra.price !== undefined) ? String(extra.price) : '',
          remark: extra.remark || '',
          isActive: row.isActive === true || row.isActive === undefined,
          publicVisible: isPublicVisible(row.extraData),
          items: extra.items || [],
          discountRate: extra.discountRate || 0,
          originalPrice: extra.originalPrice || 0,
          category: extra.category,
          usageType: resolvePackageUsageType(extra),
          refundSingleSessionCode: extra.refundSingleSessionCode || ''
        });
      }
    } catch (err) {
      console.error('데이터 조회 실패:', err);
      if (!isNew) notificationManager.show('패키지 정보를 불러오는데 실패했습니다.', 'error');
    } finally {
      setLoading(false);
    }
  }, [id, isNew, navigate]);

  useEffect(() => {
    if (isNew) {
      setForm(INITIAL_FORM);
      setFormErrors({});
      setCodeIssueMode(CODE_ISSUE_MODE.AUTO);
      publicVisibleTouchedRef.current = false;
    }
    loadData();
  }, [isNew, loadData]);

  const handleCodeIssueModeChange = (nextMode) => {
    setCodeIssueMode(nextMode);
    setFormErrors((prev) => {
      if (!prev.codeValue) return prev;
      const next = { ...prev };
      delete next.codeValue;
      return next;
    });
    if (nextMode === CODE_ISSUE_MODE.AUTO) {
      setForm((f) => ({ ...f, codeValue: '' }));
    }
  };

  const handleUsageTypeChange = (e) => {
    const usageType = e.target.value;
    const monthly = isMonthlySubscription({ usageType });
    setForm((prev) => {
      let next = { ...prev, usageType };
      if (isNew && !publicVisibleTouchedRef.current) {
        next.publicVisible = !monthly;
      }
      if (isNew && monthly && !next.refundSingleSessionCode) {
        const defaultCode = findLatestMonthlyRefundBasisCode(tenantPackageCodes);
        if (defaultCode && refundBasisOptions.some((o) => o.value === defaultCode)) {
          next = { ...next, refundSingleSessionCode: defaultCode };
        }
      }
      if (!monthly) {
        next = { ...next, refundSingleSessionCode: '' };
      }
      return !monthly && next.items.length > 0
        ? recalculatePricing(next.items, next.discountRate, next)
        : next;
    });
    setFormErrors(({ sessions: _sessions, refundSingleSessionCode: _refund, ...rest }) => rest);
  };

  const handleAddItem = (e) => {
    const itemValue = e.target.value;
    if (!itemValue) return;
    const item = availableItems.find((i) => i.value === itemValue);
    if (!item) return;

    setForm((prev) => recalculatePricing([...prev.items, item], prev.discountRate, prev));
    e.target.value = '';
  };

  const handleRemoveItem = (index) => {
    setForm((prev) => recalculatePricing(
      prev.items.filter((_, i) => i !== index),
      prev.discountRate,
      prev
    ));
  };

  const handleDiscountChange = (e) => {
    const rateString = e.target.value;
    const rate = rateString === '' ? 0 : clampDiscountRate(rateString);
    setForm((prev) => recalculatePricing(prev.items, rateString === '' ? '' : rate, prev));
  };

  const buildCurrentExtraDataString = useCallback((publicVisibleOverride) => {
    const sessionsNum = Number.parseInt(form.sessions, 10);
    const priceNum = Number.parseInt(form.price, 10);
    const publicVisible = publicVisibleOverride !== undefined
      ? publicVisibleOverride !== false
      : form.publicVisible !== false;
    const price = Number.isNaN(priceNum) ? 0 : priceNum;
    return buildExtraDataString({
      sessions: isMonthly || Number.isNaN(sessionsNum) ? 0 : sessionsNum,
      price,
      remark: form.remark.trim(),
      items: isMonthly ? [] : form.items,
      discountRate: isMonthly ? 0 : form.discountRate,
      originalPrice: isMonthly ? price : form.originalPrice,
      publicVisible,
      category: form.category,
      usageType: form.usageType,
      refundSingleSessionCode: isMonthly ? form.refundSingleSessionCode : null
    });
  }, [form, isMonthly]);

  const handleIsActiveChange = async(next) => {
    if (isNew) {
      setForm((f) => ({ ...f, isActive: next }));
      return;
    }
    if (toggleBusyKind) {
      return;
    }
    const prev = !!form.isActive;
    setForm((f) => ({ ...f, isActive: next }));
    setToggleBusyKind('active');
    try {
      await StandardizedApi.put(`${API.TENANT_COMMON_CODES}/${id}`, {
        codeLabel: form.codeLabel.trim() || form.koreanName.trim(),
        koreanName: form.koreanName.trim(),
        codeDescription: form.remark.trim() || null,
        isActive: next,
        extraData: buildCurrentExtraDataString()
      });
      notificationManager.show(
        next ? LABELS.TOAST_ACTIVE_ON : LABELS.TOAST_ACTIVE_OFF,
        'success'
      );
    } catch (err) {
      setForm((f) => ({ ...f, isActive: prev }));
      notificationManager.show(err.message || LABELS.TOAST_TOGGLE_FAIL, 'error');
    } finally {
      setToggleBusyKind(null);
    }
  };

  const handlePublicVisibleChange = async(next) => {
    if (isNew) {
      publicVisibleTouchedRef.current = true;
      setForm((f) => ({ ...f, publicVisible: next }));
      return;
    }
    if (toggleBusyKind) {
      return;
    }
    const prev = !!form.publicVisible;
    setForm((f) => ({ ...f, publicVisible: next }));
    setToggleBusyKind('public');
    try {
      await StandardizedApi.put(`${API.TENANT_COMMON_CODES}/${id}`, {
        codeLabel: form.codeLabel.trim() || form.koreanName.trim(),
        koreanName: form.koreanName.trim(),
        codeDescription: form.remark.trim() || null,
        isActive: form.isActive === true || form.isActive === undefined,
        extraData: buildCurrentExtraDataString(next)
      });
      notificationManager.show(
        next ? LABELS.TOAST_PUBLIC_ON : LABELS.TOAST_PUBLIC_OFF,
        'success'
      );
    } catch (err) {
      setForm((f) => ({ ...f, publicVisible: prev }));
      notificationManager.show(err.message || LABELS.TOAST_TOGGLE_FAIL, 'error');
    } finally {
      setToggleBusyKind(null);
    }
  };

  const validateForm = () => {
    const err = {};
    if (isNew) {
      if (codeIssueMode === CODE_ISSUE_MODE.MANUAL && !String(form.codeValue).trim()) {
        err.codeValue = LABELS.CODE_REQUIRED;
      }
      if (!String(form.koreanName).trim()) err.koreanName = '패키지명을 입력하세요.';
    }
    const sessionsNum = Number.parseInt(form.sessions, 10);
    if (!isMonthly && (form.sessions === '' || Number.isNaN(sessionsNum) || sessionsNum < 0)) {
      err.sessions = '회기 수는 0 이상의 숫자를 입력하세요.';
    }
    const priceNum = Number.parseInt(form.price, 10);
    if (form.price === '' || Number.isNaN(priceNum) || priceNum < 0) {
      err.price = '가격(원)을 0 이상의 숫자로 입력하세요.';
    }
    if (isMonthly && !String(form.refundSingleSessionCode || '').trim()) {
      err.refundSingleSessionCode = MONTHLY_SUBSCRIPTION_UI.REFUND_BASIS_REQUIRED;
    }
    setFormErrors(err);
    return Object.keys(err).length === 0;
  };

  const handleSubmit = async () => {
    if (!validateForm()) return;
    setSubmitLoading(true);
    try {
      const extraDataStr = buildCurrentExtraDataString();

      if (isNew) {
        const payload = {
          codeGroup: CODE_GROUP_CONSULTATION_PACKAGE,
          codeLabel: form.codeLabel.trim() || form.koreanName.trim(),
          koreanName: form.koreanName.trim(),
          codeDescription: form.remark.trim() || null,
          sortOrder: listLength,
          isActive: form.isActive,
          extraData: extraDataStr
        };
        if (codeIssueMode === CODE_ISSUE_MODE.MANUAL) {
          payload.codeValue = form.codeValue.trim();
        }
        await StandardizedApi.post(API.TENANT_COMMON_CODES, payload);
        notificationManager.show('패키지가 등록되었습니다.', 'success');
      } else {
        await StandardizedApi.put(`${API.TENANT_COMMON_CODES}/${id}`, {
          codeLabel: form.codeLabel.trim() || form.koreanName.trim(),
          koreanName: form.koreanName.trim(),
          codeDescription: form.remark.trim() || null,
          isActive: form.isActive,
          extraData: extraDataStr
        });
        notificationManager.show('패키지가 수정되었습니다.', 'success');
      }
      navigate('/admin/package-pricing');
    } catch (err) {
      notificationManager.show(
        toErrorMessage(err, isNew ? '패키지 등록에 실패했습니다.' : '패키지 수정에 실패했습니다.'),
        'error'
      );
    } finally {
      setSubmitLoading(false);
    }
  };

  const goToList = () => navigate('/admin/package-pricing');

  const pageTitle = isNew ? LABELS.NEW_PAGE_TITLE : LABELS.DETAIL_PAGE_TITLE;
  const isBuilderActive = !isMonthly && form.items && form.items.length > 0;
  const codeValueDisplay = toDisplayString(form.codeValue, '—');

  return (
    <AdminCommonLayout
      title={pageTitle}
      loading={loading}
      loadingText="데이터를 불러오는 중..."
    >
      <ContentArea
        className="mg-v2-package-pricing mg-v2-package-pricing--clinic-os"
        ariaLabel={pageTitle}
      >
        <ContentHeader
          title={pageTitle}
          subtitle={LABELS.PAGE_SUBTITLE}
          titleId="package-pricing-detail-title"
          actions={(
            <ActionBarButton
              variant="outline"
              onClick={goToList}
              className="mg-v2-package-header-btn--secondary"
            >
              {LABELS.LIST_BACK}
            </ActionBarButton>
          )}
        />

        <div className="mg-v2-package-pricing__form-stack">
            <section className="mg-v2-ad-b0kla__card mg-v2-package-pricing__form-card">
              <h3 className="mg-v2-ad-b0kla__section-title">기본 정보</h3>
              <div className="mg-v2-package-pricing__form-stack">
                <div>
                  <label className="mg-v2-form-label mg-v2-package-pricing__form-label">
                    {LABELS.LABEL_CODE}
                  </label>
                  {isNew ? (
                    <>
                      <div
                        className="mg-v2-package-pricing__code-issue"
                        role="radiogroup"
                        aria-label={LABELS.LABEL_CODE_ISSUE}
                      >
                        <label className="mg-v2-package-pricing__code-issue-option">
                          <input
                            type="radio"
                            name="package-code-issue-mode"
                            value={CODE_ISSUE_MODE.AUTO}
                            checked={codeIssueMode === CODE_ISSUE_MODE.AUTO}
                            onChange={() => handleCodeIssueModeChange(CODE_ISSUE_MODE.AUTO)}
                          />
                          <span>{LABELS.CODE_ISSUE_AUTO}</span>
                        </label>
                        <label className="mg-v2-package-pricing__code-issue-option">
                          <input
                            type="radio"
                            name="package-code-issue-mode"
                            value={CODE_ISSUE_MODE.MANUAL}
                            checked={codeIssueMode === CODE_ISSUE_MODE.MANUAL}
                            onChange={() => handleCodeIssueModeChange(CODE_ISSUE_MODE.MANUAL)}
                          />
                          <span>{LABELS.CODE_ISSUE_MANUAL}</span>
                        </label>
                      </div>
                      {codeIssueMode === CODE_ISSUE_MODE.AUTO ? (
                        <p className="mg-v2-package-pricing__code-hint">
                          <SafeText>{LABELS.CODE_AUTO_HINT}</SafeText>
                        </p>
                      ) : (
                        <input
                          type="text"
                          className="mg-v2-form-input mg-v2-package-pricing__form-control"
                          value={form.codeValue}
                          onChange={(e) => setForm((f) => ({ ...f, codeValue: e.target.value }))}
                          placeholder={LABELS.CODE_MANUAL_PLACEHOLDER}
                          aria-label={LABELS.LABEL_CODE}
                        />
                      )}
                      {formErrors.codeValue && (
                        <span className="mg-v2-form-error mg-v2-package-pricing__form-error">
                          <SafeText>{formErrors.codeValue}</SafeText>
                        </span>
                      )}
                    </>
                  ) : (
                    <p className="mg-v2-package-pricing__code-readonly">
                      <SafeText>{codeValueDisplay}</SafeText>
                    </p>
                  )}
                </div>
                <div>
                  <label className="mg-v2-form-label mg-v2-package-pricing__form-label">
                    {LABELS.LABEL_NAME}
                  </label>
                  <input
                    type="text"
                    className="mg-v2-form-input mg-v2-package-pricing__form-control"
                    value={form.koreanName}
                    onChange={(e) => setForm((f) => ({ ...f, koreanName: e.target.value }))}
                    placeholder="패키지 한글명"
                  />
                  {formErrors.koreanName && (
                    <span className="mg-v2-form-error mg-v2-package-pricing__form-error">
                      <SafeText>{formErrors.koreanName}</SafeText>
                    </span>
                  )}
                </div>
                <div>
                  <label
                    className="mg-v2-form-label mg-v2-package-pricing__form-label"
                    htmlFor="package-pricing-usage-type"
                  >
                    {MONTHLY_SUBSCRIPTION_UI.USAGE_TYPE_LABEL}
                  </label>
                  <select
                    id="package-pricing-usage-type"
                    className="mg-v2-form-input mg-v2-package-pricing__form-control mg-v2-package-pricing__form-control--select"
                    value={form.usageType}
                    onChange={handleUsageTypeChange}
                  >
                    {PACKAGE_USAGE_TYPE_OPTIONS.map(({ value, label }) => (
                      <option key={value} value={value}>{label}</option>
                    ))}
                  </select>
                </div>
                {isMonthly ? (
                  <div>
                    <label
                      className="mg-v2-form-label mg-v2-package-pricing__form-label"
                      htmlFor="package-pricing-refund-basis"
                    >
                      {MONTHLY_SUBSCRIPTION_UI.REFUND_BASIS_LABEL}
                      {' '}
                      <span aria-hidden="true">*</span>
                    </label>
                    <select
                      id="package-pricing-refund-basis"
                      className="mg-v2-form-input mg-v2-package-pricing__form-control mg-v2-package-pricing__form-control--select"
                      value={form.refundSingleSessionCode}
                      onChange={(e) => setForm((f) => ({ ...f, refundSingleSessionCode: e.target.value }))}
                    >
                      <option value="">{MONTHLY_SUBSCRIPTION_UI.REFUND_BASIS_PLACEHOLDER}</option>
                      {refundBasisOptions.map((opt) => (
                        <option key={opt.value} value={opt.value}>{opt.label}</option>
                      ))}
                    </select>
                    {formErrors.refundSingleSessionCode ? (
                      <span className="mg-v2-form-error mg-v2-package-pricing__form-error">
                        <SafeText>{formErrors.refundSingleSessionCode}</SafeText>
                      </span>
                    ) : null}
                  </div>
                ) : null}
                <div>
                  <label className="mg-v2-form-label mg-v2-package-pricing__form-label">
                    {LABELS.LABEL_REMARK}
                  </label>
                  <textarea
                    className="mg-v2-form-input mg-v2-package-pricing__form-control mg-v2-package-pricing__form-control--textarea"
                    value={form.remark}
                    onChange={(e) => setForm((f) => ({ ...f, remark: e.target.value }))}
                    placeholder="비고 (선택)"
                    rows={2}
                  />
                </div>
                <div>
                  <SettingSwitchRow
                    id="package-pricing-is-active"
                    label={LABELS.LABEL_ACTIVE}
                    statusLabel={form.isActive ? LABELS.ACTIVE_YES : LABELS.ACTIVE_NO}
                    checked={!!form.isActive}
                    onCheckedChange={handleIsActiveChange}
                    disabled={!!toggleBusyKind}
                    isPending={toggleBusyKind === 'active'}
                    ariaLabel={LABELS.LABEL_ACTIVE}
                  />
                </div>
                <div>
                  <SettingSwitchRow
                    id="package-pricing-public-visible"
                    label={LABELS.LABEL_PUBLIC_VISIBLE}
                    statusLabel={form.publicVisible ? LABELS.PUBLIC_YES : LABELS.PUBLIC_NO}
                    checked={!!form.publicVisible}
                    onCheckedChange={handlePublicVisibleChange}
                    disabled={!!toggleBusyKind}
                    isPending={toggleBusyKind === 'public'}
                    ariaLabel={LABELS.LABEL_PUBLIC_VISIBLE}
                  />
                </div>
              </div>
            </section>

            {!isMonthly && (
            <section className="mg-v2-ad-b0kla__card mg-v2-package-pricing__form-card mg-v2-package-pricing__form-card--builder">
              <h3 className="mg-v2-ad-b0kla__section-title">상품 구성 빌더</h3>
              <p className="mg-v2-package-pricing__code-hint">
                단일 항목(검사 등)을 등록할 때는 아래 구성을 비워두고 요금 설정만 입력하세요. 조합 패키지를 만들 때는 상품을 추가하면 자동 계산됩니다.
              </p>

              <div className="mg-v2-package-pricing__builder-select-wrap">
                <select
                  onChange={handleAddItem}
                  className="mg-v2-form-input mg-v2-package-pricing__builder-select"
                  defaultValue=""
                >
                  <option value="" disabled>+ 상품 추가 (드롭다운)</option>
                  {availableItems.filter((i) => i.value !== form.codeValue).map((i) => (
                    <option key={i.value} value={i.value}>
                      {i.label} ({i.sessions}회, {i.price.toLocaleString()}원)
                    </option>
                  ))}
                </select>
              </div>

              {form.items && form.items.length > 0 && (
                <div className="mg-v2-package-pricing__builder-items">
                  {form.items.map((item, idx) => (
                    <div key={`${item.value}-${idx}`} className="mg-v2-package-pricing__builder-item">
                      <div className="mg-v2-package-pricing__builder-item-body">
                        <span className="mg-v2-package-pricing__builder-item-label">
                          <SafeText>{item.label}</SafeText>
                        </span>
                        <span className="mg-v2-package-pricing__builder-item-meta">
                          <SafeText>{`${item.sessions}회 · ${item.price.toLocaleString()}원`}</SafeText>
                        </span>
                      </div>
                      <button
                        type="button"
                        onClick={() => handleRemoveItem(idx)}
                        className="mg-v2-package-pricing__builder-item-remove"
                        aria-label="항목 제거"
                      >
                        &times;
                      </button>
                    </div>
                  ))}
                </div>
              )}
            </section>
            )}

            <section className="mg-v2-ad-b0kla__card mg-v2-package-pricing__form-card">
              <h3 className="mg-v2-ad-b0kla__section-title">요금 및 할인 설정</h3>
              <div className="mg-v2-package-pricing__form-stack">
                {isBuilderActive && (
                  <div className="mg-v2-package-pricing__price-row">
                    <span className="mg-v2-package-pricing__price-row-label">총 원가</span>
                    <span className="mg-v2-package-pricing__price-row-value">
                      <SafeText>{`${form.originalPrice?.toLocaleString()}원`}</SafeText>
                    </span>
                  </div>
                )}

                {isBuilderActive && (
                  <div className="mg-v2-package-pricing__price-row mg-v2-package-pricing__price-row--input">
                    <label className="mg-v2-form-label mg-v2-package-pricing__form-label mg-v2-package-pricing__price-row-label">
                      할인율(%)
                    </label>
                    <input
                      type="number"
                      min="0"
                      max="99"
                      className="mg-v2-form-input mg-v2-package-pricing__discount-input"
                      value={form.discountRate === 0 ? '' : form.discountRate}
                      onChange={handleDiscountChange}
                      placeholder="0"
                    />
                  </div>
                )}

                {isMonthly ? (
                  <div>
                    <span className="mg-v2-form-label mg-v2-package-pricing__form-label">
                      {LABELS.LABEL_SESSIONS}
                    </span>
                    <p className="mg-v2-package-pricing__code-hint">
                      <SafeText>{MONTHLY_SUBSCRIPTION_UI.PRODUCT_HINT}</SafeText>
                    </p>
                  </div>
                ) : (
                <div>
                  <label className="mg-v2-form-label mg-v2-package-pricing__form-label">
                    {LABELS.LABEL_SESSIONS} {isBuilderActive && '(자동 계산됨)'}
                  </label>
                  <input
                    type="number"
                    min={0}
                    className={`mg-v2-form-input mg-v2-package-pricing__form-control${isBuilderActive ? ' mg-v2-package-pricing__form-control--readonly' : ''}`}
                    value={form.sessions}
                    onChange={(e) => setForm((f) => ({ ...f, sessions: e.target.value }))}
                    placeholder="예: 20"
                    readOnly={isBuilderActive}
                  />
                  {formErrors.sessions && (
                    <span className="mg-v2-form-error mg-v2-package-pricing__form-error">
                      <SafeText>{formErrors.sessions}</SafeText>
                    </span>
                  )}
                </div>
                )}
                <div>
                  <label className="mg-v2-form-label mg-v2-package-pricing__form-label">
                    {isBuilderActive ? '최종 패키지 판매가' : LABELS.LABEL_PRICE}
                    {isBuilderActive && ' (자동 계산됨)'}
                  </label>
                  <input
                    type="number"
                    min={0}
                    className={`mg-v2-form-input mg-v2-package-pricing__form-control${isBuilderActive ? ' mg-v2-package-pricing__form-control--readonly mg-v2-package-pricing__form-control--emphasis' : ''}`}
                    value={form.price}
                    onChange={(e) => setForm((f) => ({ ...f, price: e.target.value }))}
                    placeholder="예: 400000"
                    readOnly={isBuilderActive}
                  />
                  {formErrors.price && (
                    <span className="mg-v2-form-error mg-v2-package-pricing__form-error">
                      <SafeText>{formErrors.price}</SafeText>
                    </span>
                  )}
                </div>
              </div>

              <ActionBar align="end" gap="md" className="mg-v2-package-pricing__form-actions">
                <ActionBarButton variant="outline" onClick={goToList} disabled={submitLoading}>
                  {LABELS.LIST_BACK}
                </ActionBarButton>
                <ActionBarButton variant="primary" onClick={handleSubmit} loading={submitLoading}>
                  {LABELS.SAVE}
                </ActionBarButton>
              </ActionBar>
            </section>
          </div>
      </ContentArea>
    </AdminCommonLayout>
  );
}

PackagePricingDetailPage.propTypes = {
  isNew: PropTypes.bool
};

PackagePricingDetailPage.defaultProps = {
  isNew: false
};

export default PackagePricingDetailPage;
