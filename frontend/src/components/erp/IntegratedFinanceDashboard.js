import React, { useState, useEffect, useRef, useCallback } from 'react';
import { useNavigate, useSearchParams, useLocation } from 'react-router-dom';
import { useSession } from '../../contexts/SessionContext';
import { sessionManager } from '../../utils/sessionManager';
import { getCodeLabel } from '../../utils/commonCodeUtils';
import { fetchUserPermissions, PermissionChecks, PERMISSIONS } from '../../utils/permissionUtils';
import { AUTH_API, ERP_API } from '../../constants/api';
import StandardizedApi from '../../utils/standardizedApi';
import { formatLocalDateYmd } from '../../utils/erpFinanceDisplay';
import { RoleUtils, USER_ROLES, LEGACY_USER_ROLES } from '../../constants/roles';
import { COMMON_CSS_CLASSES } from '../../constants/css';
import AdminCommonLayout from '../layout/AdminCommonLayout';
import ContentArea from '../dashboard-v2/content/ContentArea';
import ContentHeader from '../dashboard-v2/content/ContentHeader';
import ErpPageShell from './shell/ErpPageShell';
import { ERP_MENU_ITEMS } from '../dashboard-v2/constants/menuItems';
import FinancialTransactionForm from './FinancialTransactionForm';
import QuickExpenseForm from './QuickExpenseForm';
import UnifiedModal from '../common/modals/UnifiedModal';
import UnifiedLoading from '../../components/common/UnifiedLoading';
import {
  ErpEmptyState,
  ErpFilterToolbar,
  ErpKpiStatCard,
  ErpSafeNumber,
  ErpSafeText,
  ERP_KPI_STAT_VARIANT,
  ERP_KPI_TREND_DIRECTION,
  ERP_NUMBER_FORMAT,
  useErpSilentRefresh
} from './common';
import DashboardSection from '../layout/DashboardSection';
import MGButton from '../../components/common/MGButton';
import notificationManager from '../../utils/notification';
import { redirectToLoginPageOnce } from '../../utils/sessionRedirect';
import SafeErrorDisplay from '../common/SafeErrorDisplay';
import {
  TrendingUp,
  TrendingDown,
  DollarSign,
  BarChart3,
  PieChart,
  Calendar,
  BookOpen,
  Receipt,
  Calculator,
  Info
} from 'lucide-react';
import '../../styles/main.css';
import '../../styles/unified-design-tokens.css';
import '../admin/AdminDashboard/AdminDashboardB0KlA.css';
import './ErpCommon.css';
import './IntegratedFinanceDashboard.css';
import { buildErpMgButtonClassName, ERP_MG_BUTTON_LOADING_TEXT } from './common/erpMgButtonProps';
import {
  IFS_ACCESSIBILITY,
  IFS_ACTIVE_LABEL,
  IFS_BALANCE_SHEET_STATUS,
  IFS_CASH_FLOW_SECTION,
  IFS_DISPLAY,
  IFS_ERRORS,
  IFS_FALLBACK,
  IFS_FINANCIAL_STATEMENTS,
  IFS_HEADER_ACTIONS,
  IFS_INPUT_PLACEHOLDER,
  IFS_JOURNAL_ENTRY_STATUS,
  IFS_JOURNAL_HELP,
  IFS_LOADING,
  IFS_MODAL_TITLE,
  IFS_NOTIFICATIONS,
  IFS_OVERVIEW,
  IFS_REPORT,
  IFS_SETTLEMENT_ROW_STATUS,
  IFS_TABLE_CELL,
  INTEGRATED_FINANCE_PAGE,
  INTEGRATED_FINANCE_TAB_ITEMS
} from '../../constants/integratedFinanceDashboardStrings';
import { resolveCategoryCodeDisplayLabel } from '../../utils/financialTransactionCategoryPicker';
import { useTranslation } from 'react-i18next';

// T5 표준화 2026-05-21: API 경로 리터럴 → 로컬 상수 (운영 게이트 P0)
const API_ACCOUNTS_ACTIVE = '/api/v1/accounts/active';


const INTEGRATED_FINANCE_TITLE_ID = 'integrated-finance-title';

const integratedFinanceTabLabel = (key) =>
  INTEGRATED_FINANCE_TAB_ITEMS.find((t) => t.key === key)?.label ?? '';

const formatJournalEntryStatus = (status) => {
  if (status === 'DRAFT') {
    return IFS_JOURNAL_ENTRY_STATUS.DRAFT;
  }
  if (status === 'APPROVED') {
    return IFS_JOURNAL_ENTRY_STATUS.APPROVED;
  }
  if (status === 'POSTED') {
    return IFS_JOURNAL_ENTRY_STATUS.POSTED;
  }
  return status;
};

const formatSettlementRowStatus = (status) => {
  if (status === 'PENDING') {
    return IFS_SETTLEMENT_ROW_STATUS.PENDING;
  }
  if (status === 'APPROVED') {
    return IFS_SETTLEMENT_ROW_STATUS.APPROVED;
  }
  if (status === 'PAID') {
    return IFS_SETTLEMENT_ROW_STATUS.PAID;
  }
  return status;
};

// 공통 유틸리티 함수들
const formatCurrency = (amount) => {
  return new Intl.NumberFormat('ko-KR', {
    style: 'currency',
    currency: 'KRW'
  }).format(amount);
};

const formatNumber = (num) => {
  return new Intl.NumberFormat('ko-KR').format(num);
};

/** StandardizedApi/ajax가 { success, data } 래퍼를 벗긴 뒤에도 실패 본문 전체가 올 수 있음 → axios response.data.success === false 와 동등 */
const isApiEnvelopeFailure = (result) => {
  return Boolean(result && typeof result === 'object' && 'success' in result && result.success === false);
};

/** 분개·목록 등: unwrap 후 배열 또는 data 배열 */
const normalizeListPayload = (result) => {
  if (Array.isArray(result)) {
    return result;
  }
  if (result && typeof result === 'object' && Array.isArray(result.data)) {
    return result.data;
  }
  return [];
};

/**
 * 권한 조회 실패 시 사용자 역할 기반 기본 권한 설정
 * 표준화: ErpDashboard와 동일한 로직 사용
 */
const setDefaultPermissionsForRole = (user, setUserPermissions) => {
  if (!user || !user.role) {
    console.warn('⚠️ 사용자 정보 없음, 기본 권한 설정 불가');
    setUserPermissions([]);
    return;
  }

  const { role } = user;
  const defaultPermissions = [];

  // 관리자 역할이면 모든 ERP 권한 부여
  if (role === USER_ROLES.ADMIN || role === LEGACY_USER_ROLES.TENANT_ADMIN || role === LEGACY_USER_ROLES.PRINCIPAL || role === LEGACY_USER_ROLES.OWNER) {
    defaultPermissions.push(
      PERMISSIONS.ERP_ACCESS,
      PERMISSIONS.ERP_DASHBOARD_VIEW,
      PERMISSIONS.PURCHASE_REQUEST_VIEW,
      PERMISSIONS.PURCHASE_REQUEST_MANAGE,
      PERMISSIONS.APPROVAL_MANAGE,
      PERMISSIONS.ITEM_MANAGE,
      PERMISSIONS.BUDGET_MANAGE,
      PERMISSIONS.SALARY_MANAGE,
      PERMISSIONS.TAX_MANAGE,
      PERMISSIONS.REFUND_MANAGE,
      PERMISSIONS.INTEGRATED_FINANCE_VIEW
    );
    console.log('✅ 관리자 역할 기본 권한 설정:', defaultPermissions);
  }

  setUserPermissions(defaultPermissions);
};

/**
 * 사용자 역할 기반 기본 권한 반환 (동기 함수)
 */
const getDefaultPermissionsForRole = (user) => {
  if (!user || !user.role) {
    return [];
  }

  const { role } = user;
  const defaultPermissions = [];

  // 관리자 역할이면 모든 ERP 권한 부여
  if (role === USER_ROLES.ADMIN || role === LEGACY_USER_ROLES.TENANT_ADMIN || role === LEGACY_USER_ROLES.PRINCIPAL || role === LEGACY_USER_ROLES.OWNER) {
    defaultPermissions.push(
      PERMISSIONS.ERP_ACCESS,
      PERMISSIONS.ERP_DASHBOARD_VIEW,
      PERMISSIONS.PURCHASE_REQUEST_VIEW,
      PERMISSIONS.PURCHASE_REQUEST_MANAGE,
      PERMISSIONS.APPROVAL_MANAGE,
      PERMISSIONS.ITEM_MANAGE,
      PERMISSIONS.BUDGET_MANAGE,
      PERMISSIONS.SALARY_MANAGE,
      PERMISSIONS.TAX_MANAGE,
      PERMISSIONS.REFUND_MANAGE,
      PERMISSIONS.INTEGRATED_FINANCE_VIEW
    );
  }

  return defaultPermissions;
};

/**
 * 통합 재무 대시보드 컴포넌트
 * ERP와 회계 시스템을 통합한 수입/지출 관리 화면
 */
const IntegratedFinanceDashboard = ({
  user: propUser,
  embedded = false,
  forcedTab = null,
  hideChrome = false
}) => {
  const { t } = useTranslation(['erp']);
  const { user: sessionUser, isLoggedIn, isLoading: sessionLoading } = useSession();
  const [userPermissions, setUserPermissions] = useState([]);
  const navigate = useNavigate();
  const location = useLocation();
  const [searchParams, setSearchParams] = useSearchParams();
  const [dashboardData, setDashboardData] = useState(null);
  const [financialCategoryRows, setFinancialCategoryRows] = useState({
    income: [],
    expense: []
  });
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);
  const initialTab =
    forcedTab
    || searchParams.get('tab')
    || (embedded ? 'income-statement' : 'overview');
  const [activeTab, setActiveTab] = useState(initialTab);
  const [selectedPeriod, setSelectedPeriod] = useState('monthly');
  const [showTransactionForm, setShowTransactionForm] = useState(false);
  const [showQuickExpenseForm, setShowQuickExpenseForm] = useState(false);
  const { silentListRefreshing, runSilentListRefresh } = useErpSilentRefresh();

  // 권한 체크 중복 실행 방지
  const permissionCheckedRef = useRef(false);

  // 현재 사용자 결정
  const user = propUser || sessionUser;

  // 세션 체크 및 권한 확인
  useEffect(() => {
    if (sessionLoading) {
      console.log('⏳ 세션 로딩 중...');
      return;
    }

    // OAuth2 콜백 후 세션 확인을 위한 지연 처리
    const checkSessionWithDelay = async() => {
      // 로그인 상태 확인 (propUser 또는 sessionUser 우선, sessionManager는 백업)
      let currentUser = user;
      
      // OAuth2 콜백 후 세션이 아직 설정되지 않았을 수 있으므로 API 직접 호출
      if (!currentUser || !currentUser.role) {
        try {
          console.log('🔄 세션 API 직접 호출 시도...');
          const userData = await StandardizedApi.get(AUTH_API.GET_CURRENT_USER);
          if (userData && userData.role) {
            console.log('✅ API에서 사용자 정보 확인됨:', userData.role);
            currentUser = userData;
          }
        } catch (error) {
          console.log('❌ 세션 API 호출 실패:', error);
        }
        
        // 백업으로 sessionManager 확인
        if (!currentUser || !currentUser.role) {
          currentUser = sessionManager.getUser();
          if (!currentUser || !currentUser.role) {
            console.log('❌ 사용자 정보 없음, 로그인 페이지로 이동');
            console.log('👤 propUser:', propUser);
            console.log('👤 sessionUser 존재:', !!sessionUser);
            console.log('👤 sessionManager 사용자 존재:', !!currentUser);
            navigate('/login', { replace: true });
            return;
          }
        }
      }

      console.log('✅ IntegratedFinanceDashboard 접근 허용:', currentUser?.role);
    };

    // OAuth2 콜백 후 세션 설정을 위한 지연
    setTimeout(checkSessionWithDelay, 100);
  }, [sessionLoading, isLoggedIn, navigate]); // user 의존성 제거

  // URL 파라미터에서 탭 읽기 (embedded forcedTab 우선)
  useEffect(() => {
    if (forcedTab) {
      setActiveTab(forcedTab);
      return;
    }
    const tabFromUrl = searchParams.get('tab');
    if (tabFromUrl) {
      setActiveTab(tabFromUrl);
    }
  }, [searchParams, forcedTab]);

  // 권한 체크 및 데이터 로드
  useEffect(() => {
    const checkPermissionAndLoad = async() => {
      if (!sessionLoading && user && user.id && !permissionCheckedRef.current) {
        console.log('🔍 통합재무관리 권한 체크 및 로드 시작');
        
        // 권한 조회 (실패해도 계속 진행)
        let permissions = [];
        try {
          permissions = await fetchUserPermissions();
          console.log('✅ 권한 조회 완료:', permissions);
          
          // 권한 조회 결과가 비어있으면 기본 권한 설정
          if (!permissions || permissions.length === 0) {
            console.warn('⚠️ 권한 조회 결과가 비어있음, 기본 권한 설정');
            setDefaultPermissionsForRole(user, setUserPermissions);
            permissions = await new Promise((resolve) => {
              setTimeout(() => {
                const defaultPerms = getDefaultPermissionsForRole(user);
                resolve(defaultPerms);
              }, 100);
            });
          }
        } catch (error) {
          console.warn('⚠️ 권한 조회 실패 (기본 권한 설정):', error);
          setDefaultPermissionsForRole(user, setUserPermissions);
          permissions = getDefaultPermissionsForRole(user);
        }
        
        // 권한 확인 (표준화: 상수 사용)
        // PermissionChecks.canViewIntegratedFinance가 이제 user를 받아서 관리자 권한을 자동으로 허용
        const isAdmin = user && RoleUtils.isAdmin(user);
        const hasIntegratedFinancePermission = PermissionChecks.canViewIntegratedFinance(permissions, user) || isAdmin;
        console.log('🔍 통합재무관리 권한 체크:', {
          permissionsCount: permissions.length,
          hasPermission: hasIntegratedFinancePermission,
          isAdmin: isAdmin,
          permissions: permissions
        });
        
        if (!hasIntegratedFinancePermission) {
          console.log('❌ 통합재무관리 접근 권한 없음');
          setError(t('erp:finance.errors.noPermission'));
          setLoading(false);
          permissionCheckedRef.current = true;
          return;
        }
        
        console.log('✅ 통합재무관리 접근 권한 확인됨');
        setUserPermissions(permissions);
        permissionCheckedRef.current = true;
        
        // 데이터 로드
        await initializeComponent();
      }
    };
    
    checkPermissionAndLoad();
  }, [sessionLoading, user]); // eslint-disable-line react-hooks/exhaustive-deps
  
  const initializeComponent = async() => {
    try {
      await fetchDashboardData();
    } catch (err) {
      console.error('컴포넌트 초기화 실패:', err);
      setError(t('erp:finance.errors.initFailed'));
      setLoading(false);
    }
  };

  const fetchDashboardData = useCallback(async(options = {}) => {
    const silent = options.silent === true;
    try {
      if (!silent) {
        setLoading(true);
      }
      const result = await StandardizedApi.get(ERP_API.FINANCE_DASHBOARD);

      if (result == null) {
        console.error('🔒 대시보드 데이터 없음(세션/접근)');
        redirectToLoginPageOnce();
        return;
      }

      if (isApiEnvelopeFailure(result)) {
        setError(result.message);
        if (result.redirectToLogin) {
          console.error('🔒 세션 만료 - 로그인 화면으로 이동');
          navigate('/login', { replace: true });
          return;
        }
        return;
      }

      setDashboardData(result);
      console.log('✅ ERP 대시보드 데이터 로드 완료:', result);

      try {
        const envelope = await StandardizedApi.get(ERP_API.COMMON_CODES_FINANCIAL);
        const body = envelope?.data ?? envelope ?? {};
        setFinancialCategoryRows({
          income: body.incomeCategories || [],
          expense: body.expenseCategories || []
        });
      } catch (categoryErr) {
        console.warn('재무 공통코드 로드 생략:', categoryErr);
        setFinancialCategoryRows({ income: [], expense: [] });
      }
    } catch (err) {
      console.error('Dashboard fetch error:', err);

      if (err.response?.status === 401 || err.status === 401) {
        console.error('🔒 인증 오류 - 로그인 화면으로 이동');
        redirectToLoginPageOnce();
        return;
      }

      setError(t('erp:finance.errors.loadFailed'));
    } finally {
      if (!silent) {
        setLoading(false);
      }
    }
  }, [navigate]);

  const handleSilentDashboardRefresh = useCallback(async() => {
    await runSilentListRefresh(async() => {
      await fetchDashboardData({ silent: true });
    });
  }, [runSilentListRefresh, fetchDashboardData]);

  const renderIntegratedFinanceHeaderSlot = (actionsDisabled) => (
    <ContentHeader
      title={t('erp:finance.page.title')}
      subtitle={t('erp:finance.page.subtitle')}
      titleId={INTEGRATED_FINANCE_TITLE_ID}
      actions={(
        <div className="mg-dashboard-header-right mg-dashboard-header-right--content-header">
          <MGButton
            variant="danger"
            size="small"
            onClick={() => setShowQuickExpenseForm(true)}
            title={t('erp:finance.headerActions.quickExpense')}
            className={buildErpMgButtonClassName({
              variant: 'danger',
              size: 'sm',
              loading: false,
              className: 'mg-dashboard-icon-btn'
            })}
            loading={false}
            loadingText={ERP_MG_BUTTON_LOADING_TEXT}
            disabled={actionsDisabled}
          >
            {t('erp:finance.headerActions.quickExpense')}
          </MGButton>
          <MGButton
            variant="success"
            size="small"
            onClick={() => setShowTransactionForm(true)}
            title={t('erp:finance.headerActions.registerEntry')}
            className={buildErpMgButtonClassName({
              variant: 'success',
              size: 'sm',
              loading: false,
              className: 'mg-dashboard-icon-btn'
            })}
            loading={false}
            loadingText={ERP_MG_BUTTON_LOADING_TEXT}
            disabled={actionsDisabled}
          >
            {t('erp:finance.headerActions.registerEntry')}
          </MGButton>
          <MGButton
            variant="primary"
            size="small"
            onClick={() => {
              navigate('/erp/financial');
            }}
            title={t('erp:finance.headerActions.viewFinancialDetail')}
            className={buildErpMgButtonClassName({
              variant: 'primary',
              size: 'sm',
              loading: false,
              className: 'mg-dashboard-icon-btn'
            })}
            loading={false}
            loadingText={ERP_MG_BUTTON_LOADING_TEXT}
            disabled={actionsDisabled}
          >
            {t('erp:finance.headerActions.financialDetailShort')}
          </MGButton>
        </div>
      )}
    />
  );

  const renderIntegratedFinanceTabsSlot = (tabsDisabled) => (
    <div
      className={`mg-v2-ad-b0kla__pill-toggle integrated-finance-tabs${
        tabsDisabled ? ' integrated-finance-tabs--loading' : ''
      }`}
    >
      {INTEGRATED_FINANCE_TAB_ITEMS.map((tab) => (
        <MGButton
          key={tab.key}
          type="button"
          variant="outline"
          disabled={tabsDisabled}
          aria-disabled={tabsDisabled}
          onClick={
            tabsDisabled
              ? undefined
              : () => {
                  setActiveTab(tab.key);
                  const newSearchParams = new URLSearchParams(searchParams);
                  newSearchParams.set('tab', tab.key);
                  setSearchParams(newSearchParams);
                }
          }
          className={`${buildErpMgButtonClassName({ variant: 'outline', size: 'sm', loading: false })} mg-v2-ad-b0kla__pill ${activeTab === tab.key ? 'mg-v2-ad-b0kla__pill--active' : ''}`}
          loading={false}
          loadingText={ERP_MG_BUTTON_LOADING_TEXT}
          preventDoubleClick={false}
        >
          {tab.label}
        </MGButton>
      ))}
    </div>
  );

  if (error && !embedded) {
    return (
      <AdminCommonLayout title={t('erp:finance.page.title')}>
        <ContentArea ariaLabel={t('erp:finance.accessibility.contentBody')}>
          <ContentHeader
            title={t('erp:finance.page.title')}
            subtitle={t('erp:finance.page.subtitle')}
            titleId={INTEGRATED_FINANCE_TITLE_ID}
          />
          <section aria-labelledby={INTEGRATED_FINANCE_TITLE_ID} className="mg-dashboard-content">
            <div className="error-container">
              <SafeErrorDisplay error={error} variant="inline" prefix={t('erp:finance.display.errorPrefix')} />
            </div>
          </section>
        </ContentArea>
      </AdminCommonLayout>
    );
  }

  const renderStatementTabsBody = () => (
    <div
      className="integrated-finance-content"
      role="region"
      aria-labelledby={embedded ? undefined : INTEGRATED_FINANCE_TITLE_ID}
    >
      {loading ? (
        <div className="mg-v2-erp-dashboard-block" role="status" aria-live="polite" aria-busy="true">
          <UnifiedLoading type="inline" text={t('erp:finance.display.loadingData')} />
        </div>
      ) : error && embedded ? (
        <SafeErrorDisplay error={error} variant="inline" prefix={t('erp:finance.display.errorPrefix')} />
      ) : (
        <>
          {!embedded && (
            <div className="mg-w-full mg-mb-md">
              <ErpFilterToolbar
                ariaLabel={t('erp:finance.accessibility.toolbar')}
                secondaryRow={(
                  <div className="integrated-finance__toolbar-actions">
                    <MGButton
                      variant="secondary"
                      size="small"
                      className={buildErpMgButtonClassName({
                        variant: 'secondary',
                        size: 'sm',
                        loading: silentListRefreshing
                      })}
                      onClick={handleSilentDashboardRefresh}
                      loading={silentListRefreshing}
                      loadingText={ERP_MG_BUTTON_LOADING_TEXT}
                      aria-label={t('erp:finance.accessibility.refresh')}
                    >
                      {t('erp:finance.accessibility.refresh')}
                    </MGButton>
                  </div>
                )}
              />
            </div>
          )}
          {activeTab === 'overview' && !embedded && (
            <OverviewTab data={dashboardData} categoryRows={financialCategoryRows} />
          )}
          {activeTab === 'journal-entries' && <JournalEntriesTab />}
          {activeTab === 'ledgers' && <LedgersTab />}
          {activeTab === 'balance-sheet' && <BalanceSheetTab />}
          {activeTab === 'income-statement' && <IncomeStatementTab />}
          {activeTab === 'cash-flow' && <CashFlowStatementTab />}
          {activeTab === 'settlement' && <SettlementTab />}
          {activeTab === 'daily' && <DailyReportTab period={selectedPeriod} />}
          {activeTab === 'monthly' && <MonthlyReportTab period={selectedPeriod} />}
          {activeTab === 'yearly' && <YearlyReportTab period={selectedPeriod} />}
        </>
      )}
    </div>
  );

  if (embedded || hideChrome) {
    return (
      <div className="integrated-finance-embedded" data-testid="integrated-finance-embedded">
        {renderStatementTabsBody()}
      </div>
    );
  }

  return (
    <AdminCommonLayout title={t('erp:finance.page.title')}>
      <ContentArea ariaLabel={t('erp:finance.accessibility.contentBody')}>
        <ErpPageShell
          className="mg-dashboard-content"
          headerSlot={renderIntegratedFinanceHeaderSlot(loading)}
          tabsSlot={renderIntegratedFinanceTabsSlot(loading)}
          mainAriaLabel={t('erp:finance.accessibility.tabMain')}
        >
          {renderStatementTabsBody()}
        </ErpPageShell>
      </ContentArea>

      {/* 모달 컴포넌트들 */}
      {showTransactionForm && (
        <FinancialTransactionForm
          onClose={() => setShowTransactionForm(false)}
          onSuccess={() => {
            handleSilentDashboardRefresh();
            setShowTransactionForm(false);
          }}
        />
      )}

      {showQuickExpenseForm && (
        <QuickExpenseForm
          onClose={() => setShowQuickExpenseForm(false)}
          onSuccess={() => {
            handleSilentDashboardRefresh();
            setShowQuickExpenseForm(false);
          }}
        />
      )}
    </AdminCommonLayout>
  );
};

