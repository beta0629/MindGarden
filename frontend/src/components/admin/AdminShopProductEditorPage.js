/**
 * 테넌트 어드민 — 상품 등록·수정 (가격·회기 + 몰 내용 통합)
 * 저장 순서: 공통코드(가격·회기·홈 공개·판매 사용) → 몰 내용 → 대표 이미지 → 몰 노출
 *
 * @author CoreSolution
 * @since 2026-09-29
 */

import React, { useCallback, useEffect, useId, useMemo, useRef, useState } from 'react';
import PropTypes from 'prop-types';
import { useNavigate, useParams } from 'react-router-dom';
import { ChevronLeft, Info, Lock } from 'lucide-react';
import AdminCommonLayout from '../layout/AdminCommonLayout';
import { ContentArea, ContentHeader } from '../dashboard-v2/content';
import SafeText from '../common/SafeText';
import MGButton from '../common/MGButton';
import PackageCompositionBuilder from '../common/PackageCompositionBuilder';
import {
  addMallCompositionItem,
  clampDiscountRate,
  isMallCompositionChanged,
  mapSavedCompositionItem,
  recalcMallCompositionPrices,
  removeMallCompositionItem,
  resolveCompositionPricingForSave,
  resolveLegacyCompositionLabels,
  setMallCompositionItemDiscountRate,
  setMallCompositionQuantity
} from '../../utils/packageComposition';
import useCompositionCandidates from '../../hooks/useCompositionCandidates';
import {
  getPackageComposition,
  savePackageComposition
} from '../../services/adminShopCompositionService';
import { useTranslation } from 'react-i18next';
import Switch from '../common/Switch';
import ShopProductImageUpload from '../shop/organisms/ShopProductImageUpload';
import { buildErpMgButtonClassName, ERP_MG_BUTTON_LOADING_TEXT } from '../erp/common/erpMgButtonProps';
import {
  ADMIN_SHOP_PRODUCT_DESCRIPTION_MAX,
  ADMIN_SHOP_PRODUCT_EDITOR_COPY,
  ADMIN_SHOP_PRODUCT_EDITOR_V2_COPY,
  ADMIN_SHOP_COMPOSITION_COPY,
  ADMIN_SHOP_PRODUCT_ROUTES,
  ADMIN_SHOP_PRODUCTS_COPY,
  ADMIN_SHOP_SUITE_TEST_IDS,
  formatAdminShopCopy
} from '../../constants/adminShopSuite';
import {
  ADMIN_SHOP_CATALOG_CATEGORY_FIELD_LABEL,
  ADMIN_SHOP_CONSULTANT_REQUIRED_MESSAGE,
  ADMIN_SHOP_FIELD_CODE_REQUIRED_MESSAGE
} from '../../constants/adminShopCatalog';
import { SHOP_CATALOG_CATEGORY, SHOP_CATEGORY_TABS } from '../../constants/clientShopConstants';
import {
  SHOP_EVENT_DISCOUNT_TYPE,
  SHOP_EVENT_DISCOUNT_TYPE_LABEL,
  SHOP_EVENT_DISCOUNT_TYPE_ORDER
} from '../../constants/shopCatalogEventPricingConstants';
import { RoleUtils } from '../../constants/roles';
import {
  MONTHLY_SUBSCRIPTION_UI,
  PACKAGE_USAGE_TYPE,
  PACKAGE_USAGE_TYPE_OPTIONS
} from '../../constants/monthlySubscription';
import { useSession } from '../../contexts/SessionContext';
import useConfirm from '../../hooks/useConfirm';
import notificationManager from '../../utils/notification';
import { toDisplayString } from '../../utils/safeDisplay';
import { formatShopMoney } from '../../utils/clientShopFormat';
import {
  formatShopEventBadge,
  normalizeShopEventDiscountType,
  validateShopEventPrice
} from '../../utils/shopCatalogEventPricing';
import {
  buildExtraDataString,
  findLatestMonthlyRefundBasisCode,
  listRefundBasisPackageOptions,
  parseExtraData
} from '../../utils/packagePricing';
import { isMonthlySubscription } from '../../utils/monthlySubscription';
import { getTenantCodes } from '../../utils/commonCodeApi';
import { getAllConsultantsWithStats } from '../../utils/consultantHelper';
import {
  buildAdminShopEventPriceBody,
  buildAdminShopPackageContentBody,
  mapTenantConsultantSelectOptions,
  parseAdminShopEventPricePeriod,
  parseAdminShopIntegerInput,
  resolveAdminShopFieldCodeGroup,
  shouldSyncAdminShopPackageContent,
  validateAdminShopCatalogConsultant,
  validateAdminShopCatalogFieldCode
} from '../../utils/adminShopCatalogForm';
import { isShopCatalogPlaceholderUrl } from '../../utils/shopCatalogThumbnail';
import {
  computeAdminShopPerSessionPrice,
  emptyAdminShopProductForm,
  mapAdminShopProductToForm,
  applyAdminShopProductComposition,
  changeAdminShopProductCategory,
  changeAdminShopProductUsageType,
  clearAdminShopProductComposition,
  isAdminShopProductSessionsFixed,
  mergeAdminShopProducts,
  normalizeAdminShopProductSessionsForCategory,
  validateAdminShopProductForm
} from '../../utils/adminShopSuite';
import {
  buildAdminShopProductCodePutBody,
  createAdminShopProductCode,
  listAdminShopProductSources,
  setAdminShopProductMallVisible,
  updateAdminShopProductCode
} from '../../services/adminShopProductService';
import {
  createAdminShopCatalogSkuEventPrice,
  deleteAdminShopCatalogSkuEventPrice,
  listAdminShopCatalogSkuEventPrices,
  updateAdminShopCatalogSkuEventPrice,
  updateAdminShopPackageFeeContent,
  uploadAdminShopCatalogSkuThumbnail
} from '../../services/adminShopCatalogService';
import { AdminShopNotice } from './shop/AdminShopSuiteParts';
import '../../styles/unified-design-tokens.css';
import '../../styles/shop/AdminShopClinicOs.css';
import '../../styles/shop/AdminShopSuite.css';
import './AdminDashboard/AdminDashboardB0KlA.css';

const PAGE_TITLE_ID = 'admin-shop-product-editor-title';

const EMPTY_EVENT_PRICE_FORM = Object.freeze({
  discountType: SHOP_EVENT_DISCOUNT_TYPE.FIXED,
  eventPriceMinor: '',
  discountValue: '',
  startDate: '',
  endDate: ''
});

/**
 * @param {object} row 이벤트 가격 기간 행
 * @returns {string} 목록용 할인 방식 문구 — 고정가 / N% 할인 / N원 할인
 */
function formatEventPriceRowDiscount(row) {
  const type = normalizeShopEventDiscountType(row?.discountType);
  if (type === SHOP_EVENT_DISCOUNT_TYPE.FIXED) {
    return SHOP_EVENT_DISCOUNT_TYPE_LABEL[SHOP_EVENT_DISCOUNT_TYPE.FIXED];
  }
  return formatShopEventBadge({ discountType: type, discountValue: row?.discountValue });
}

/**
 * @param {Array<object>} products
 * @param {string|undefined} id 패키지 코드 또는 공통코드 id
 * @returns {object|null}
 */
function findProduct(products, id) {
  if (!id) {
    return null;
  }
  const key = String(id);
  return products.find((p) => p.code === key)
    || products.find((p) => p.codeId != null && String(p.codeId) === key)
    || null;
}

