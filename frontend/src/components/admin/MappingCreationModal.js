import React, { useState, useEffect, useCallback, useRef } from 'react';
import { useNavigate } from 'react-router-dom';
import UnifiedModal from '../common/modals/UnifiedModal';
import UnifiedLoading from '../common/UnifiedLoading';
import {
  User,
  Package,
  UserCircle,
  CreditCard,
  Link2,
  CheckCircle,
  Search,
  Check,
  AlertCircle,
  Wallet,
  Building2
} from 'lucide-react';
import { apiPost } from '../../utils/ajax';
import { getAllConsultantsWithStats } from '../../utils/consultantHelper';
import { selectActiveConsultants } from '../../utils/selectActiveConsultants';
import notificationManager from '../../utils/notification';
import { formatKstLocalDateString } from '../../utils/kstLocalDate';
import SearchInput from '../dashboard-v2/atoms/SearchInput';
import MGButton from '../common/MGButton';
import { buildErpMgButtonClassName, ERP_MG_BUTTON_LOADING_TEXT } from '../erp/common/erpMgButtonProps';
import ActionBar from '../common/ActionBar';
import ActionBarButton from '../common/ActionBarButton';
import Avatar from '../common/Avatar';
import BadgeSelect from '../common/BadgeSelect';
import FormInput from '../common/FormInput';
import { toDisplayString } from '../../utils/safeDisplay';
import { generatePaymentReferenceNumber } from '../../utils/paymentReferenceNumber';
import { isCardPaymentMethod } from '../../utils/paymentMethodSsot';
import { alignMappingCreatePaymentMethod } from '../../utils/mappingPaymentScheduleGate';
import SafeText from '../common/SafeText';
import '../schedule/ScheduleB0KlA.css';
import './MappingCreationModal.css';
import {
  INSTITUTION_LINK_LABEL,
  PAYMENT_TIMING_ADVANCE,
  PAYMENT_TIMING_INSTITUTION_LINK,
  PAYMENT_TIMING_SAME_DAY_CARD,
  isInstitutionLinkMapping
} from './mapping-management/constants/integratedScheduleSidebarFilterConstants';
import {
  allowedPaymentTimingsForClient,
  CLIENT_ENGAGEMENT_MESSAGES,
  CLIENT_ENGAGEMENT_TYPE_LABELS,
  formatAssignmentAmountKrw,
  isInstitutionLinkClient
} from '../../constants/clientEngagementType';
import EngagementTypeBadge from '../common/EngagementTypeBadge';
import { API_ENDPOINTS } from '../../constants/apiEndpoints';
import { isSelectableAssignmentPackagePrice } from '../../constants/paymentAmountConstants';
import {
  adminClientsWithMappingGetAll,
  adminMappingsListGetAll
} from '../../api/adminListFetch';
import { useTranslation } from 'react-i18next';
import {
  PREVIOUS_PACKAGE_STATUS,
  resolvePreviousPackage
} from '../../utils/resolvePreviousPackage';
import {
  buildCombinedPackageName,
  parseCombinedPackageName,
  resolvePackageUsageType
} from '../../utils/packagePricing';
import {
  formatConsultationWeekday,
  formatUsagePeriod,
  hasRemainingSessionPass,
  isDeferredMonthlyMapping,
  isDeferredStartPreview,
  isMonthlySubscription,
  isoWeekdayOf
} from '../../utils/monthlySubscription';
import {
  CONSULTATION_WEEKDAY_OPTIONS,
  MONTHLY_SUBSCRIPTION_UI
} from '../../constants/monthlySubscription';
import { formatPackageOptionSessionsPrice } from '../../utils/formatPackageOptionSessionsPrice';
import { useConfirm } from '../../hooks/useConfirm';
import { useMonthlySubscriptionPreview } from '../../hooks/useMonthlySubscriptionPreview';

// 다중 상품(패키지) 선택 등록 전 확인 기준 — 2개 이상 선택 시에만 확인 모달 노출.
const MULTI_PACKAGE_CONFIRM_THRESHOLD = 2;

/** 월 정액 입력값. 요일은 고르기 전까지 null 이며 그동안 서버가 정한 요일을 보여 준다. */
const INITIAL_MONTHLY_INPUT = Object.freeze({ usagePeriodStart: '', pickedWeekday: null });

/**
 * 매칭 생성 모달 - 플로우형 UI (상담사 → 패키지 → 내담자 → 결제)
 * B0KlA 토큰, mg-v2-* 클래스, lucide-react 아이콘 적용
 *
 * @author Core Solution
 * @since 2024-12-19
 * @updated 2025-02-22 - 전면 재구성 (플로우형)
 */
// P1 핫픽스 2026-05-28 (MAPPING_CREATION_MODAL_STEP3_NEXT_DISABLED_DEBUG.md §H4):
// PR #47 step swap (step 2=내담자 / step 3=패키지) 의도가 본문 콘텐츠와 canProceed 로직에는
// 반영됐으나 STEPS_CONFIG 라벨/아이콘은 swap 누락 → 스테퍼 라벨과 본문 step 콘텐츠가 불일치.
// key=2 ↔ key=3 라벨·아이콘을 swap 하여 스테퍼 표기와 본문 콘텐츠를 정합.
const STEPS_CONFIG = [
  { key: 1, labelKey: 'admin:mappingCreation.step.consultant', labelFallback: '상담사', icon: User },
  { key: 2, labelKey: 'admin:mappingCreation.step.client', labelFallback: '내담자', icon: UserCircle },
  { key: 3, labelKey: 'admin:mappingCreation.step.package', labelFallback: '패키지', icon: Package },
  { key: 4, labelKey: 'admin:mappingCreation.step.paymentLabel', labelFallback: '결제', icon: CreditCard },
  { key: 5, labelKey: 'admin:mappingCreation.step.complete', labelFallback: '완료', icon: CheckCircle }
];

// 옵션 B 결제 방식 선택 카드 — MAPPING_PAYMENT_TIMING_CARD_SELECT_DESIGN.md §2.1 / §4
const PAYMENT_TIMING_OPTIONS = [
  {
    value: PAYMENT_TIMING_ADVANCE,
    icon: Wallet,
    labelKey: 'admin:mappingCreation.paymentTiming.advance',
    descKey: 'admin:mappingCreation.paymentTiming.advanceDesc'
  },
  {
    value: PAYMENT_TIMING_SAME_DAY_CARD,
    icon: CreditCard,
    labelKey: 'admin:mappingCreation.paymentTiming.sameDayCard',
    descKey: 'admin:mappingCreation.paymentTiming.sameDayCardDesc'
  },
  {
    value: PAYMENT_TIMING_INSTITUTION_LINK,
    icon: Building2,
    labelKey: 'admin:mappingCreation.paymentTiming.institutionLink',
    descKey: 'admin:mappingCreation.paymentTiming.institutionLinkDesc'
  }
];