// 개요 탭 컴포넌트
const OverviewTab = ({ data, categoryRows }) => {
  const { t } = useTranslation(['erp']);
  const navigate = useNavigate();
  const incomeCategoryRows = categoryRows?.income || [];
  const expenseCategoryRows = categoryRows?.expense || [];

  if (!data) {
    return (
      <ErpEmptyState
        title={t('erp:finance.overview.emptyTitle')}
        description={t('erp:finance.overview.emptyDesc')}
      />
    );
  }

  const financialData = data.financialData || {};
  const totalIncome = financialData.totalIncome || 0;
  const totalExpense = financialData.totalExpense || 0;
  const netProfit = financialData.netProfit || 0;
  const incomeByCategory = financialData.incomeByCategory || {};
  const expenseByCategory = financialData.expenseByCategory || {};

  const getIncomeDescription = () => {
    const categories = Object.keys(incomeByCategory);
    if (categories.length === 0) return t('erp:finance.overview.incomeDescFallback');
    const labels = categories.map((code) => resolveCategoryCodeDisplayLabel(code, incomeCategoryRows));
    return [...new Set(labels)].join(', ');
  };

  const getExpenseDescription = () => {
    const categories = Object.keys(expenseByCategory);
    if (categories.length === 0) return t('erp:finance.overview.expenseDescFallback');
    const labels = categories.map((code) => resolveCategoryCodeDisplayLabel(code, expenseCategoryRows));
    return [...new Set(labels)].join(', ');
  };

  const budgetUsageRaw = data.erpStats?.budgetUsage;
  const budgetPctParsed = (() => {
    if (budgetUsageRaw == null || budgetUsageRaw === '') return 0;
    if (typeof budgetUsageRaw === 'number') return budgetUsageRaw;
    const s = String(budgetUsageRaw).replace(/%/g, '').trim();
    const n = Number.parseFloat(s);
    return Number.isFinite(n) ? n : 0;
  })();

  return (
    <div className="integrated-finance-overview">
      <DashboardSection
        title={t('erp:finance.overview.sectionFinancial')}
        icon={<BarChart3 size={24} />}
      >
        <div className="mg-dashboard-stats">
          <ErpKpiStatCard
            title={t('erp:finance.overview.kpiTotalItems')}
            value={data.erpStats?.totalItems || 0}
            formatType={ERP_NUMBER_FORMAT.COUNT}
            trend={{ direction: ERP_KPI_TREND_DIRECTION.NEUTRAL, label: t('erp:finance.overview.trendRegisteredItems') }}
          />
          <ErpKpiStatCard
            title={t('erp:finance.overview.kpiPendingApprovals')}
            value={data.erpStats?.pendingRequests || 0}
            formatType={ERP_NUMBER_FORMAT.COUNT}
            trend={{ direction: ERP_KPI_TREND_DIRECTION.DOWN, label: t('erp:finance.overview.trendAdminPending') }}
          />
          <ErpKpiStatCard
            title={t('erp:finance.overview.kpiTotalOrders')}
            value={data.erpStats?.totalOrders || 0}
            formatType={ERP_NUMBER_FORMAT.COUNT}
            trend={{ direction: ERP_KPI_TREND_DIRECTION.UP, label: t('erp:finance.overview.trendCompletedOrders') }}
          />
          <ErpKpiStatCard
            title={t('erp:finance.overview.kpiBudgetUsage')}
            value={budgetPctParsed}
            formatType={ERP_NUMBER_FORMAT.PERCENT}
            trend={{
              direction: ERP_KPI_TREND_DIRECTION.NEUTRAL,
              label: `${formatCurrency(data.erpStats?.budgetUsed || 0)} / ${formatCurrency(data.erpStats?.budgetTotal || 0)}`
            }}
          />
        </div>
      </DashboardSection>

      <DashboardSection
        title={t('erp:finance.overview.sectionMapping')}
        icon={<BarChart3 size={24} />}
      >
        <div className="mg-dashboard-stats">
          <ErpKpiStatCard
            title={t('erp:finance.overview.kpiMappingDepositIncome')}
            value={financialData.incomeByCategory?.CONSULTATION ?? financialData.incomeByCategory?.[t('erp:finance.overview.rowKeyIncomeConsult')] ?? 0}
            formatType={ERP_NUMBER_FORMAT.CURRENCY}
            variant={ERP_KPI_STAT_VARIANT.PRIMARY}
          />
          <ErpKpiStatCard
            title={t('erp:finance.overview.kpiMappingRefundExpense')}
            value={financialData.expenseByCategory?.CONSULTATION ?? financialData.expenseByCategory?.[t('erp:finance.overview.rowKeyExpenseOther')] ?? 0}
            formatType={ERP_NUMBER_FORMAT.CURRENCY}
            variant={ERP_KPI_STAT_VARIANT.WARNING}
          />
          <ErpKpiStatCard
            title={t('erp:finance.overview.kpiMappingTxTotal')}
            value={financialData.transactionCount || 0}
            formatType={ERP_NUMBER_FORMAT.COUNT}
          />
          <div className="mg-v2-ad-b0kla__card mg-v2-ad-b0kla__card-accent--blue integrated-finance-mapping-cta">
            <div className="mg-v2-ad-b0kla__chart-title integrated-finance-mapping-cta__title">
              {t('erp:finance.overview.mappingLiveTitle')}
            </div>
            <div className="mg-v2-ad-b0kla__chart-desc">
              {t('erp:finance.overview.mappingCtaSubtitle')}
            </div>
            <MGButton
              variant="outline"
              size="small"
              className={buildErpMgButtonClassName({
                variant: 'outline',
                size: 'sm',
                loading: false,
                className: 'mg-v2-mt-sm'
              })}
              loading={false}
              loadingText={ERP_MG_BUTTON_LOADING_TEXT}
              onClick={() => navigate('/admin/mapping-management')}
            >
              {t('erp:finance.overview.mappingCtaButton')}
            </MGButton>
          </div>
        </div>
      </DashboardSection>

      <DashboardSection
        title={t('erp:finance.overview.sectionSummary')}
        icon={<BarChart3 size={24} />}
      >
        <div className="mg-v2-erp-dashboard-kpi-grid mg-v2-erp-dashboard-kpi-grid--summary">
          <ErpKpiStatCard
            title={t('erp:finance.overview.labelIncome')}
            value={totalIncome}
            formatType={ERP_NUMBER_FORMAT.CURRENCY}
            variant={ERP_KPI_STAT_VARIANT.PRIMARY}
            trend={{ direction: ERP_KPI_TREND_DIRECTION.NEUTRAL, label: getIncomeDescription() }}
          />
          <ErpKpiStatCard
            title={t('erp:finance.overview.labelExpense')}
            value={totalExpense}
            formatType={ERP_NUMBER_FORMAT.CURRENCY}
            variant={ERP_KPI_STAT_VARIANT.WARNING}
            trend={{ direction: ERP_KPI_TREND_DIRECTION.NEUTRAL, label: getExpenseDescription() }}
          />
          <ErpKpiStatCard
            title={t('erp:finance.overview.labelNetProfit')}
            value={netProfit}
            formatType={ERP_NUMBER_FORMAT.CURRENCY}
            variant={netProfit >= 0 ? ERP_KPI_STAT_VARIANT.PRIMARY : ERP_KPI_STAT_VARIANT.WARNING}
            trend={{ direction: ERP_KPI_TREND_DIRECTION.NEUTRAL, label: t('erp:finance.overview.netProfitTrendHint') }}
          />
        </div>
      </DashboardSection>
    </div>
  );
};

// 대차대조표 탭: API 응답 구조 assets/liabilities/equity { total, items[] }, isBalanced, balanceCheck
const BalanceSheetTab = () => {
  const { t } = useTranslation(['erp']);
  const [balanceSheetData, setBalanceSheetData] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);
  const [asOfDate, setAsOfDate] = useState(() => formatLocalDateYmd(new Date()));

  const fetchBalanceSheet = async() => {
    setError(null);
    setLoading(true);
    try {
      const response = await StandardizedApi.get(ERP_API.FINANCIAL_STATEMENT_BALANCE, { asOfDate });
      // StandardizedApi(apiGet)는 { success, data } 래퍼 시 data만 반환함. 일관성 위해 둘 다 처리.
      const raw = (response && typeof response === 'object' && 'data' in response && response.data != null) ? response.data : response;
      setBalanceSheetData(raw && typeof raw === 'object' ? raw : null);
    } catch (err) {
      console.error('Balance sheet fetch error:', err);
      setError(err);
      notificationManager.show(t('erp:finance.notifications.balanceSheetLoadFailed'), 'error');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    fetchBalanceSheet();
  }, [asOfDate]);

  const hasData = balanceSheetData && (
    (balanceSheetData.assets?.total != null && Number(balanceSheetData.assets.total) !== 0) ||
    (balanceSheetData.liabilities?.total != null && Number(balanceSheetData.liabilities.total) !== 0) ||
    (balanceSheetData.equity?.total != null && Number(balanceSheetData.equity.total) !== 0)
  );
  const allZero = balanceSheetData && !hasData &&
    (balanceSheetData.assets?.total != null || balanceSheetData.liabilities?.total != null || balanceSheetData.equity?.total != null);
  const emptyState = !loading && !error && balanceSheetData == null;

  if (loading) {
    return (
      <div>
        <DashboardSection title={t('erp:finance.financialStatements.balanceSheet')} icon={<PieChart size={24} />}>
          <div className="mg-v2-mb-md">
            <label className="mg-v2-label">{t('erp:finance.financialStatements.asOfDate')}</label>
            <input type="date" value={asOfDate} onChange={(e) => setAsOfDate(e.target.value)} className="mg-v2-input" />
          </div>
          <div className="finance-statement-panel" role="status" aria-live="polite" aria-busy="true">
            <UnifiedLoading type="inline" text={t('erp:finance.display.loadingData')} />
          </div>
        </DashboardSection>
      </div>
    );
  }

  if (error) {
    return (
      <div>
        <DashboardSection title={t('erp:finance.financialStatements.balanceSheet')} icon={<PieChart size={24} />}>
          <div className="mg-v2-mb-md">
            <label className="mg-v2-label">{t('erp:finance.financialStatements.asOfDate')}</label>
            <input type="date" value={asOfDate} onChange={(e) => setAsOfDate(e.target.value)} className="mg-v2-input" />
          </div>
          <ErpEmptyState
            title={t('erp:finance.financialStatements.loadErrorTitle')}
            description={t('erp:finance.financialStatements.loadErrorDesc')}
            actionSlot={
              <MGButton
                variant="primary"
                onClick={fetchBalanceSheet}
                className={buildErpMgButtonClassName({
                  variant: 'primary',
                  size: 'md',
                  loading: false,
                  className: 'mg-v2-mt-md'
                })}
                loading={false}
                loadingText={ERP_MG_BUTTON_LOADING_TEXT}
              >
                {t('erp:finance.financialStatements.retry')}
              </MGButton>
            }
          />
        </DashboardSection>
      </div>
    );
  }

  if (emptyState) {
    return (
      <div>
        <DashboardSection title={t('erp:finance.financialStatements.balanceSheet')} icon={<PieChart size={24} />}>
          <div className="mg-v2-mb-md">
            <label className="mg-v2-label">{t('erp:finance.financialStatements.asOfDate')}</label>
            <input type="date" value={asOfDate} onChange={(e) => setAsOfDate(e.target.value)} className="mg-v2-input" />
          </div>
          <ErpEmptyState
            title={t('erp:finance.financialStatements.noDataTitle')}
            description={t('erp:finance.financialStatements.noDataDescAsOf')}
          />
        </DashboardSection>
      </div>
    );
  }

  const assetsTotal = balanceSheetData?.assets?.total ?? 0;
  const assetsItems = Array.isArray(balanceSheetData?.assets?.items) ? balanceSheetData.assets.items : [];
  const liabilitiesTotal = balanceSheetData?.liabilities?.total ?? 0;
  const liabilitiesItems = Array.isArray(balanceSheetData?.liabilities?.items) ? balanceSheetData.liabilities.items : [];
  const equityTotal = balanceSheetData?.equity?.total ?? 0;
  const equityItems = Array.isArray(balanceSheetData?.equity?.items) ? balanceSheetData.equity.items : [];
  const isBalanced = balanceSheetData?.isBalanced === true;
  const balanceCheck = balanceSheetData?.balanceCheck || {};

  return (
    <div>
      <DashboardSection title={t('erp:finance.financialStatements.balanceSheet')} icon={<PieChart size={24} />}>
        <div className="mg-v2-mb-md">
          <label className="mg-v2-label">{t('erp:finance.financialStatements.asOfDate')}</label>
          <input type="date" value={asOfDate} onChange={(e) => setAsOfDate(e.target.value)} className="mg-v2-input" />
        </div>
        <p className="mg-v2-caption integrated-finance-balance-sheet-hint integrated-finance-caption-box">
          {t('erp:IntegratedFinanceDashboard.t_8a427b76')} <strong>{t('erp:IntegratedFinanceDashboard.t_503ed7af')}</strong> {t('erp:IntegratedFinanceDashboard.t_04bb2cfc')}
        </p>
        {allZero && (
          <p className="mg-v2-caption integrated-finance-caption-box">
            {t('erp:IntegratedFinanceDashboard.t_c40d517e')}
          </p>
        )}
        <div className="balance-sheet-grid">
          <div className="mg-v2-ad-b0kla__card balance-sheet-card balance-sheet-card--assets mg-v2-ad-b0kla__card-accent">
            <h3 className="balance-sheet-card-title">
              <TrendingUp className="balance-sheet-card-icon" size={24} />
              {t('erp:IntegratedFinanceDashboard.t_40ce1366')}
            </h3>
            <div className="balance-sheet-section">
              <div className="balance-sheet-items">
                {assetsItems.length > 0 ? assetsItems.map((item, idx) => (
                  <div key={item.accountId ?? idx} className="balance-sheet-item">
                    <ErpSafeText value={item.accountName} fallback={t('erp:finance.fallback.accountName')} />
                    {': '}
                    <ErpSafeNumber value={item.balance ?? 0} formatType={ERP_NUMBER_FORMAT.CURRENCY} />
                  </div>
                )) : <div className="balance-sheet-item">{t('erp:IntegratedFinanceDashboard.t_9c3a3f30')}</div>}
              </div>
              <div className="balance-sheet-grand-total">
                자산 합계:{' '}
                <ErpSafeNumber value={assetsTotal} formatType={ERP_NUMBER_FORMAT.CURRENCY} />
              </div>
            </div>
          </div>
          <div className="mg-v2-ad-b0kla__card balance-sheet-card balance-sheet-card--liabilities mg-v2-ad-b0kla__card-accent--orange">
            <h3 className="balance-sheet-card-title">
              <TrendingDown className="balance-sheet-card-icon" size={24} />
              {t('erp:IntegratedFinanceDashboard.t_a8af129d')}
            </h3>
            <div className="balance-sheet-section">
              <div className="balance-sheet-items">
                {liabilitiesItems.length > 0 ? liabilitiesItems.map((item, idx) => (
                  <div key={item.accountId ?? idx} className="balance-sheet-item">
                    <ErpSafeText value={item.accountName} fallback={t('erp:finance.fallback.accountName')} />
                    {': '}
                    <ErpSafeNumber value={item.balance ?? 0} formatType={ERP_NUMBER_FORMAT.CURRENCY} />
                  </div>
                )) : <div className="balance-sheet-item">{t('erp:IntegratedFinanceDashboard.t_45becb25')}</div>}
              </div>
              <div className="balance-sheet-grand-total">
                부채 합계:{' '}
                <ErpSafeNumber value={liabilitiesTotal} formatType={ERP_NUMBER_FORMAT.CURRENCY} />
              </div>
            </div>
          </div>
          <div className="mg-v2-ad-b0kla__card balance-sheet-card balance-sheet-card--equity mg-v2-ad-b0kla__card-accent--blue">
            <h3 className="balance-sheet-card-title">
              <PieChart className="balance-sheet-card-icon" size={24} />
              {t('erp:IntegratedFinanceDashboard.t_72fc673e')}
            </h3>
            <div className="balance-sheet-section">
              <div className="balance-sheet-items">
                {equityItems.length > 0 ? equityItems.map((item, idx) => (
                  <div key={item.accountId ?? idx} className="balance-sheet-item">
                    <ErpSafeText value={item.accountName} fallback={t('erp:finance.fallback.accountName')} />
                    {': '}
                    <ErpSafeNumber value={item.balance ?? 0} formatType={ERP_NUMBER_FORMAT.CURRENCY} />
                  </div>
                )) : <div className="balance-sheet-item">{t('erp:IntegratedFinanceDashboard.t_fe30dfd1')}</div>}
              </div>
              <div className="balance-sheet-grand-total">
                자본 합계:{' '}
                <ErpSafeNumber value={equityTotal} formatType={ERP_NUMBER_FORMAT.CURRENCY} />
              </div>
            </div>
          </div>
        </div>
        <div className={`mg-v2-ad-b0kla__card balance-sheet-card balance-verification-card ${isBalanced ? 'mg-v2-ad-b0kla__card-accent' : 'mg-v2-ad-b0kla__card-accent--orange'}`}>
          <h4 className="balance-sheet-card-title">
            {isBalanced ? t('erp:finance.balanceSheetStatus.balanced') : t('erp:finance.balanceSheetStatus.unbalanced')}
          </h4>
          <div className="balance-sheet-items balance-verification-content">
            자산 총계:{' '}
            <strong>
              <ErpSafeNumber value={balanceCheck.assets ?? assetsTotal} formatType={ERP_NUMBER_FORMAT.CURRENCY} />
            </strong>
            {' '}
            = 부채 + 자본:{' '}
            <strong>
              <ErpSafeNumber
                value={balanceCheck.liabilitiesPlusEquity ?? (liabilitiesTotal + equityTotal)}
                formatType={ERP_NUMBER_FORMAT.CURRENCY}
              />
            </strong>
            {!isBalanced && balanceCheck.difference != null && (
              <div className="balance-sheet-total">
                차이:{' '}
                <ErpSafeNumber value={balanceCheck.difference} formatType={ERP_NUMBER_FORMAT.CURRENCY} />
              </div>
            )}
          </div>
        </div>
      </DashboardSection>
    </div>
  );
};