function AdminShopProductEditorPage({ isNew }) {
  const navigate = useNavigate();
  const { id } = useParams();
  const baseId = useId();
  const { user, isLoggedIn, isLoading: sessionLoading } = useSession();
  const allowed = RoleUtils.isAdmin(user) || RoleUtils.isStaff(user);
  const [confirm, ConfirmModal] = useConfirm();

  const [loading, setLoading] = useState(true);
  const [saving, setSaving] = useState(false);
  const [products, setProducts] = useState([]);
  const [product, setProduct] = useState(null);
  const [form, setForm] = useState(emptyAdminShopProductForm);
  const [initialForm, setInitialForm] = useState(emptyAdminShopProductForm);
  const [pendingImageFile, setPendingImageFile] = useState(null);
  const [touched, setTouched] = useState(false);
  const [brokenPreviewUrl, setBrokenPreviewUrl] = useState('');
  const [fieldOptions, setFieldOptions] = useState([]);
  const [consultantOptions, setConsultantOptions] = useState([]);
  const [eventPrices, setEventPrices] = useState([]);
  const [eventPriceForm, setEventPriceForm] = useState(EMPTY_EVENT_PRICE_FORM);
  const [editingEventPriceId, setEditingEventPriceId] = useState(null);
  const [eventPriceSaving, setEventPriceSaving] = useState(false);
  const [eventPriceError, setEventPriceError] = useState('');
  const savedRef = useRef(false);
  const homePublicTouchedRef = useRef(false);

  const skuId = product?.skuId != null ? product.skuId : null;

  const loadProduct = useCallback(async() => {
    setLoading(true);
    try {
      const sources = await listAdminShopProductSources();
      const merged = mergeAdminShopProducts(sources);
      setProducts(merged);
      if (isNew) {
        const next = emptyAdminShopProductForm();
        homePublicTouchedRef.current = false;
        setProduct(null);
        setForm(next);
        setInitialForm(next);
        setEventPrices([]);
        setEditingEventPriceId(null);
        setEventPriceForm(EMPTY_EVENT_PRICE_FORM);
        return;
      }
      const found = findProduct(merged, id);
      if (!found || !found.codeRow) {
        notificationManager.error(ADMIN_SHOP_PRODUCT_EDITOR_COPY.NOT_FOUND);
        navigate(ADMIN_SHOP_PRODUCT_ROUTES.LIST, { replace: true });
        return;
      }
      const composition = await getPackageComposition(found.code).catch(() => null);
      const next = normalizeAdminShopProductSessionsForCategory({
        ...mapAdminShopProductToForm(found),
        items: (Array.isArray(composition?.items) ? composition.items : []).map(mapSavedCompositionItem)
      });
      setProduct(found);
      setForm(next);
      setInitialForm(next);
      if (found.skuId != null) {
        const periods = await listAdminShopCatalogSkuEventPrices(found.skuId).catch(() => []);
        setEventPrices(Array.isArray(periods) ? periods : []);
      } else {
        setEventPrices([]);
      }
      setEditingEventPriceId(null);
      setEventPriceForm(EMPTY_EVENT_PRICE_FORM);
      setEventPriceError('');
    } catch (e) {
      notificationManager.error(e?.message != null ? String(e.message) : ADMIN_SHOP_PRODUCT_EDITOR_COPY.NOT_FOUND);
      navigate(ADMIN_SHOP_PRODUCT_ROUTES.LIST, { replace: true });
    } finally {
      setLoading(false);
    }
  }, [id, isNew, navigate]);

  useEffect(() => {
    if (sessionLoading) {
      return;
    }
    if (!isLoggedIn || !user) {
      navigate('/login', { replace: true });
      return;
    }
    if (!allowed) {
      notificationManager.show('접근 권한이 없습니다.', 'error');
      navigate('/', { replace: true });
      return;
    }
    loadProduct();
  }, [sessionLoading, isLoggedIn, user?.id, allowed, navigate, loadProduct]);

  const isConsultation = form.catalogCategory !== SHOP_CATALOG_CATEGORY.ASSESSMENT;
  const fieldGroup = resolveAdminShopFieldCodeGroup(form.catalogCategory);

  useEffect(() => {
    let cancelled = false;
    getTenantCodes(fieldGroup)
      .then((rows) => {
        if (cancelled) {
          return;
        }
        setFieldOptions((Array.isArray(rows) ? rows : [])
          .filter((row) => row && row.isActive !== false && row.codeValue)
          .map((row) => ({
            value: toDisplayString(row.codeValue, ''),
            label: toDisplayString(row.koreanName || row.codeLabel || row.codeValue, '')
          })));
      })
      .catch(() => {
        if (!cancelled) {
          setFieldOptions([]);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [fieldGroup]);

  useEffect(() => {
    if (!isConsultation) {
      return undefined;
    }
    let cancelled = false;
    getAllConsultantsWithStats()
      .then((rows) => {
        if (!cancelled) {
          setConsultantOptions(mapTenantConsultantSelectOptions(rows));
        }
      })
      .catch(() => {
        if (!cancelled) {
          setConsultantOptions([]);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [isConsultation]);

  const dirty = useMemo(
    () => Boolean(pendingImageFile) || JSON.stringify(form) !== JSON.stringify(initialForm),
    [form, initialForm, pendingImageFile]
  );

  useEffect(() => {
    if (!dirty) {
      return undefined;
    }
    const handler = (event) => {
      if (savedRef.current) {
        return;
      }
      event.preventDefault();
      event.returnValue = '';
    };
    window.addEventListener('beforeunload', handler);
    return () => window.removeEventListener('beforeunload', handler);
  }, [dirty]);

  const validation = validateAdminShopProductForm(form);
  const showErrors = touched;
  const perSession = computeAdminShopPerSessionPrice(validation.price, validation.sessions);
  const isMonthly = isMonthlySubscription(form);
  const hasComposition = !isMonthly && form.items.length > 0;
  /** 서버는 월 정액의 몰 노출을 받지 않는다 */
  const mallVisible = form.mallVisible && !isMonthly;
  const sessionsFixed = isAdminShopProductSessionsFixed(form);
  const sessionsLocked = hasComposition || sessionsFixed;
  const { t: tComposition } = useTranslation('adminShopComposition');
  const { t: tEditor } = useTranslation('adminShopProductEditor');
  const [saleToggleBusy, setSaleToggleBusy] = useState(false);
  const [compositionQuery, setCompositionQuery] = useState('');
  const compositionCandidates = useCompositionCandidates({
    query: compositionQuery,
    excludePackageCode: product?.code || '',
    enabled: !loading && allowed && !isMonthly
  });

  const legacyCompositionLabels = useMemo(
    () => resolveLegacyCompositionLabels(product?.codeRow?.extraData),
    [product]
  );

  const handleCompositionAdd = (candidate) => setForm((prev) => (
    applyAdminShopProductComposition(prev, addMallCompositionItem(prev.items, candidate))
  ));
  const handleCompositionQuantity = (skuId, quantity) => setForm((prev) => (
    applyAdminShopProductComposition(prev, setMallCompositionQuantity(prev.items, skuId, quantity))
  ));
  const handleCompositionRecalc = () => setForm((prev) => (
    applyAdminShopProductComposition(prev, recalcMallCompositionPrices(prev.items))
  ));
  const handleCompositionRemove = (skuId) => setForm((prev) => {
    const next = removeMallCompositionItem(prev.items, skuId);
    return next.length === 0
      ? clearAdminShopProductComposition(prev)
      : applyAdminShopProductComposition(prev, next);
  });
  const handleDiscountChange = (raw) => setForm((prev) => applyAdminShopProductComposition(
    { ...prev, discountRate: raw === '' ? 0 : clampDiscountRate(raw) },
    prev.items
  ));
  const handleItemDiscountChange = (skuId, raw) => setForm((prev) => applyAdminShopProductComposition(
    prev,
    setMallCompositionItemDiscountRate(prev.items, skuId, raw === '' ? 0 : raw)
  ));

  const pendingPreviewUrl = useMemo(
    () => (pendingImageFile ? URL.createObjectURL(pendingImageFile) : null),
    [pendingImageFile]
  );

  useEffect(() => () => {
    if (pendingPreviewUrl) {
      URL.revokeObjectURL(pendingPreviewUrl);
    }
  }, [pendingPreviewUrl]);

  const savedThumb = toDisplayString(form.thumbnailUrl, '').trim();
  const previewUrl = pendingPreviewUrl
    || (savedThumb && !isShopCatalogPlaceholderUrl(savedThumb) ? savedThumb : null);

  const setField = (key, value) => setForm((prev) => ({ ...prev, [key]: value }));

  const refundBasisOptions = useMemo(
    () => listRefundBasisPackageOptions(
      products
        .map((p) => (p.codeRow
          ? { ...p.codeRow, category: p.category, catalogCategory: p.category }
          : null))
        .filter(Boolean)
    ),
    [products]
  );

  const handleUsageTypeChange = (usageType) => setForm((prev) => {
    const next = changeAdminShopProductUsageType(
      prev,
      usageType,
      { syncHomePublic: isNew && !homePublicTouchedRef.current }
    );
    if (isNew && usageType === PACKAGE_USAGE_TYPE.MONTHLY_SUBSCRIPTION && !next.refundSingleSessionCode) {
      const defaultCode = findLatestMonthlyRefundBasisCode(
        products.map((p) => p.codeRow).filter(Boolean)
      );
      if (defaultCode && refundBasisOptions.some((o) => o.value === defaultCode)) {
        return { ...next, refundSingleSessionCode: defaultCode };
      }
    }
    return next;
  });

  const handleToggleChange = (key, next) => {
    if (key === 'active') {
      handleSaleToggle(next);
      return;
    }
    if (key === 'homePublic') {
      homePublicTouchedRef.current = true;
    }
    setField(key, next);
  };

  const stepSessions = (delta) => {
    const current = Number.parseInt(form.sessions, 10);
    const base = Number.isFinite(current) ? current : 0;
    setField('sessions', String(Math.max(0, base + delta)));
  };

  const applySaleState = async(next) => {
    setSaleToggleBusy(true);
    try {
      await updateAdminShopProductCode(
        product.codeRow.id,
        buildAdminShopProductCodePutBody(product.codeRow, { isActive: next })
      );
      setProduct((prev) => (prev ? { ...prev, codeRow: { ...prev.codeRow, isActive: next } } : prev));
      setForm((prev) => ({ ...prev, active: next }));
      setInitialForm((prev) => ({ ...prev, active: next }));
      notificationManager.success(next ? tEditor('resumedToast') : tEditor('stoppedToast'));
    } catch (e) {
      notificationManager.error(e?.message != null ? String(e.message) : tEditor('toggleFailed'));
    } finally {
      setSaleToggleBusy(false);
    }
  };

  const handleSaleToggle = async(next) => {
    if (isNew || !product?.codeRow) {
      setField('active', next);
      return;
    }
    if (!next) {
      const ok = await confirm({
        title: tEditor('stopModalTitle'),
        message: (
          <>
            <span>{tEditor('stopModalBody')}</span>
            <br />
            <strong>{tEditor('stopModalTiming')}</strong>
          </>
        ),
        confirmLabel: tEditor('stopConfirm'),
        cancelLabel: tEditor('stopCancel'),
        variant: 'warning'
      });
      if (!ok) {
        return;
      }
    }
    await applySaleState(next);
  };

  const goList = async() => {
    if (dirty && !savedRef.current) {
      const ok = await confirm({
        title: ADMIN_SHOP_PRODUCT_EDITOR_COPY.LEAVE_TITLE,
        message: ADMIN_SHOP_PRODUCT_EDITOR_COPY.LEAVE_MESSAGE,
        confirmLabel: ADMIN_SHOP_PRODUCT_EDITOR_COPY.LEAVE_CONFIRM,
        cancelLabel: ADMIN_SHOP_PRODUCT_EDITOR_COPY.LEAVE_CANCEL,
        variant: 'warning'
      });
      if (!ok) {
        return;
      }
    }
    navigate(ADMIN_SHOP_PRODUCT_ROUTES.LIST);
  };

  const handleSave = async() => {
    setTouched(true);
    if (!validation.valid) {
      return;
    }
    // 상품 코드 저장 후 패키지 요금 SKU 는 항상 동기화한다(카테고리·findOrCreateLinked).
    // content PUT 전에 분야·상담사·몰 이미지 가드를 통과해야 한다.
    const fieldParsed = validateAdminShopCatalogFieldCode(form);
    if (!fieldParsed.valid) {
      notificationManager.show(fieldParsed.message || ADMIN_SHOP_FIELD_CODE_REQUIRED_MESSAGE, 'warning');
      return;
    }
    const consultantParsed = validateAdminShopCatalogConsultant(form);
    if (!consultantParsed.valid) {
      notificationManager.show(consultantParsed.message || ADMIN_SHOP_CONSULTANT_REQUIRED_MESSAGE, 'warning');
      return;
    }
    if (mallVisible && !pendingImageFile && !previewUrl) {
      notificationManager.show(ADMIN_SHOP_PRODUCT_EDITOR_COPY.MALL_NEEDS_IMAGE, 'warning');
      return;
    }
    if (!isMonthly && initialForm.items.length > 0 && form.items.length === 0) {
      notificationManager.show(tComposition('clearUnsupported'), 'warning');
      return;
    }
    const prevExtra = { ...parseExtraData(product?.codeRow?.extraData), items: initialForm.items };
    const pricing = isMonthly
      ? { originalPrice: validation.price, discountRate: 0 }
      : resolveCompositionPricingForSave(form, prevExtra, validation.price);
    const extraData = buildExtraDataString({
      sessions: validation.sessions,
      price: validation.price,
      remark: form.remark.trim(),
      items: [],
      discountRate: pricing.discountRate,
      originalPrice: pricing.originalPrice,
      publicVisible: form.homePublic,
      category: form.catalogCategory,
      usageType: form.usageType,
      refundSingleSessionCode: isMonthly ? form.refundSingleSessionCode : null
    });
    const name = form.name.trim();
    setSaving(true);
    try {
      let packageCode = product?.code;
      if (isNew) {
        const created = await createAdminShopProductCode({
          codeLabel: name,
          koreanName: name,
          codeDescription: form.remark.trim() || null,
          sortOrder: products.length,
          isActive: form.active,
          extraData
        });
        packageCode = toDisplayString(created?.codeValue, '');
      } else {
        await updateAdminShopProductCode(product.codeRow.id, buildAdminShopProductCodePutBody(product.codeRow, {
          codeLabel: name,
          koreanName: name,
          codeDescription: form.remark.trim() || null,
          isActive: form.active,
          extraData
        }));
      }
      if (packageCode && hasComposition && isMallCompositionChanged(form.items, initialForm.items)) {
        await savePackageComposition(packageCode, form.items);
      }
      if (shouldSyncAdminShopPackageContent(packageCode)) {
        const visibleOnFirstPut = mallVisible && Boolean(savedThumb) && !pendingImageFile;
        const saved = await updateAdminShopPackageFeeContent(packageCode, buildAdminShopPackageContentBody({
          ...form,
          descriptionText: form.descriptionText.slice(0, ADMIN_SHOP_PRODUCT_DESCRIPTION_MAX),
          catalogVisible: visibleOnFirstPut,
          validityMonths: validation.validityMonths,
          price: validation.price,
          unitPriceMinor: validation.price,
          eventOnly: validation.eventOnly === true,
          sessionMinutes: validation.sessionMinutes != null ? String(validation.sessionMinutes) : ''
        }));
        if (pendingImageFile && saved?.skuId != null) {
          await uploadAdminShopCatalogSkuThumbnail(saved.skuId, pendingImageFile);
        }
        if (mallVisible && !visibleOnFirstPut) {
          await setAdminShopProductMallVisible({ kind: product?.kind, code: packageCode }, true);
        }
      } else if (packageCode && product && product.mallVisible !== mallVisible) {
        await setAdminShopProductMallVisible(product, mallVisible);
      }
      savedRef.current = true;
      notificationManager.success(ADMIN_SHOP_PRODUCT_EDITOR_COPY.SAVED);
      navigate(ADMIN_SHOP_PRODUCT_ROUTES.LIST, { replace: true });
    } catch (e) {
      notificationManager.error(e?.message != null ? String(e.message) : ADMIN_SHOP_PRODUCT_EDITOR_COPY.SAVE_FAILED);
    } finally {
      setSaving(false);
    }
  };

  const title = isNew ? ADMIN_SHOP_PRODUCT_EDITOR_COPY.TITLE_NEW : (form.name || initialForm.name);
  const fieldLabel = isConsultation
    ? ADMIN_SHOP_CATALOG_CATEGORY_FIELD_LABEL.CONSULTATION
    : ADMIN_SHOP_CATALOG_CATEGORY_FIELD_LABEL.ASSESSMENT;
  const sessionsInvalid = showErrors && validation.errors.sessions;
  const saveDisabled = saving || loading || Boolean(validation.errors.sessions)
    || Boolean(validation.errors.validityMonths)
    || Boolean(validation.errors.sessionMinutes);
  const validityInvalid = Boolean(validation.errors.validityMonths);
  const sessionMinutesInvalid = Boolean(validation.errors.sessionMinutes);

  const eventDiscountType = normalizeShopEventDiscountType(eventPriceForm.discountType);
  const eventIsFixed = eventDiscountType === SHOP_EVENT_DISCOUNT_TYPE.FIXED;
  const eventValueField = eventIsFixed ? 'eventPriceMinor' : 'discountValue';
  const eventValueInput = eventPriceForm[eventValueField];
  const eventPricePreview = validateShopEventPrice({
    discountType: eventDiscountType,
    eventPriceMinor: parseAdminShopIntegerInput(eventPriceForm.eventPriceMinor),
    discountValue: parseAdminShopIntegerInput(eventPriceForm.discountValue)
  }, validation.price);
  const eventValueLabel = {
    [SHOP_EVENT_DISCOUNT_TYPE.FIXED]: ADMIN_SHOP_PRODUCT_EDITOR_COPY.EVENT_PRICE,
    [SHOP_EVENT_DISCOUNT_TYPE.RATE]: ADMIN_SHOP_PRODUCT_EDITOR_COPY.EVENT_DISCOUNT_RATE,
    [SHOP_EVENT_DISCOUNT_TYPE.AMOUNT]: ADMIN_SHOP_PRODUCT_EDITOR_COPY.EVENT_DISCOUNT_AMOUNT
  }[eventDiscountType] || ADMIN_SHOP_PRODUCT_EDITOR_COPY.EVENT_PRICE;
  const eventValueHint = {
    [SHOP_EVENT_DISCOUNT_TYPE.FIXED]: ADMIN_SHOP_PRODUCT_EDITOR_COPY.EVENT_PRICE_HINT,
    [SHOP_EVENT_DISCOUNT_TYPE.RATE]: ADMIN_SHOP_PRODUCT_EDITOR_COPY.EVENT_DISCOUNT_RATE_HINT,
    [SHOP_EVENT_DISCOUNT_TYPE.AMOUNT]: ADMIN_SHOP_PRODUCT_EDITOR_COPY.EVENT_DISCOUNT_AMOUNT_HINT
  }[eventDiscountType] || ADMIN_SHOP_PRODUCT_EDITOR_COPY.EVENT_PRICE_HINT;

  const resetEventPriceForm = () => {
    setEditingEventPriceId(null);
    setEventPriceForm(EMPTY_EVENT_PRICE_FORM);
    setEventPriceError('');
  };

  const handleSaveEventPrice = async() => {
    if (skuId == null) {
      return;
    }
    const parsed = parseAdminShopEventPricePeriod(eventPriceForm, validation.price);
    if (!parsed.valid) {
      setEventPriceError(parsed.message || ADMIN_SHOP_PRODUCT_EDITOR_COPY.EVENT_PRICE_ERROR);
      return;
    }
    setEventPriceSaving(true);
    setEventPriceError('');
    try {
      const body = buildAdminShopEventPriceBody(parsed);
      if (editingEventPriceId != null) {
        await updateAdminShopCatalogSkuEventPrice(skuId, editingEventPriceId, body);
      } else {
        await createAdminShopCatalogSkuEventPrice(skuId, body);
      }
      const periods = await listAdminShopCatalogSkuEventPrices(skuId);
      setEventPrices(Array.isArray(periods) ? periods : []);
      resetEventPriceForm();
      notificationManager.success(ADMIN_SHOP_PRODUCT_EDITOR_COPY.SAVED);
    } catch (e) {
      const message = e?.message != null
        ? String(e.message)
        : ADMIN_SHOP_PRODUCT_EDITOR_COPY.EVENT_PRICE_OVERLAP_FALLBACK;
      setEventPriceError(message);
      notificationManager.error(message);
    } finally {
      setEventPriceSaving(false);
    }
  };

  const handleEditEventPrice = (row) => {
    const discountType = normalizeShopEventDiscountType(row?.discountType);
    const isFixed = discountType === SHOP_EVENT_DISCOUNT_TYPE.FIXED;
    setEditingEventPriceId(row?.id ?? null);
    setEventPriceForm({
      discountType,
      eventPriceMinor: isFixed && row?.eventPriceMinor != null ? String(row.eventPriceMinor) : '',
      discountValue: !isFixed && row?.discountValue != null ? String(row.discountValue) : '',
      startDate: toDisplayString(row?.startDate, ''),
      endDate: toDisplayString(row?.endDate, '')
    });
    setEventPriceError('');
  };

  const handleDeleteEventPrice = async(row) => {
    if (skuId == null || row?.id == null) {
      return;
    }
    const ok = await confirm({
      title: ADMIN_SHOP_PRODUCT_EDITOR_COPY.EVENT_PRICE_DELETE,
      message: ADMIN_SHOP_PRODUCT_EDITOR_COPY.EVENT_PRICE_DELETE_CONFIRM,
      confirmLabel: ADMIN_SHOP_PRODUCT_EDITOR_COPY.EVENT_PRICE_DELETE,
      cancelLabel: ADMIN_SHOP_PRODUCT_EDITOR_COPY.EVENT_PRICE_CANCEL,
      variant: 'danger'
    });
    if (!ok) {
      return;
    }
    setEventPriceSaving(true);
    try {
      await deleteAdminShopCatalogSkuEventPrice(skuId, row.id);
      const periods = await listAdminShopCatalogSkuEventPrices(skuId);
      setEventPrices(Array.isArray(periods) ? periods : []);
      if (editingEventPriceId === row.id) {
        resetEventPriceForm();
      }
    } catch (e) {
      notificationManager.error(e?.message != null ? String(e.message) : ADMIN_SHOP_PRODUCT_EDITOR_COPY.SAVE_FAILED);
    } finally {
      setEventPriceSaving(false);
    }
  };
  const priceText = validation.price != null ? formatShopMoney(validation.price) : '—';
  const sessionsUnset = validation.sessions == null || Boolean(validation.errors.sessions);
  const sessionsNone = !sessionsUnset && validation.sessions === 0;
  let sessionsText = `${validation.sessions}${ADMIN_SHOP_PRODUCTS_COPY.SESSION_UNIT}`;
  if (isMonthly) {
    sessionsText = tEditor('monthlySessionsValue');
  } else if (sessionsUnset) {
    sessionsText = ADMIN_SHOP_PRODUCTS_COPY.SESSION_UNSET;
  } else if (sessionsNone) {
    sessionsText = ADMIN_SHOP_PRODUCTS_COPY.SESSION_NONE;
  }
  const sessionsFlowText = isMonthly || sessionsNone ? sessionsText : `+${sessionsText}`;
  let sessionsHint = ADMIN_SHOP_PRODUCT_EDITOR_COPY.SESSIONS_HINT;
  if (isMonthly) {
    sessionsHint = MONTHLY_SUBSCRIPTION_UI.PRODUCT_HINT;
  } else if (validation.errors.sessions) {
    sessionsHint = isConsultation
      ? ADMIN_SHOP_PRODUCT_EDITOR_COPY.SESSIONS_ERROR
      : ADMIN_SHOP_PRODUCT_EDITOR_COPY.SESSIONS_ERROR_ASSESSMENT;
  } else if (hasComposition) {
    sessionsHint = tEditor('sessionsHintLocked');
  } else if (sessionsFixed) {
    sessionsHint = ADMIN_SHOP_PRODUCT_EDITOR_COPY.SESSIONS_HINT_ASSESSMENT;
  }

  return (
    <AdminCommonLayout title={title} loading={loading}>
      <ContentArea className="admin-shop-clinic-os admin-shop-suite" ariaLabel={title}>
        <div className="admin-shop-suite" data-testid={ADMIN_SHOP_SUITE_TEST_IDS.PRODUCT_EDITOR}>
          <a
            className="admin-shop-suite__back-link"
            href={ADMIN_SHOP_PRODUCT_ROUTES.LIST}
            onClick={(e) => { e.preventDefault(); if (!saving) { goList(); } }}
          >
            <ChevronLeft aria-hidden="true" focusable="false" />
            {ADMIN_SHOP_PRODUCT_EDITOR_V2_COPY.BACK_TO_LIST}
          </a>
          <ContentHeader
            titleId={PAGE_TITLE_ID}
            title={isNew ? title : (
              <span className="admin-shop-suite__modal-title">
                <SafeText>{title}</SafeText>
                <span
                  className={`admin-shop-suite__chip ${initialForm.active ? 'admin-shop-suite__chip--on-sale' : 'admin-shop-suite__chip--stopped'}`}
                >
                  {initialForm.active ? ADMIN_SHOP_PRODUCTS_COPY.STATUS_ON_SALE : ADMIN_SHOP_PRODUCTS_COPY.STATUS_STOPPED}
                </span>
              </span>
            )}
            subtitle={isNew
              ? ADMIN_SHOP_PRODUCT_EDITOR_COPY.SUBTITLE_NEW
              : formatAdminShopCopy(ADMIN_SHOP_PRODUCT_EDITOR_COPY.SUBTITLE_EDIT, {
                code: toDisplayString(product?.code, '—')
              })}
            actions={(
              <div className="admin-shop-suite__header-actions">
                {dirty && !saving ? (
                  <span className="admin-shop-suite__save-state" role="status">
                    <span className="admin-shop-suite__save-state-dot" aria-hidden="true" />
                    {tEditor('unsaved')}
                  </span>
                ) : null}
                <MGButton
                  type="button"
                  variant="primary"
                  className={buildErpMgButtonClassName({ variant: 'primary', size: 'md', loading: saving })}
                  onClick={handleSave}
                  disabled={saveDisabled}
                  loading={saving}
                  loadingText={ERP_MG_BUTTON_LOADING_TEXT}
                  data-testid={ADMIN_SHOP_SUITE_TEST_IDS.PRODUCT_EDITOR_SAVE}
                >
                  {ADMIN_SHOP_PRODUCT_EDITOR_COPY.SAVE}
                </MGButton>
              </div>
            )}
          />

          <div className="admin-shop-suite__layout admin-shop-suite__layout--editor">
            <div className="admin-shop-suite__form-stack">
              <section className="admin-shop-suite__card" aria-label={MONTHLY_SUBSCRIPTION_UI.USAGE_TYPE_LABEL}>
                <div className="admin-shop-suite__field">
                  <label className="admin-shop-suite__label" htmlFor={`${baseId}-usage-type`}>
                    {MONTHLY_SUBSCRIPTION_UI.USAGE_TYPE_LABEL}
                  </label>
                  <select
                    id={`${baseId}-usage-type`}
                    className="admin-shop-suite__select"
                    value={form.usageType}
                    disabled={saving}
                    aria-describedby={`${baseId}-usage-type-hint`}
                    data-testid={ADMIN_SHOP_SUITE_TEST_IDS.PRODUCT_EDITOR_USAGE_TYPE}
                    onChange={(e) => handleUsageTypeChange(e.target.value)}
                  >
                    {PACKAGE_USAGE_TYPE_OPTIONS.map(({ value, label }) => (
                      <option key={value} value={value}>{label}</option>
                    ))}
                  </select>
                  <span id={`${baseId}-usage-type-hint`} className="admin-shop-suite__hint">
                    {tEditor(isMonthly ? 'usageTypeHintMonthly' : 'usageTypeHintSessionPass')}
                  </span>
                </div>
                {isMonthly ? (
                  <div className="admin-shop-suite__field">
                    <label className="admin-shop-suite__label" htmlFor={`${baseId}-refund-basis`}>
                      {MONTHLY_SUBSCRIPTION_UI.REFUND_BASIS_LABEL}
                      <span className="admin-shop-suite__required" aria-hidden="true">*</span>
                    </label>
                    <select
                      id={`${baseId}-refund-basis`}
                      className="admin-shop-suite__select"
                      value={form.refundSingleSessionCode}
                      disabled={saving}
                      onChange={(e) => setField('refundSingleSessionCode', e.target.value)}
                    >
                      <option value="">{MONTHLY_SUBSCRIPTION_UI.REFUND_BASIS_PLACEHOLDER}</option>
                      {refundBasisOptions.map((opt) => (
                        <option key={opt.value} value={opt.value}>{opt.label}</option>
                      ))}
                    </select>
                    {touched && validation.errors.refundSingleSessionCode ? (
                      <span className="admin-shop-suite__hint admin-shop-suite__hint--error">
                        {MONTHLY_SUBSCRIPTION_UI.REFUND_BASIS_REQUIRED}
                      </span>
                    ) : null}
                  </div>
                ) : null}
              </section>

              {isMonthly ? null : (
              <section className="admin-shop-suite__card" aria-labelledby={`${baseId}-composition`}>
                <div className="admin-shop-suite__card-head">
                  <h2 id={`${baseId}-composition`} className="admin-shop-suite__card-title">
                    {tComposition('title')}
                  </h2>
                  <span className={`admin-shop-suite__card-hint${hasComposition ? ' admin-shop-suite__card-hint--strong' : ''}`}>
                    {hasComposition
                      ? tComposition('countCaption', { count: form.items.length })
                      : tComposition('hintShort')}
                  </span>
                </div>
                <PackageCompositionBuilder
                  items={form.items}
                  candidates={compositionCandidates.candidates}
                  totalActive={compositionCandidates.totalActive}
                  status={compositionCandidates.status}
                  query={compositionQuery}
                  onQueryChange={setCompositionQuery}
                  onRetry={compositionCandidates.retry}
                  discountRate={form.discountRate}
                  disabled={saving}
                  onAdd={handleCompositionAdd}
                  onQuantityChange={handleCompositionQuantity}
                  onRecalc={handleCompositionRecalc}
                  onRemove={handleCompositionRemove}
                  onDiscountChange={handleDiscountChange}
                  onItemDiscountChange={handleItemDiscountChange}
                  legacyLabels={legacyCompositionLabels}
                  registerHref={ADMIN_SHOP_PRODUCT_ROUTES.NEW}
                  onRegisterClick={() => navigate(ADMIN_SHOP_PRODUCT_ROUTES.NEW)}
                />
              </section>
              )}

              <section className="admin-shop-suite__card" aria-labelledby={`${baseId}-price`}>
                <div className="admin-shop-suite__card-head">
                  <h2 id={`${baseId}-price`} className="admin-shop-suite__card-title">
                    {ADMIN_SHOP_PRODUCT_EDITOR_COPY.SECTION_PRICE}
                  </h2>
                  <span className="admin-shop-suite__card-hint">{ADMIN_SHOP_PRODUCT_EDITOR_COPY.SECTION_PRICE_HINT}</span>
                </div>
                {hasComposition ? (
                  <AdminShopNotice
                    icon={<Lock aria-hidden="true" focusable="false" />}
                    testId={ADMIN_SHOP_SUITE_TEST_IDS.PRODUCT_EDITOR_LOCKED_NOTICE}
                  >
                    <p>{ADMIN_SHOP_COMPOSITION_COPY.LOCKED_NOTICE}</p>
                  </AdminShopNotice>
                ) : null}
                <div className="admin-shop-suite__grid-3">
                  {isMonthly ? (
                  <div className="admin-shop-suite__field">
                    <span className="admin-shop-suite__label">{ADMIN_SHOP_PRODUCT_EDITOR_COPY.SESSIONS}</span>
                    <span className="admin-shop-suite__readout">{sessionsText}</span>
                    <span
                      className="admin-shop-suite__hint"
                      data-testid={ADMIN_SHOP_SUITE_TEST_IDS.PRODUCT_EDITOR_SESSIONS_HINT}
                    >
                      {sessionsHint}
                    </span>
                  </div>
                  ) : (
                  <div className={`admin-shop-suite__field${sessionsLocked ? ' admin-shop-suite__field--locked' : ''}`}>
                    <div className="admin-shop-suite__label-row">
                      <label className="admin-shop-suite__label" htmlFor={`${baseId}-sessions`}>
                        {ADMIN_SHOP_PRODUCT_EDITOR_COPY.SESSIONS}
                        <span className="admin-shop-suite__required" aria-hidden="true">*</span>
                      </label>
                      {hasComposition ? (
                        <span className="admin-shop-suite__lock-tag">
                          <Lock aria-hidden="true" focusable="false" />
                          {tComposition('lockedTag')}
                        </span>
                      ) : null}
                    </div>
                    <div className={`admin-shop-suite__stepper${sessionsInvalid || validation.errors.sessions ? ' admin-shop-suite__stepper--error' : ''}`}>
                      {sessionsLocked ? null : (
                        <button
                          type="button"
                          aria-label={ADMIN_SHOP_PRODUCT_EDITOR_COPY.SESSIONS_DEC}
                          disabled={saving}
                          onClick={() => stepSessions(-1)}
                        >
                          {ADMIN_SHOP_PRODUCT_EDITOR_COPY.STEP_DEC}
                        </button>
                      )}
                      <input
                        id={`${baseId}-sessions`}
                        inputMode="numeric"
                        value={form.sessions}
                        readOnly={hasComposition}
                        disabled={sessionsFixed}
                        aria-readonly={hasComposition ? true : undefined}
                        aria-label={hasComposition ? tEditor('sessionsReadonlyAria') : undefined}
                        aria-describedby={`${baseId}-sessions-hint`}
                        aria-invalid={validation.errors.sessions ? true : undefined}
                        data-testid={ADMIN_SHOP_SUITE_TEST_IDS.PRODUCT_EDITOR_SESSIONS}
                        onChange={(e) => setField('sessions', e.target.value.replace(/\D/g, ''))}
                      />
                      {sessionsLocked ? null : (
                        <button
                          type="button"
                          aria-label={ADMIN_SHOP_PRODUCT_EDITOR_COPY.SESSIONS_INC}
                          disabled={saving}
                          onClick={() => stepSessions(1)}
                        >
                          {ADMIN_SHOP_PRODUCT_EDITOR_COPY.STEP_INC}
                        </button>
                      )}
                    </div>
                    <span
                      id={`${baseId}-sessions-hint`}
                      className={`admin-shop-suite__hint${validation.errors.sessions ? ' admin-shop-suite__hint--error' : ''}`}
                      data-testid={ADMIN_SHOP_SUITE_TEST_IDS.PRODUCT_EDITOR_SESSIONS_HINT}
                    >
                      {sessionsHint}
                    </span>
                  </div>
                  )}
                  <div className={`admin-shop-suite__field${hasComposition ? ' admin-shop-suite__field--locked' : ''}`}>
                    <div className="admin-shop-suite__label-row">
                      <label className="admin-shop-suite__label" htmlFor={`${baseId}-price-input`}>
                        {ADMIN_SHOP_PRODUCT_EDITOR_COPY.PRICE}
                        <span className="admin-shop-suite__required" aria-hidden="true">*</span>
                      </label>
                      {hasComposition ? (
                        <span className="admin-shop-suite__lock-tag">
                          <Lock aria-hidden="true" focusable="false" />
                          {tComposition('lockedTag')}
                        </span>
                      ) : null}
                    </div>
                    <input
                      id={`${baseId}-price-input`}
                      className={`admin-shop-suite__input admin-shop-suite__num${showErrors && validation.errors.price ? ' admin-shop-suite__input--error' : ''}`}
                      inputMode="numeric"
                      value={form.price}
                      readOnly={hasComposition}
                      aria-invalid={showErrors && validation.errors.price ? true : undefined}
                      onChange={(e) => setField('price', e.target.value.replace(/\D/g, ''))}
                    />
                    <span className={`admin-shop-suite__hint${showErrors && validation.errors.price ? ' admin-shop-suite__hint--error' : ''}`}>
                      {showErrors && validation.errors.price
                        ? ADMIN_SHOP_PRODUCT_EDITOR_COPY.PRICE_ERROR
                        : ADMIN_SHOP_PRODUCT_EDITOR_COPY.PRICE_HINT}
                    </span>
                  </div>
                  <div className="admin-shop-suite__field">
                    <span className="admin-shop-suite__label">{ADMIN_SHOP_PRODUCT_EDITOR_COPY.PER_SESSION}</span>
                    <span className="admin-shop-suite__readout">
                      <SafeText>{perSession != null ? formatShopMoney(perSession) : '—'}</SafeText>
                    </span>
                    <span className="admin-shop-suite__hint">{ADMIN_SHOP_PRODUCT_EDITOR_COPY.PER_SESSION_HINT}</span>
                  </div>
                </div>
                <div className="admin-shop-suite__field admin-shop-suite__validity-field">
                  <label className="admin-shop-suite__label" htmlFor={`${baseId}-validity`}>
                    {ADMIN_SHOP_PRODUCT_EDITOR_COPY.VALIDITY}
                  </label>
                  <div className="admin-shop-suite__affix">
                    <span className="admin-shop-suite__affix-text">{ADMIN_SHOP_PRODUCT_EDITOR_COPY.VALIDITY_PREFIX}</span>
                    <input
                      id={`${baseId}-validity`}
                      className={`admin-shop-suite__input admin-shop-suite__num admin-shop-suite__affix-input${validityInvalid ? ' admin-shop-suite__input--error' : ''}`}
                      inputMode="numeric"
                      value={form.validityMonths}
                      disabled={saving}
                      aria-invalid={validityInvalid ? true : undefined}
                      aria-describedby={`${baseId}-validity-hint`}
                      data-testid={ADMIN_SHOP_SUITE_TEST_IDS.PRODUCT_EDITOR_VALIDITY}
                      onChange={(e) => setField('validityMonths', e.target.value.replace(/\D/g, ''))}
                    />
                    <span className="admin-shop-suite__affix-text">{ADMIN_SHOP_PRODUCT_EDITOR_COPY.VALIDITY_SUFFIX}</span>
                  </div>
                  <span
                    id={`${baseId}-validity-hint`}
                    className={`admin-shop-suite__hint${validityInvalid ? ' admin-shop-suite__hint--error' : ''}`}
                  >
                    {validityInvalid
                      ? ADMIN_SHOP_PRODUCT_EDITOR_COPY.VALIDITY_ERROR
                      : ADMIN_SHOP_PRODUCT_EDITOR_COPY.VALIDITY_HINT}
                  </span>
                </div>
                <div className="admin-shop-suite__grid-3">
                  <div className="admin-shop-suite__field">
                    <label className="admin-shop-suite__label" htmlFor={`${baseId}-session-minutes`}>
                      {ADMIN_SHOP_PRODUCT_EDITOR_COPY.SESSION_MINUTES}
                    </label>
                    <input
                      id={`${baseId}-session-minutes`}
                      className={`admin-shop-suite__input admin-shop-suite__num${sessionMinutesInvalid ? ' admin-shop-suite__input--error' : ''}`}
                      inputMode="numeric"
                      value={form.sessionMinutes}
                      disabled={saving}
                      aria-invalid={sessionMinutesInvalid ? true : undefined}
                      data-testid={ADMIN_SHOP_SUITE_TEST_IDS.PRODUCT_EDITOR_SESSION_MINUTES}
                      onChange={(e) => setField('sessionMinutes', e.target.value.replace(/\D/g, ''))}
                    />
                    <span className={`admin-shop-suite__hint${sessionMinutesInvalid ? ' admin-shop-suite__hint--error' : ''}`}>
                      {sessionMinutesInvalid
                        ? ADMIN_SHOP_PRODUCT_EDITOR_COPY.SESSION_MINUTES_ERROR
                        : ADMIN_SHOP_PRODUCT_EDITOR_COPY.SESSION_MINUTES_HINT}
                    </span>
                  </div>
                  <div className="admin-shop-suite__field">
                    <label className="admin-shop-suite__label" htmlFor={`${baseId}-event-only`}>
                      {ADMIN_SHOP_PRODUCT_EDITOR_COPY.EVENT_ONLY}
                    </label>
                    <label className="admin-shop-suite__check" htmlFor={`${baseId}-event-only`}>
                      <input
                        id={`${baseId}-event-only`}
                        type="checkbox"
                        checked={form.eventOnly === true}
                        disabled={saving}
                        data-testid={ADMIN_SHOP_SUITE_TEST_IDS.PRODUCT_EDITOR_EVENT_ONLY}
                        onChange={(e) => setField('eventOnly', e.target.checked)}
                      />
                      <span>{ADMIN_SHOP_PRODUCT_EDITOR_COPY.EVENT_ONLY_HINT}</span>
                    </label>
                  </div>
                </div>
                <div
                  className="admin-shop-suite__field"
                  data-testid={ADMIN_SHOP_SUITE_TEST_IDS.PRODUCT_EDITOR_EVENT_PRICES}
                >
                  <span className="admin-shop-suite__label">
                    {ADMIN_SHOP_PRODUCT_EDITOR_COPY.EVENT_PRICES_SECTION}
                  </span>
                  <span className="admin-shop-suite__hint">
                    {skuId == null
                      ? ADMIN_SHOP_PRODUCT_EDITOR_COPY.EVENT_PRICES_NEED_SKU
                      : ADMIN_SHOP_PRODUCT_EDITOR_COPY.EVENT_PRICES_HINT}
                  </span>
                  {skuId != null ? (
                    <>
                      <div
                        className="admin-shop-suite__form-stack"
                        data-testid={ADMIN_SHOP_SUITE_TEST_IDS.PRODUCT_EDITOR_EVENT_PRICE_LIST}
                      >
                        {eventPrices.length === 0 ? (
                          <p className="admin-shop-suite__muted">
                            {ADMIN_SHOP_PRODUCT_EDITOR_COPY.EVENT_PRICES_EMPTY}
                          </p>
                        ) : eventPrices.map((row) => (
                          <div key={row.id} className="admin-shop-suite__header-actions">
                            <span className="admin-shop-suite__cell-title">
                              <SafeText>
                                {`${formatEventPriceRowDiscount(row)} · ${ADMIN_SHOP_PRODUCT_EDITOR_COPY.EVENT_ROW_APPLIED} ${formatShopMoney(row.eventPriceMinor)} · ${toDisplayString(row.startDate, '')} ~ ${toDisplayString(row.endDate, '')}`}
                              </SafeText>
                              {row.applicable === false ? (
                                <span className="admin-shop-suite__hint admin-shop-suite__hint--error">
                                  {ADMIN_SHOP_PRODUCT_EDITOR_COPY.EVENT_ROW_NOT_APPLICABLE}
                                </span>
                              ) : null}
                            </span>
                            <MGButton
                              type="button"
                              variant="secondary"
                              className={buildErpMgButtonClassName('secondary')}
                              disabled={saving || eventPriceSaving}
                              onClick={() => handleEditEventPrice(row)}
                            >
                              {ADMIN_SHOP_PRODUCT_EDITOR_COPY.EVENT_PRICE_EDIT}
                            </MGButton>
                            <MGButton
                              type="button"
                              variant="secondary"
                              className={buildErpMgButtonClassName('secondary')}
                              disabled={saving || eventPriceSaving}
                              onClick={() => handleDeleteEventPrice(row)}
                            >
                              {ADMIN_SHOP_PRODUCT_EDITOR_COPY.EVENT_PRICE_DELETE}
                            </MGButton>
                          </div>
                        ))}
                      </div>
                      <div
                        className="admin-shop-suite__grid-3"
                        data-testid={ADMIN_SHOP_SUITE_TEST_IDS.PRODUCT_EDITOR_EVENT_PRICE_FORM}
                      >
                        <div className="admin-shop-suite__field">
                          <label className="admin-shop-suite__label" htmlFor={`${baseId}-event-discount-type`}>
                            {ADMIN_SHOP_PRODUCT_EDITOR_COPY.EVENT_DISCOUNT_TYPE}
                          </label>
                          <select
                            id={`${baseId}-event-discount-type`}
                            className="admin-shop-suite__select"
                            value={eventDiscountType}
                            disabled={saving || eventPriceSaving}
                            onChange={(e) => setEventPriceForm((prev) => ({
                              ...prev,
                              discountType: e.target.value,
                              discountValue: ''
                            }))}
                          >
                            {SHOP_EVENT_DISCOUNT_TYPE_ORDER.map((type) => (
                              <option key={type} value={type}>{SHOP_EVENT_DISCOUNT_TYPE_LABEL[type]}</option>
                            ))}
                          </select>
                        </div>
                        <div className="admin-shop-suite__field">
                          <label className="admin-shop-suite__label" htmlFor={`${baseId}-event-value`}>
                            {eventValueLabel}
                          </label>
                          <input
                            id={`${baseId}-event-value`}
                            className="admin-shop-suite__input admin-shop-suite__num"
                            inputMode="numeric"
                            value={eventValueInput}
                            disabled={saving || eventPriceSaving}
                            onChange={(e) => setEventPriceForm((prev) => ({
                              ...prev,
                              [eventValueField]: e.target.value.replace(/\D/g, '')
                            }))}
                          />
                          <span className="admin-shop-suite__hint">{eventValueHint}</span>
                        </div>
                        <div className="admin-shop-suite__field" aria-live="polite">
                          <span className="admin-shop-suite__label">
                            {ADMIN_SHOP_PRODUCT_EDITOR_COPY.EVENT_PREVIEW_LABEL}
                          </span>
                          {eventValueInput === '' ? (
                            <span className="admin-shop-suite__hint">
                              {ADMIN_SHOP_PRODUCT_EDITOR_COPY.EVENT_PREVIEW_EMPTY}
                            </span>
                          ) : eventPricePreview.valid ? (
                            <span className="admin-shop-suite__cell-title">
                              <SafeText>
                                {`${ADMIN_SHOP_PRODUCT_EDITOR_COPY.EVENT_PREVIEW_REGULAR} ${formatShopMoney(validation.price)} → ${ADMIN_SHOP_PRODUCT_EDITOR_COPY.EVENT_PREVIEW_APPLIED} ${formatShopMoney(eventPricePreview.eventPriceMinor)} (${formatShopEventBadge({
                                  discountType: eventPricePreview.discountType,
                                  discountValue: eventPricePreview.discountValue,
                                  listPriceMinor: validation.price,
                                  eventPriceMinor: eventPricePreview.eventPriceMinor
                                })})`}
                              </SafeText>
                            </span>
                          ) : (
                            <span className="admin-shop-suite__hint admin-shop-suite__hint--error">
                              <SafeText>{eventPricePreview.message}</SafeText>
                            </span>
                          )}
                        </div>
                      </div>
                      <div className="admin-shop-suite__grid-2">
                        <div className="admin-shop-suite__field">
                          <label className="admin-shop-suite__label" htmlFor={`${baseId}-event-start`}>
                            {ADMIN_SHOP_PRODUCT_EDITOR_COPY.EVENT_START}
                          </label>
                          <input
                            id={`${baseId}-event-start`}
                            type="date"
                            className="admin-shop-suite__input"
                            value={eventPriceForm.startDate}
                            disabled={saving || eventPriceSaving}
                            onChange={(e) => setEventPriceForm((prev) => ({
                              ...prev,
                              startDate: e.target.value
                            }))}
                          />
                        </div>
                        <div className="admin-shop-suite__field">
                          <label className="admin-shop-suite__label" htmlFor={`${baseId}-event-end`}>
                            {ADMIN_SHOP_PRODUCT_EDITOR_COPY.EVENT_END}
                          </label>
                          <input
                            id={`${baseId}-event-end`}
                            type="date"
                            className="admin-shop-suite__input"
                            value={eventPriceForm.endDate}
                            disabled={saving || eventPriceSaving}
                            onChange={(e) => setEventPriceForm((prev) => ({
                              ...prev,
                              endDate: e.target.value
                            }))}
                          />
                          <span className="admin-shop-suite__hint">
                            {ADMIN_SHOP_PRODUCT_EDITOR_COPY.EVENT_DATES_HINT}
                          </span>
                        </div>
                      </div>
                      {eventPriceError ? (
                        <span className="admin-shop-suite__hint admin-shop-suite__hint--error">
                          {eventPriceError}
                        </span>
                      ) : null}
                      <div className="admin-shop-suite__header-actions">
                        <MGButton
                          type="button"
                          variant="primary"
                          className={buildErpMgButtonClassName('primary')}
                          disabled={saving || eventPriceSaving}
                          loading={eventPriceSaving}
                          loadingText={ERP_MG_BUTTON_LOADING_TEXT}
                          onClick={handleSaveEventPrice}
                        >
                          {editingEventPriceId != null
                            ? ADMIN_SHOP_PRODUCT_EDITOR_COPY.EVENT_PRICE_SAVE
                            : ADMIN_SHOP_PRODUCT_EDITOR_COPY.EVENT_PRICE_ADD}
                        </MGButton>
                        {editingEventPriceId != null ? (
                          <MGButton
                            type="button"
                            variant="secondary"
                            className={buildErpMgButtonClassName('secondary')}
                            disabled={saving || eventPriceSaving}
                            onClick={resetEventPriceForm}
                          >
                            {ADMIN_SHOP_PRODUCT_EDITOR_COPY.EVENT_PRICE_CANCEL}
                          </MGButton>
                        ) : null}
                      </div>
                    </>
                  ) : null}
                </div>
                <AdminShopNotice icon={<Info size={14} aria-hidden="true" />}>
                  <p>{ADMIN_SHOP_PRODUCTS_COPY.USAGE_PERIOD_NOTICE}</p>
                  <p className="admin-shop-suite__muted">{ADMIN_SHOP_PRODUCTS_COPY.USAGE_PERIOD_EXPIRY_NOTE}</p>
                </AdminShopNotice>
              </section>

              <section className="admin-shop-suite__card" aria-labelledby={`${baseId}-basic`}>
                <div className="admin-shop-suite__card-head">
                  <h2 id={`${baseId}-basic`} className="admin-shop-suite__card-title">
                    {ADMIN_SHOP_PRODUCT_EDITOR_COPY.SECTION_BASIC}
                  </h2>
                </div>
                <div className="admin-shop-suite__field">
                  <label className="admin-shop-suite__label" htmlFor={`${baseId}-name`}>
                    {ADMIN_SHOP_PRODUCT_EDITOR_COPY.NAME}
                    <span className="admin-shop-suite__required" aria-hidden="true">*</span>
                  </label>
                  <input
                    id={`${baseId}-name`}
                    className={`admin-shop-suite__input${showErrors && validation.errors.name ? ' admin-shop-suite__input--error' : ''}`}
                    value={form.name}
                    aria-invalid={showErrors && validation.errors.name ? true : undefined}
                    onChange={(e) => setField('name', e.target.value)}
                  />
                  {showErrors && validation.errors.name ? (
                    <span className="admin-shop-suite__hint admin-shop-suite__hint--error">
                      {ADMIN_SHOP_PRODUCT_EDITOR_COPY.NAME_ERROR}
                    </span>
                  ) : null}
                </div>
                <div className="admin-shop-suite__grid-2">
                  <div className="admin-shop-suite__field">
                    <span className="admin-shop-suite__label">{ADMIN_SHOP_PRODUCT_EDITOR_COPY.CATEGORY}</span>
                    <div className="admin-shop-suite__chip-group" role="group" aria-label={ADMIN_SHOP_PRODUCT_EDITOR_COPY.CATEGORY}>
                      {SHOP_CATEGORY_TABS.map((tab) => (
                        <button
                          key={tab.key}
                          type="button"
                          className="admin-shop-suite__chip-option"
                          aria-pressed={form.catalogCategory === tab.key}
                          onClick={() => setForm((prev) => changeAdminShopProductCategory(prev, tab.key))}
                        >
                          {tab.label}
                        </button>
                      ))}
                    </div>
                  </div>
                  <div className="admin-shop-suite__field">
                    <span className="admin-shop-suite__label">{ADMIN_SHOP_PRODUCT_EDITOR_COPY.CODE}</span>
                    <span className="admin-shop-suite__readout admin-shop-suite__mono">
                      <SafeText>{product?.code || ADMIN_SHOP_PRODUCT_EDITOR_COPY.CODE_AUTO}</SafeText>
                    </span>
                  </div>
                </div>
                <div className="admin-shop-suite__field">
                  <span className="admin-shop-suite__label">
                    {fieldLabel}
                    <span className="admin-shop-suite__muted">{` · ${
                      isConsultation
                        ? ADMIN_SHOP_PRODUCT_EDITOR_COPY.FIELD_MULTI_HINT
                        : ADMIN_SHOP_PRODUCT_EDITOR_COPY.FIELD_OPTIONAL_HINT
                    }`}</span>
                  </span>
                  {!isConsultation && fieldOptions.length === 0 ? (
                    <p className="admin-shop-suite__muted">
                      {ADMIN_SHOP_PRODUCT_EDITOR_COPY.FIELD_EMPTY_ASSESSMENT}
                    </p>
                  ) : (
                    <div className="admin-shop-suite__chip-group" role="group" aria-label={fieldLabel}>
                      {fieldOptions.map((opt) => (
                        <button
                          key={opt.value}
                          type="button"
                          className="admin-shop-suite__chip-option"
                          aria-pressed={form.fieldCode === opt.value}
                          onClick={() => setField('fieldCode', form.fieldCode === opt.value ? '' : opt.value)}
                        >
                          <SafeText>{opt.label}</SafeText>
                        </button>
                      ))}
                    </div>
                  )}
                </div>
                {isConsultation ? (
                  <div className="admin-shop-suite__field">
                    <label className="admin-shop-suite__label" htmlFor={`${baseId}-consultant`}>
                      {ADMIN_SHOP_PRODUCT_EDITOR_COPY.CONSULTANT}
                    </label>
                    <select
                      id={`${baseId}-consultant`}
                      className="admin-shop-suite__select"
                      value={form.consultantId}
                      onChange={(e) => setField('consultantId', e.target.value)}
                    >
                      <option value="">{ADMIN_SHOP_PRODUCT_EDITOR_COPY.CONSULTANT_PLACEHOLDER}</option>
                      {consultantOptions.map((opt) => (
                        <option key={opt.id} value={opt.id}>{opt.label}</option>
                      ))}
                    </select>
                  </div>
                ) : null}
              </section>

              <section className="admin-shop-suite__card" aria-labelledby={`${baseId}-mall`}>
                <div className="admin-shop-suite__card-head">
                  <h2 id={`${baseId}-mall`} className="admin-shop-suite__card-title">
                    {ADMIN_SHOP_PRODUCT_EDITOR_COPY.SECTION_MALL}
                  </h2>
                  <span className="admin-shop-suite__card-hint">{ADMIN_SHOP_PRODUCT_EDITOR_COPY.SECTION_MALL_HINT}</span>
                </div>
                <div className="admin-shop-suite__grid-2">
                  <ShopProductImageUpload
                    previewUrl={previewUrl}
                    disabled={saving}
                    onFileSelect={(file) => setPendingImageFile(file)}
                    onClear={() => {
                      setPendingImageFile(null);
                      setField('thumbnailUrl', '');
                    }}
                  />
                  <div className="admin-shop-suite__field">
                    <label className="admin-shop-suite__label" htmlFor={`${baseId}-desc`}>
                      {ADMIN_SHOP_PRODUCT_EDITOR_COPY.DESCRIPTION}
                    </label>
                    <textarea
                      id={`${baseId}-desc`}
                      className="admin-shop-suite__input admin-shop-suite__textarea"
                      maxLength={ADMIN_SHOP_PRODUCT_DESCRIPTION_MAX}
                      value={form.descriptionText}
                      onChange={(e) => setField('descriptionText', e.target.value)}
                    />
                    <span className="admin-shop-suite__hint admin-shop-suite__num">
                      {`${form.descriptionText.length} / ${ADMIN_SHOP_PRODUCT_DESCRIPTION_MAX}`}
                    </span>
                  </div>
                </div>
              </section>

              <section className="admin-shop-suite__card" aria-labelledby={`${baseId}-manage`}>
                <div className="admin-shop-suite__card-head">
                  <h2 id={`${baseId}-manage`} className="admin-shop-suite__card-title">
                    {tEditor('sectionManage')}
                  </h2>
                </div>
                <div className="admin-shop-suite__manage-row">
                  <div className="admin-shop-suite__manage-text">
                    <span className="admin-shop-suite__manage-title">{tEditor('noDeleteTitle')}</span>
                    <span className="admin-shop-suite__hint">{tEditor('noDeleteNote')}</span>
                  </div>
                </div>
              </section>
            </div>

            <aside className="admin-shop-suite__card admin-shop-suite__card--paper admin-shop-suite__sticky">
              <span className="admin-shop-suite__eyebrow">{ADMIN_SHOP_PRODUCT_EDITOR_COPY.PREVIEW_EYEBROW}</span>
              {previewUrl && brokenPreviewUrl !== previewUrl ? (
                <img
                  className="admin-shop-suite__preview-thumb"
                  src={previewUrl}
                  alt=""
                  onError={() => setBrokenPreviewUrl(previewUrl)}
                />
              ) : null}
              <strong><SafeText>{form.name || ADMIN_SHOP_PRODUCT_EDITOR_COPY.TITLE_NEW}</SafeText></strong>
              <div className="admin-shop-suite__row-line">
                <span>{ADMIN_SHOP_PRODUCT_EDITOR_COPY.PREVIEW_PRICE}</span>
                <span className="admin-shop-suite__row-line-value"><SafeText>{priceText}</SafeText></span>
              </div>
              <div className="admin-shop-suite__row-line">
                <span>{ADMIN_SHOP_PRODUCT_EDITOR_COPY.PREVIEW_SESSIONS}</span>
                <span className="admin-shop-suite__row-line-value"><SafeText>{sessionsText}</SafeText></span>
              </div>
              <div className="admin-shop-suite__row-line">
                <span>{ADMIN_SHOP_PRODUCT_EDITOR_COPY.PREVIEW_PER_SESSION}</span>
                <span className="admin-shop-suite__row-line-value">
                  <SafeText>{perSession != null ? formatShopMoney(perSession) : '—'}</SafeText>
                </span>
              </div>
              <div className="admin-shop-suite__row-line">
                <span className="admin-shop-suite__row-line-label">
                  {ADMIN_SHOP_PRODUCT_EDITOR_COPY.FLOW_PAY}
                  <span className="admin-shop-suite__muted">{ADMIN_SHOP_PRODUCT_EDITOR_COPY.FLOW_PAY_NOTE}</span>
                </span>
                <span className="admin-shop-suite__row-line-value"><SafeText>{sessionsFlowText}</SafeText></span>
              </div>
              <div className="admin-shop-suite__row-line">
                <span className="admin-shop-suite__row-line-label">
                  {ADMIN_SHOP_PRODUCT_EDITOR_COPY.FLOW_REFUND}
                  <span className="admin-shop-suite__muted">{ADMIN_SHOP_PRODUCT_EDITOR_COPY.FLOW_REFUND_NOTE}</span>
                </span>
              </div>
              {[
                { key: 'homePublic', label: ADMIN_SHOP_PRODUCT_EDITOR_COPY.TOGGLE_HOME, hint: ADMIN_SHOP_PRODUCT_EDITOR_COPY.TOGGLE_HOME_HINT },
                { key: 'mallVisible', label: ADMIN_SHOP_PRODUCT_EDITOR_COPY.TOGGLE_MALL, hint: ADMIN_SHOP_PRODUCT_EDITOR_COPY.TOGGLE_MALL_HINT },
                { key: 'active', label: ADMIN_SHOP_PRODUCT_EDITOR_COPY.TOGGLE_ACTIVE, hint: isNew ? ADMIN_SHOP_PRODUCT_EDITOR_COPY.TOGGLE_ACTIVE_HINT : tEditor('onSaleHint') }
              ].map((row) => {
                const mallBlocked = row.key === 'mallVisible'
                  && (isMonthly || (Boolean(validation.errors.sessions) && !form.mallVisible));
                const blockedHint = isMonthly ? tEditor('monthlyMallHint') : ADMIN_SHOP_PRODUCTS_COPY.MALL_BLOCKED_HINT;
                const checked = row.key === 'mallVisible' ? mallVisible : Boolean(form[row.key]);
                return (
                  <div key={row.key} className="admin-shop-suite__row-line">
                    <span className="admin-shop-suite__row-line-label">
                      {row.label}
                      <span className="admin-shop-suite__muted">
                        {mallBlocked ? blockedHint : row.hint}
                      </span>
                    </span>
                    <span className={`admin-shop-suite__toggle-ctl${mallBlocked ? ' admin-shop-suite__toggle-blocked' : ''}`}>
                      <span className="admin-shop-suite__toggle-state" aria-hidden="true">
                        {checked ? ADMIN_SHOP_PRODUCT_EDITOR_V2_COPY.TOGGLE_ON : ADMIN_SHOP_PRODUCT_EDITOR_V2_COPY.TOGGLE_OFF}
                      </span>
                      <Switch
                        checked={checked}
                        disabled={mallBlocked || saving || (row.key === 'active' && saleToggleBusy)}
                        ariaLabel={row.label}
                        onCheckedChange={(next) => handleToggleChange(row.key, next)}
                      />
                    </span>
                  </div>
                );
              })}
            </aside>
          </div>
        </div>
      </ContentArea>
      <ConfirmModal />
    </AdminCommonLayout>
  );
}

AdminShopProductEditorPage.propTypes = {
  isNew: PropTypes.bool
};

AdminShopProductEditorPage.defaultProps = {
  isNew: false
};

export default AdminShopProductEditorPage;