const MappingCreationModal = ({ isOpen, onClose, onMappingCreated }) => {
  const { t } = useTranslation(['admin', 'common']);
  const navigate = useNavigate();
  const [confirm, ConfirmModal] = useConfirm();
  const [step, setStep] = useState(1);
  const [selectedConsultant, setSelectedConsultant] = useState(null);
  const [selectedClient, setSelectedClient] = useState(null);
  const [consultants, setConsultants] = useState([]);
  const [clients, setClients] = useState([]);
  const [mappings, setMappings] = useState([]);
  const [consultantSearchTerm, setConsultantSearchTerm] = useState('');
  const [filteredConsultants, setFilteredConsultants] = useState([]);
  const [clientSearchTerm, setClientSearchTerm] = useState('');
  const [filteredClients, setFilteredClients] = useState([]);
  const [clientFilterStatus, setClientFilterStatus] = useState('ALL');
  const [clientSortBy, setClientSortBy] = useState('name');
  const [loading, setLoading] = useState(false);
  const [packageOptions, setPackageOptions] = useState([]);
  const [paymentMethodOptions, setPaymentMethodOptions] = useState([]);
  const [paymentMethodCodes, setPaymentMethodCodes] = useState(null);
  const [responsibilityOptions, setResponsibilityOptions] = useState([]);
  const [loadingPackageCodes, setLoadingPackageCodes] = useState(false);
  const [previousPackageHint, setPreviousPackageHint] = useState(null);
  const previousPackageAppliedKeyRef = useRef(null);
  const completionSectionRef = useRef(null);
  const [createdMappingResult, setCreatedMappingResult] = useState(null);

  // P0 핫픽스 2026-05-28 후속 (MAPPING_CREATION_MODAL_STEP3_NEXT_DISABLED_DEBUG.md §H6 CONFIRM):
  // 첫 mount 시 default 패키지가 truthy 로 설정되어 step 3 "다음" 버튼이 즉시 활성화되는
  // PR #47 step swap 잔여 결함을 해소. 초기값을 resetModal() (아래) 과 1:1 정합.
  const [paymentInfo, setPaymentInfo] = useState({
    selectedPackages: [],
    packageName: null,
    packageId: null,
    totalSessions: 0,
    packagePrice: 0,
    paymentMethod: 'BANK_TRANSFER',
    paymentReference: '',
    responsibility: '',
    specialConsiderations: '',
    notes: '',
    paymentTiming: PAYMENT_TIMING_ADVANCE
  });

  const [monthlyInput, setMonthlyInput] = useState(INITIAL_MONTHLY_INPUT);
  const monthlyPackage = paymentInfo.selectedPackages.find(isMonthlySubscription) || null;
  const isMonthlyPackage = monthlyPackage != null;
  const monthlyPreview = useMonthlySubscriptionPreview({
    packageCode: monthlyPackage?.value ?? null,
    usagePeriodStart: monthlyInput.usagePeriodStart,
    consultationWeekday: monthlyInput.pickedWeekday,
    consultantId: selectedConsultant?.id,
    clientId: selectedClient?.id,
    checkDeferredStart: hasRemainingSessionPass(mappings, selectedClient?.id)
  });
  const isDeferredMonthly = isDeferredStartPreview(monthlyPreview.plan);
  const consultationWeekday = monthlyInput.pickedWeekday
    ?? (isDeferredMonthly ? null : monthlyPreview.plan?.consultationWeekday)
    ?? isoWeekdayOf(monthlyInput.usagePeriodStart);
  const isMonthlyInputReady = Boolean((isDeferredMonthly || monthlyInput.usagePeriodStart) && consultationWeekday);

  const generateReferenceNumber = (method) => generatePaymentReferenceNumber(method);

  const loadPackageCodes = useCallback(async() => {
    try {
      setLoadingPackageCodes(true);
      const { getTenantCodes } = await import('../../utils/commonCodeApi');
      const response = await getTenantCodes('CONSULTATION_PACKAGE');
      if (response && response.length > 0) {
        const options = response.map(code => {
          let sessions = 20;
          let price = 0;
          if (code.codeValue.startsWith('SINGLE_')) {
            sessions = 1;
            const priceStr = code.codeValue.replace('SINGLE_', '');
            price = parseInt(priceStr, 10) || 0;
            if (code.extraData) {
              try {
                const extra = JSON.parse(code.extraData);
                if (extra.price != null) price = parseFloat(extra.price) || price;
              } catch (e) {
                console.warn('SINGLE_ extraData parse failed:', code.codeValue);
              }
            }
          } else if (code.extraData) {
            try {
              const extra = JSON.parse(code.extraData);
              if (extra.price != null) price = parseFloat(extra.price) || 0;
              // 0회기(검사 단품 등)는 유효값 — null/undefined/''/NaN 만 기본값 20
              if (extra.sessions != null && extra.sessions !== '') {
                const parsedSessions = parseInt(extra.sessions, 10);
                sessions = Number.isNaN(parsedSessions) ? 20 : parsedSessions;
              }
            } catch (e) {
              console.warn('Package extraData parse failed:', code.codeValue);
            }
            if (price === 0 && code.codeDescription) {
              const p = parseFloat(code.codeDescription);
              if (!isNaN(p) && p > 0) price = p;
            }
          }
          let label = code.koreanName || code.codeLabel || code.codeValue;
          if (code.codeValue === 'BASIC') label = t('admin:mappingCreation.package.basic');
          if (code.codeValue === 'STANDARD') label = t('admin:mappingCreation.package.standard');
          if (code.codeValue === 'PREMIUM') label = t('admin:mappingCreation.package.premium');
          if (code.codeValue === 'VIP') label = t('admin:mappingCreation.package.vip');
          const usageType = resolvePackageUsageType(code.extraData);
          // 월 정액 회기 수는 배정할 때 서버가 정한다. 설정에 남은 값은 쓰지 않는다.
          return {
            value: code.codeValue,
            label,
            sessions: isMonthlySubscription({ usageType }) ? 0 : sessions,
            price,
            usageType
          };
        });
        setPackageOptions(options);
      } else {
        notificationManager.warning(t('admin:mappingCreation.error.noPackage'));
        setPackageOptions([]);
      }
    } catch (error) {
      console.error('패키지 코드 로드 실패:', error);
      notificationManager.error(t('admin:mappingCreation.error.packageLoad'));
      setPackageOptions([]);
    } finally {
      setLoadingPackageCodes(false);
    }
  }, []);

  // P1 핫픽스 2026-05-28 (MAPPING_CREATION_MODAL_STEP3_NEXT_DISABLED_DEBUG.md §F-4):
  // PR #47 commit 메시지가 "default 자동 선택 제거" 의도를 명시했음에도
  // localStorage.lastUsedPackage 자동 적용 useEffect 블록이 누락 제거되어
  // 두 번째 진입 시 default 패키지 재발 (C8 케이스) → 본 커밋으로 정리.
  // paymentReference 자동 채움만 유지. paymentMethod localStorage 선호는 보안상 미사용.
  useEffect(() => {
    if (isOpen && !paymentInfo.paymentReference) {
      setPaymentInfo(prev => ({ ...prev, paymentReference: generateReferenceNumber(prev.paymentMethod) }));
    }
  }, [isOpen, paymentMethodOptions]);

  useEffect(() => {
    if (!selectedClient) {
      return undefined;
    }
    setPaymentInfo((prev) => {
      const institutionClient = isInstitutionLinkClient(selectedClient);
      if (institutionClient) {
        const packageName = CLIENT_ENGAGEMENT_MESSAGES.INSTITUTION_LINK_PACKAGE_NAME;
        const nextPrice = Number(prev.packagePrice) > 0 ? prev.packagePrice : 0;
        return {
          ...prev,
          paymentTiming: PAYMENT_TIMING_INSTITUTION_LINK,
          packageName,
          packageId: PAYMENT_TIMING_INSTITUTION_LINK,
          totalSessions: 0,
          selectedPackages: [{
            value: PAYMENT_TIMING_INSTITUTION_LINK,
            label: packageName,
            sessions: 0,
            price: nextPrice
          }]
        };
      }
      if (prev.paymentTiming === PAYMENT_TIMING_INSTITUTION_LINK) {
        return {
          ...prev,
          paymentTiming: PAYMENT_TIMING_ADVANCE,
          packageName: null,
          packageId: null,
          totalSessions: 0,
          packagePrice: 0,
          selectedPackages: []
        };
      }
      return prev;
    });
    return undefined;
  }, [selectedClient]);

  useEffect(() => {
    if (isOpen) {
      loadConsultants();
      loadClients();
      loadMappings();
      loadCodeOptions();
      loadPackageCodes();
    }
  }, [isOpen, loadPackageCodes]);

  // 단계 전환(특히 완료 step 5) 시 바디 스크롤을 맨 위로 — step 4 스크롤 잔여로 완료 콘텐츠가 밀리지 않도록
  useEffect(() => {
    const completionEl = completionSectionRef.current;
    if (completionEl) {
      completionEl.closest('.mg-modal__body')?.scrollTo(0, 0);
      return;
    }
    const body = document.querySelector('.mg-modal.mg-v2-ad-b0kla .mg-modal__body');
    if (body) {
      body.scrollTop = 0;
    }
  }, [step]);

  useEffect(() => {
    if (consultantSearchTerm.trim() === '') {
      setFilteredConsultants(consultants);
    } else {
      const q = consultantSearchTerm.toLowerCase();
      setFilteredConsultants(consultants.filter(c =>
        c.name?.toLowerCase().includes(q) || c.email?.toLowerCase().includes(q)
      ));
    }
  }, [consultants, consultantSearchTerm]);

  useEffect(() => {
    let filtered = clients;
    if (clientSearchTerm.trim()) {
      const q = clientSearchTerm.toLowerCase();
      filtered = filtered.filter(c =>
        c.name?.toLowerCase().includes(q) || c.email?.toLowerCase().includes(q)
      );
    }
    if (clientFilterStatus !== 'ALL') {
      filtered = filtered.filter(client => {
        const hasMapping = mappings.some(m => m.clientId === client.id && m.status === clientFilterStatus);
        return clientFilterStatus === 'NO_MAPPING' ? !hasMapping : hasMapping;
      });
    }
    filtered = filtered.sort((a, b) => {
      if (clientSortBy === 'name') return (a.name || '').localeCompare(b.name || '');
      if (clientSortBy === 'email') return (a.email || '').localeCompare(b.email || '');
      return new Date(b.createdAt || 0) - new Date(a.createdAt || 0);
    });
    setFilteredClients(filtered);
  }, [clientSearchTerm, clientFilterStatus, clientSortBy, clients, mappings]);

  const handlePackageSelection = useCallback((selectedValues) => {
    // 요청 내 동일 상품 중복 제거 — value 기준 dedupe (같은 상품이 배열에 두 번 들어오지 않게).
    const dedupedValues = Array.from(new Set(selectedValues || []));
    let selectedPkgs = packageOptions.filter(p => dedupedValues.includes(p.value));
    // 월 정액은 다른 패키지와 함께 배정할 수 없으므로 마지막에 고른 쪽만 남긴다.
    if (selectedPkgs.length > 1 && selectedPkgs.some(isMonthlySubscription)) {
      const added = selectedPkgs.find(p => !paymentInfo.selectedPackages.some(prev => prev.value === p.value));
      selectedPkgs = added ? [added] : selectedPkgs.filter(p => !isMonthlySubscription(p));
    }
    const totalSessions = selectedPkgs.reduce((sum, p) => sum + (p.sessions || 0), 0);
    const packagePrice = selectedPkgs.reduce((sum, p) => sum + (p.price || 0), 0);
    const packageName = selectedPkgs.length > 0 ? buildCombinedPackageName(selectedPkgs.map(p => p.label)) : null;
    const packageId = selectedPkgs.length > 0 ? selectedPkgs.map(p => p.value).join(',') : null;

    setPaymentInfo(prev => ({
      ...prev,
      selectedPackages: selectedPkgs,
      packageName,
      totalSessions,
      packagePrice,
      packageId
    }));
  }, [packageOptions, paymentInfo.selectedPackages]);

  const applyPackageOption = useCallback((pkg) => {
    if (!pkg) return;
    setPaymentInfo(prev => ({
      ...prev,
      selectedPackages: [pkg],
      packageName: pkg.label,
      totalSessions: pkg.sessions,
      packagePrice: pkg.price,
      packageId: pkg.value
    }));
  }, []);


  useEffect(() => {
    if (step !== 3 || !selectedClient?.id || !selectedConsultant?.id) {
      return;
    }
    if (isInstitutionLinkClient(selectedClient)) {
      return;
    }
    if (loadingPackageCodes || !packageOptions.length) {
      return;
    }

    const applyKey = `${selectedConsultant.id}:${selectedClient.id}`;
    const resolved = resolvePreviousPackage({
      clientId: selectedClient.id,
      consultantId: selectedConsultant.id,
      mappings,
      packageOptions
    });
    setPreviousPackageHint(resolved);

    if (previousPackageAppliedKeyRef.current === applyKey) {
      return;
    }
    previousPackageAppliedKeyRef.current = applyKey;

    if (resolved.status === PREVIOUS_PACKAGE_STATUS.MATCHED && resolved.packageOption) {
      applyPackageOption(resolved.packageOption);
    }
  }, [
    step,
    selectedClient?.id,
    selectedConsultant?.id,
    mappings,
    packageOptions,
    loadingPackageCodes,
    applyPackageOption
  ]);

  const loadConsultants = async() => {
    try {
      const list = await getAllConsultantsWithStats();
      if (list?.length) {
        const mapped = list.map((item) => {
          const c = item.consultant || {};
          return {
            id: c.id,
            name: c.name,
            email: c.email,
            phone: c.phone,
            role: c.role,
            isActive: c.isActive,
            profileImageUrl: c.profileImageUrl ?? null,
            currentClients: item.currentClients || 0,
            totalClients: item.totalClients || 0
          };
        });
        setConsultants(selectActiveConsultants(mapped));
      } else setConsultants([]);
    } catch (e) {
      console.error('상담사 목록 로드 오류:', e);
      setConsultants([]);
    }
  };

  const loadClients = async() => {
    try {
      const res = await adminClientsWithMappingGetAll();
      const arr = res?.clients ?? (Array.isArray(res) ? res : []);
      setClients(arr);
    } catch (e) {
      console.error('내담자 목록 로드 실패:', e);
      setClients([]);
    }
  };

  const loadMappings = async() => {
    try {
      const res = await adminMappingsListGetAll();
      const list = Array.isArray(res?.data) ? res.data : Array.isArray(res?.mappings) ? res.mappings : Array.isArray(res) ? res : [];
      setMappings(list);
    } catch (e) {
      console.error('매칭 로드 실패:', e);
    }
  };

  const loadCodeOptions = async() => {
    try {
      const { getTenantCodes } = await import('../../utils/commonCodeApi');
      const paymentCodes = await getTenantCodes('PAYMENT_METHOD');
      if (paymentCodes?.length) {
        setPaymentMethodCodes(paymentCodes);
        setPaymentMethodOptions(paymentCodes.map(c => ({ value: c.codeValue, label: c.codeLabel || c.koreanName })));
      }
      const respCodes = await getTenantCodes('RESPONSIBILITY');
      if (respCodes?.length) {
        setResponsibilityOptions(respCodes.map(c => ({ value: c.codeValue, label: c.codeLabel || c.koreanName })));
      }
    } catch (e) {
      console.error('코드 옵션 로드 오류:', e);
    }
  };

  const handleCreateMapping = async() => {
    // P0 핫픽스 2026-05-28: 신규 매칭 생성 진입 가드 강화.
    // 누락된 필드는 후속 CheckoutSameDayModal/결제 흐름에서 NPE를 유발한다.
    if (!selectedConsultant?.id || !selectedClient?.id) {
      notificationManager.warning(t('admin:mappingCreation.warn.selectBoth'));
      return;
    }
    const institutionClient = isInstitutionLinkClient(selectedClient);
    const institutionAmount = Number(paymentInfo.packagePrice);
    if (institutionClient) {
      if (!Number.isFinite(institutionAmount) || institutionAmount <= 0) {
        notificationManager.error(CLIENT_ENGAGEMENT_MESSAGES.FIXED_AMOUNT_REQUIRED);
        return;
      }
    } else if (!paymentInfo.packageName
        || !((paymentInfo.totalSessions || 0) >= 0)
        || !((paymentInfo.packagePrice || 0) >= 0)) {
      notificationManager.error(t('admin:mappingCreation.warn.missingPackage', '패키지·회기수·가격을 모두 선택해 주세요.'));
      return;
    }
    if (isMonthlyPackage && !isMonthlyInputReady) {
      notificationManager.error(isDeferredMonthly
        ? MONTHLY_SUBSCRIPTION_UI.DEFERRED_WEEKDAY_REQUIRED
        : MONTHLY_SUBSCRIPTION_UI.INPUT_REQUIRED);
      return;
    }
    const allowedTimings = allowedPaymentTimingsForClient(selectedClient);
    if (!allowedTimings.includes(paymentInfo.paymentTiming)) {
      notificationManager.error(institutionClient
        ? CLIENT_ENGAGEMENT_MESSAGES.INSTITUTION_CLIENT_ONLY_ASSIGNMENT
        : CLIENT_ENGAGEMENT_MESSAGES.SESSION_CLIENT_NOT_INSTITUTION);
      return;
    }
    // ACTIVE remaining≥1 + SAME_DAY_CARD 이중 방어 (BE createMappingInternal 가드와 정합).
    if (paymentInfo.paymentTiming === PAYMENT_TIMING_SAME_DAY_CARD
        && hasActiveRemainingSessions) {
      await confirm({
        title: t('admin:mappingCreation.sameDayBlockedWhileActiveRemainingConfirmTitle'),
        message: t('admin:mappingCreation.sameDayBlockedWhileActiveRemainingConfirmMessage', {
          remaining: toDisplayString(activeRemainingSessions, '0')
        }),
        confirmLabel: t('common:action.confirm', '확인'),
        cancelLabel: t('common:action.cancel')
      });
      notificationManager.warning(
        t(
          'admin:mappingCreation.sameDayBlockedWhileActiveRemaining',
          '잔여 회기가 있는 활성 배정이 있어 당일 카드(사후 결제) 배정을 만들 수 없습니다.'
        )
      );
      return;
    }
    // 기관연계 제외, 상품(패키지) 2개 이상 선택 시 등록 전 확인 모달 노출.
    const selectedPackagesForConfirm = paymentInfo.selectedPackages || [];
    if (!institutionClient && selectedPackagesForConfirm.length >= MULTI_PACKAGE_CONFIRM_THRESHOLD) {
      const confirmed = await confirm({
        title: t('admin:mappingCreation.confirmMultiplePackages.title'),
        message: (
          <div className="mg-v2-mapping-creation-modal__confirm-multi-package">
            <p>
              {t('admin:mappingCreation.confirmMultiplePackages.message', {
                count: selectedPackagesForConfirm.length
              })}
            </p>
            <ul className="mg-v2-mapping-creation-modal__confirm-multi-package-list">
              {selectedPackagesForConfirm.map((pkg) => (
                <li key={pkg.value}>
                  {toDisplayString(pkg.label)}
                  {' · '}
                  {t('admin:mappingCreation.sessionUnit', { count: pkg.sessions || 0 })}
                </li>
              ))}
            </ul>
          </div>
        ),
        confirmLabel: t('admin:mappingCreation.confirmMultiplePackages.confirmLabel'),
        cancelLabel: t('common:action.cancel')
      });
      if (!confirmed) {
        return;
      }
    }
    setLoading(true);
    try {
      const isSameDayCard = paymentInfo.paymentTiming === PAYMENT_TIMING_SAME_DAY_CARD;
      const isInstitutionLink = institutionClient
        || paymentInfo.paymentTiming === PAYMENT_TIMING_INSTITUTION_LINK;
      const submittedPaymentTiming = isInstitutionLink
        ? PAYMENT_TIMING_INSTITUTION_LINK
        : paymentInfo.paymentTiming;
      const submittedPaymentMethod = alignMappingCreatePaymentMethod({
        nextTiming: submittedPaymentTiming,
        paymentMethod: paymentInfo.paymentMethod,
        previousTiming: paymentInfo.paymentTiming,
        codes: paymentMethodCodes
      });
      const submittedPaymentReference = submittedPaymentMethod !== paymentInfo.paymentMethod
        ? generateReferenceNumber(submittedPaymentMethod)
        : paymentInfo.paymentReference;
      
      // 단일 패키지 정보만 전송
      const finalNotes = paymentInfo.notes || '';

      const mappingData = {
        consultantId: selectedConsultant.id,
        clientId: selectedClient.id,
        startDate: formatKstLocalDateString(),
        status: 'PENDING_PAYMENT',
        notes: finalNotes,
        responsibility: paymentInfo.responsibility,
        specialConsiderations: paymentInfo.specialConsiderations,
        paymentStatus: 'PENDING',
        totalSessions: isInstitutionLink ? 0 : paymentInfo.totalSessions,
        // 옵션 B 사후 카드·타기관 연계: 회기권 remaining 을 채우지 않는다.
        // 선납 입금 확인(confirmDeposit) 시 INSTITUTION_LINK 는 remaining 을 채우지 않는다.
        remainingSessions: (isSameDayCard || isInstitutionLink) ? 0 : paymentInfo.totalSessions,
        packageName: isInstitutionLink
          ? CLIENT_ENGAGEMENT_MESSAGES.INSTITUTION_LINK_PACKAGE_NAME
          : paymentInfo.packageName,
        packageId: isInstitutionLink ? PAYMENT_TIMING_INSTITUTION_LINK : paymentInfo.packageId,
        packagePrice: isInstitutionLink ? institutionAmount : paymentInfo.packagePrice,
        paymentAmount: isInstitutionLink ? institutionAmount : paymentInfo.packagePrice,
        paymentMethod: submittedPaymentMethod,
        paymentReference: submittedPaymentReference,
        mappingType: 'NEW',
        // P0 핫픽스 2026-05-28 (사용자 보고 + PAYMENT_TIMING_NULL_DEBUG.md H1):
        // 옵션 B 결제 방식 의도(ADVANCE / SAME_DAY_CARD)를 백엔드에 전달.
        // 백엔드 ConsultantClientMappingCreateRequest.paymentTiming 으로 바인딩되어
        // consultant_client_mappings.payment_timing 컬럼에 저장된다.
        // 이전: 필드 누락 → Jackson null 바인딩 → DB NULL → 사이드바 SAME_DAY_CARD 분기 깨짐.
        paymentTiming: submittedPaymentTiming
      };
      if (!isInstitutionLink && selectedPackagesForConfirm.length === 1) {
        mappingData.packageCode = selectedPackagesForConfirm[0].value;
      }
      if (isMonthlyPackage) {
        if (isDeferredMonthly) {
          mappingData.consultationWeekday = consultationWeekday;
        } else {
          mappingData.usagePeriodStart = monthlyInput.usagePeriodStart;
          if (monthlyInput.pickedWeekday != null) {
            mappingData.consultationWeekday = monthlyInput.pickedWeekday;
          }
        }
      }
      const response = await apiPost(API_ENDPOINTS.ADMIN.MAPPINGS.LIST, mappingData);
      // P1 핫픽스 2026-05-28: lastUsedPackage setItem 제거. 자동 적용 useEffect 와 한 쌍으로
      // 정리하여 패키지 강제 선택 (default 미사용) 동작을 100% 보장.
      // paymentMethod localStorage 선호도 보안(Clear text storage)으로 미저장.
      notificationManager.success(
        t('admin:mappingCreation.success', {
          consultant: toDisplayString(selectedConsultant.name),
          client: toDisplayString(selectedClient.name)
        })
      );
      setStep(5);
      // 옵션 B: 사후 카드 분기는 새 매핑 ID를 후속 모달에 전달하기 위해 응답에서 추출.
      // P0 핫픽스 2026-05-28: CheckoutSameDayModal 진입 가드를 위해 매핑 식별·상담사·내담자·패키지 정보를 모두 함께 전달.
      // 완료(step 5) 화면을 사용자가 확인·닫을 때까지 onMappingCreated 를 지연한다.
      const createdMapping = response?.data ?? response;
      const createdMappingId = createdMapping?.id ?? null;
      setCreatedMappingResult({
        paymentTiming: isInstitutionLink
          ? PAYMENT_TIMING_INSTITUTION_LINK
          : paymentInfo.paymentTiming,
        mappingId: createdMappingId,
        consultantId: selectedConsultant.id,
        consultantName: selectedConsultant.name,
        clientId: selectedClient.id,
        clientName: selectedClient.name,
        packageName: isInstitutionLink
          ? CLIENT_ENGAGEMENT_MESSAGES.INSTITUTION_LINK_PACKAGE_NAME
          : paymentInfo.packageName,
        packagePrice: isInstitutionLink ? institutionAmount : paymentInfo.packagePrice,
        totalSessions: isMonthlyPackage
          ? createdMapping?.totalSessions
          : (isInstitutionLink ? 0 : paymentInfo.totalSessions),
        ...(isMonthlyPackage && {
          usagePeriodStart: createdMapping?.usagePeriodStart,
          usagePeriodEnd: createdMapping?.usagePeriodEnd,
          ...(isDeferredMonthlyMapping(createdMapping) && {
            usageType: createdMapping.usageType,
            consultationWeekday: createdMapping.consultationWeekday
          })
        })
      });
    } catch (apiError) {
      const msg = apiError?.response?.data?.message || apiError?.message || t('admin:mappingCreation.error.createFailed');
      notificationManager.error(msg);
    } finally {
      setLoading(false);
    }
  };

  const resetModal = () => {
    setStep(1);
    setSelectedConsultant(null);
    setSelectedClient(null);
    setPreviousPackageHint(null);
    previousPackageAppliedKeyRef.current = null;
    setCreatedMappingResult(null);
    setMonthlyInput(INITIAL_MONTHLY_INPUT);
    // P0 핫픽스 2026-05-28: default 패키지 강제 제거 — 초기 state 와 동일하게 0/null 로 초기화.
    setPaymentInfo({
      selectedPackages: [],
      packageName: null,
      packageId: null,
      totalSessions: 0,
      packagePrice: 0,
      paymentMethod: 'BANK_TRANSFER',
      paymentReference: '',
      responsibility: '',
      specialConsiderations: '',
      notes: '',
      paymentTiming: PAYMENT_TIMING_ADVANCE
    });
  };

  const handleClose = () => {
    if (createdMappingResult) {
      onMappingCreated?.(createdMappingResult);
    }
    resetModal();
    onClose();
  };


  // P0 핫픽스 2026-05-28 + 사용자 요청 step swap:
  // step 1=상담사, 2=내담자, 3=패키지(가드 강화), 4=결제(timing 확정).
  const canProceed = () => {
    if (step === 1) return !!selectedConsultant?.id;
    if (step === 2) return !!selectedClient?.id;
    if (step === 3) {
      if (isInstitutionLinkClient(selectedClient)) {
        return Number(paymentInfo.packagePrice) > 0;
      }
      return paymentInfo.selectedPackages?.length > 0
        && (paymentInfo.totalSessions || 0) >= 0
        && (paymentInfo.packagePrice || 0) >= 0
        && (!isMonthlyPackage || isMonthlyInputReady);
    }
    if (step === 4) {
      return allowedPaymentTimingsForClient(selectedClient).includes(paymentInfo.paymentTiming);
    }
    return true;
  };

  const activeMappingsForPair = selectedConsultant?.id && selectedClient?.id
    ? mappings.filter((m) => (m.consultantId ?? m.consultant?.id) === selectedConsultant.id
      && (m.clientId ?? m.client?.id) === selectedClient.id
      && m.status === 'ACTIVE')
    : [];
  // 월 정액은 회기를 합산하지 않고 항상 따로 배정한다 (BE createMappingInternal 과 정합).
  const activeMappingForPair = isMonthlyPackage
    ? null
    : (activeMappingsForPair.find((m) => !isMonthlySubscription(m)) || null);
  const activeMappingWithRemaining = isMonthlyPackage
    ? null
    : (activeMappingsForPair.find((m) => (m === activeMappingForPair || isMonthlySubscription(m))
      && Number(m.remainingSessions) >= 1) || null);

  const activeRemainingSessions = Number(activeMappingWithRemaining?.remainingSessions);
  const hasActiveRemainingSessions = activeMappingWithRemaining != null;

  // ACTIVE remaining≥1 이면 SAME_DAY_CARD 선택을 선납으로 되돌린다 (생성 차단과 정합).
  useEffect(() => {
    if (!hasActiveRemainingSessions) {
      return undefined;
    }
    if (paymentInfo.paymentTiming !== PAYMENT_TIMING_SAME_DAY_CARD) {
      return undefined;
    }
    setPaymentInfo((prev) => ({
      ...prev,
      paymentTiming: PAYMENT_TIMING_ADVANCE
    }));
    return undefined;
  }, [hasActiveRemainingSessions, paymentInfo.paymentTiming]);

  const handlePaymentTimingChange = async(nextTiming) => {
    if (nextTiming === PAYMENT_TIMING_SAME_DAY_CARD && hasActiveRemainingSessions) {
      await confirm({
        title: t('admin:mappingCreation.sameDayBlockedWhileActiveRemainingConfirmTitle'),
        message: t('admin:mappingCreation.sameDayBlockedWhileActiveRemainingConfirmMessage', {
          remaining: toDisplayString(activeRemainingSessions, '0')
        }),
        confirmLabel: t('common:action.confirm', '확인'),
        cancelLabel: t('common:action.cancel')
      });
      notificationManager.warning(
        t(
          'admin:mappingCreation.sameDayBlockedWhileActiveRemaining',
          '잔여 회기가 있는 활성 배정이 있어 당일 카드(사후 결제) 배정을 만들 수 없습니다.'
        )
      );
      return;
    }
    setPaymentInfo((prev) => {
      const paymentMethod = alignMappingCreatePaymentMethod({
        nextTiming,
        paymentMethod: prev.paymentMethod,
        previousTiming: prev.paymentTiming,
        codes: paymentMethodCodes
      });
      const methodChanged = paymentMethod !== prev.paymentMethod;
      return {
        ...prev,
        paymentTiming: nextTiming,
        paymentMethod,
        paymentReference: methodChanged
          ? generateReferenceNumber(paymentMethod)
          : prev.paymentReference
      };
    });
  };

  const renderActiveMappingMergeHint = () => {
    if (!activeMappingForPair || step < 2 || step > 4) {
      return null;
    }
    return (
      <div
        className="mg-v2-mapping-creation-modal__active-mapping-warning"
        data-testid="active-mapping-merge-hint"
        role="status"
      >
        <AlertCircle size={18} aria-hidden="true" />
        <div className="mg-v2-mapping-creation-modal__active-mapping-warning-body">
          <p>
            {t(
              'admin:mappingCreation.activeMappingMergeHint',
              '추가 패키지 결제 시 기존 활성 배정 회기에 합산됩니다.'
            )}
          </p>
          <p className="mg-v2-mapping-creation-modal__active-mapping-warning-meta">
            {isInstitutionLinkMapping(activeMappingForPair)
              ? t('admin:mappingCreation.activeMappingInstitutionLinkMeta', {
                id: activeMappingForPair.id,
                defaultValue: `활성 배정 #${activeMappingForPair.id} · ${INSTITUTION_LINK_LABEL}`
              })
              : t('admin:mappingCreation.activeMappingMergeMeta', {
                id: activeMappingForPair.id,
                remaining: toDisplayString(activeMappingForPair.remainingSessions, '0'),
                defaultValue: `활성 배정 #${activeMappingForPair.id} · 잔여 ${toDisplayString(activeMappingForPair.remainingSessions, '0')}회`
              })}
          </p>
        </div>
      </div>
    );
  };

  const renderMonthlyFields = () => (
    <div className="mg-v2-mapping-creation-modal__monthly" data-testid="mapping-creation-monthly-fields">
      <p className="mg-v2-mapping-creation-modal__monthly-hint">{MONTHLY_SUBSCRIPTION_UI.SINGLE_ONLY_HINT}</p>
      {isDeferredMonthly && (
        <p className="mg-v2-mapping-creation-modal__monthly-hint">{MONTHLY_SUBSCRIPTION_UI.DEFERRED_GUIDE}</p>
      )}
      <div className="mg-v2-mapping-creation-modal__form-row">
        {!isDeferredMonthly && (
          <div className="mg-v2-mapping-creation-modal__form-group">
            <label htmlFor="mapping-creation-usage-period-start">{MONTHLY_SUBSCRIPTION_UI.PERIOD_START_LABEL}</label>
            <input
              id="mapping-creation-usage-period-start"
              type="date"
              required
              value={monthlyInput.usagePeriodStart}
              onChange={(e) => {
                const usagePeriodStart = e.target.value;
                setMonthlyInput((prev) => ({ ...prev, usagePeriodStart }));
              }}
              className="mg-v2-mapping-creation-modal__monthly-control"
            />
          </div>
        )}
        <div className="mg-v2-mapping-creation-modal__form-group">
          <label htmlFor="mapping-creation-consultation-weekday">{MONTHLY_SUBSCRIPTION_UI.WEEKDAY_LABEL}</label>
          <select
            id="mapping-creation-consultation-weekday"
            value={consultationWeekday ?? ''}
            onChange={(e) => {
              const pickedWeekday = Number(e.target.value);
              setMonthlyInput((prev) => ({ ...prev, pickedWeekday }));
            }}
            className="mg-v2-mapping-creation-modal__monthly-control"
          >
            {consultationWeekday == null && (
              <option value="" disabled>
                {isDeferredMonthly
                  ? MONTHLY_SUBSCRIPTION_UI.DEFERRED_WEEKDAY_PLACEHOLDER
                  : MONTHLY_SUBSCRIPTION_UI.WEEKDAY_PLACEHOLDER}
              </option>
            )}
            {CONSULTATION_WEEKDAY_OPTIONS.map(({ value, label }) => (
              <option key={value} value={value}>{label}</option>
            ))}
          </select>
        </div>
      </div>
      <div aria-live="polite" data-testid="mapping-creation-monthly-preview">
        {isDeferredMonthly && (
          <dl className="mg-v2-mapping-creation-modal__monthly-plan">
            <div>
              <dt>{MONTHLY_SUBSCRIPTION_UI.PERIOD_LABEL}</dt>
              <dd>{formatUsagePeriod(monthlyPreview.plan)}</dd>
            </div>
            <div>
              <dt>{MONTHLY_SUBSCRIPTION_UI.SESSIONS_LABEL}</dt>
              <dd>{MONTHLY_SUBSCRIPTION_UI.DEFERRED_SESSIONS_LABEL}</dd>
            </div>
          </dl>
        )}
        {!isDeferredMonthly && (monthlyPreview.plan ? (
          <dl className="mg-v2-mapping-creation-modal__monthly-plan">
            <div>
              <dt>{MONTHLY_SUBSCRIPTION_UI.PERIOD_LABEL}</dt>
              <dd>{formatUsagePeriod(monthlyPreview.plan)}</dd>
            </div>
            <div>
              <dt>{MONTHLY_SUBSCRIPTION_UI.SESSIONS_LABEL}</dt>
              <dd>{monthlyPreview.plan.totalSessions}회</dd>
            </div>
          </dl>
        ) : (
          <p className={`mg-v2-mapping-creation-modal__monthly-hint${monthlyPreview.error ? ' mg-v2-mapping-creation-modal__monthly-hint--error' : ''}`}>
            {monthlyPreview.error
              || (monthlyPreview.loading
                ? MONTHLY_SUBSCRIPTION_UI.PREVIEW_LOADING
                : MONTHLY_SUBSCRIPTION_UI.PREVIEW_GUIDE)}
          </p>
        ))}
      </div>
    </div>
  );

  const monthlySessionsText = isDeferredMonthly
    ? MONTHLY_SUBSCRIPTION_UI.DEFERRED_SESSIONS_LABEL
    : monthlyPreview.plan
      ? `${monthlyPreview.plan.totalSessions}회`
      : MONTHLY_SUBSCRIPTION_UI.PREVIEW_PENDING;

  const renderActions = () => (
    <ActionBar align="end" gap="md" className="mg-v2-mapping-creation-modal__actions">
      {step > 1 && step < 5 && (
        <ActionBarButton variant="outline" onClick={() => setStep(step - 1)} disabled={loading}>
          {t('common:action.prev')}
        </ActionBarButton>
      )}
      {step < 4 && (
        <ActionBarButton
          variant="primary"
          onClick={() => step <= 3 && setStep(step + 1)}
          disabled={!canProceed()}
        >
          {t('common:action.next')}
        </ActionBarButton>
      )}
      {step === 4 && (
        <ActionBarButton variant="primary" onClick={handleCreateMapping} loading={loading}>
          {t('admin:mappingCreation.createMapping')}
        </ActionBarButton>
      )}
      {step === 5 && (
        <ActionBarButton variant="primary" onClick={handleClose}>
          {t('admin:actions.done')}
        </ActionBarButton>
      )}
    </ActionBar>
  );

  const modalContent = (
    <div className="mg-v2-mapping-creation-modal-wrapper">
      <div className="mg-v2-ad-b0kla mg-v2-mapping-creation-modal">
        {/* 진행 단계 표시기 (mg-v2-ad-stepper - 스케줄 모달과 동일) */}
        <nav className="mg-v2-ad-stepper" aria-label={t('admin:mappingCreation.aria.steps')}>
          {STEPS_CONFIG.map((s, index) => {
            const Icon = s.icon;
            const isCompleted = step > s.key;
            const isCurrent = step === s.key;
            let statusClass = 'pending';
            if (isCompleted) statusClass = 'completed';
            if (isCurrent) statusClass = 'current';

            return (
              <React.Fragment key={s.key}>
                <div className={`mg-v2-ad-stepper__item ${statusClass}`}>
                  <div className="mg-v2-ad-stepper__icon">
                    {isCompleted ? <Check size={18} strokeWidth={2.5} /> : <Icon size={18} strokeWidth={isCurrent ? 2.5 : 2} />}
                  </div>
                  <SafeText className="mg-v2-ad-stepper__title" tag="span">{t(s.labelKey, s.labelFallback)}</SafeText>
                </div>
                {index < STEPS_CONFIG.length - 1 && (
                  <div className={`mg-v2-ad-stepper__line ${isCompleted ? 'completed' : ''}`} />
                )}
              </React.Fragment>
            );
          })}
        </nav>

        {renderActiveMappingMergeHint()}

        {/* 1단계: 상담사 */}
        {step === 1 && (
          <section className="mg-v2-mapping-creation-modal__step-content">
            <h3 className="mg-v2-mapping-creation-modal__step-title">{t('admin:mappingCreation.step.selectConsultant')}</h3>
            <div className="mg-v2-mapping-creation-modal__search">
              <SearchInput
                value={consultantSearchTerm}
                onChange={setConsultantSearchTerm}
                placeholder={t('admin:mappingCreation.searchConsultantPlaceholder')}
              />
              <span className="mg-v2-mapping-creation-modal__count">
                {consultantSearchTerm
                  ? t('admin:mappingCreation.peopleCount', { count: filteredConsultants.length })
                  : t('admin:mappingCreation.totalPeople', { count: consultants.length })}
              </span>
            </div>
            <div className="mg-v2-mapping-creation-modal__grid">
              {filteredConsultants.length > 0 ? (
                filteredConsultants.map(c => {
                  const isSelected = selectedConsultant?.id === c.id;
                  return (
                    <button
                      key={c.id}
                      type="button"
                      aria-pressed={isSelected}
                      className={`mg-v2-mapping-creation-modal__card${isSelected ? ' mg-v2-mapping-creation-modal__card--selected' : ''}`}
                      onClick={() => setSelectedConsultant(c)}
                    >
                      <Avatar
                        profileImageUrl={c.profileImageUrl}
                        displayName={toDisplayString(c.name)}
                        className="mg-v2-mapping-creation-modal__avatar"
                      />
                      <div className="mg-v2-mapping-creation-modal__card-info">
                        <strong><SafeText tag="span">{c.name}</SafeText></strong>
                        <span title={toDisplayString(c.email) || undefined}>{toDisplayString(c.email)}</span>
                      </div>
                    </button>
                  );
                })
              ) : (
                <div className="mg-v2-mapping-creation-modal__empty">
                  <Search size={32} />
                  <p>{t('common:state.noResult')}</p>
                </div>
              )}
            </div>
          </section>
        )}

        {/* 3단계: 패키지 / 기관연계 고정 금액 */}
        {step === 3 && isInstitutionLinkClient(selectedClient) && (
          <section className="mg-v2-mapping-creation-modal__step-content">
            <h3 className="mg-v2-mapping-creation-modal__step-title">
              {t('admin:mappingCreation.fixedAmount', '고정 금액')}
            </h3>
            <div className="mg-v2-mapping-creation-modal__fixed-amount">
              <FormInput
                type="number"
                name="institutionFixedAmount"
                label={t('admin:mappingCreation.fixedAmount', '고정 금액')}
                required
                min="0"
                inputMode="numeric"
                value={paymentInfo.packagePrice || ''}
                onChange={(e) => {
                  const next = Number(e.target.value);
                  const amount = Number.isFinite(next) ? next : 0;
                  setPaymentInfo((prev) => ({
                    ...prev,
                    packagePrice: amount,
                    totalSessions: 0,
                    packageName: CLIENT_ENGAGEMENT_MESSAGES.INSTITUTION_LINK_PACKAGE_NAME,
                    packageId: PAYMENT_TIMING_INSTITUTION_LINK,
                    paymentTiming: PAYMENT_TIMING_INSTITUTION_LINK,
                    selectedPackages: [{
                      value: PAYMENT_TIMING_INSTITUTION_LINK,
                      label: CLIENT_ENGAGEMENT_MESSAGES.INSTITUTION_LINK_PACKAGE_NAME,
                      sessions: 0,
                      price: amount
                    }]
                  }));
                }}
              />
              {Number(paymentInfo.packagePrice) > 0 ? (
                <p className="mg-v2-mapping-creation-modal__form-help">
                  {formatAssignmentAmountKrw(paymentInfo.packagePrice)}
                </p>
              ) : null}
            </div>
          </section>
        )}
        {step === 3 && !isInstitutionLinkClient(selectedClient) && (
          <section className="mg-v2-mapping-creation-modal__step-content">
            <h3 className="mg-v2-mapping-creation-modal__step-title">{t('admin:mappingCreation.step.selectPackage')}</h3>
            {loadingPackageCodes ? (
              <div className="mg-v2-mapping-creation-modal__loading">
                <UnifiedLoading type="inline" />
              </div>
            ) : !packageOptions.length || packageOptions.every(p => !isSelectableAssignmentPackagePrice(p.price)) ? (
              <div className="mg-v2-mapping-creation-modal__missing-pkg">
                <AlertCircle size={40} />
                <h4>{t('admin:mappingCreation.noPackageData')}</h4>
                <p>{t('admin:mappingCreation.noPackageHint')}</p>
                <MGButton
                  type="button"
                  variant="primary"
                  size="medium"
                  className={buildErpMgButtonClassName({ variant: 'primary', size: 'md', loading: false })}
                  onClick={() => { onClose(); navigate('/admin/common-codes'); }}
                  preventDoubleClick={false}
                  loadingText={ERP_MG_BUTTON_LOADING_TEXT}
                >
                  {t('admin:mappingCreation.goToCommonCodes')}
                </MGButton>
              </div>
            ) : (
              <>
                {previousPackageHint?.status === PREVIOUS_PACKAGE_STATUS.MATCHED
                  && previousPackageHint.packageOption && (
                  <div
                    className="mg-v2-mapping-creation-modal__prev-pkg-hint"
                    data-testid="mapping-creation-previous-package-hint"
                  >
                    <p className="mg-v2-mapping-creation-modal__prev-pkg-hint-text">
                      {t('admin:mappingCreation.previousPackage.recent', {
                        name: previousPackageHint.packageOption.label,
                        price: Number(previousPackageHint.packageOption.price).toLocaleString()
                      })}
                    </p>
                    {paymentInfo.packageName !== previousPackageHint.packageOption.label && (
                      <MGButton
                        type="button"
                        variant="outline"
                        size="small"
                        className={buildErpMgButtonClassName({
                          variant: 'outline',
                          size: 'sm',
                          loading: false,
                          className: 'mg-v2-mapping-creation-modal__prev-pkg-hint-btn'
                        })}
                        onClick={() => applyPackageOption(previousPackageHint.packageOption)}
                        preventDoubleClick={false}
                        loadingText={ERP_MG_BUTTON_LOADING_TEXT}
                        data-testid="mapping-creation-use-previous-package"
                      >
                        {t('admin:mappingCreation.previousPackage.useThis')}
                      </MGButton>
                    )}
                  </div>
                )}
                {previousPackageHint?.status === PREVIOUS_PACKAGE_STATUS.DISCONTINUED && (
                  <div
                    className="mg-v2-mapping-creation-modal__prev-pkg-discontinued"
                    data-testid="mapping-creation-discontinued-package-hint"
                  >
                    <AlertCircle size={18} aria-hidden="true" />
                    <p>
                      {t('admin:mappingCreation.previousPackage.discontinued', {
                        name: previousPackageHint.historicalPackageName || t('admin:mappingCreation.previousPackage.unknown')
                      })}
                    </p>
                  </div>
                )}
                <div className="mg-v2-mapping-creation-modal__form-group">
                  <label>{t('admin:mappingCreation.step.package')}</label>
                  <BadgeSelect
                    multiple={true}
                    value={paymentInfo.selectedPackages?.map(p => p.value) || []}
                    onChange={handlePackageSelection}
                    options={packageOptions.filter(p => isSelectableAssignmentPackagePrice(p.price)).map(p => ({
                      value: p.value,
                      label: p.label,
                      labelSuffix: formatPackageOptionSessionsPrice(p.sessions, p.price, p.usageType)
                    }))}
                    placeholder="패키지를 선택해주세요 (다중 선택 가능)"
                    className="mg-v2-mapping-creation-modal__input mg-v2-mapping-creation-modal__package-select"
                  />
                  <span className="mg-v2-mapping-creation-modal__form-help">
                    패키지 구성 및 할인은 [패키지 요금 관리] 메뉴에서 설정할 수 있습니다.
                  </span>
                </div>
                {isMonthlyPackage && renderMonthlyFields()}
              </>
            )}
          </section>
        )}

        {/* 2단계: 내담자 (사용자 요청 2026-05-28 step swap — 이전: 3단계) */}
        {step === 2 && (
          <section className="mg-v2-mapping-creation-modal__step-content">
            <h3 className="mg-v2-mapping-creation-modal__step-title">{t('admin:mappingCreation.step.selectClient')}</h3>
            <div className="mg-v2-mapping-creation-modal__filters">
              <SearchInput
                value={clientSearchTerm}
                onChange={setClientSearchTerm}
                placeholder={t('admin:mappingCreation.searchClientPlaceholder')}
              />
              <div className="mg-v2-mapping-creation-modal__filter-row">
                <BadgeSelect
                  size="small"
                  value={clientFilterStatus}
                  onChange={(val) => setClientFilterStatus(val)}
                  options={[
                    { value: 'ALL', label: t('admin:labels.all') },
                    { value: 'NO_MAPPING', label: t('admin:mappingCreation.filter.noMapping') },
                    { value: 'ACTIVE', label: t('admin:labels.active') },
                    { value: 'INACTIVE', label: t('admin:labels.inactive') },
                    { value: 'TERMINATED', label: t('admin:mappingCreation.filter.terminated') }
                  ]}
                  placeholder={t('admin:messages.pleaseSelect')}
                  className="mg-v2-form-badge-select mg-v2-mapping-creation-modal__select"
                />
                <BadgeSelect
                  size="small"
                  value={clientSortBy}
                  onChange={(val) => setClientSortBy(val)}
                  options={[
                    { value: 'name', label: t('admin:mappingCreation.sort.name') },
                    { value: 'email', label: t('admin:mappingCreation.sort.email') },
                    { value: 'createdAt', label: t('admin:mappingCreation.sort.createdAt') }
                  ]}
                  placeholder={t('admin:messages.pleaseSelect')}
                  className="mg-v2-form-badge-select mg-v2-mapping-creation-modal__select"
                />
              </div>
              <span className="mg-v2-mapping-creation-modal__count">{t('admin:mappingCreation.peopleCount', { count: filteredClients.length })}</span>
            </div>
            <div className="mg-v2-mapping-creation-modal__grid">
              {filteredClients.length > 0 ? (
                filteredClients.map(c => {
                  const isSelected = selectedClient?.id === c.id;
                  return (
                    <button
                      key={c.id}
                      type="button"
                      aria-pressed={isSelected}
                      className={`mg-v2-mapping-creation-modal__card${isSelected ? ' mg-v2-mapping-creation-modal__card--selected' : ''}`}
                      onClick={() => setSelectedClient(c)}
                    >
                      <Avatar
                        profileImageUrl={c.profileImageUrl}
                        displayName={toDisplayString(c.name)}
                        className="mg-v2-mapping-creation-modal__avatar"
                      />
                      <div className="mg-v2-mapping-creation-modal__card-info">
                        <div className="mg-v2-mapping-creation-modal__card-name-row">
                          <strong><SafeText tag="span">{c.name}</SafeText></strong>
                          <EngagementTypeBadge source={c} />
                        </div>
                        <span title={toDisplayString(c.email) || undefined}>{toDisplayString(c.email)}</span>
                        <span className="mg-v2-mapping-creation-modal__card-engagement">
                          {isInstitutionLinkClient(c)
                            ? CLIENT_ENGAGEMENT_TYPE_LABELS.INSTITUTION_LINK
                            : CLIENT_ENGAGEMENT_TYPE_LABELS.SESSION_TICKET}
                        </span>
                      </div>
                    </button>
                  );
                })
              ) : (
                <div className="mg-v2-mapping-creation-modal__empty">
                  <Search size={32} />
                  <p>{t('common:state.noResult')}</p>
                </div>
              )}
            </div>
          </section>
        )}

        {/* 4단계: 결제 */}
        {step === 4 && (
          <section className="mg-v2-mapping-creation-modal__step-content">
            <h3 className="mg-v2-mapping-creation-modal__step-title">{t('admin:mappingCreation.step.payment')}</h3>
            {/* 옵션 B: 결제 방식 선택 (선납 / 사후 카드) — 합의서 §0 Q4
                2026-05-28: 라디오 → 카드형 선택 UI (MAPPING_PAYMENT_TIMING_CARD_SELECT_DESIGN.md) */}
            <fieldset
              className="mg-v2-mapping-creation-modal__payment-timing"
              aria-labelledby="mapping-creation-payment-timing-legend"
            >
              <legend
                id="mapping-creation-payment-timing-legend"
                className="mg-v2-mapping-creation-modal__payment-timing-legend"
              >
                {t('admin:mappingCreation.paymentTiming.title')}
              </legend>
              {PAYMENT_TIMING_OPTIONS
                .filter((option) => allowedPaymentTimingsForClient(selectedClient).includes(option.value))
                .map((option) => {
                const isSelected = paymentInfo.paymentTiming === option.value;
                const isSameDayBlocked = option.value === PAYMENT_TIMING_SAME_DAY_CARD
                  && hasActiveRemainingSessions;
                const Icon = option.icon;
                const cardClassName = [
                  'mg-v2-mapping-creation-modal__payment-timing-card',
                  isSelected ? 'mg-v2-mapping-creation-modal__payment-timing-card--selected' : '',
                  isSameDayBlocked ? 'mg-v2-mapping-creation-modal__payment-timing-card--disabled' : ''
                ].filter(Boolean).join(' ');
                return (
                  <label
                    key={option.value}
                    className={cardClassName}
                    data-testid={`payment-timing-card-${option.value}`}
                    aria-disabled={isSameDayBlocked ? 'true' : undefined}
                  >
                    <input
                      type="radio"
                      name="mapping-creation-payment-timing"
                      value={option.value}
                      checked={isSelected}
                      disabled={isSameDayBlocked}
                      onChange={() => {
                        handlePaymentTimingChange(option.value);
                      }}
                      className="mg-v2-mapping-creation-modal__payment-timing-card-input"
                    />
                    <span className="mg-v2-mapping-creation-modal__payment-timing-card-icon" aria-hidden="true">
                      <Icon size={20} />
                    </span>
                    <span className="mg-v2-mapping-creation-modal__payment-timing-card-content">
                      <span className="mg-v2-mapping-creation-modal__payment-timing-card-title">
                        {t(option.labelKey)}
                      </span>
                      <span className="mg-v2-mapping-creation-modal__payment-timing-card-desc">
                        {t(option.descKey)}
                      </span>
                    </span>
                    {isSelected && (
                      <span
                        className="mg-v2-mapping-creation-modal__payment-timing-card-check"
                        aria-hidden="true"
                        data-testid={`payment-timing-card-check-${option.value}`}
                      >
                        <CheckCircle size={18} />
                      </span>
                    )}
                  </label>
                );
              })}
            </fieldset>
            {hasActiveRemainingSessions && (
              <p
                className="mg-v2-mapping-creation-modal__payment-timing-hint"
                data-testid="same-day-blocked-active-remaining-hint"
                role="status"
              >
                {t('admin:mappingCreation.paymentTiming.sameDayCardBlockedHint')}
              </p>
            )}
            {paymentInfo.paymentTiming === PAYMENT_TIMING_SAME_DAY_CARD && !hasActiveRemainingSessions && (
              <p className="mg-v2-mapping-creation-modal__payment-timing-hint">
                {t('admin:mappingCreation.paymentTiming.sameDayCardHint')}
              </p>
            )}
            {paymentInfo.paymentTiming === PAYMENT_TIMING_INSTITUTION_LINK && (
              <p className="mg-v2-mapping-creation-modal__payment-timing-hint">
                {t('admin:mappingCreation.paymentTiming.institutionLinkHint')}
              </p>
            )}
            <div className="mg-v2-mapping-creation-modal__summary-bar">
              <span className="mg-v2-mapping-creation-modal__summary-segment mg-v2-mapping-creation-modal__summary-segment--person">
                <User size={16} /> {toDisplayString(selectedConsultant?.name)}
              </span>
              <span className="mg-v2-mapping-creation-modal__summary-divider" aria-hidden="true">
                <Link2 size={16} />
              </span>
              <span className="mg-v2-mapping-creation-modal__summary-segment mg-v2-mapping-creation-modal__summary-segment--person">
                <UserCircle size={16} /> {toDisplayString(selectedClient?.name)}
              </span>
              <span className="mg-v2-mapping-creation-modal__summary-separator">|</span>
              <span className="mg-v2-mapping-creation-modal__summary-segment mg-v2-mapping-creation-modal__summary-segment--product">
                {paymentInfo.packageName ? (
                  <span style={{ display: 'inline-flex', flexWrap: 'wrap', gap: 'var(--spacing-xs)', alignItems: 'center' }}>
                    {parseCombinedPackageName(paymentInfo.packageName).map((pkg, idx) => (
                      <span key={idx} className="mg-v2-chip mg-v2-chip--neutral" style={{ fontSize: 'var(--font-size-sm)', padding: 'var(--spacing-xxs) var(--spacing-sm)' }}>
                        {pkg}
                      </span>
                    ))}
                  </span>
                ) : 'N/A'} · {isMonthlyPackage ? monthlySessionsText : `${paymentInfo.totalSessions}회`}
              </span>
              <span className="mg-v2-mapping-creation-modal__summary-segment mg-v2-mapping-creation-modal__summary-segment--amount">
                {paymentInfo.packagePrice != null ? `${Number(paymentInfo.packagePrice).toLocaleString()}원` : 'N/A'}
              </span>
            </div>
            <div className="mg-v2-mapping-creation-modal__form">
              <div className="mg-v2-mapping-creation-modal__form-row">
                <div className="mg-v2-mapping-creation-modal__form-group">
                  <label>{t('admin:mappingCreation.totalSessions')}</label>
                  <div className="mg-v2-mapping-creation-modal__readonly">
                    {isMonthlyPackage
                      ? monthlySessionsText
                      : t('admin:mappingCreation.sessionUnit', { count: paymentInfo.totalSessions })}
                  </div>
                </div>
                <div className="mg-v2-mapping-creation-modal__form-group">
                  <label>{t('admin:mappingCreation.packagePrice')}</label>
                  <div className="mg-v2-mapping-creation-modal__readonly">{paymentInfo.packagePrice?.toLocaleString()}{t('admin:mappingCreation.currency')}</div>
                </div>
              </div>
              {isMonthlyPackage && (
                <div className="mg-v2-mapping-creation-modal__form-row" data-testid="mapping-creation-monthly-summary">
                  <div className="mg-v2-mapping-creation-modal__form-group">
                    <span className="mg-v2-mapping-creation-modal__monthly-label">{MONTHLY_SUBSCRIPTION_UI.PERIOD_LABEL}</span>
                    <div className="mg-v2-mapping-creation-modal__readonly">
                      {formatUsagePeriod(monthlyPreview.plan) || MONTHLY_SUBSCRIPTION_UI.PREVIEW_PENDING}
                    </div>
                  </div>
                  <div className="mg-v2-mapping-creation-modal__form-group">
                    <span className="mg-v2-mapping-creation-modal__monthly-label">{MONTHLY_SUBSCRIPTION_UI.WEEKDAY_LABEL}</span>
                    <div className="mg-v2-mapping-creation-modal__readonly">
                      {formatConsultationWeekday(consultationWeekday)}
                    </div>
                  </div>
                </div>
              )}
              <div className="mg-v2-mapping-creation-modal__form-group">
                <label>{t('admin:labels.paymentMethod')}</label>
                <BadgeSelect
                  value={paymentInfo.paymentMethod}
                  onChange={(m) => {
                    setPaymentInfo(prev => ({ ...prev, paymentMethod: m, paymentReference: generateReferenceNumber(m) }));
                  }}
                  options={paymentMethodOptions.length
                    ? paymentMethodOptions.map(m => ({ value: m.value, label: m.label }))
                    : [
                        { value: 'BANK_TRANSFER', label: t('admin:labels.bankTransfer') },
                        { value: 'CARD', label: t('admin:labels.creditCard') },
                        { value: 'CASH', label: t('admin:labels.cash') }
                      ]}
                  placeholder={t('admin:messages.pleaseSelect')}
                  className="mg-v2-mapping-creation-modal__input"
                  aria-label={t('admin:labels.paymentMethod')}
                />
              </div>
              {isCardPaymentMethod(paymentInfo.paymentMethod, paymentMethodCodes) && (
                <div className="mg-v2-mapping-creation-modal__form-group" data-testid="mapping-creation-payment-reference">
                  <label>{t('admin:mappingCreation.paymentReference')}</label>
                  <input
                    type="text"
                    value={paymentInfo.paymentReference}
                    onChange={e => setPaymentInfo(prev => ({ ...prev, paymentReference: e.target.value }))}
                    placeholder={t('admin:mappingCreation.autoGenerate')}
                    className="mg-v2-mapping-creation-modal__input"
                  />
                </div>
              )}
              <div className="mg-v2-mapping-creation-modal__form-group">
                <label>{t('admin:mappingCreation.responsibility')}</label>
                <BadgeSelect
                  value={paymentInfo.responsibility}
                  onChange={(val) => setPaymentInfo(prev => ({ ...prev, responsibility: val }))}
                  options={responsibilityOptions.map(r => ({ value: r.label, label: r.label }))}
                  placeholder={t('admin:messages.pleaseSelect')}
                  className="mg-v2-mapping-creation-modal__input"
                  aria-label={t('admin:mappingCreation.responsibility')}
                />
              </div>
              <div className="mg-v2-mapping-creation-modal__form-group">
                <label>{t('admin:mappingCreation.specialConsiderations')}</label>
                <textarea
                  value={paymentInfo.specialConsiderations}
                  onChange={e => setPaymentInfo(prev => ({ ...prev, specialConsiderations: e.target.value }))}
                  placeholder={t('admin:mappingCreation.specialConsiderationsPlaceholder')}
                  rows={2}
                  className="mg-v2-mapping-creation-modal__input"
                />
              </div>
              <div className="mg-v2-mapping-creation-modal__form-group">
                <label>{t('common:label.memo')}</label>
                <textarea
                  value={paymentInfo.notes}
                  onChange={e => setPaymentInfo(prev => ({ ...prev, notes: e.target.value }))}
                  placeholder={t('admin:mappingCreation.notesPlaceholder')}
                  rows={2}
                  className="mg-v2-mapping-creation-modal__input"
                />
              </div>
            </div>
          </section>
        )}

        {/* 5단계: 완료 */}
        {step === 5 && (
          <section
            ref={completionSectionRef}
            className="mg-v2-mapping-creation-modal__step-content mg-v2-mapping-creation-modal__completion"
          >
            <div className="mg-v2-mapping-creation-modal__success-icon">
              <CheckCircle size={48} />
            </div>
            <h3>{t('admin:mappingCreation.completionTitle')}</h3>
            <div className="mg-v2-mapping-creation-modal__completion-summary">
              <p><strong>{t('admin:labels.consultant')}:</strong> {toDisplayString(selectedConsultant?.name)}</p>
              <p><strong>{t('admin:labels.client')}:</strong> {toDisplayString(selectedClient?.name)}</p>
              <div style={{ display: 'flex', alignItems: 'center', gap: 'var(--spacing-sm)', marginBottom: 'var(--spacing-sm)' }}>
                <strong>{t('admin:mappingCreation.step.package')}:</strong>
                {paymentInfo.packageName ? (
                  <div style={{ display: 'flex', flexWrap: 'wrap', gap: 'var(--spacing-xs)' }}>
                    {parseCombinedPackageName(paymentInfo.packageName).map((pkg, idx) => (
                      <span key={idx} className="mg-v2-chip mg-v2-chip--neutral" style={{ fontSize: 'var(--font-size-sm)', padding: 'var(--spacing-xxs) var(--spacing-sm)' }}>
                        {pkg}
                      </span>
                    ))}
                  </div>
                ) : 'N/A'}
              </div>
              {isMonthlyPackage && (
                <p data-testid="mapping-creation-completion-period">
                  <strong>{MONTHLY_SUBSCRIPTION_UI.PERIOD_LABEL}:</strong> {formatUsagePeriod(createdMappingResult)}
                </p>
              )}
              <p><strong>{t('admin:mappingCreation.sessionPrice')}:</strong> {isDeferredMonthlyMapping(createdMappingResult)
                ? MONTHLY_SUBSCRIPTION_UI.DEFERRED_SESSIONS_LABEL
                : <>{isMonthlyPackage ? createdMappingResult?.totalSessions : paymentInfo.totalSessions}{t('admin:mappingCreation.sessionUnitShort')}</>} · {paymentInfo.packagePrice?.toLocaleString()}{t('admin:mappingCreation.currency')}</p>
            </div>
            {paymentInfo.paymentTiming === PAYMENT_TIMING_SAME_DAY_CARD && (
              <p className="mg-v2-mapping-creation-modal__completion-notice">
                {t('admin:mappingCreation.paymentTiming.sameDayCardCompletionNotice')}
              </p>
            )}
            {paymentInfo.paymentTiming === PAYMENT_TIMING_INSTITUTION_LINK && (
              <p className="mg-v2-mapping-creation-modal__completion-notice">
                {t('admin:mappingCreation.paymentTiming.institutionLinkCompletionNotice')}
              </p>
            )}
          </section>
        )}
      </div>
    </div>
  );

  return (
    <>
      <UnifiedModal
        isOpen={isOpen}
        onClose={handleClose}
        title={t('admin:mappingCreation.title')}
        size="large"
        className="mg-v2-ad-b0kla"
        backdropClick={false}
        showCloseButton={true}
        loading={loading}
        actions={renderActions()}
      >
        {modalContent}
      </UnifiedModal>
      <ConfirmModal />
    </>
  );
};

export default MappingCreationModal;