// 손익계산서 탭: API 응답 구조 revenue/expenses { total, items[] }, netIncome
const IncomeStatementTab = () => {
  const { t } = useTranslation(['erp']);
  const [incomeStatementData, setIncomeStatementData] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);
  const [startDate, setStartDate] = useState(() => {
    const date = new Date();
    date.setDate(1);
    return formatLocalDateYmd(date);
  });
  const [endDate, setEndDate] = useState(() => formatLocalDateYmd(new Date()));

  const fetchIncomeStatement = async() => {
    setError(null);
    setLoading(true);
    try {
      const response = await StandardizedApi.get(ERP_API.FINANCIAL_STATEMENT_INCOME, { startDate, endDate });
      // StandardizedApi(apiGet)는 { success, data } 래퍼 시 data만 반환함. 일관성 위해 둘 다 처리.
      const raw = (response && typeof response === 'object' && 'data' in response && response.data != null) ? response.data : response;
      setIncomeStatementData(raw && typeof raw === 'object' ? raw : null);
    } catch (err) {
      console.error('Income statement fetch error:', err);
      setError(err);
      notificationManager.show(t('erp:finance.notifications.incomeStatementLoadFailed'), 'error');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    fetchIncomeStatement();
  }, [startDate, endDate]);

  const hasData = incomeStatementData && (
    (incomeStatementData.revenue?.total != null && Number(incomeStatementData.revenue.total) !== 0) ||
    (incomeStatementData.expenses?.total != null && Number(incomeStatementData.expenses.total) !== 0) ||
    (incomeStatementData.netIncome != null && Number(incomeStatementData.netIncome) !== 0)
  );
  const allZero = incomeStatementData && !hasData &&
    (incomeStatementData.revenue?.total != null || incomeStatementData.expenses?.total != null || incomeStatementData.netIncome != null);
  const emptyState = !loading && !error && incomeStatementData == null;

  if (loading) {
    return (
      <div>
        <DashboardSection title={t('erp:finance.financialStatements.incomeStatement')} icon={<BarChart3 size={24} />}>
          <div className="mg-v2-mb-md">
            <div className="mg-v2-form-row">
              <div className="mg-v2-form-group">
                <label className="mg-v2-label">{t('erp:finance.financialStatements.startDate')}</label>
                <input type="date" value={startDate} onChange={(e) => setStartDate(e.target.value)} className="mg-v2-input" />
              </div>
              <div className="mg-v2-form-group">
                <label className="mg-v2-label">{t('erp:finance.financialStatements.endDate')}</label>
                <input type="date" value={endDate} onChange={(e) => setEndDate(e.target.value)} className="mg-v2-input" />
              </div>
            </div>
          </div>
          <div className="finance-statement-panel" role="status" aria-live="polite" aria-busy="true">
            <UnifiedLoading type="inline" text={t('erp:finance.display.loadingData')} />
          </div>
        </DashboardSection>
      </div>
    );
  }

  if (error) {
    return (
      <div>
        <DashboardSection title={t('erp:finance.financialStatements.incomeStatement')} icon={<BarChart3 size={24} />}>
          <div className="mg-v2-mb-md">
            <div className="mg-v2-form-row">
              <div className="mg-v2-form-group">
                <label className="mg-v2-label">{t('erp:finance.financialStatements.startDate')}</label>
                <input type="date" value={startDate} onChange={(e) => setStartDate(e.target.value)} className="mg-v2-input" />
              </div>
              <div className="mg-v2-form-group">
                <label className="mg-v2-label">{t('erp:finance.financialStatements.endDate')}</label>
                <input type="date" value={endDate} onChange={(e) => setEndDate(e.target.value)} className="mg-v2-input" />
              </div>
            </div>
          </div>
          <ErpEmptyState
            title={t('erp:finance.financialStatements.loadErrorTitle')}
            description={t('erp:finance.financialStatements.loadErrorDesc')}
            actionSlot={
              <MGButton
                variant="primary"
                onClick={fetchIncomeStatement}
                className={buildErpMgButtonClassName({
                  variant: 'primary',
                  size: 'md',
                  loading: false,
                  className: 'mg-v2-mt-md'
                })}
                loading={false}
                loadingText={ERP_MG_BUTTON_LOADING_TEXT}
              >
                {t('erp:finance.financialStatements.retry')}
              </MGButton>
            }
          />
        </DashboardSection>
      </div>
    );
  }

  if (emptyState) {
    return (
      <div>
        <DashboardSection title={t('erp:finance.financialStatements.incomeStatement')} icon={<BarChart3 size={24} />}>
          <div className="mg-v2-mb-md">
            <div className="mg-v2-form-row">
              <div className="mg-v2-form-group">
                <label className="mg-v2-label">{t('erp:finance.financialStatements.startDate')}</label>
                <input type="date" value={startDate} onChange={(e) => setStartDate(e.target.value)} className="mg-v2-input" />
              </div>
              <div className="mg-v2-form-group">
                <label className="mg-v2-label">{t('erp:finance.financialStatements.endDate')}</label>
                <input type="date" value={endDate} onChange={(e) => setEndDate(e.target.value)} className="mg-v2-input" />
              </div>
            </div>
          </div>
          <ErpEmptyState
            title={t('erp:finance.financialStatements.noDataTitle')}
            description={t('erp:finance.financialStatements.noDataDescPeriod')}
          />
        </DashboardSection>
      </div>
    );
  }

  const revenueTotal = incomeStatementData?.revenue?.total ?? 0;
  const revenueItems = Array.isArray(incomeStatementData?.revenue?.items) ? incomeStatementData.revenue.items : [];
  const expensesTotal = incomeStatementData?.expenses?.total ?? 0;
  const expensesItems = Array.isArray(incomeStatementData?.expenses?.items) ? incomeStatementData.expenses.items : [];
  const netIncome = incomeStatementData?.netIncome ?? 0;

  return (
    <div>
      <DashboardSection title={t('erp:finance.financialStatements.incomeStatement')} icon={<BarChart3 size={24} />}>
        <p className="mg-v2-caption integrated-finance-caption--lead">
          {t('erp:IntegratedFinanceDashboard.t_cb2bd6d4')}
        </p>
        <div className="mg-v2-mb-md">
          <div className="mg-v2-form-row">
            <div className="mg-v2-form-group">
              <label className="mg-v2-label">{t('erp:finance.financialStatements.startDate')}</label>
              <input type="date" value={startDate} onChange={(e) => setStartDate(e.target.value)} className="mg-v2-input" />
            </div>
            <div className="mg-v2-form-group">
              <label className="mg-v2-label">{t('erp:finance.financialStatements.endDate')}</label>
              <input type="date" value={endDate} onChange={(e) => setEndDate(e.target.value)} className="mg-v2-input" />
            </div>
          </div>
        </div>
        {allZero && (
          <p className="mg-v2-caption integrated-finance-caption-box">
            {t('erp:IntegratedFinanceDashboard.t_0406ca93')}
          </p>
        )}
        <div className="income-statement-grid">
          <div className="mg-v2-ad-b0kla__card income-statement-card income-statement-card--revenue mg-v2-ad-b0kla__card-accent">
            <h3 className="income-statement-card-title">
              <TrendingUp className="income-statement-card-icon" size={24} />
              {t('erp:IntegratedFinanceDashboard.t_bd6b144b')}
            </h3>
            <div className="income-statement-items">
              {revenueItems.length > 0 ? revenueItems.map((item, idx) => (
                <div key={item.accountId ?? idx} className="income-statement-item">
                  <span>
                    <ErpSafeText value={item.accountName} fallback={t('erp:finance.fallback.accountName')} />
                    :
                  </span>
                  <span className="income-statement-item-value">
                    <ErpSafeNumber value={item.amount ?? 0} formatType={ERP_NUMBER_FORMAT.CURRENCY} />
                  </span>
                </div>
              )) : <div className="income-statement-item">{t('erp:IntegratedFinanceDashboard.t_e14564e5')}</div>}
              <div className="income-statement-total">
                <div className="income-statement-total-row">
                  <span>{t('erp:IntegratedFinanceDashboard.t_f9662494')}</span>
                  <span>
                    <ErpSafeNumber value={revenueTotal} formatType={ERP_NUMBER_FORMAT.CURRENCY} />
                  </span>
                </div>
              </div>
            </div>
          </div>
          <div className="mg-v2-ad-b0kla__card income-statement-card income-statement-card--expenses mg-v2-ad-b0kla__card-accent--orange">
            <h3 className="income-statement-card-title">
              <TrendingDown className="income-statement-card-icon" size={24} />
              {t('erp:IntegratedFinanceDashboard.t_5b4db159')}
            </h3>
            <div className="income-statement-items">
              {expensesItems.length > 0 ? expensesItems.map((item, idx) => (
                <div key={item.accountId ?? idx} className="income-statement-item">
                  <span>
                    <ErpSafeText value={item.accountName} fallback={t('erp:finance.fallback.accountName')} />
                    :
                  </span>
                  <span className="income-statement-item-value">
                    <ErpSafeNumber value={item.amount ?? 0} formatType={ERP_NUMBER_FORMAT.CURRENCY} />
                  </span>
                </div>
              )) : <div className="income-statement-item">{t('erp:IntegratedFinanceDashboard.t_c0c508ea')}</div>}
              <div className="income-statement-total">
                <div className="income-statement-total-row">
                  <span>{t('erp:IntegratedFinanceDashboard.t_4b54fb40')}</span>
                  <span>
                    <ErpSafeNumber value={expensesTotal} formatType={ERP_NUMBER_FORMAT.CURRENCY} />
                  </span>
                </div>
              </div>
            </div>
          </div>
        </div>
        <div className="net-income-card">
          <div className="net-income-decoration-1" />
          <div className="net-income-decoration-2" />
          <h3 className="net-income-title">
            <DollarSign className="net-income-icon" size={32} />
            {t('erp:IntegratedFinanceDashboard.t_6e15ff0a')}
          </h3>
          <div className="net-income-value">
            <ErpSafeNumber value={netIncome} formatType={ERP_NUMBER_FORMAT.CURRENCY} />
          </div>
          <div className="net-income-subtitle">{t('erp:IntegratedFinanceDashboard.t_a6c6e6a6')}</div>
        </div>
      </DashboardSection>
    </div>
  );
};

// 현금흐름표 탭 컴포넌트
const CashFlowStatementTab = () => {
  const { t } = useTranslation(['erp']);
  const [cashFlowData, setCashFlowData] = useState(null);
  const [loading, setLoading] = useState(true);
  const [startDate, setStartDate] = useState(() => {
    const date = new Date();
    date.setDate(1); // 이번 달 1일
    return formatLocalDateYmd(date);
  });
  const [endDate, setEndDate] = useState(() => formatLocalDateYmd(new Date()));

  useEffect(() => {
    fetchCashFlowStatement();
  }, [startDate, endDate]);

  const fetchCashFlowStatement = async() => {
    setLoading(true);
    try {
      const response = await StandardizedApi.get(ERP_API.FINANCIAL_STATEMENT_CASHFLOW, {
        startDate,
        endDate
      });
      // StandardizedApi(apiGet)는 { success, data } 래퍼 시 data만 반환함. 일관성 위해 둘 다 처리.
      const raw = (response && typeof response === 'object' && 'data' in response && response.data != null)
        ? response.data
        : response;
      const d = raw && typeof raw === 'object' ? raw : {};
      const operatingCash = d.operatingActivities?.cashFlow ?? 0;
      const investingCash = d.investingActivities?.cashFlow ?? 0;
      const financingCash = d.financingActivities?.cashFlow ?? 0;
      const netCash = d.netCashIncrease ?? 0;
      const toNum = (v) => (v == null ? 0 : Number(v));
      const mapped = {
        operating: {
          netIncome: toNum(d.operating?.netIncome),
          nonCashAdjustments: toNum(d.operating?.nonCashAdjustments),
          workingCapitalChange: toNum(d.operating?.workingCapitalChange),
          total: toNum(operatingCash)
        },
        investing: {
          assetPurchases: toNum(d.investing?.assetPurchases),
          assetSales: toNum(d.investing?.assetSales),
          investmentIncome: toNum(d.investing?.investmentIncome),
          total: toNum(investingCash)
        },
        financing: {
          borrowingIncrease: toNum(d.financing?.borrowingIncrease),
          borrowingRepayment: toNum(d.financing?.borrowingRepayment),
          capitalIncrease: toNum(d.financing?.capitalIncrease),
          dividendPayment: toNum(d.financing?.dividendPayment),
          total: toNum(financingCash)
        },
        netCashIncrease: toNum(netCash)
      };
      setCashFlowData(mapped);
    } catch (err) {
      console.error('Cash flow statement fetch error:', err);
      notificationManager.show(t('erp:finance.notifications.cashFlowLoadFailed'), 'error');
      setCashFlowData(null);
    } finally {
      setLoading(false);
    }
  };

  if (loading) {
    return (
      <div className="mg-v2-erp-dashboard-block" role="status" aria-live="polite" aria-busy="true">
        <UnifiedLoading type="inline" text={t('erp:finance.loading.cashFlow')} />
      </div>
    );
  }

  return (
    <div>
      <DashboardSection
        title={t('erp:finance.cashFlowSection.dashboardTitle')}
        icon={<TrendingUp size={24} />}
      >
      <div className="mg-v2-mb-md">
        <div className="mg-v2-form-row">
          <div className="mg-v2-form-group">
            <label className="mg-v2-label">{t('erp:finance.financialStatements.startDate')}</label>
            <input
              type="date"
              value={startDate}
              onChange={(e) => setStartDate(e.target.value)}
              className="mg-v2-input"
            />
          </div>
          <div className="mg-v2-form-group">
            <label className="mg-v2-label">{t('erp:finance.financialStatements.endDate')}</label>
            <input
              type="date"
              value={endDate}
              onChange={(e) => setEndDate(e.target.value)}
              className="mg-v2-input"
            />
          </div>
        </div>
      </div>
      
      <div className="cash-flow-grid">
        {/* 영업 활동 현금흐름 */}
        <div className="balance-sheet-card balance-sheet-card--assets">
          <h3 className="balance-sheet-card-title">
            <TrendingUp className="balance-sheet-card-icon" size={24} />
            {t('erp:IntegratedFinanceDashboard.t_f15f51e1')}
          </h3>
          <div className="balance-sheet-items">
            <div className="balance-sheet-item">
              당기순이익: {formatCurrency(cashFlowData?.operating?.netIncome || 0)}
            </div>
            <div className="balance-sheet-item">
              비현금성 항목 조정: {formatCurrency(cashFlowData?.operating?.nonCashAdjustments || 0)}
            </div>
            <div className="balance-sheet-item">
              운전자본 변동: {formatCurrency(cashFlowData?.operating?.workingCapitalChange || 0)}
            </div>
            <div className="balance-sheet-total">
              영업 활동 현금흐름 합계: {formatCurrency(cashFlowData?.operating?.total || 0)}
            </div>
          </div>
        </div>

        {/* 투자 활동 현금흐름 */}
        <div className="balance-sheet-card balance-sheet-card--liabilities">
          <h3 className="balance-sheet-card-title">
            <TrendingDown className="balance-sheet-card-icon" size={24} />
            {t('erp:IntegratedFinanceDashboard.t_15d96a9f')}
          </h3>
          <div className="balance-sheet-items">
            <div className="balance-sheet-item">
              자산 매입: {formatCurrency(cashFlowData?.investing?.assetPurchases || 0)}
            </div>
            <div className="balance-sheet-item">
              자산 매각: {formatCurrency(cashFlowData?.investing?.assetSales || 0)}
            </div>
            <div className="balance-sheet-item">
              투자 수익: {formatCurrency(cashFlowData?.investing?.investmentIncome || 0)}
            </div>
            <div className="balance-sheet-total">
              투자 활동 현금흐름 합계: {formatCurrency(cashFlowData?.investing?.total || 0)}
            </div>
          </div>
        </div>

        {/* 재무 활동 현금흐름 */}
        <div className="balance-sheet-card balance-sheet-card--equity">
          <h3 className="balance-sheet-card-title">
            <PieChart className="balance-sheet-card-icon" size={24} />
            {t('erp:IntegratedFinanceDashboard.t_f7463dea')}
          </h3>
          <div className="balance-sheet-items">
            <div className="balance-sheet-item">
              차입금 증가: {formatCurrency(cashFlowData?.financing?.borrowingIncrease || 0)}
            </div>
            <div className="balance-sheet-item">
              차입금 상환: {formatCurrency(cashFlowData?.financing?.borrowingRepayment || 0)}
            </div>
            <div className="balance-sheet-item">
              자본금 증가: {formatCurrency(cashFlowData?.financing?.capitalIncrease || 0)}
            </div>
            <div className="balance-sheet-item">
              배당금 지급: {formatCurrency(cashFlowData?.financing?.dividendPayment || 0)}
            </div>
            <div className="balance-sheet-total">
              재무 활동 현금흐름 합계: {formatCurrency(cashFlowData?.financing?.total || 0)}
            </div>
          </div>
        </div>
      </div>

      {/* 현금 및 현금성 자산 증가 */}
      <div className="net-income-card">
        <div className="net-income-decoration-1" />
        <div className="net-income-decoration-2" />
        <h3 className="net-income-title">
          <DollarSign className="net-income-icon" size={32} />
          {t('erp:IntegratedFinanceDashboard.t_9022e388')}
        </h3>
        <div className="net-income-value">
          {formatCurrency(cashFlowData?.netCashIncrease || 0)}
        </div>
        <div className="net-income-subtitle">
          {t('erp:IntegratedFinanceDashboard.t_42e91619')}
        </div>
      </div>
      </DashboardSection>
    </div>
  );
};

// 일간 리포트 탭 컴포넌트
const DailyReportTab = ({ period }) => {
  const { t } = useTranslation(['erp']);
  const [reportData, setReportData] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);

  useEffect(() => {
    fetchDailyReport();
  }, []);

  const fetchDailyReport = async() => {
    try {
      setLoading(true);
      const result = await StandardizedApi.get(ERP_API.FINANCE_DAILY_REPORT);
      if (isApiEnvelopeFailure(result)) {
        setError(result.message);
      } else {
        setReportData(result);
      }
    } catch (err) {
      setError(t('erp:finance.errors.dailyReportFetch'));
      console.error('Daily report fetch error:', err);
    } finally {
      setLoading(false);
    }
  };

  if (loading) {
    return (
      <div className="mg-v2-erp-dashboard-block" role="status" aria-live="polite" aria-busy="true">
        <UnifiedLoading type="inline" text={t('erp:finance.loading.dailyReport')} />
      </div>
    );
  }

  if (error) {
    return (
      <ErpEmptyState
        title={t('erp:finance.report.emptyTitle')}
        actionSlot={<SafeErrorDisplay error={error} variant="inline" />}
      />
    );
  }

  return (
    <div>
      <DashboardSection
        title={t('erp:finance.report.dailySectionTitle')}
        icon={<Calendar size={24} />}
      >
      
      <div className="finance-kpi-grid">
        {/* 일간 수입 */}
        <div className="balance-sheet-card balance-sheet-card--assets">
          <h3 className="balance-sheet-card-title">
            <TrendingUp className="balance-sheet-card-icon" size={24} />
            {t('erp:IntegratedFinanceDashboard.t_c287a129')}
          </h3>
          <div className="balance-sheet-items">
            <div className="balance-sheet-item">상담료: {formatCurrency(reportData?.dailyIncome?.consultationFees || 0)}</div>
            <div className="balance-sheet-item">기타수입: {formatCurrency(reportData?.dailyIncome?.otherIncome || 0)}</div>
          </div>
          <div className="balance-sheet-grand-total">
            총 수입: {formatCurrency(reportData?.dailyIncome?.total || 0)}
          </div>
        </div>

        {/* 일간 지출 */}
        <div className="balance-sheet-card balance-sheet-card--liabilities">
          <h3 className="balance-sheet-card-title">
            <TrendingDown className="balance-sheet-card-icon" size={24} />
            {t('erp:IntegratedFinanceDashboard.t_3f4ef7e7')}
          </h3>
          <div className="balance-sheet-items">
            <div className="balance-sheet-item">급여: {formatCurrency(reportData?.dailyExpenses?.salary || 0)}</div>
            <div className="balance-sheet-item">사무용품: {formatCurrency(reportData?.dailyExpenses?.officeSupplies || 0)}</div>
            <div className="balance-sheet-item">관리비: {formatCurrency(reportData?.dailyExpenses?.utilities || 0)}</div>
            <div className="balance-sheet-item">기타지출: {formatCurrency(reportData?.dailyExpenses?.otherExpenses || 0)}</div>
          </div>
          <div className="balance-sheet-grand-total">
            총 지출: {formatCurrency(reportData?.dailyExpenses?.total || 0)}
          </div>
        </div>

        {/* 일간 순이익 */}
        <div className="balance-sheet-card balance-sheet-card--equity">
          <h3 className="balance-sheet-card-title">
            <DollarSign className="balance-sheet-card-icon" size={24} />
            {t('erp:IntegratedFinanceDashboard.t_ca59323b')}
          </h3>
          <div className="net-income-value">
            {formatCurrency(reportData?.dailyNetIncome || 0)}
          </div>
          <div className="net-income-subtitle">
            {t('erp:IntegratedFinanceDashboard.t_e6facbd1')}
          </div>
        </div>
      </div>

      {/* 거래 건수 */}
      <div className="finance-transactions-section">
        <h3 className="finance-transactions-title">
          <BarChart3 size={24} className="finance-icon-inline" />
          {t('erp:IntegratedFinanceDashboard.t_9722153a')}
        </h3>
        <div className="finance-transactions-grid">
          <div className="mg-v2-ad-b0kla__card finance-transaction-card">
            <div className="finance-transaction-value">
              {reportData?.transactionCount?.consultations || 0}
            </div>
            <div className="finance-transaction-label">{t('erp:IntegratedFinanceDashboard.t_b193260c')}</div>
          </div>
          <div className="mg-v2-ad-b0kla__card finance-transaction-card">
            <div className="finance-transaction-value">
              {reportData?.transactionCount?.purchases || 0}
            </div>
            <div className="finance-transaction-label">{t('erp:IntegratedFinanceDashboard.t_7ca6d58c')}</div>
          </div>
          <div className="mg-v2-ad-b0kla__card finance-transaction-card">
            <div className="finance-transaction-value">
              {reportData?.transactionCount?.payments || 0}
            </div>
            <div className="finance-transaction-label">{t('erp:IntegratedFinanceDashboard.t_4605883a')}</div>
          </div>
        </div>
      </div>
      </DashboardSection>
    </div>
  );
};

// 월간 리포트 탭 컴포넌트
const MonthlyReportTab = ({ period }) => {
  const { t } = useTranslation(['erp']);
  const [reportData, setReportData] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);
  const [currentMonth, setCurrentMonth] = useState(() => {
    const now = new Date();
    return { year: now.getFullYear(), month: now.getMonth() + 1 };
  });

  useEffect(() => {
    fetchMonthlyReport();
  }, [currentMonth]);

  const fetchMonthlyReport = async() => {
    try {
      setLoading(true);
      const result = await StandardizedApi.get(ERP_API.FINANCE_MONTHLY_REPORT, {
        year: currentMonth.year,
        month: currentMonth.month
      });
      if (isApiEnvelopeFailure(result)) {
        setError(result.message);
      } else {
        setReportData(result);
      }
    } catch (err) {
      setError(t('erp:finance.errors.monthlyReportFetch'));
      console.error('Monthly report fetch error:', err);
    } finally {
      setLoading(false);
    }
  };

  const handlePreviousMonth = () => {
    setCurrentMonth(prev => {
      let newMonth = prev.month - 1;
      let newYear = prev.year;
      if (newMonth < 1) {
        newMonth = 12;
        newYear -= 1;
      }
      return { year: newYear, month: newMonth };
    });
  };

  const handleNextMonth = () => {
    setCurrentMonth(prev => {
      let newMonth = prev.month + 1;
      let newYear = prev.year;
      if (newMonth > 12) {
        newMonth = 1;
        newYear += 1;
      }
      return { year: newYear, month: newMonth };
    });
  };

  const formatMonthYear = (year, month) => {
    return `${year}${t('erp:finance.report.yearSuffix')} ${month}${t('erp:finance.report.monthSuffix')}`;
  };

  if (loading) {
    return (
      <div className="mg-v2-erp-dashboard-block" role="status" aria-live="polite" aria-busy="true">
        <UnifiedLoading type="inline" text={t('erp:finance.loading.monthlyReport')} />
      </div>
    );
  }

  if (error) {
    return (
      <ErpEmptyState
        title={t('erp:finance.report.emptyTitle')}
        actionSlot={<SafeErrorDisplay error={error} variant="inline" />}
      />
    );
  }

  return (
    <div>
      <DashboardSection
        title={
          <div className="integrated-finance-report-title-row">
            <MGButton
              variant="outline"
              size="small"
              className={buildErpMgButtonClassName({ variant: 'outline', size: 'sm', loading: false })}
              loading={false}
              loadingText={ERP_MG_BUTTON_LOADING_TEXT}
              onClick={handlePreviousMonth}
              title={t('erp:finance.report.tooltipPrevMonth')}
            >
              {t('erp:finance.report.btnPrev')}
            </MGButton>
            <span>
              {t('erp:finance.report.monthlyHeading')}
              {formatMonthYear(currentMonth.year, currentMonth.month)}
            </span>
            <MGButton
              variant="outline"
              size="small"
              className={buildErpMgButtonClassName({ variant: 'outline', size: 'sm', loading: false })}
              loading={false}
              loadingText={ERP_MG_BUTTON_LOADING_TEXT}
              onClick={handleNextMonth}
              title={t('erp:finance.report.tooltipNextMonth')}
            >
              {t('erp:finance.report.btnNext')}
            </MGButton>
          </div>
        }
        icon={<BarChart3 size={24} />}
      >
      
      <div className="finance-kpi-grid">
        {/* 월간 수입 */}
        <div className="balance-sheet-card balance-sheet-card--assets">
          <h3 className="balance-sheet-card-title">
            <TrendingUp className="balance-sheet-card-icon" size={24} />
            {t('erp:IntegratedFinanceDashboard.t_daac83af')}
          </h3>
          <div className="balance-sheet-items">
            <div className="balance-sheet-item">상담수익: {formatCurrency(reportData?.monthlyIncome?.consultationRevenue || 0)}</div>
            <div className="balance-sheet-item">기타수익: {formatCurrency(reportData?.monthlyIncome?.otherRevenue || 0)}</div>
          </div>
          <div className="balance-sheet-grand-total">
            총 수입: {formatCurrency(reportData?.monthlyIncome?.total || 0)}
          </div>
        </div>

        {/* 월간 지출 */}
        <div className="balance-sheet-card balance-sheet-card--liabilities">
          <h3 className="balance-sheet-card-title">
            <TrendingDown className="balance-sheet-card-icon" size={24} />
            {t('erp:IntegratedFinanceDashboard.t_c50691bb')}
          </h3>
          <div className="balance-sheet-items">
            <div className="balance-sheet-item">급여지출: {formatCurrency(reportData?.monthlyExpenses?.salaryExpense || 0)}</div>
            <div className="balance-sheet-item">임대료: {formatCurrency(reportData?.monthlyExpenses?.rentExpense || 0)}</div>
            <div className="balance-sheet-item">관리비: {formatCurrency(reportData?.monthlyExpenses?.utilityExpense || 0)}</div>
            <div className="balance-sheet-item">사무용품비: {formatCurrency(reportData?.monthlyExpenses?.officeExpense || 0)}</div>
            <div className="balance-sheet-item">세금: {formatCurrency(reportData?.monthlyExpenses?.taxExpense || 0)}</div>
            <div className="balance-sheet-item">구매비용: {formatCurrency(reportData?.monthlyExpenses?.purchaseExpense || 0)}</div>
          </div>
          <div className="balance-sheet-grand-total">
            총 지출: {formatCurrency(reportData?.monthlyExpenses?.total || 0)}
          </div>
        </div>

        {/* 월간 순이익 */}
        <div className="balance-sheet-card balance-sheet-card--equity">
          <h3 className="balance-sheet-card-title">
            <DollarSign className="balance-sheet-card-icon" size={24} />
            {t('erp:IntegratedFinanceDashboard.t_7a481b77')}
          </h3>
          <div className="net-income-value">
            {formatCurrency(reportData?.monthlyNetIncome || 0)}
          </div>
          <div className="net-income-subtitle">
            {t('erp:IntegratedFinanceDashboard.t_e6facbd1')}
          </div>
        </div>
      </div>

      {/* 월간 거래 건수 */}
      <div className="finance-transactions-section">
        <h3 className="finance-transactions-title">
          <BarChart3 size={24} className="finance-icon-inline" />
          {t('erp:IntegratedFinanceDashboard.t_ec580a00')}
        </h3>
        <div className="finance-transactions-grid">
          <div className="mg-v2-ad-b0kla__card finance-transaction-card">
            <div className="finance-transaction-value">
              {reportData?.transactionCount?.consultations || 0}
            </div>
            <div className="finance-transaction-label">{t('erp:IntegratedFinanceDashboard.t_b193260c')}</div>
          </div>
          <div className="mg-v2-ad-b0kla__card finance-transaction-card">
            <div className="finance-transaction-value">
              {reportData?.transactionCount?.purchases || 0}
            </div>
            <div className="finance-transaction-label">{t('erp:IntegratedFinanceDashboard.t_7ca6d58c')}</div>
          </div>
          <div className="mg-v2-ad-b0kla__card finance-transaction-card">
            <div className="finance-transaction-value">
              {reportData?.transactionCount?.payments || 0}
            </div>
            <div className="finance-transaction-label">{t('erp:IntegratedFinanceDashboard.t_4605883a')}</div>
          </div>
        </div>
      </div>
      </DashboardSection>
    </div>
  );
};

// 년간 리포트 탭 컴포넌트
const YearlyReportTab = ({ period }) => {
  const { t } = useTranslation(['erp']);
  const [reportData, setReportData] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState(null);
  const [currentYear, setCurrentYear] = useState(() => {
    return new Date().getFullYear();
  });

  useEffect(() => {
    fetchYearlyReport();
  }, [currentYear]);

  const fetchYearlyReport = async() => {
    try {
      setLoading(true);
      const result = await StandardizedApi.get(ERP_API.FINANCE_YEARLY_REPORT, { year: currentYear });
      if (isApiEnvelopeFailure(result)) {
        setError(result.message);
      } else {
        setReportData(result);
      }
    } catch (err) {
      setError(t('erp:finance.errors.yearlyReportFetch'));
      console.error('Yearly report fetch error:', err);
    } finally {
      setLoading(false);
    }
  };

  const handlePreviousYear = () => {
    setCurrentYear(prev => prev - 1);
  };

  const handleNextYear = () => {
    setCurrentYear(prev => prev + 1);
  };

  if (loading) {
    return (
      <div className="mg-v2-erp-dashboard-block" role="status" aria-live="polite" aria-busy="true">
        <UnifiedLoading type="inline" text={t('erp:finance.loading.yearlyReport')} />
      </div>
    );
  }

  if (error) {
    return (
      <ErpEmptyState
        title={t('erp:finance.report.emptyTitle')}
        actionSlot={<SafeErrorDisplay error={error} variant="inline" />}
      />
    );
  }

  return (
    <div>
      <DashboardSection
        title={
          <div className="integrated-finance-report-title-row">
            <MGButton
              variant="outline"
              size="small"
              className={buildErpMgButtonClassName({ variant: 'outline', size: 'sm', loading: false })}
              loading={false}
              loadingText={ERP_MG_BUTTON_LOADING_TEXT}
              onClick={handlePreviousYear}
              title={t('erp:finance.report.tooltipPrevYear')}
            >
              {t('erp:finance.report.btnPrev')}
            </MGButton>
            <span>
              {t('erp:finance.report.yearlyHeading')}
              {currentYear}
              {t('erp:finance.report.yearSuffix')}
            </span>
            <MGButton
              variant="outline"
              size="small"
              className={buildErpMgButtonClassName({ variant: 'outline', size: 'sm', loading: false })}
              loading={false}
              loadingText={ERP_MG_BUTTON_LOADING_TEXT}
              onClick={handleNextYear}
              title={t('erp:finance.report.tooltipNextYear')}
            >
              {t('erp:finance.report.btnNext')}
            </MGButton>
          </div>
        }
        icon={<TrendingUp size={24} />}
      >
      
      <div className="finance-kpi-grid">
        {/* 년간 수입 */}
        <div className="balance-sheet-card balance-sheet-card--assets">
          <h3 className="balance-sheet-card-title">
            <TrendingUp className="balance-sheet-card-icon" size={24} />
            {t('erp:IntegratedFinanceDashboard.t_6ab822db')}
          </h3>
          <div className="balance-sheet-items">
            <div className="balance-sheet-item">상담수익: {formatCurrency(reportData?.yearlyIncome?.consultationRevenue || 0)}</div>
            <div className="balance-sheet-item">기타수익: {formatCurrency(reportData?.yearlyIncome?.otherRevenue || 0)}</div>
          </div>
          <div className="balance-sheet-grand-total">
            총 수입: {formatCurrency(reportData?.yearlyIncome?.total || 0)}
          </div>
        </div>

        {/* 년간 지출 */}
        <div className="balance-sheet-card balance-sheet-card--liabilities">
          <h3 className="balance-sheet-card-title">
            <TrendingDown className="balance-sheet-card-icon" size={24} />
            {t('erp:IntegratedFinanceDashboard.t_cca4fed4')}
          </h3>
          <div className="balance-sheet-items">
            <div className="balance-sheet-item">급여지출: {formatCurrency(reportData?.yearlyExpenses?.salaryExpense || 0)}</div>
            <div className="balance-sheet-item">임대료: {formatCurrency(reportData?.yearlyExpenses?.rentExpense || 0)}</div>
            <div className="balance-sheet-item">관리비: {formatCurrency(reportData?.yearlyExpenses?.utilityExpense || 0)}</div>
            <div className="balance-sheet-item">사무용품비: {formatCurrency(reportData?.yearlyExpenses?.officeExpense || 0)}</div>
            <div className="balance-sheet-item">세금: {formatCurrency(reportData?.yearlyExpenses?.taxExpense || 0)}</div>
            <div className="balance-sheet-item">구매비용: {formatCurrency(reportData?.yearlyExpenses?.purchaseExpense || 0)}</div>
            <div className="balance-sheet-item">기타지출: {formatCurrency(reportData?.yearlyExpenses?.otherExpense || 0)}</div>
          </div>
          <div className="balance-sheet-grand-total">
            총 지출: {formatCurrency(reportData?.yearlyExpenses?.total || 0)}
          </div>
        </div>

        {/* 년간 순이익 */}
        <div className="balance-sheet-card balance-sheet-card--equity">
          <h3 className="balance-sheet-card-title">
            <DollarSign className="balance-sheet-card-icon" size={24} />
            {t('erp:IntegratedFinanceDashboard.t_227ad796')}
          </h3>
          <div className="net-income-value">
            {formatCurrency(reportData?.yearlyNetIncome || 0)}
          </div>
          <div className="net-income-subtitle">
            {t('erp:IntegratedFinanceDashboard.t_e6facbd1')}
          </div>
        </div>
      </div>
      </DashboardSection>
    </div>
  );
};

// 분개 관리 탭 컴포넌트
const JournalEntriesTab = () => {
  const { t } = useTranslation(['erp']);
  const [entries, setEntries] = useState([]);
  const [loading, setLoading] = useState(true);
  const [selectedEntry, setSelectedEntry] = useState(null);
  const [showDetailModal, setShowDetailModal] = useState(false);
  const [showCreateModal, setShowCreateModal] = useState(false);
  const [showHelp, setShowHelp] = useState(false);

  useEffect(() => {
    fetchJournalEntries();
  }, []);

  const fetchJournalEntries = async() => {
    try {
      const result = await StandardizedApi.get(ERP_API.JOURNAL_ENTRIES);
      if (!isApiEnvelopeFailure(result)) {
        setEntries(normalizeListPayload(result));
      }
    } catch (err) {
      console.error('Journal entries fetch error:', err);
      notificationManager.show(t('erp:finance.notifications.journalListLoadFailed'), 'error');
    } finally {
      setLoading(false);
    }
  };

  const handleApprove = async(id) => {
    try {
      const result = await StandardizedApi.put(ERP_API.JOURNAL_ENTRY_APPROVE(id), {});
      if (!isApiEnvelopeFailure(result)) {
        notificationManager.show(t('erp:finance.notifications.journalPostSuccess'), 'success');
        fetchJournalEntries();
      }
    } catch (err) {
      console.error('Approve error:', err);
      notificationManager.show(t('erp:finance.notifications.journalPostFailed'), 'error');
    }
  };

  const handlePost = async(id) => {
    try {
      const result = await StandardizedApi.put(ERP_API.JOURNAL_ENTRY_POST(id), {});
      if (!isApiEnvelopeFailure(result)) {
        notificationManager.show(t('erp:finance.notifications.journalPostSuccess'), 'success');
        fetchJournalEntries();
      }
    } catch (err) {
      console.error('Post error:', err);
      notificationManager.show(t('erp:finance.notifications.journalPostFailed'), 'error');
    }
  };

  if (loading) {
    return (
      <div className="mg-v2-erp-dashboard-block" role="status" aria-live="polite" aria-busy="true">
        <UnifiedLoading type="inline" text={t('erp:finance.loading.journalList')} />
      </div>
    );
  }

  return (
    <section className="mg-v2-section">
      <DashboardSection title={integratedFinanceTabLabel('journal-entries')} icon={<Receipt size={20} />}>
        {/* 분개 설명 섹션 */}
        <div className="mg-v2-mb-md integrated-finance-journal-help">
          {/* 로컬 도움말 토글(비동기 재조회 아님) — loading 미부여 */}
          <MGButton
            type="button"
            variant="outline"
            size="small"
            className={buildErpMgButtonClassName({
              variant: 'outline',
              size: 'sm',
              loading: false,
              className: 'integrated-finance-journal-help-toggle'
            })}
            loading={false}
            loadingText={ERP_MG_BUTTON_LOADING_TEXT}
            onClick={() => setShowHelp(!showHelp)}
            preventDoubleClick={false}
          >
            <span>{showHelp ? t('erp:finance.journalHelp.expanded') : t('erp:finance.journalHelp.collapsed')}</span>
          </MGButton>
          {showHelp && (
            <div className="integrated-finance-journal-help-body">
              <div className="mg-v2-mb-sm">
                <strong>{t('erp:IntegratedFinanceDashboard.t_dfe15712')}</strong>{t('erp:IntegratedFinanceDashboard.t_e53ab146')}
              </div>
              <ul className="integrated-finance-journal-help-list">
                <li>
                  <strong>{t('erp:IntegratedFinanceDashboard.t_25e23a36')}</strong> {t('erp:IntegratedFinanceDashboard.t_6ee24a45')}
                </li>
                <li>
                  <strong>{t('erp:IntegratedFinanceDashboard.t_c9bbd974')}</strong> {t('erp:IntegratedFinanceDashboard.t_9ebdf46a')}
                </li>
                <li>
                  <strong>{t('erp:IntegratedFinanceDashboard.t_5f2b552c')}</strong> {t('erp:IntegratedFinanceDashboard.t_0e8cdecd')}
                </li>
                <li>
                  <strong>{t('erp:IntegratedFinanceDashboard.t_28422af2')}</strong> {t('erp:IntegratedFinanceDashboard.t_c5cb7914')}
                </li>
              </ul>
              <div className="integrated-finance-journal-help-example">
                <strong>{t('erp:IntegratedFinanceDashboard.t_0fda3566')}</strong> {t('erp:IntegratedFinanceDashboard.t_0af52b9d')}<br />
                {t('erp:IntegratedFinanceDashboard.t_a998f926')}
              </div>
            </div>
          )}
        </div>

        <div className="mg-v2-mb-md">
          <MGButton
            variant="primary"
            size="medium"
            className={buildErpMgButtonClassName({ variant: 'primary', size: 'md', loading: false })}
            loading={false}
            loadingText={ERP_MG_BUTTON_LOADING_TEXT}
            onClick={() => setShowCreateModal(true)}
          >
            {t('erp:finance.headerActions.registerEntry')}
          </MGButton>
        </div>
        <div className="mg-v2-table-container">
          <table className="mg-table" data-label={t('erp:finance.tableCell.entryList')}>
            <thead>
              <tr>
                <th>{t('erp:IntegratedFinanceDashboard.t_75618eb6')}</th>
                <th>{t('erp:IntegratedFinanceDashboard.t_c9059e77')}</th>
                <th>{t('erp:IntegratedFinanceDashboard.t_b1fe25b7')}</th>
                <th>{t('erp:IntegratedFinanceDashboard.t_268afd48')}</th>
                <th>{t('common.labels.status')}</th>
                <th>{t('erp:IntegratedFinanceDashboard.t_9d9bf438')}</th>
              </tr>
            </thead>
            <tbody>
              {entries.length === 0 ? (
                <tr>
                  <td colSpan="6" className="mg-v2-text-center mg-v2-text-secondary">
                    {t('erp:IntegratedFinanceDashboard.t_d39e2de2')}
                  </td>
                </tr>
              ) : (
                entries.map(entry => (
                  <tr key={entry.id}>
                    <td data-label={t('erp:finance.tableCell.entryNumber')}>{entry.entryNumber}</td>
                    <td data-label={t('erp:finance.financialStatements.asOfDate')}>{entry.entryDate}</td>
                    <td data-label={t('erp:finance.tableCell.totalDebit')}>{formatCurrency(entry.totalDebit || 0)}</td>
                    <td data-label={t('erp:finance.tableCell.totalCredit')}>{formatCurrency(entry.totalCredit || 0)}</td>
                    <td data-label={t('erp:finance.tableCell.status')}>
                      <span className={`mg-v2-badge mg-v2-badge--${entry.entryStatus?.toLowerCase() || 'default'}`}>
                        {formatJournalEntryStatus(entry.entryStatus)}
                      </span>
                    </td>
                    <td data-label={t('erp:finance.tableCell.action')}>
                      <div className={COMMON_CSS_CLASSES.ACTION_BUTTONS}>
                        <MGButton
                          variant="outline"
                          size="small"
                          className={buildErpMgButtonClassName({ variant: 'outline', size: 'sm', loading: false })}
                          loading={false}
                          loadingText={ERP_MG_BUTTON_LOADING_TEXT}
                          onClick={() => { setSelectedEntry(entry); setShowDetailModal(true); }}
                        >
                          {t('erp:IntegratedFinanceDashboard.t_bb446431')}
                        </MGButton>
                        {entry.entryStatus === 'DRAFT' && (
                          <MGButton
                            variant="success"
                            size="small"
                            className={buildErpMgButtonClassName({ variant: 'success', size: 'sm', loading: false })}
                            loading={false}
                            loadingText={ERP_MG_BUTTON_LOADING_TEXT}
                            onClick={() => handleApprove(entry.id)}
                          >
                            {t('erp:IntegratedFinanceDashboard.t_0d1cd671')}
                          </MGButton>
                        )}
                        {entry.entryStatus === 'APPROVED' && (
                          <MGButton
                            variant="primary"
                            size="small"
                            className={buildErpMgButtonClassName({ variant: 'primary', size: 'sm', loading: false })}
                            loading={false}
                            loadingText={ERP_MG_BUTTON_LOADING_TEXT}
                            onClick={() => handlePost(entry.id)}
                          >
                            {t('erp:IntegratedFinanceDashboard.t_c2ecc56e')}
                          </MGButton>
                        )}
                      </div>
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
      </DashboardSection>

      {/* 분개 상세 모달 */}
      {showDetailModal && selectedEntry && (
        <JournalEntryDetailModal
          entry={selectedEntry}
          onClose={() => { setShowDetailModal(false); setSelectedEntry(null); }}
          onRefresh={fetchJournalEntries}
        />
      )}

      {/* 분개 생성 모달 */}
      {showCreateModal && (
        <JournalEntryCreateModal
          onClose={() => setShowCreateModal(false)}
          onRefresh={fetchJournalEntries}
        />
      )}
    </section>
  );
};

// 원장 조회 탭 컴포넌트
const LedgersTab = () => {
  const { t } = useTranslation(['erp']);
  const [ledgers, setLedgers] = useState([]);
  const [loading, setLoading] = useState(false);
  const [accountList, setAccountList] = useState([]);
  const [selectedAccountId, setSelectedAccountId] = useState(null);
  const [periodStart, setPeriodStart] = useState('');
  const [periodEnd, setPeriodEnd] = useState('');
  const [selectedLedger, setSelectedLedger] = useState(null);
  const [showLedgerDetailModal, setShowLedgerDetailModal] = useState(false);

  useEffect(() => {
    const loadAccounts = async() => {
      try {
        const res = await StandardizedApi.get(API_ACCOUNTS_ACTIVE);
        const list = Array.isArray(res) ? res : (res?.data ?? []);
        setAccountList(Array.isArray(list) ? list : []);
      } catch (err) {
        console.error('계좌 목록 로드 실패:', err);
        notificationManager.show(t('erp:finance.notifications.bankAccountsLoadFailed'), 'error');
      }
    };
    loadAccounts();
  }, []);

  useEffect(() => {
    if (selectedAccountId) {
      fetchLedger();
    }
  }, [selectedAccountId, periodStart, periodEnd]);

  const fetchLedger = async() => {
    if (!selectedAccountId) return;
    
    setLoading(true);
    try {
      let result;
      if (periodStart && periodEnd) {
        result = await StandardizedApi.get(ERP_API.LEDGERS_PERIOD, {
          accountId: selectedAccountId,
          startDate: periodStart,
          endDate: periodEnd
        });
      } else {
        result = await StandardizedApi.get(ERP_API.LEDGERS_ACCOUNT(selectedAccountId));
      }
      if (!isApiEnvelopeFailure(result) && result != null) {
        setLedgers(Array.isArray(result) ? result : [result]);
      }
    } catch (err) {
      console.error('Ledger fetch error:', err);
      notificationManager.show(t('erp:finance.notifications.ledgersLoadFailed'), 'error');
    } finally {
      setLoading(false);
    }
  };

  return (
    <section className="mg-v2-section">
      <DashboardSection title={integratedFinanceTabLabel('ledgers')} icon={<BookOpen size={20} />}>
        <div className="mg-v2-form-group mg-v2-mb-md">
          <div className="mg-v2-flex mg-v2-gap-sm integrated-finance-flex-wrap">
            <select
              className="mg-v2-input"
              value={selectedAccountId ?? ''}
              onChange={(e) => setSelectedAccountId(e.target.value ? Number.parseInt(e.target.value, 10) : null)}
              aria-label={t('erp:finance.accessibility.selectBankAccount')}
            >
              <option value="">{t('erp:IntegratedFinanceDashboard.t_c7d2ce37')}</option>
              {accountList.map((acc) => (
                <option key={acc.id} value={acc.id}>
                  {[acc.bankName, acc.accountNumber, acc.accountHolder].filter(Boolean).join(' - ')}
                </option>
              ))}
            </select>
            <input
              type="date"
              className="mg-v2-input"
              placeholder={t('erp:finance.financialStatements.startDate')}
              value={periodStart}
              onChange={(e) => setPeriodStart(e.target.value)}
            />
            <input
              type="date"
              className="mg-v2-input"
              placeholder={t('erp:finance.financialStatements.endDate')}
              value={periodEnd}
              onChange={(e) => setPeriodEnd(e.target.value)}
            />
            <MGButton
              variant="primary"
              size="medium"
              className={buildErpMgButtonClassName({ variant: 'primary', size: 'md', loading })}
              onClick={fetchLedger}
              disabled={!selectedAccountId}
              loading={loading}
              loadingText={ERP_MG_BUTTON_LOADING_TEXT}
            >
              {t('erp:IntegratedFinanceDashboard.t_72d116b0')}
            </MGButton>
          </div>
        </div>
        
        {ledgers.length > 0 ? (
          <div className="mg-v2-table-container">
            <table className="mg-table" data-label={t('erp:finance.tableCell.ledgerList')}>
              <thead>
                <tr>
                  <th>{t('erp:IntegratedFinanceDashboard.t_e0082da7')}</th>
                  <th>{t('erp:IntegratedFinanceDashboard.t_2ae8f75b')}</th>
                  <th>{t('erp:IntegratedFinanceDashboard.t_8c2de782')}</th>
                  <th>{t('erp:IntegratedFinanceDashboard.t_e59c6244')}</th>
                  <th>{t('erp:IntegratedFinanceDashboard.t_b1fe25b7')}</th>
                  <th>{t('erp:IntegratedFinanceDashboard.t_268afd48')}</th>
                  <th>{t('erp:IntegratedFinanceDashboard.t_3c9eb20f')}</th>
                </tr>
              </thead>
              <tbody>
                {ledgers.map((ledger, idx) => (
                  <tr
                    key={idx}
                    className="integrated-finance-table-row--clickable"
                    onClick={() => { setSelectedLedger(ledger); setShowLedgerDetailModal(true); }}
                  >
                    <td data-label={t('erp:finance.tableCell.accountSubject')}>{ledger.accountId}</td>
                    <td data-label={t('erp:finance.tableCell.periodStart')}>{ledger.periodStart}</td>
                    <td data-label={t('erp:finance.tableCell.periodEnd')}>{ledger.periodEnd}</td>
                    <td data-label={t('erp:finance.tableCell.openingBalance')}>{formatCurrency(ledger.openingBalance || 0)}</td>
                    <td data-label={t('erp:finance.tableCell.totalDebit')}>{formatCurrency(ledger.totalDebit || 0)}</td>
                    <td data-label={t('erp:finance.tableCell.totalCredit')}>{formatCurrency(ledger.totalCredit || 0)}</td>
                    <td data-label={t('erp:finance.tableCell.closingBalance')}>{formatCurrency(ledger.closingBalance || 0)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        ) : selectedAccountId ? (
          <p className="mg-v2-text-center mg-v2-text-secondary">{t('erp:IntegratedFinanceDashboard.t_95f691db')}</p>
        ) : (
          <p className="mg-v2-text-center mg-v2-text-secondary">{t('erp:IntegratedFinanceDashboard.t_bdc12efc')}</p>
        )}

        {/* 원장 상세 모달 */}
        {showLedgerDetailModal && selectedLedger && (
          <LedgerDetailModal
            ledger={selectedLedger}
            onClose={() => { setShowLedgerDetailModal(false); setSelectedLedger(null); }}
          />
        )}
      </DashboardSection>
    </section>
  );
};

// 정산 관리 탭 컴포넌트
const SettlementTab = () => {
  const { t } = useTranslation(['erp']);
  const [rules, setRules] = useState([]);
  const [settlements, setSettlements] = useState([]);
  const [loading, setLoading] = useState(true);
  const [activeSubTab, setActiveSubTab] = useState('rules');
  const [showCreateRuleModal, setShowCreateRuleModal] = useState(false);
  const [editingRule, setEditingRule] = useState(null);

  useEffect(() => {
    if (activeSubTab === 'rules') {
      fetchRules();
    } else {
      fetchSettlements();
    }
  }, [activeSubTab]);

  const fetchRules = async() => {
    setLoading(true);
    try {
      const result = await StandardizedApi.get(ERP_API.SETTLEMENT_RULES);
      if (!isApiEnvelopeFailure(result)) {
        setRules(normalizeListPayload(result));
      }
    } catch (err) {
      console.error('Settlement rules fetch error:', err);
      notificationManager.show(t('erp:finance.notifications.settlementRulesLoadFailed'), 'error');
    } finally {
      setLoading(false);
    }
  };

  const fetchSettlements = async() => {
    setLoading(true);
    try {
      const result = await StandardizedApi.get(ERP_API.SETTLEMENT_RESULTS);
      if (!isApiEnvelopeFailure(result)) {
        setSettlements(normalizeListPayload(result));
      }
    } catch (err) {
      console.error('Settlements fetch error:', err);
      notificationManager.show(t('erp:finance.notifications.settlementResultsLoadFailed'), 'error');
    } finally {
      setLoading(false);
    }
  };

  const handleCalculate = async(period) => {
    try {
      const result = await StandardizedApi.post(
        `${ERP_API.SETTLEMENT_CALCULATE}?period=${encodeURIComponent(period)}`,
        {}
      );
      if (!isApiEnvelopeFailure(result)) {
        notificationManager.show(t('erp:finance.notifications.settlementCalcSuccess'), 'success');
        fetchSettlements();
      }
    } catch (err) {
      console.error('Calculate error:', err);
      notificationManager.show(t('erp:finance.notifications.settlementCalcFailed'), 'error');
    }
  };

  const [settlementPeriod, setSettlementPeriod] = useState('');

  if (loading) {
    return (
      <div className="mg-v2-erp-dashboard-block" role="status" aria-live="polite" aria-busy="true">
        <UnifiedLoading type="inline" text={t('erp:finance.loading.generic')} />
      </div>
    );
  }

  return (
    <section className="mg-v2-section">
      <DashboardSection title={integratedFinanceTabLabel('settlement')} icon={<Calculator size={20} />}>
        <div className="mg-v2-tabs">
          <MGButton
            type="button"
            variant="outline"
            size="small"
            className={`${buildErpMgButtonClassName({ variant: 'outline', size: 'sm', loading: false })} mg-v2-tab ${activeSubTab === 'rules' ? COMMON_CSS_CLASSES.ACTIVE : ''}`}
            loading={false}
            loadingText={ERP_MG_BUTTON_LOADING_TEXT}
            onClick={() => setActiveSubTab('rules')}
            preventDoubleClick={false}
          >
            {t('erp:IntegratedFinanceDashboard.t_eea988fa')}
          </MGButton>
          <MGButton
            type="button"
            variant="outline"
            size="small"
            className={`${buildErpMgButtonClassName({ variant: 'outline', size: 'sm', loading: false })} mg-v2-tab ${activeSubTab === 'results' ? COMMON_CSS_CLASSES.ACTIVE : ''}`}
            loading={false}
            loadingText={ERP_MG_BUTTON_LOADING_TEXT}
            onClick={() => setActiveSubTab('results')}
            preventDoubleClick={false}
          >
            {t('erp:IntegratedFinanceDashboard.t_b9930f1d')}
          </MGButton>
        </div>

        {activeSubTab === 'rules' && (
          <div className="mg-v2-mt-md">
            <div className="mg-v2-mb-md">
              <MGButton
                variant="primary"
                size="medium"
                className={buildErpMgButtonClassName({ variant: 'primary', size: 'md', loading: false })}
                loading={false}
                loadingText={ERP_MG_BUTTON_LOADING_TEXT}
                onClick={() => { setEditingRule(null); setShowCreateRuleModal(true); }}
              >
                {t('erp:IntegratedFinanceDashboard.t_70d42f7c')}
              </MGButton>
            </div>
            <div className="mg-v2-table-container">
              <table className="mg-table" data-label={t('erp:finance.tableCell.ruleList')}>
              <thead>
                <tr>
                  <th>{t('erp:IntegratedFinanceDashboard.t_1a60785a')}</th>
                  <th>{t('erp:IntegratedFinanceDashboard.t_86a04795')}</th>
                  <th>{t('erp:IntegratedFinanceDashboard.t_6360d03c')}</th>
                  <th>{t('erp:IntegratedFinanceDashboard.t_9ffa584e')}</th>
                  <th>{t('erp:IntegratedFinanceDashboard.t_bbf831ad')}</th>
                </tr>
              </thead>
              <tbody>
                {rules.length === 0 ? (
                  <tr>
                    <td colSpan="5" className="mg-v2-text-center mg-v2-text-secondary">
                      {t('erp:IntegratedFinanceDashboard.t_fcdfa0e1')}
                    </td>
                  </tr>
                ) : (
                  rules.map(rule => (
                    <tr key={rule.id}>
                      <td data-label={t('erp:finance.tableCell.ruleName')}>{rule.ruleName}</td>
                      <td data-label={t('erp:finance.tableCell.businessType')}>{rule.businessType}</td>
                      <td data-label={t('erp:finance.tableCell.settlementType')}>{rule.settlementType}</td>
                      <td data-label={t('erp:finance.tableCell.calcMethod')}>{rule.calculationMethod}</td>
                      <td data-label={t('erp:finance.tableCell.activation')}>
                        <span className={`mg-v2-badge ${rule.isActive ? 'mg-v2-badge--success' : 'mg-v2-badge--secondary'}`}>
                          {rule.isActive ? t('erp:finance.activeLabel.active') : t('erp:finance.activeLabel.inactive')}
                        </span>
                      </td>
                      <td data-label={t('erp:finance.tableCell.action')}>
                        <MGButton
                          variant="outline"
                          size="small"
                          className={buildErpMgButtonClassName({ variant: 'outline', size: 'sm', loading: false })}
                          loading={false}
                          loadingText={ERP_MG_BUTTON_LOADING_TEXT}
                          onClick={() => { setEditingRule(rule); setShowCreateRuleModal(true); }}
                        >
                          {t('common.actions.edit')}
                        </MGButton>
                      </td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
            </div>
          </div>
        )}

        {activeSubTab === 'results' && (
          <div className="mg-v2-mt-md">
            <div className="mg-v2-form-group mg-v2-mb-md">
              <div className="mg-v2-flex mg-v2-gap-sm">
                <input
                  type="text"
                  className="mg-v2-input"
                  placeholder={t('erp:finance.inputPlaceholder.settlementPeriod')}
                  value={settlementPeriod}
                  onChange={(e) => setSettlementPeriod(e.target.value)}
                />
                <MGButton
                  variant="primary"
                  size="medium"
                  className={buildErpMgButtonClassName({ variant: 'primary', size: 'md', loading: false })}
                  loading={false}
                  loadingText={ERP_MG_BUTTON_LOADING_TEXT}
                  onClick={() => {
                    if (settlementPeriod) handleCalculate(settlementPeriod);
                  }}
                  disabled={!settlementPeriod}
                >
                  {t('erp:IntegratedFinanceDashboard.t_e0a17999')}
                </MGButton>
              </div>
            </div>
            
            <div className="mg-v2-table-container">
              <table className="mg-table" data-label={t('erp:finance.tableCell.resultList')}>
                <thead>
                  <tr>
                    <th>{t('erp:IntegratedFinanceDashboard.t_cdce81e5')}</th>
                    <th>{t('erp:IntegratedFinanceDashboard.t_e57bcb40')}</th>
                    <th>{t('erp:IntegratedFinanceDashboard.t_ea484586')}</th>
                    <th>{t('erp:IntegratedFinanceDashboard.t_34f036ed')}</th>
                    <th>{t('erp:IntegratedFinanceDashboard.t_6952b7dc')}</th>
                    <th>{t('erp:IntegratedFinanceDashboard.t_7238f603')}</th>
                    <th>{t('common.labels.status')}</th>
                    <th>{t('erp:IntegratedFinanceDashboard.t_9d9bf438')}</th>
                  </tr>
                </thead>
                <tbody>
                  {settlements.length === 0 ? (
                    <tr>
                      <td colSpan="8" className="mg-v2-text-center mg-v2-text-secondary">
                        {t('erp:IntegratedFinanceDashboard.t_a4cc7e00')}
                      </td>
                    </tr>
                  ) : (
                    settlements.map(settlement => (
                      <tr key={settlement.id}>
                        <td data-label={t('erp:finance.tableCell.settlementNumber')}>{settlement.settlementNumber}</td>
                        <td data-label={t('erp:finance.tableCell.settlementPeriod')}>{settlement.settlementPeriod}</td>
                        <td data-label={t('erp:finance.tableCell.totalRevenue')}>{formatCurrency(settlement.totalRevenue || 0)}</td>
                        <td data-label={t('erp:finance.tableCell.commission')}>{formatCurrency(settlement.commissionAmount || 0)}</td>
                        <td data-label={t('erp:finance.tableCell.royalty')}>{formatCurrency(settlement.royaltyAmount || 0)}</td>
                        <td data-label={t('erp:finance.tableCell.netSettlement')}>{formatCurrency(settlement.netSettlementAmount || 0)}</td>
                        <td data-label={t('erp:finance.tableCell.status')}>
                          <span className={`mg-v2-badge mg-v2-badge--${settlement.status?.toLowerCase() || 'default'}`}>
                            {formatSettlementRowStatus(settlement.status)}
                          </span>
                        </td>
                        <td data-label={t('erp:finance.tableCell.action')}>
                          {settlement.status === 'PENDING' && (
                            <MGButton
                              variant="success"
                              size="small"
                              className={buildErpMgButtonClassName({ variant: 'success', size: 'sm', loading: false })}
                              loading={false}
                              loadingText={ERP_MG_BUTTON_LOADING_TEXT}
                              onClick={async() => {
                                try {
                                  const result = await StandardizedApi.post(ERP_API.SETTLEMENT_APPROVE(settlement.id), {});
                                  if (!isApiEnvelopeFailure(result)) {
                                    notificationManager.show(t('erp:finance.notifications.settlementApproveSuccess'), 'success');
                                    fetchSettlements();
                                  }
                                } catch (err) {
                                  notificationManager.show(t('erp:finance.notifications.settlementApproveFailed'), 'error');
                                }
                              }}
                            >
                              {t('erp:IntegratedFinanceDashboard.t_0d1cd671')}
                            </MGButton>
                          )}
                        </td>
                      </tr>
                    ))
                  )}
                </tbody>
              </table>
            </div>
          </div>
        )}

        {/* 정산 규칙 생성/수정 모달 */}
        {showCreateRuleModal && (
          <SettlementRuleModal
            rule={editingRule}
            onClose={() => { setShowCreateRuleModal(false); setEditingRule(null); }}
            onRefresh={fetchRules}
          />
        )}
      </DashboardSection>
    </section>
  );
};

// 분개 상세 모달 컴포넌트
const JournalEntryDetailModal = ({ entry, onClose, onRefresh }) => {
  const { t } = useTranslation(['erp']);
  const [entryDetail, setEntryDetail] = useState(null);
  const [loading, setLoading] = useState(true);
  const [showEditModal, setShowEditModal] = useState(false);

  useEffect(() => {
    fetchEntryDetail();
  }, [entry.id]);

  const fetchEntryDetail = async() => {
    try {
      const result = await StandardizedApi.get(ERP_API.JOURNAL_ENTRY_DETAIL(entry.id));
      if (!isApiEnvelopeFailure(result)) {
        setEntryDetail(result);
      }
    } catch (err) {
      console.error('Entry detail fetch error:', err);
      notificationManager.show(t('erp:finance.notifications.entryDetailLoadFailed'), 'error');
    } finally {
      setLoading(false);
    }
  };

  return (
    <>
      <UnifiedModal
        isOpen={true}
        onClose={onClose}
        title={t('erp:finance.modalTitle.entryDetail')}
        size="large"
        backdropClick={true}
        className="mg-v2-ad-b0kla"
      >
        <div aria-busy={loading}>
        {loading ? (
          <div className="mg-v2-erp-dashboard-block" role="status" aria-live="polite" aria-busy="true">
            <UnifiedLoading type="inline" text={t('erp:finance.loading.entryDetail')} />
          </div>
        ) : entryDetail ? (
          <div className="mg-v2-form-group">
            <div className="mg-v2-mb-md">
              <label className="mg-v2-label">{t('erp:IntegratedFinanceDashboard.t_75618eb6')}</label>
              <div className="mg-v2-text">{entryDetail.entryNumber}</div>
            </div>
            <div className="mg-v2-mb-md">
              <label className="mg-v2-label">{t('erp:finance.financialStatements.asOfDate')}</label>
              <div className="mg-v2-text">{entryDetail.entryDate}</div>
            </div>
            <div className="mg-v2-mb-md">
              <label className="mg-v2-label">{t('erp:finance.tableCell.status')}</label>
              <div className="mg-v2-text">
                <span className={`mg-v2-badge mg-v2-badge--${entryDetail.entryStatus?.toLowerCase() || 'default'}`}>
                  {formatJournalEntryStatus(entryDetail.entryStatus)}
                </span>
              </div>
            </div>
            {entryDetail.lines && entryDetail.lines.length > 0 && (
              <div className="mg-v2-mb-md">
                <label className="mg-v2-label">{t('erp:IntegratedFinanceDashboard.t_a7b82e12')}</label>
                <div className="mg-v2-table-container">
                  <table className="mg-table" data-label={t('erp:finance.tableCell.lineList')}>
                    <thead>
                      <tr>
                        <th>{t('erp:IntegratedFinanceDashboard.t_615212b2')}</th>
                        <th>{t('erp:IntegratedFinanceDashboard.t_1746f4f4')}</th>
                        <th>{t('erp:IntegratedFinanceDashboard.t_e308c65d')}</th>
                        <th>{t('common.labels.description')}</th>
                      </tr>
                    </thead>
                    <tbody>
                      {entryDetail.lines.map((line, idx) => (
                        <tr key={idx}>
                          <td data-label={t('erp:finance.tableCell.account')}>{line.accountName || line.accountId}</td>
                          <td data-label={t('erp:finance.tableCell.debit')}>{formatCurrency(line.debitAmount || 0)}</td>
                          <td data-label={t('erp:finance.tableCell.credit')}>{formatCurrency(line.creditAmount || 0)}</td>
                          <td data-label={t('erp:finance.tableCell.description')}>{line.description || '-'}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              </div>
            )}
          </div>
        ) : (
          <p className="mg-v2-text-center mg-v2-text-secondary">{t('erp:IntegratedFinanceDashboard.t_bd4237f3')}</p>
        )}
        </div>
        <div className="mg-v2-modal-footer">
          <MGButton
            variant="secondary"
            className={buildErpMgButtonClassName({ variant: 'secondary', size: 'md', loading: false })}
            loading={false}
            loadingText={ERP_MG_BUTTON_LOADING_TEXT}
            onClick={onClose}
          >
            {t('common:actions.close')}
          </MGButton>
          {entryDetail && entryDetail.entryStatus === 'DRAFT' && (
            <MGButton
              variant="primary"
              className={buildErpMgButtonClassName({ variant: 'primary', size: 'md', loading: false })}
              loading={false}
              loadingText={ERP_MG_BUTTON_LOADING_TEXT}
              onClick={() => { setShowEditModal(true); }}
            >
              {t('common.actions.edit')}
            </MGButton>
          )}
        </div>
      </UnifiedModal>
      {showEditModal && entryDetail && (
        <JournalEntryEditModal
          entry={entryDetail}
          onClose={() => { setShowEditModal(false); fetchEntryDetail(); }}
          onRefresh={() => { onRefresh(); onClose(); }}
        />
      )}
    </>
  );
};

// 분개 생성 모달 컴포넌트
const JournalEntryCreateModal = ({ onClose, onRefresh }) => {
  const { t } = useTranslation(['erp']);
  const [formData, setFormData] = useState({
    entryDate: formatLocalDateYmd(new Date()),
    description: ''
  });
  const [lines, setLines] = useState([
    { accountId: '', debitAmount: '', creditAmount: '', description: '' },
    { accountId: '', debitAmount: '', creditAmount: '', description: '' }
  ]);
  const [loading, setLoading] = useState(false);
  const [errors, setErrors] = useState({});
  const [accountTypes, setAccountTypes] = useState([]);
  const [accountTypesLoading, setAccountTypesLoading] = useState(true);
  const [accountTypesError, setAccountTypesError] = useState(null);

  useEffect(() => {
    let cancelled = false;
    const fetchAccountTypes = async() => {
      setAccountTypesLoading(true);
      setAccountTypesError(null);
      try {
        const response = await StandardizedApi.get(ERP_API.ACCOUNT_TYPES);
        if (cancelled) return;
        const raw = (response && typeof response === 'object' && 'data' in response && response.data != null) ? response.data : response;
        setAccountTypes(Array.isArray(raw) ? raw : []);
      } catch (err) {
        if (!cancelled) {
          setAccountTypesError(err?.message || t('erp:finance.errors.accountTypesFetch'));
          setAccountTypes([]);
        }
      } finally {
        if (!cancelled) setAccountTypesLoading(false);
      }
    };
    fetchAccountTypes();
    return () => { cancelled = true; };
  }, []);

  const calculateTotals = () => {
    const totalDebit = lines.reduce((sum, line) => {
      const amount = parseFloat(line.debitAmount) || 0;
      return sum + amount;
    }, 0);
    const totalCredit = lines.reduce((sum, line) => {
      const amount = parseFloat(line.creditAmount) || 0;
      return sum + amount;
    }, 0);
    return { totalDebit, totalCredit };
  };

  const handleAddLine = () => {
    setLines([...lines, { accountId: '', debitAmount: '', creditAmount: '', description: '' }]);
  };

  const handleRemoveLine = (index) => {
    if (lines.length > 2) {
      setLines(lines.filter((_, i) => i !== index));
    } else {
      notificationManager.show(t('erp:finance.notifications.journalMinTwoLines'), 'warning');
    }
  };

  const handleLineChange = (index, field, value) => {
    const newLines = [...lines];
    newLines[index][field] = value;
    // 차변과 대변은 동시에 입력 불가
    if (field === 'debitAmount' && value) {
      newLines[index].creditAmount = '';
    } else if (field === 'creditAmount' && value) {
      newLines[index].debitAmount = '';
    }
    setLines(newLines);
  };

  const validateForm = () => {
    const newErrors = {};
    
    if (!formData.entryDate) {
      newErrors.entryDate = t('erp:IntegratedFinanceDashboard.t_4edb8370');
    }
    
    if (lines.length < 2) {
      newErrors.lines = t('erp:IntegratedFinanceDashboard.t_7cc8f4a2');
    }
    
    lines.forEach((line, index) => {
      if (!line.accountId) {
        newErrors[`line_${index}_accountId`] = t('erp:IntegratedFinanceDashboard.t_c9ff66ad');
      }
      if (!line.debitAmount && !line.creditAmount) {
        newErrors[`line_${index}_amount`] = t('erp:IntegratedFinanceDashboard.t_e0c855e4');
      }
      if (line.debitAmount && line.creditAmount) {
        newErrors[`line_${index}_amount`] = t('erp:IntegratedFinanceDashboard.t_3f2e9254');
      }
    });
    
    const { totalDebit, totalCredit } = calculateTotals();
    if (totalDebit !== totalCredit) {
      newErrors.balance = t('erp:IntegratedFinanceDashboard.t_06797db7', {
        totalDebit: formatCurrency(totalDebit),
        totalCredit: formatCurrency(totalCredit)
      });
    }
    
    setErrors(newErrors);
    return Object.keys(newErrors).length === 0;
  };

  const handleSubmit = async() => {
    if (!validateForm()) {
      notificationManager.show(t('erp:finance.notifications.formValidateError'), 'error');
      return;
    }

    setLoading(true);
    try {
      const { totalDebit, totalCredit } = calculateTotals();
      
      const requestData = {
        entryDate: formData.entryDate,
        description: formData.description,
        lines: lines.map(line => ({
          accountId: parseInt(line.accountId),
          debitAmount: parseFloat(line.debitAmount) || 0,
          creditAmount: parseFloat(line.creditAmount) || 0,
          description: line.description || ''
        }))
      };

      const result = await StandardizedApi.post(ERP_API.JOURNAL_ENTRIES, requestData);

      if (isApiEnvelopeFailure(result)) {
        notificationManager.show(result.message || t('erp:finance.notifications.journalCreateFailed'), 'error');
      } else {
        notificationManager.show(t('erp:finance.notifications.journalCreateSuccess'), 'success');
        onRefresh();
        onClose();
      }
    } catch (err) {
      console.error('Create entry error:', err);
      notificationManager.show(t('erp:finance.notifications.journalCreateFailed'), 'error');
    } finally {
      setLoading(false);
    }
  };

  const { totalDebit, totalCredit } = calculateTotals();
  const isBalanced = totalDebit === totalCredit;

  return (
    <UnifiedModal
      isOpen={true}
      onClose={onClose}
      title={t('erp:finance.modalTitle.entryCreate')}
      size="large"
      backdropClick={true}
      className="mg-v2-ad-b0kla"
    >
      {/* 거래 등록 가이드 — B0KlA·디자인 토큰 준수 */}
      <div className="mg-v2-ad-b0kla__card integrated-finance-journal-modal-guide">
        <div className="integrated-finance-journal-modal-guide__row">
          <Info size={16} className="integrated-finance-journal-modal-guide__icon" />
          <div>
            <strong>{t('erp:IntegratedFinanceDashboard.t_75711a45')}</strong>
            <ul>
              <li>{t('erp:IntegratedFinanceDashboard.t_14475934')}</li>
              <li>{t('erp:IntegratedFinanceDashboard.t_599b4fa3')}</li>
              <li>{t('erp:IntegratedFinanceDashboard.t_282b6505')}</li>
              <li><strong>{t('erp:IntegratedFinanceDashboard.t_e0082da7')}</strong>{t('erp:IntegratedFinanceDashboard.t_ab926f56')}</li>
            </ul>
          </div>
        </div>
      </div>

      <div className="mg-v2-form-group" aria-busy={loading || accountTypesLoading}>
        <div className="mg-v2-mb-md">
          <label className="mg-v2-label">
            {t('erp:IntegratedFinanceDashboard.t_c9059e77')} <span className="mg-v2-text-danger">*</span>
          </label>
          <input
            type="date"
            className={`mg-v2-input ${errors.entryDate ? 'mg-v2-input-error' : ''}`}
            value={formData.entryDate}
            onChange={(e) => setFormData({ ...formData, entryDate: e.target.value })}
          />
          {errors.entryDate && <div className="mg-v2-text-danger mg-v2-text-xs">{errors.entryDate}</div>}
        </div>

        <div className="mg-v2-mb-md">
          <label className="mg-v2-label">{t('common.labels.description')}</label>
          <input
            type="text"
            className="mg-v2-input"
            placeholder={t('erp:finance.inputPlaceholder.entryDescription')}
            value={formData.description}
            onChange={(e) => setFormData({ ...formData, description: e.target.value })}
          />
        </div>

        <div className="mg-v2-mb-md">
          <div className="mg-v2-flex mg-v2-justify-between mg-v2-mb-sm">
            <label className="mg-v2-label">{t('erp:IntegratedFinanceDashboard.t_a7b82e12')}</label>
            <MGButton
              variant="outline"
              size="small"
              className={buildErpMgButtonClassName({ variant: 'outline', size: 'sm', loading: false })}
              loading={false}
              loadingText={ERP_MG_BUTTON_LOADING_TEXT}
              onClick={handleAddLine}
            >
              {t('erp:IntegratedFinanceDashboard.t_e4105b98')}
            </MGButton>
          </div>
          {accountTypesError && (
            <div className="mg-v2-text-danger mg-v2-mb-sm integrated-finance-journal-inline-hint">
              {accountTypesError}
            </div>
          )}
          {!accountTypesError && accountTypes.length === 0 && !accountTypesLoading && (
            <div className="mg-v2-mb-sm integrated-finance-journal-inline-hint--muted">
              {t('erp:IntegratedFinanceDashboard.t_96b6735a')}
            </div>
          )}
          <div className="mg-v2-table-container">
            <table className="mg-table" data-label={t('erp:finance.tableCell.lineInput')}>
              <thead>
                <tr>
                  <th>{t('erp:IntegratedFinanceDashboard.t_e0082da7')}</th>
                  <th>{t('erp:IntegratedFinanceDashboard.t_1746f4f4')}</th>
                  <th>{t('erp:IntegratedFinanceDashboard.t_e308c65d')}</th>
                  <th>{t('common.labels.description')}</th>
                  <th>{t('erp:IntegratedFinanceDashboard.t_9d9bf438')}</th>
                </tr>
              </thead>
              <tbody>
                {lines.map((line, index) => (
                  <tr key={index}>
                    <td data-label={t('erp:finance.tableCell.accountSubject')}>
                      <select
                        className={`mg-v2-input mg-v2-input-sm ${errors[`line_${index}_accountId`] ? 'mg-v2-input-error' : ''}`}
                        value={line.accountId}
                        onChange={(e) => handleLineChange(index, 'accountId', e.target.value)}
                        disabled={accountTypesLoading || !!accountTypesError || accountTypes.length === 0}
                      >
                        <option value="">{t('erp:IntegratedFinanceDashboard.t_8e1a5364')}</option>
                        {accountTypes.map((at) => (
                          <option key={at.accountId} value={String(at.accountId)}>
                            {at.label}
                          </option>
                        ))}
                      </select>
                      {errors[`line_${index}_accountId`] && (
                        <div className="mg-v2-text-danger mg-v2-text-xs">{errors[`line_${index}_accountId`]}</div>
                      )}
                    </td>
                    <td data-label={t('erp:finance.tableCell.debit')}>
                      <input
                        type="number"
                        className={`mg-v2-input mg-v2-input-sm ${errors[`line_${index}_amount`] ? 'mg-v2-input-error' : ''}`}
                        placeholder="0"
                        value={line.debitAmount}
                        onChange={(e) => handleLineChange(index, 'debitAmount', e.target.value)}
                      />
                    </td>
                    <td data-label={t('erp:finance.tableCell.credit')}>
                      <input
                        type="number"
                        className={`mg-v2-input mg-v2-input-sm ${errors[`line_${index}_amount`] ? 'mg-v2-input-error' : ''}`}
                        placeholder="0"
                        value={line.creditAmount}
                        onChange={(e) => handleLineChange(index, 'creditAmount', e.target.value)}
                      />
                      {errors[`line_${index}_amount`] && (
                        <div className="mg-v2-text-danger mg-v2-text-xs">{errors[`line_${index}_amount`]}</div>
                      )}
                    </td>
                    <td data-label={t('erp:finance.tableCell.description')}>
                      <input
                        type="text"
                        className="mg-v2-input mg-v2-input-sm"
                        placeholder={t('erp:finance.inputPlaceholder.lineDescription')}
                        value={line.description}
                        onChange={(e) => handleLineChange(index, 'description', e.target.value)}
                      />
                    </td>
                    <td data-label={t('erp:finance.tableCell.action')}>
                      {lines.length > 2 && (
                        <MGButton
                          variant="danger"
                          size="small"
                          className={buildErpMgButtonClassName({ variant: 'danger', size: 'sm', loading: false })}
                          loading={false}
                          loadingText={ERP_MG_BUTTON_LOADING_TEXT}
                          onClick={() => handleRemoveLine(index)}
                        >
                          {t('common.actions.delete')}
                        </MGButton>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
              <tfoot>
                <tr>
                  <td className="mg-v2-font-weight-bold">{t('erp:IntegratedFinanceDashboard.t_3dcb27ed')}</td>
                  <td className={`mg-v2-font-weight-bold ${isBalanced ? 'mg-v2-text-success' : 'mg-v2-text-danger'}`}>
                    {formatCurrency(totalDebit)}
                  </td>
                  <td className={`mg-v2-font-weight-bold ${isBalanced ? 'mg-v2-text-success' : 'mg-v2-text-danger'}`}>
                    {formatCurrency(totalCredit)}
                  </td>
                  <td colSpan="2">
                    {errors.balance && (
                      <div className="mg-v2-text-danger mg-v2-text-xs">{errors.balance}</div>
                    )}
                    {isBalanced && !errors.balance && (
                      <div className="mg-v2-text-success mg-v2-text-xs">{t('erp:IntegratedFinanceDashboard.t_5850b62d')}</div>
                    )}
                  </td>
                </tr>
              </tfoot>
            </table>
          </div>
        </div>
      </div>
      <div className="mg-v2-modal-footer">
        <MGButton
          variant="secondary"
          className={buildErpMgButtonClassName({ variant: 'secondary', size: 'md', loading: false })}
          loading={false}
          loadingText={ERP_MG_BUTTON_LOADING_TEXT}
          onClick={onClose}
          disabled={loading}
        >
          {t('common.actions.cancel')}
        </MGButton>
        <MGButton
          variant="primary"
          className={buildErpMgButtonClassName({ variant: 'primary', size: 'md', loading })}
          onClick={handleSubmit}
          disabled={loading || !isBalanced}
          loading={loading}
          loadingText={ERP_MG_BUTTON_LOADING_TEXT}
        >
          {t('common.actions.save')}
        </MGButton>
      </div>
    </UnifiedModal>
  );
};

// 정산 규칙 생성/수정 모달 컴포넌트
const SettlementRuleModal = ({ rule, onClose, onRefresh }) => {
  const { t } = useTranslation(['erp']);
  const [formData, setFormData] = useState({
    ruleName: rule?.ruleName || '',
    businessType: rule?.businessType || '',
    settlementType: rule?.settlementType || '',
    calculationMethod: rule?.calculationMethod || 'PERCENTAGE',
    calculationParams: rule?.calculationParams ? JSON.stringify(JSON.parse(rule.calculationParams), null, 2) : '{}',
    isActive: rule?.isActive !== undefined ? rule.isActive : true
  });
  const [loading, setLoading] = useState(false);
  const [errors, setErrors] = useState({});

  const validateForm = () => {
    const newErrors = {};
    
    if (!formData.ruleName.trim()) {
      newErrors.ruleName = t('erp:IntegratedFinanceDashboard.t_23175710');
    }
    
    if (!formData.settlementType) {
      newErrors.settlementType = t('erp:IntegratedFinanceDashboard.t_914fdd09');
    }
    
    if (!formData.calculationMethod) {
      newErrors.calculationMethod = t('erp:IntegratedFinanceDashboard.t_7bd57070');
    }
    
    // calculationParams JSON 검증
    try {
      const params = JSON.parse(formData.calculationParams);
      if (formData.calculationMethod === 'PERCENTAGE' && !params.percentage) {
        newErrors.calculationParams = t('erp:IntegratedFinanceDashboard.t_9cd43675');
      } else if (formData.calculationMethod === 'FIXED' && !params.amount) {
        newErrors.calculationParams = t('erp:IntegratedFinanceDashboard.t_30cab1c2');
      } else if (formData.calculationMethod === 'TIERED' && !params.tiers) {
        newErrors.calculationParams = t('erp:IntegratedFinanceDashboard.t_ab319941');
      }
    } catch (e) {
      newErrors.calculationParams = t('erp:IntegratedFinanceDashboard.t_dc1ddd42');
    }
    
    setErrors(newErrors);
    return Object.keys(newErrors).length === 0;
  };

  const handleSubmit = async() => {
    if (!validateForm()) {
      notificationManager.show(t('erp:finance.notifications.formValidateError'), 'error');
      return;
    }

    setLoading(true);
    try {
      const requestData = {
        ruleName: formData.ruleName,
        businessType: formData.businessType || null,
        settlementType: formData.settlementType,
        calculationMethod: formData.calculationMethod,
        calculationParams: formData.calculationParams,
        isActive: formData.isActive
      };

      const result = await StandardizedApi.post(ERP_API.SETTLEMENT_RULES, requestData);

      if (isApiEnvelopeFailure(result)) {
        notificationManager.show(result.message || t('erp:finance.notifications.settlementRuleSaveFailed'), 'error');
      } else {
        notificationManager.show(
          rule ? t('erp:finance.notifications.settlementRuleUpdated') : t('erp:finance.notifications.settlementRuleCreated'),
          'success'
        );
        onRefresh();
        onClose();
      }
    } catch (err) {
      console.error('Settlement rule save error:', err);
      notificationManager.show(t('erp:finance.notifications.settlementRuleSaveFailed'), 'error');
    } finally {
      setLoading(false);
    }
  };

  return (
    <UnifiedModal
      isOpen={true}
      onClose={onClose}
      title={rule ? t('erp:finance.modalTitle.settlementRuleEdit') : t('erp:finance.modalTitle.settlementRuleCreate')}
      size="medium"
      backdropClick={true}
      className="mg-v2-ad-b0kla"
    >
      <div className="mg-v2-form-group">
        <div className="mg-v2-mb-md">
          <label className="mg-v2-label">
            {t('erp:IntegratedFinanceDashboard.t_1a60785a')} <span className="mg-v2-text-danger">*</span>
          </label>
          <input
            type="text"
            className={`mg-v2-input ${errors.ruleName ? 'mg-v2-input-error' : ''}`}
            placeholder={t('erp:finance.inputPlaceholder.settlementRuleName')}
            value={formData.ruleName}
            onChange={(e) => setFormData({ ...formData, ruleName: e.target.value })}
          />
          {errors.ruleName && <div className="mg-v2-text-danger mg-v2-text-xs">{errors.ruleName}</div>}
        </div>

        <div className="mg-v2-mb-md">
          <label className="mg-v2-label">{t('erp:IntegratedFinanceDashboard.t_86a04795')}</label>
          <select
            className="mg-v2-select"
            value={formData.businessType}
            onChange={(e) => setFormData({ ...formData, businessType: e.target.value })}
          >
            <option value="">{t('erp:IntegratedFinanceDashboard.t_6a59f428')}</option>
            <option value="CONSULTATION">{t('common:labels.consultation')}</option>
            <option value="EDUCATION">{t('erp:IntegratedFinanceDashboard.t_05c5ced0')}</option>
            <option value="HEALTHCARE">{t('erp:IntegratedFinanceDashboard.t_bbfe9579')}</option>
          </select>
        </div>

        <div className="mg-v2-mb-md">
          <label className="mg-v2-label">
            {t('erp:IntegratedFinanceDashboard.t_6360d03c')} <span className="mg-v2-text-danger">*</span>
          </label>
          <select
            className={`mg-v2-select ${errors.settlementType ? 'mg-v2-input-error' : ''}`}
            value={formData.settlementType}
            onChange={(e) => setFormData({ ...formData, settlementType: e.target.value })}
          >
            <option value="">{t('common.messages.pleaseSelect')}</option>
            <option value="COMMISSION">{t('erp:IntegratedFinanceDashboard.t_34f036ed')}</option>
            <option value="ROYALTY">{t('erp:IntegratedFinanceDashboard.t_6952b7dc')}</option>
            <option value="REVENUE_SHARE">{t('erp:IntegratedFinanceDashboard.t_9cae8188')}</option>
          </select>
          {errors.settlementType && <div className="mg-v2-text-danger mg-v2-text-xs">{errors.settlementType}</div>}
        </div>

        <div className="mg-v2-mb-md">
          <label className="mg-v2-label">
            {t('erp:IntegratedFinanceDashboard.t_9ffa584e')} <span className="mg-v2-text-danger">*</span>
          </label>
          <select
            className={`mg-v2-select ${errors.calculationMethod ? 'mg-v2-input-error' : ''}`}
            value={formData.calculationMethod}
            onChange={(e) => setFormData({ ...formData, calculationMethod: e.target.value })}
          >
            <option value="PERCENTAGE">{t('erp:IntegratedFinanceDashboard.t_7ccb31ed')}</option>
            <option value="FIXED">{t('erp:IntegratedFinanceDashboard.t_c2027705')}</option>
            <option value="TIERED">{t('erp:IntegratedFinanceDashboard.t_3d83aafa')}</option>
          </select>
          {errors.calculationMethod && <div className="mg-v2-text-danger mg-v2-text-xs">{errors.calculationMethod}</div>}
        </div>

        <div className="mg-v2-mb-md">
          <label className="mg-v2-label">
            {t('erp:IntegratedFinanceDashboard.t_e29851ac')} <span className="mg-v2-text-danger">*</span>
          </label>
          <textarea
            className={`mg-v2-input ${errors.calculationParams ? 'mg-v2-input-error' : ''}`}
            rows="6"
            placeholder={
              formData.calculationMethod === 'PERCENTAGE' ? '{"percentage": 10.0}' :
              formData.calculationMethod === 'FIXED' ? '{"amount": 10000}' :
              '{"tiers": [{"min": 0, "max": 1000000, "percentage": 5}, {"min": 1000000, "max": null, "percentage": 10}]}'
            }
            value={formData.calculationParams}
            onChange={(e) => setFormData({ ...formData, calculationParams: e.target.value })}
          />
          {errors.calculationParams && <div className="mg-v2-text-danger mg-v2-text-xs">{errors.calculationParams}</div>}
          <div className="mg-v2-text-xs mg-v2-text-secondary mg-v2-mt-xs">
            {formData.calculationMethod === 'PERCENTAGE' && '예: {"percentage": 10.0}'}
            {formData.calculationMethod === 'FIXED' && '예: {"amount": 10000}'}
            {formData.calculationMethod === 'TIERED' && '예: {"tiers": [{"min": 0, "max": 1000000, "percentage": 5}]}'}
          </div>
        </div>

        <div className="mg-v2-mb-md">
          <label className="mg-v2-label">
            <input
              type="checkbox"
              className="mg-v2-checkbox"
              checked={formData.isActive}
              onChange={(e) => setFormData({ ...formData, isActive: e.target.checked })}
            />
            {t('erp:IntegratedFinanceDashboard.t_bbf831ad')}
          </label>
        </div>
      </div>
      <div className="mg-v2-modal-footer">
        <MGButton
          variant="secondary"
          className={buildErpMgButtonClassName({ variant: 'secondary', size: 'md', loading: false })}
          loading={false}
          loadingText={ERP_MG_BUTTON_LOADING_TEXT}
          onClick={onClose}
          disabled={loading}
        >
          {t('common.actions.cancel')}
        </MGButton>
        <MGButton
          variant="primary"
          className={buildErpMgButtonClassName({ variant: 'primary', size: 'md', loading })}
          onClick={handleSubmit}
          disabled={loading}
          loading={loading}
          loadingText={ERP_MG_BUTTON_LOADING_TEXT}
        >
          {t('common.actions.save')}
        </MGButton>
      </div>
    </UnifiedModal>
  );
};

// 원장 상세 모달 컴포넌트
const LedgerDetailModal = ({ ledger, onClose }) => {
  const { t } = useTranslation(['erp']);
  const [journalEntries, setJournalEntries] = useState([]);
  const [loadingEntries, setLoadingEntries] = useState(false);

  useEffect(() => {
    fetchJournalEntries();
  }, [ledger]);

  const fetchJournalEntries = async() => {
    if (!ledger.accountId || !ledger.periodStart || !ledger.periodEnd) return;
    
    setLoadingEntries(true);
    try {
      // 해당 기간의 분개 목록 조회 (계정 ID 필터링은 백엔드에서 처리)
      const result = await StandardizedApi.get(ERP_API.JOURNAL_ENTRIES);
      if (!isApiEnvelopeFailure(result)) {
        const allEntries = normalizeListPayload(result);
        const entries = allEntries.filter(entry => {
          const entryDate = new Date(entry.entryDate);
          const periodStart = new Date(ledger.periodStart);
          const periodEnd = new Date(ledger.periodEnd);
          return entryDate >= periodStart && entryDate <= periodEnd && 
                 entry.entryStatus === 'POSTED' &&
                 entry.lines?.some(line => line.accountId === ledger.accountId);
        });
        setJournalEntries(entries);
      }
    } catch (err) {
      console.error('Journal entries fetch error:', err);
    } finally {
      setLoadingEntries(false);
    }
  };

  return (
    <UnifiedModal
      isOpen={true}
      onClose={onClose}
      title={t('erp:finance.modalTitle.ledgerDetail')}
      size="large"
      backdropClick={true}
      className="mg-v2-ad-b0kla"
    >
      <div className="mg-v2-form-group">
        <div className="mg-v2-mb-md">
          <label className="mg-v2-label">{t('erp:IntegratedFinanceDashboard.t_e0082da7')}</label>
          <div className="mg-v2-text">{ledger.accountId}</div>
        </div>
        <div className="mg-v2-mb-md">
          <label className="mg-v2-label">{t('erp:IntegratedFinanceDashboard.t_2622331e')}</label>
          <div className="mg-v2-text">{ledger.periodStart} ~ {ledger.periodEnd}</div>
        </div>
        <div className="mg-v2-mb-md">
          <label className="mg-v2-label">{t('erp:IntegratedFinanceDashboard.t_e59c6244')}</label>
          <div className="mg-v2-text">{formatCurrency(ledger.openingBalance || 0)}</div>
        </div>
        <div className="mg-v2-mb-md">
          <label className="mg-v2-label">{t('erp:IntegratedFinanceDashboard.t_b1fe25b7')}</label>
          <div className="mg-v2-text">{formatCurrency(ledger.totalDebit || 0)}</div>
        </div>
        <div className="mg-v2-mb-md">
          <label className="mg-v2-label">{t('erp:IntegratedFinanceDashboard.t_268afd48')}</label>
          <div className="mg-v2-text">{formatCurrency(ledger.totalCredit || 0)}</div>
        </div>
        <div className="mg-v2-mb-md">
          <label className="mg-v2-label">{t('erp:IntegratedFinanceDashboard.t_3c9eb20f')}</label>
          <div className="mg-v2-text mg-v2-font-weight-bold">{formatCurrency(ledger.closingBalance || 0)}</div>
        </div>

        {/* 분개 내역 */}
        <div className="mg-v2-mb-md">
          <label className="mg-v2-label">{t('erp:IntegratedFinanceDashboard.t_1c40f088')}</label>
          {loadingEntries ? (
            <div className="mg-v2-erp-dashboard-block" role="status" aria-live="polite" aria-busy="true">
              <UnifiedLoading type="inline" text={t('erp:finance.loading.ledgerEntries')} />
            </div>
          ) : journalEntries.length > 0 ? (
            <div className="mg-v2-table-container">
              <table className="mg-table" data-label={t('erp:finance.tableCell.historyList')}>
                <thead>
                  <tr>
                    <th>{t('erp:IntegratedFinanceDashboard.t_75618eb6')}</th>
                    <th>{t('erp:IntegratedFinanceDashboard.t_c9059e77')}</th>
                    <th>{t('erp:IntegratedFinanceDashboard.t_1746f4f4')}</th>
                    <th>{t('erp:IntegratedFinanceDashboard.t_e308c65d')}</th>
                    <th>{t('common.labels.description')}</th>
                  </tr>
                </thead>
                <tbody>
                  {journalEntries.map(entry => {
                    const line = entry.lines?.find(l => l.accountId === ledger.accountId);
                    return line ? (
                      <tr key={entry.id}>
                        <td data-label={t('erp:finance.tableCell.entryNumber')}>{entry.entryNumber}</td>
                        <td data-label={t('erp:finance.financialStatements.asOfDate')}>{entry.entryDate}</td>
                        <td data-label={t('erp:finance.tableCell.debit')}>{formatCurrency(line.debitAmount || 0)}</td>
                        <td data-label={t('erp:finance.tableCell.credit')}>{formatCurrency(line.creditAmount || 0)}</td>
                        <td data-label={t('erp:finance.tableCell.description')}>{line.description || entry.description || '-'}</td>
                      </tr>
                    ) : null;
                  })}
                </tbody>
              </table>
            </div>
          ) : (
            <p className="mg-v2-text-center mg-v2-text-secondary">{t('erp:IntegratedFinanceDashboard.t_5374379b')}</p>
          )}
        </div>
      </div>
      <div className="mg-v2-modal-footer">
        <MGButton
          variant="secondary"
          className={buildErpMgButtonClassName({ variant: 'secondary', size: 'md', loading: false })}
          loading={false}
          loadingText={ERP_MG_BUTTON_LOADING_TEXT}
          onClick={onClose}
        >
          {t('common:actions.close')}
        </MGButton>
      </div>
    </UnifiedModal>
  );
};

// 분개 수정 모달 컴포넌트
const JournalEntryEditModal = ({ entry, onClose, onRefresh }) => {
  const { t } = useTranslation(['erp']);
  const [formData, setFormData] = useState({
    entryDate: entry.entryDate || formatLocalDateYmd(new Date()),
    description: entry.description || ''
  });
  const [lines, setLines] = useState(
    entry.lines?.map(line => ({
      accountId: line.accountId?.toString() || '',
      debitAmount: line.debitAmount?.toString() || '',
      creditAmount: line.creditAmount?.toString() || '',
      description: line.description || ''
    })) || [
      { accountId: '', debitAmount: '', creditAmount: '', description: '' },
      { accountId: '', debitAmount: '', creditAmount: '', description: '' }
    ]
  );
  const [loading, setLoading] = useState(false);
  const [errors, setErrors] = useState({});
  const [accountTypes, setAccountTypes] = useState([]);
  const [accountTypesLoading, setAccountTypesLoading] = useState(true);
  const [accountTypesError, setAccountTypesError] = useState(null);

  useEffect(() => {
    let cancelled = false;
    const fetchAccountTypes = async() => {
      setAccountTypesLoading(true);
      setAccountTypesError(null);
      try {
        const response = await StandardizedApi.get(ERP_API.ACCOUNT_TYPES);
        if (cancelled) return;
        const raw = (response && typeof response === 'object' && 'data' in response && response.data != null) ? response.data : response;
        setAccountTypes(Array.isArray(raw) ? raw : []);
      } catch (err) {
        if (!cancelled) {
          setAccountTypesError(err?.message || t('erp:finance.errors.accountTypesFetch'));
          setAccountTypes([]);
        }
      } finally {
        if (!cancelled) setAccountTypesLoading(false);
      }
    };
    fetchAccountTypes();
    return () => { cancelled = true; };
  }, []);

  const calculateTotals = () => {
    const totalDebit = lines.reduce((sum, line) => {
      const amount = parseFloat(line.debitAmount) || 0;
      return sum + amount;
    }, 0);
    const totalCredit = lines.reduce((sum, line) => {
      const amount = parseFloat(line.creditAmount) || 0;
      return sum + amount;
    }, 0);
    return { totalDebit, totalCredit };
  };

  const handleAddLine = () => {
    setLines([...lines, { accountId: '', debitAmount: '', creditAmount: '', description: '' }]);
  };

  const handleRemoveLine = (index) => {
    if (lines.length > 2) {
      setLines(lines.filter((_, i) => i !== index));
    } else {
      notificationManager.show(t('erp:finance.notifications.journalMinTwoLines'), 'warning');
    }
  };

  const handleLineChange = (index, field, value) => {
    const newLines = [...lines];
    newLines[index][field] = value;
    // 차변과 대변은 동시에 입력 불가
    if (field === 'debitAmount' && value) {
      newLines[index].creditAmount = '';
    } else if (field === 'creditAmount' && value) {
      newLines[index].debitAmount = '';
    }
    setLines(newLines);
  };

  const validateForm = () => {
    const newErrors = {};
    
    if (!formData.entryDate) {
      newErrors.entryDate = t('erp:IntegratedFinanceDashboard.t_4edb8370');
    }
    
    if (lines.length < 2) {
      newErrors.lines = t('erp:IntegratedFinanceDashboard.t_7cc8f4a2');
    }
    
    lines.forEach((line, index) => {
      if (!line.accountId) {
        newErrors[`line_${index}_accountId`] = t('erp:IntegratedFinanceDashboard.t_c9ff66ad');
      }
      if (!line.debitAmount && !line.creditAmount) {
        newErrors[`line_${index}_amount`] = t('erp:IntegratedFinanceDashboard.t_e0c855e4');
      }
      if (line.debitAmount && line.creditAmount) {
        newErrors[`line_${index}_amount`] = t('erp:IntegratedFinanceDashboard.t_3f2e9254');
      }
    });
    
    const { totalDebit, totalCredit } = calculateTotals();
    if (totalDebit !== totalCredit) {
      newErrors.balance = t('erp:IntegratedFinanceDashboard.t_06797db7', {
        totalDebit: formatCurrency(totalDebit),
        totalCredit: formatCurrency(totalCredit)
      });
    }
    
    setErrors(newErrors);
    return Object.keys(newErrors).length === 0;
  };

  const handleSubmit = async() => {
    if (!validateForm()) {
      notificationManager.show(t('erp:finance.notifications.formValidateError'), 'error');
      return;
    }

    setLoading(true);
    try {
      const { totalDebit, totalCredit } = calculateTotals();
      
      const requestData = {
        entryDate: formData.entryDate,
        description: formData.description,
        lines: lines.map(line => ({
          accountId: parseInt(line.accountId),
          debitAmount: parseFloat(line.debitAmount) || 0,
          creditAmount: parseFloat(line.creditAmount) || 0,
          description: line.description || ''
        }))
      };

      const result = await StandardizedApi.put(ERP_API.JOURNAL_ENTRY_UPDATE(entry.id), requestData);

      if (isApiEnvelopeFailure(result)) {
        notificationManager.show(result.message || t('erp:finance.notifications.journalUpdateFailed'), 'error');
      } else {
        notificationManager.show(t('erp:finance.notifications.journalUpdateSuccess'), 'success');
        onRefresh();
        onClose();
      }
    } catch (err) {
      console.error('Update entry error:', err);
      notificationManager.show(t('erp:finance.notifications.journalUpdateFailed'), 'error');
    } finally {
      setLoading(false);
    }
  };

  const { totalDebit, totalCredit } = calculateTotals();
  const isBalanced = totalDebit === totalCredit;

  return (
    <UnifiedModal
      isOpen={true}
      onClose={onClose}
      title={t('erp:finance.modalTitle.entryEdit')}
      size="large"
      backdropClick={true}
      className="mg-v2-ad-b0kla"
    >
      <div className="mg-v2-form-group" aria-busy={loading || accountTypesLoading}>
        <div className="mg-v2-mb-md">
          <label className="mg-v2-label">
            {t('erp:IntegratedFinanceDashboard.t_75618eb6')}
          </label>
          <div className="mg-v2-text">{entry.entryNumber}</div>
        </div>
        <div className="mg-v2-mb-md">
          <label className="mg-v2-label">
            {t('erp:IntegratedFinanceDashboard.t_c9059e77')} <span className="mg-v2-text-danger">*</span>
          </label>
          <input
            type="date"
            className={`mg-v2-input ${errors.entryDate ? 'mg-v2-input-error' : ''}`}
            value={formData.entryDate}
            onChange={(e) => setFormData({ ...formData, entryDate: e.target.value })}
          />
          {errors.entryDate && <div className="mg-v2-text-danger mg-v2-text-xs">{errors.entryDate}</div>}
        </div>

        <div className="mg-v2-mb-md">
          <label className="mg-v2-label">{t('common.labels.description')}</label>
          <input
            type="text"
            className="mg-v2-input"
            placeholder={t('erp:finance.inputPlaceholder.entryDescription')}
            value={formData.description}
            onChange={(e) => setFormData({ ...formData, description: e.target.value })}
          />
        </div>

        <div className="mg-v2-mb-md">
          <div className="mg-v2-flex mg-v2-justify-between mg-v2-mb-sm">
            <label className="mg-v2-label">{t('erp:IntegratedFinanceDashboard.t_a7b82e12')}</label>
            <MGButton
              variant="outline"
              size="small"
              className={buildErpMgButtonClassName({ variant: 'outline', size: 'sm', loading: false })}
              loading={false}
              loadingText={ERP_MG_BUTTON_LOADING_TEXT}
              onClick={handleAddLine}
            >
              {t('erp:IntegratedFinanceDashboard.t_e4105b98')}
            </MGButton>
          </div>
          {accountTypesError && (
            <div className="mg-v2-text-danger mg-v2-mb-sm integrated-finance-journal-inline-hint">
              {accountTypesError}
            </div>
          )}
          {!accountTypesError && accountTypes.length === 0 && !accountTypesLoading && (
            <div className="mg-v2-mb-sm integrated-finance-journal-inline-hint--muted">
              {t('erp:IntegratedFinanceDashboard.t_96b6735a')}
            </div>
          )}
          <div className="mg-v2-table-container">
            <table className="mg-table" data-label={t('erp:finance.tableCell.lineInput')}>
              <thead>
                <tr>
                  <th>{t('erp:IntegratedFinanceDashboard.t_e0082da7')}</th>
                  <th>{t('erp:IntegratedFinanceDashboard.t_1746f4f4')}</th>
                  <th>{t('erp:IntegratedFinanceDashboard.t_e308c65d')}</th>
                  <th>{t('common.labels.description')}</th>
                  <th>{t('erp:IntegratedFinanceDashboard.t_9d9bf438')}</th>
                </tr>
              </thead>
              <tbody>
                {lines.map((line, index) => (
                  <tr key={index}>
                    <td data-label={t('erp:finance.tableCell.accountSubject')}>
                      <select
                        className={`mg-v2-input mg-v2-input-sm ${errors[`line_${index}_accountId`] ? 'mg-v2-input-error' : ''}`}
                        value={line.accountId}
                        onChange={(e) => handleLineChange(index, 'accountId', e.target.value)}
                        disabled={accountTypesLoading || !!accountTypesError || accountTypes.length === 0}
                      >
                        <option value="">{t('erp:IntegratedFinanceDashboard.t_8e1a5364')}</option>
                        {accountTypes.map((at) => (
                          <option key={at.accountId} value={String(at.accountId)}>
                            {at.label}
                          </option>
                        ))}
                      </select>
                      {errors[`line_${index}_accountId`] && (
                        <div className="mg-v2-text-danger mg-v2-text-xs">{errors[`line_${index}_accountId`]}</div>
                      )}
                    </td>
                    <td data-label={t('erp:finance.tableCell.debit')}>
                      <input
                        type="number"
                        className={`mg-v2-input mg-v2-input-sm ${errors[`line_${index}_amount`] ? 'mg-v2-input-error' : ''}`}
                        placeholder="0"
                        value={line.debitAmount}
                        onChange={(e) => handleLineChange(index, 'debitAmount', e.target.value)}
                      />
                    </td>
                    <td data-label={t('erp:finance.tableCell.credit')}>
                      <input
                        type="number"
                        className={`mg-v2-input mg-v2-input-sm ${errors[`line_${index}_amount`] ? 'mg-v2-input-error' : ''}`}
                        placeholder="0"
                        value={line.creditAmount}
                        onChange={(e) => handleLineChange(index, 'creditAmount', e.target.value)}
                      />
                      {errors[`line_${index}_amount`] && (
                        <div className="mg-v2-text-danger mg-v2-text-xs">{errors[`line_${index}_amount`]}</div>
                      )}
                    </td>
                    <td data-label={t('erp:finance.tableCell.description')}>
                      <input
                        type="text"
                        className="mg-v2-input mg-v2-input-sm"
                        placeholder={t('erp:finance.inputPlaceholder.lineDescription')}
                        value={line.description}
                        onChange={(e) => handleLineChange(index, 'description', e.target.value)}
                      />
                    </td>
                    <td data-label={t('erp:finance.tableCell.action')}>
                      {lines.length > 2 && (
                        <MGButton
                          variant="danger"
                          size="small"
                          className={buildErpMgButtonClassName({ variant: 'danger', size: 'sm', loading: false })}
                          loading={false}
                          loadingText={ERP_MG_BUTTON_LOADING_TEXT}
                          onClick={() => handleRemoveLine(index)}
                        >
                          {t('common.actions.delete')}
                        </MGButton>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
              <tfoot>
                <tr>
                  <td className="mg-v2-font-weight-bold">{t('erp:IntegratedFinanceDashboard.t_3dcb27ed')}</td>
                  <td className={`mg-v2-font-weight-bold ${isBalanced ? 'mg-v2-text-success' : 'mg-v2-text-danger'}`}>
                    {formatCurrency(totalDebit)}
                  </td>
                  <td className={`mg-v2-font-weight-bold ${isBalanced ? 'mg-v2-text-success' : 'mg-v2-text-danger'}`}>
                    {formatCurrency(totalCredit)}
                  </td>
                  <td colSpan="2">
                    {errors.balance && (
                      <div className="mg-v2-text-danger mg-v2-text-xs">{errors.balance}</div>
                    )}
                    {isBalanced && !errors.balance && (
                      <div className="mg-v2-text-success mg-v2-text-xs">{t('erp:IntegratedFinanceDashboard.t_5850b62d')}</div>
                    )}
                  </td>
                </tr>
              </tfoot>
            </table>
          </div>
        </div>
      </div>
      <div className="mg-v2-modal-footer">
        <MGButton
          variant="secondary"
          className={buildErpMgButtonClassName({ variant: 'secondary', size: 'md', loading: false })}
          loading={false}
          loadingText={ERP_MG_BUTTON_LOADING_TEXT}
          onClick={onClose}
          disabled={loading}
        >
          {t('common.actions.cancel')}
        </MGButton>
        <MGButton
          variant="primary"
          className={buildErpMgButtonClassName({ variant: 'primary', size: 'md', loading })}
          onClick={handleSubmit}
          disabled={loading || !isBalanced}
          loading={loading}
          loadingText={ERP_MG_BUTTON_LOADING_TEXT}
        >
          {t('common.actions.save')}
        </MGButton>
      </div>
    </UnifiedModal>
  );
};

export default IntegratedFinanceDashboard;
