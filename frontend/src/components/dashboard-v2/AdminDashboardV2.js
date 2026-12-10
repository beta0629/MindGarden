/**
 * Admin Dashboard V2 - 신규 아토믹 디자인 기반 대시보드
 * mindgarden-design-system.pen B0KlA + RESPONSIVE_LAYOUT_SPEC 기반
 * AdminDashboard 핵심 기능·위젯·비즈니스 로직 이전
 *
 * @author CoreSolution
 * @since 2025-02-22
 */

import React, { useState, useEffect, useCallback, useMemo, useRef } from 'react';
import { formatDateKeyInZone } from '../../utils/zonedDateTime';
import { selectActiveConsultants } from '../../utils/selectActiveConsultants';
import useMonthlyConsultantCounts from '../../hooks/useMonthlyConsultantCounts';
import useCumulativeMissingConsultationLogs from '../../hooks/useCumulativeMissingConsultationLogs';
import useCumulativeConsultantCounts from '../../hooks/useCumulativeConsultantCounts';
import { useNavigate } from 'react-router-dom';
import { AdminMgmtNavCard, AdminMgmtActionCard } from './molecules/AdminMgmtGridCard';
import notificationManager from '../../utils/notification';
import {
  CONSULTATION_LOG_BODY_ACCESS_STRINGS,
  canAccessConsultationLogBody,
  isConsultationLogBodyManager
} from '../../utils/consultationLogBodyAccess';
import { useConfirm } from '../../hooks/useConfirm';
import { RoleUtils, USER_ROLES } from '../../constants/roles';
import { FaCalendarAlt } from 'react-icons/fa';
import {
  Activity,
  BellRing,
  Brain,
  Calendar,
  CalendarDays,
  CheckCircle,
  ClipboardList,
  Database,
  LayoutDashboard,
  Link2,
  Megaphone,
  Merge,
  MessageCircle,
  Package,
  RefreshCw,
  Settings,
  Shield,
  Sparkles,
  Tags,
  Target,
  UserCog,
  UserRound,
  Users
} from 'lucide-react';
import StatCard from '../ui/Card/StatCard';
import AdminCommonLayout from '../layout/AdminCommonLayout';
import {
  ContentArea,
  ContentHeader,
  ContentSection,
  ContentCard
} from './content';
import { API_BASE_URL } from '../../constants/api';
import { getDefaultApiHeaders } from '../../utils/apiHeaders';
import SpecialtyManagementModal from '../consultant/SpecialtyManagementModal';
import PerformanceMetricsModal from '../statistics/PerformanceMetricsModal';
import RecurringExpenseModal from '../finance/RecurringExpenseModal';
import ErpReportModal from '../erp/ErpReportModal';
import MappingDepositModal from '../admin/mapping/MappingDepositModal';
import SessionExtensionPaymentConfirmModal from '../admin/mapping/SessionExtensionPaymentConfirmModal';
import AdminDashboardMonitoring from '../admin/AdminDashboard/AdminDashboardMonitoring';
import UnifiedModal from '../common/modals/UnifiedModal';
import StandardizedApi from '../../utils/standardizedApi';
import { getConsultantColor } from '../../utils/consultantColor';
import ConsultantCountsBadgeList from '../ui/Schedule/ConsultantCountsBadgeList';
import MissingConsultationLogsList from '../ui/Schedule/MissingConsultationLogsList';
import ConsultationLogModal from '../consultant/ConsultationLogModal';
import {
  buildMissingConsultationLogFallbackRoute,
  resolveMissingLogSchedule
} from '../../utils/missingConsultationLogNavigation';
import KpiFlipCard from '../admin/AdminDashboard/molecules/KpiFlipCard';
import CumulativeConsultantCountsChart from './molecules/CumulativeConsultantCountsChart';
import './molecules/CumulativeConsultantCountsChart.css';
import SessionBurnRateSection from './molecules/SessionBurnRateSection';
import ExpectedVisitsWidget from './ExpectedVisitsWidget';
import WeeklyReservationsWidget from './WeeklyReservationsWidget';
import Chart from '../common/Chart';
import { CHART_TYPES, B0KLA_CHART_BAR_FALLBACK, B0KLA_STATUS_SERIES_COLOR_VARS } from '../../constants/charts';
import { resolveCssColorVarToHex } from '../../utils/resolveCssColorVarToHex';
import AdminDashboardVisualizationGroup from './organisms/AdminDashboardVisualizationGroup';
import {
  AdminMetricsVisualization,
  ManualMatchingQueue,
  DepositPendingList,
  SchedulePendingList
} from '../admin/AdminDashboard/index';
import { useSession } from '../../contexts/SessionContext';
import { useDarkMode } from '../../contexts/DarkModeContext';
import csrfTokenManager from '../../utils/csrfTokenManager';
import { sessionManager } from '../../utils/sessionManager';
import { fetchUserPermissions, PermissionChecks } from '../../utils/permissionUtils';
import { ADMIN_ROUTES } from '../../constants/adminRoutes';
import {
  HIDE_ADMIN_CARD_IDS,
  HIDE_DASHBOARD_MENUS
} from '../../constants/adminDashboardCardVisibility';
import { API_ENDPOINTS } from '../../constants/apiEndpoints';
import { maskEncryptedDisplay } from '../../utils/codeHelper';
import { toSafeNumber, toDisplayString } from '../../utils/safeDisplay';
import MGButton from '../common/MGButton';
import SegmentedTabs from '../common/SegmentedTabs';
import { buildErpMgButtonClassName, ERP_MG_BUTTON_LOADING_TEXT } from '../erp/common/erpMgButtonProps';
import Icon from '../ui/Icon/Icon';
import {
  buildTrendAriaLabel,
  extractSparklineValues
} from './utils/dashboardKpiSparklineUtils';
import { aggregateConsultantSessionBurnRates } from './utils/aggregateConsultantSessionBurnRates';
import { resolveSessionBurnMappingList } from './utils/resolveSessionBurnMappingList';
import { DASHBOARD_CHART_ROLLING_MONTHS } from './utils/dashboardChartPeriodUtils';
import '../../styles/main.css';
import '../../styles/unified-design-tokens.css';
import '../../styles/responsive-layout-tokens.css';
import '../../styles/themes/admin-theme.css';
import '../admin/AdminDashboard/AdminDashboardB0KlA.css';
import '../admin/AdminDashboard/AdminDashboardPipeline.css';
import { useTranslation } from 'react-i18next';
import { filterManualMatchingQueueClients } from '../../utils/manualMatchingQueueUtils';
import {
  DASHBOARD_KPI_IDS,
  DASHBOARD_REFUND_SECTION_CTA_LABEL,
  DASHBOARD_KPI_ZONE_REFRESH_TEST_ID,
  MAPPING_STATUS_ACTIVE,
  ADMIN_DASHBOARD_CLIENTS_WITH_MAPPING_QUERY,
  ADMIN_DASHBOARD_LIST_PAGE,
  ADMIN_SCHEDULES_TENTATIVE_PENDING_QUERY,
  DASHBOARD_SCHEDULE_PENDING_LIST_LOAD_ERROR
} from '../../constants/adminDashboardWidgetConstants';
import {
  adminClientsWithMappingGetAll,
  adminSchedulesListGet,
  buildAdminListUrl,
  adminMappingsListGet,
  adminPendingPaymentMappingsGetAll,
  adminPendingDepositMappingsGetAll,
  adminSessionExtensionPendingPaymentGetAll,
  ADMIN_LIST_DRAIN_PAGE_SIZE
} from '../../api/adminListFetch';
import {
  buildDepositPendingQueue,
  DEPOSIT_QUEUE_REFRESH_EVENT,
  DEPOSIT_SOURCE_TYPES
} from '../../utils/depositPendingQueue';
import {
  aggregatePendingPaymentStats,
  PENDING_PAYMENT_KPI_LABEL
} from '../../utils/pendingPaymentAggregation';
import { SESSION_EXTENSION_UI } from '../../utils/sessionExtensionPending';

// T5 표준화 2026-05-21: API URL → 공유 모듈(buildAdminListUrl) SSOT
const buildAdminDashboardClientsWithMappingUrl = () => buildAdminListUrl(
  API_ENDPOINTS.ADMIN.CLIENTS.WITH_MAPPING_INFO,
  ADMIN_DASHBOARD_CLIENTS_WITH_MAPPING_QUERY
);
// KPI 건수: API_ENDPOINTS.ADMIN.MAPPINGS.STATS
// 회기 소진율 목록: mappings 첫 페이지만 (대시보드 전체 조회 금지)
const ADMIN_DASHBOARD_SESSION_BURN_MAPPINGS_QUERY = Object.freeze({
  page: ADMIN_DASHBOARD_LIST_PAGE,
  size: ADMIN_LIST_DRAIN_PAGE_SIZE
});
const API_ADMIN_CONSULTANT_RATING_STATS = '/api/v1/admin/consultant-rating-stats';
const API_ADMIN_STATISTICS_CONSULTATION_COMPLETION = '/api/v1/admin/statistics/consultation-completion';
const API_ADMIN_STATISTICS_NEW_CLIENTS = API_ENDPOINTS.ADMIN.STATISTICS.NEW_CLIENTS;
const API_ADMIN_STATISTICS_CONSULTATIONS_BY_DOW =
  API_ENDPOINTS.ADMIN.STATISTICS.CONSULTATIONS_BY_DAY_OF_WEEK;
const API_ADMIN_REFUND_STATISTICS = '/api/v1/admin/refund-statistics?period=month';
const API_ADMIN_SCHEDULES_AUTO_COMPLETE = '/api/v1/admin/schedules/auto-complete';
const API_ADMIN_SCHEDULES_AUTO_COMPLETE_WITH_REMINDER = '/api/v1/admin/schedules/auto-complete-with-reminder';
const API_ADMIN_DUPLICATE_MAPPINGS = '/api/v1/admin/duplicate-mappings';
const API_ADMIN_MERGE_DUPLICATE_MAPPINGS = '/api/v1/admin/merge-duplicate-mappings';

const DASHBOARD_CHART_CANVAS_FALLBACK = Object.freeze({
  TICK: 'var(--mg-v2-color-text-primary)',
  GRID: 'var(--mg-v2-color-border-default)',
  TOOLTIP_BACKGROUND: 'var(--mg-v2-color-surface-raised)',
  TOOLTIP_TEXT: 'var(--mg-v2-color-text-primary)',
  LEGEND: 'var(--mg-v2-color-text-primary)'
});


const AdminDashboardV2 = ({ user: propUser }) => {
  const { t } = useTranslation(['admin', 'common']);
  const [confirm, ConfirmModal] = useConfirm();
  const navigate = useNavigate();
  const { user: sessionUser, isLoading: sessionLoading, logout, hasRole } = useSession();
  const { resolved: darkResolved } = useDarkMode();
  const dashboardUser = propUser || sessionUser;

  const canManageClients = hasRole(USER_ROLES.ADMIN) || hasRole(USER_ROLES.STAFF);

  const [flippedKpiId, setFlippedKpiId] = useState(null);

  const handleKpiFlip = useCallback((id) => {
    setFlippedKpiId(prev => prev === id ? null : id);
  }, []);

  const [userPermissions, setUserPermissions] = useState([]);
  const [stats, setStats] = useState({
    totalConsultants: 0,
    totalClients: 0,
    totalMappings: 0,
    activeMappings: 0,
    consultantRatingStats: {
      totalRatings: 0,
      averageScore: 0,
      topConsultants: []
    },
    consultationStats: {
      totalCompleted: 0,
      completionRate: 0,
      completionRateChange: null,
      averageCompletionTime: 0,
      dailyData: [],
      weeklyData: [],
      monthlyData: [],
      yearlyData: [],
      /** 상담사별 완료 건수/완료율 (consultation-completion API statistics) */
      consultantStatistics: []
    }
  });
  const [refundStats, setRefundStats] = useState({
    totalRefundCount: 0,
    totalRefundedSessions: 0,
    totalRefundAmount: 0,
    averageRefundPerCase: 0
  });
  /** 결제 대기 KPI — sidebar PENDING_PAYMENT SSOT */
  const [pendingPaymentStats, setPendingPaymentStats] = useState({
    count: 0,
    totalAmount: 0
  });
  /** 입금 확인 대기 위젯 — PAYMENT_CONFIRMED + 회기추가 (KPI와 분리) */
  const [pendingDepositList, setPendingDepositList] = useState([]);
  const [unassignedClients, setUnassignedClients] = useState([]);
  const [schedulePendingList, setSchedulePendingList] = useState([]);
  const [matchingQueueLoading, setMatchingQueueLoading] = useState(false);
  const [depositModalMapping, setDepositModalMapping] = useState(null);
  const [sessionExtensionPaymentRequest, setSessionExtensionPaymentRequest] = useState(null);
  const [sessionExtensionCancellingId, setSessionExtensionCancellingId] = useState('');
  const [showErpReport, setShowErpReport] = useState(false);
  const [showPerformanceMetrics, setShowPerformanceMetrics] = useState(false);
  const [showSpecialtyManagement, setShowSpecialtyManagement] = useState(false);
  const [showRecurringExpense, setShowRecurringExpense] = useState(false);
  const [todayStats, setTodayStats] = useState({
    totalToday: 0,
    completedToday: 0,
    inProgressToday: 0,
    cancelledToday: 0,
    bookedToday: 0,
    confirmedToday: 0,
    bookedGrowthRate: null,
    totalUsersGrowthRate: null
  });
  const [loading, setLoading] = useState(false);
  /** KPI/통계 구역 개별 새로고침 — layout setLoading 과 분리 */
  const [statsRefreshing, setStatsRefreshing] = useState(false);
  const [newClientStats, setNewClientStats] = useState(null);
  const [consultationsByDow, setConsultationsByDow] = useState(null);
  const [inflowDowLoading, setInflowDowLoading] = useState(false);
  const [showToastState, setShowToastState] = useState(false);
  const [toastMessage, setToastMessage] = useState('');
  const [toastType, setToastType] = useState('success');
  const [autoCompleteLoading, setAutoCompleteLoading] = useState(false);
  const [autoCompleteWithReminderLoading, setAutoCompleteWithReminderLoading] = useState(false);
  const [mergeDuplicateLoading, setMergeDuplicateLoading] = useState(false);
  /** 상담사 별 통합데이터 뷰: 'table' | 'graph' | 'progress', 기본 프로그레스 바 */
  const [integratedDataView, setIntegratedDataView] = useState('progress');
  /** 상담사 통합데이터 집계 기간: 'all' | 'month' | 'year'. TODO: 년도별은 현재 전체와 동일 동작. consultation-completion에 year 파라미터 지원 시 연동 예정 (ADMIN_DASHBOARD_V2_INTEGRATED_DATA_PERIOD_AND_RANK_PULSE_PLAN Phase 1). */
  const [integratedDataPeriodType, setIntegratedDataPeriodType] = useState('all');
  const [integratedDataYear, setIntegratedDataYear] = useState(() => new Date().getFullYear());
  const [integratedDataMonth, setIntegratedDataMonth] = useState(() => new Date().getMonth() + 1);
  /** 기간별 consultation-completion 결과(월별 선택 시 전용) */
  const [integratedDataConsultationStats, setIntegratedDataConsultationStats] = useState(null);
  /** 순위 변동 펄스: 상승/하락한 consultantId Set */
  const [integratedDataRankUpSet, setIntegratedDataRankUpSet] = useState(() => new Set());
  const [integratedDataRankDownSet, setIntegratedDataRankDownSet] = useState(() => new Set());
  const previousRankByConsultantIdRef = useRef(new Map());
  /**
   * §D 회기 소진율 — mappings 첫 페이지(최대 ADMIN_LIST_DRAIN_PAGE_SIZE) 기준.
   * 건수 KPI(mappings/stats)와 분리. 집계 전에는 빈 배열.
   */
  const [mappingsListForSessionBurn, setMappingsListForSessionBurn] = useState([]);

  /**
   * R6 (2026-06-06) Phase 3-B — 「상담사 별 통합데이터」 카드 확장.
   * - §A 누적: 집계 기간이 '전체' 일 때만 노출 (전체 기간 SSOT — useCumulativeConsultantCounts)
   * - §B 월별: 집계 기간이 '월별' 일 때만 노출 (integratedDataYear/Month — 사용자 선택 월)
   * - §C 누락: 모든 탭에서 항상 노출, «지난 일정» 전체 누적 기준 (월 경계 비의존).
   *   현재 월만 조회하면 월초에 이전 달 누락 건이 사라지는 버그가 있어 누적 SSOT로 통일.
   * - §D 회기 소진율: ACTIVE 매핑 used/total 가중 집계 (기간 독립 스냅샷).
   *
   * 캐시·tenantId 리셋·cancelled race 패턴은 hook 내부에서 보존.
   */
  const { counts: cumulativeConsultantCounts } = useCumulativeConsultantCounts();
  const { counts: monthlyConsultantCountsForCard } = useMonthlyConsultantCounts(
    integratedDataPeriodType === 'month' ? integratedDataYear : null,
    integratedDataPeriodType === 'month' ? integratedDataMonth : null
  );
  const { items: missingConsultationLogsForCard } = useCumulativeMissingConsultationLogs();
  const [missingLogModalSchedule, setMissingLogModalSchedule] = useState(null);
  const [missingLogModalOpen, setMissingLogModalOpen] = useState(false);
  const [missingLogChipResolving, setMissingLogChipResolving] = useState(false);

  const handleMissingLogDateChipClick = useCallback(async({
    consultantId,
    date,
    scheduleId,
    clientId
  }) => {
    if (missingLogChipResolving) {
      return;
    }
    if (!canAccessConsultationLogBody(dashboardUser)) {
      notificationManager.info(CONSULTATION_LOG_BODY_ACCESS_STRINGS.RESTRICTED);
      return;
    }
    setMissingLogChipResolving(true);
    try {
      const resolved = await resolveMissingLogSchedule({
        consultantId,
        date,
        scheduleId,
        clientId,
        userId: dashboardUser?.id,
        userRole: dashboardUser?.role
      });
      if (resolved?.id != null) {
        setMissingLogModalSchedule(resolved);
        setMissingLogModalOpen(true);
        return;
      }
      notificationManager.warning(
        t('admin:dashboard.consultationStats.missingLogScheduleNotFound', {
          defaultValue: '해당 날짜의 일정을 찾지 못했습니다. 상담일지 조회로 이동합니다.'
        })
      );
      navigate(buildMissingConsultationLogFallbackRoute({
        consultantId,
        date,
        scheduleId,
        clientId
      }));
    } catch (err) {
      console.warn('상담일지 누락 칩 → 스케줄 조회 실패:', err);
      notificationManager.error(
        t('admin:dashboard.consultationStats.missingLogOpenFailed', {
          defaultValue: '상담일지 작성 화면을 열지 못했습니다.'
        })
      );
      navigate(buildMissingConsultationLogFallbackRoute({
        consultantId,
        date,
        scheduleId,
        clientId
      }));
    } finally {
      setMissingLogChipResolving(false);
    }
  }, [missingLogChipResolving, navigate, t, dashboardUser]);

  const handleMissingLogModalClose = useCallback(() => {
    setMissingLogModalOpen(false);
    setMissingLogModalSchedule(null);
  }, []);

  const handleMissingLogModalSave = useCallback(() => {
    handleMissingLogModalClose();
  }, [handleMissingLogModalClose]);

  const [searchValue, setSearchValue] = useState('');
  /** 헤더 통합 검색(placeholder 전용, 라우트/메뉴 연동 없음) */
  /** 통합데이터 차트용 완료 시리즈 색상 (CSS 변수 resolved) */
  const [statusSeriesColors, setStatusSeriesColors] = useState({
    booked: B0KLA_CHART_BAR_FALLBACK.BORDER,
    inProgress: B0KLA_CHART_BAR_FALLBACK.FILL,
    completed: B0KLA_CHART_BAR_FALLBACK.BORDER
  });
  const [chartCanvasTheme, setChartCanvasTheme] = useState({
    tick: DASHBOARD_CHART_CANVAS_FALLBACK.TICK,
    grid: DASHBOARD_CHART_CANVAS_FALLBACK.GRID,
    tooltipBg: DASHBOARD_CHART_CANVAS_FALLBACK.TOOLTIP_BACKGROUND,
    tooltipText: DASHBOARD_CHART_CANVAS_FALLBACK.TOOLTIP_TEXT,
    legend: DASHBOARD_CHART_CANVAS_FALLBACK.LEGEND
  });
  const isInitialized = useRef(false);
  /** 초기 로드 완료 후 loadStats는 layout blank(setLoading) 없이 silent 갱신 */
  const hasLoadedStatsOnceRef = useRef(false);
  /** loadStats deps를 [showToast]로 유지하면서 최신 미배정 로더를 호출 */
  const loadUnassignedClientsAndConsultantsRef = useRef(null);

  /** B0KlA 상태 시리즈·축 색상: CSS 변수를 resolved 값으로 읽어 Canvas에 전달 */
  useEffect(() => {
    const bookedResolved = resolveCssColorVarToHex(
      B0KLA_STATUS_SERIES_COLOR_VARS.BOOKED,
      resolveCssColorVarToHex(
        B0KLA_STATUS_SERIES_COLOR_VARS.BOOKED_FALLBACK,
        B0KLA_CHART_BAR_FALLBACK.BORDER
      )
    );
    const inProgressResolved = resolveCssColorVarToHex(
      B0KLA_STATUS_SERIES_COLOR_VARS.IN_PROGRESS,
      resolveCssColorVarToHex(
        B0KLA_STATUS_SERIES_COLOR_VARS.IN_PROGRESS_FALLBACK,
        B0KLA_CHART_BAR_FALLBACK.FILL
      )
    );
    const completedResolved = resolveCssColorVarToHex(
      B0KLA_STATUS_SERIES_COLOR_VARS.COMPLETED,
      resolveCssColorVarToHex(
        B0KLA_STATUS_SERIES_COLOR_VARS.COMPLETED_FALLBACK,
        B0KLA_CHART_BAR_FALLBACK.FILL
      )
    );
    setStatusSeriesColors({
      booked: bookedResolved,
      inProgress: inProgressResolved,
      completed: completedResolved
    });
    setChartCanvasTheme({
      tick: resolveCssColorVarToHex(
        '--mg-v2-color-text-primary',
        DASHBOARD_CHART_CANVAS_FALLBACK.TICK
      ),
      grid: resolveCssColorVarToHex(
        '--mg-v2-color-border-default',
        DASHBOARD_CHART_CANVAS_FALLBACK.GRID
      ),
      tooltipBg: resolveCssColorVarToHex(
        '--mg-v2-color-surface-raised',
        DASHBOARD_CHART_CANVAS_FALLBACK.TOOLTIP_BACKGROUND
      ),
      tooltipText: resolveCssColorVarToHex(
        '--mg-v2-color-text-primary',
        DASHBOARD_CHART_CANVAS_FALLBACK.TOOLTIP_TEXT
      ),
      legend: resolveCssColorVarToHex(
        '--mg-v2-color-text-primary',
        DASHBOARD_CHART_CANVAS_FALLBACK.LEGEND
      )
    });
  }, [darkResolved]);

  const chartJsScaleOptions = useMemo(
    () => ({
      x: {
        grid: { display: false },
        ticks: { maxRotation: 0, font: { size: 11 }, color: chartCanvasTheme.tick }
      },
      y: {
        beginAtZero: true,
        ticks: { stepSize: 1, color: chartCanvasTheme.tick },
        grid: { color: chartCanvasTheme.grid }
      }
    }),
    [chartCanvasTheme]
  );

  const chartJsTooltipOptions = useMemo(
    () => ({
      backgroundColor: chartCanvasTheme.tooltipBg,
      titleColor: chartCanvasTheme.tooltipText,
      bodyColor: chartCanvasTheme.tooltipText,
      borderColor: chartCanvasTheme.grid,
      borderWidth: 1
    }),
    [chartCanvasTheme]
  );

  const loadTodayStats = useCallback(async() => {
    const user = propUser || sessionUser;
    if (!user?.role) return;
    try {
      const headers = { 'Content-Type': 'application/json', ...getDefaultApiHeaders() };
      const response = await fetch(
        `${API_BASE_URL}/api/v1/schedules/today/statistics?userRole=${user.role}`,
        { method: 'GET', headers, credentials: 'include' }
      );
      if (response.ok) {
        const data = await response.json();
        const payload = data?.data != null ? data.data : data;
        setTodayStats({
          totalToday: payload.totalToday ?? 0,
          completedToday: payload.completedToday ?? 0,
          inProgressToday: payload.inProgressToday ?? 0,
          cancelledToday: payload.cancelledToday ?? 0,
          bookedToday: payload.bookedToday ?? 0,
          confirmedToday: payload.confirmedToday ?? 0,
          bookedGrowthRate: payload.bookedGrowthRate != null ? payload.bookedGrowthRate : null,
          totalUsersGrowthRate: payload.totalUsersGrowthRate != null ? payload.totalUsersGrowthRate : null
        });
      }
    } catch (error) {
      console.error('오늘의 통계 로드 실패:', error);
    }
  }, [propUser, sessionUser]);

  useEffect(() => {
    const urlParams = new URLSearchParams(window.location.search);
    const oauth = urlParams.get('oauth');
    if (oauth === 'success') {
      const userInfo = {
        id: parseInt(urlParams.get('userId')) || 0,
        email: urlParams.get('email') || '',
        name: decodeURIComponent(urlParams.get('name') || ''),
        nickname: decodeURIComponent(urlParams.get('nickname') || ''),
        role: urlParams.get('role') || USER_ROLES.ADMIN,
        profileImageUrl: decodeURIComponent(urlParams.get('profileImage') || ''),
        provider: urlParams.get('provider') || 'UNKNOWN'
      };
      sessionManager.setUser(userInfo, null);
      const cleanUrl = window.location.origin + window.location.pathname;
      window.history.replaceState({}, document.title, cleanUrl);
      sessionManager.checkSession(true);
      return;
    }
    if (isInitialized.current) return;
    const initializeDashboard = async() => {
      try {
        await fetchUserPermissions(setUserPermissions);
        loadTodayStats();
        isInitialized.current = true;
      } catch (error) {
        console.error('AdminDashboardV2 초기화 실패:', error);
        setUserPermissions([]);
        isInitialized.current = true;
      }
    };
    initializeDashboard();
  }, []);

  const showToast = useCallback((message, type = 'success') => {
    setToastMessage(message);
    setToastType(type);
    setShowToastState(true);
    setTimeout(() => setShowToastState(false), 3000);
  }, []);

  /**
   * 대시보드 통계 로드.
   * @param {{ silent?: boolean }} [options] - silent면 AdminCommonLayout loading blank 없이 부분 갱신
   *   (초기 로드 이후·refresh 이벤트·visibilitychange는 기본 silent)
   */
  const loadStats = useCallback(async(options = {}) => {
    const silent = options.silent === true || hasLoadedStatsOnceRef.current;
    if (!silent) {
      setLoading(true);
      setInflowDowLoading(true);
    }
    try {
      const headers = { 'Content-Type': 'application/json', ...getDefaultApiHeaders() };
      /** fetch 실패(rejected) 시 res.ok 체크를 통과하지 않도록 쓰는 더미 */
      const dummyFailedResponse = () => ({ ok: false, json: () => Promise.resolve({}) });
      const settled = await Promise.allSettled([
        fetch(`/api/v1/admin/consultants/with-vacation?date=${formatDateKeyInZone()}`, { headers, credentials: 'include' }),
        fetch(buildAdminDashboardClientsWithMappingUrl(), { headers, credentials: 'include' }),
        StandardizedApi.get(API_ENDPOINTS.ADMIN.MAPPINGS.STATS),
        fetch(API_ADMIN_CONSULTANT_RATING_STATS, { headers, credentials: 'include' }),
        StandardizedApi.get(API_ADMIN_STATISTICS_CONSULTATION_COMPLETION),
        StandardizedApi.get(API_ADMIN_STATISTICS_NEW_CLIENTS, { months: DASHBOARD_CHART_ROLLING_MONTHS }),
        StandardizedApi.get(API_ADMIN_STATISTICS_CONSULTATIONS_BY_DOW, { months: DASHBOARD_CHART_ROLLING_MONTHS }),
        adminMappingsListGet(ADMIN_DASHBOARD_SESSION_BURN_MAPPINGS_QUERY)
      ]);
      const consultantsRes = settled[0].status === 'fulfilled' ? settled[0].value : dummyFailedResponse();
      const clientsRes = settled[1].status === 'fulfilled' ? settled[1].value : dummyFailedResponse();
      const mappingStatsPayload =
        settled[2].status === 'fulfilled' ? settled[2].value : null;
      const ratingRes = settled[3].status === 'fulfilled' ? settled[3].value : dummyFailedResponse();
      const consultationPayload =
        settled[4].status === 'fulfilled' ? settled[4].value : null;
      const newClientsPayload =
        settled[5].status === 'fulfilled' ? settled[5].value : null;
      const dowPayload =
        settled[6].status === 'fulfilled' ? settled[6].value : null;
      const mappingsListPayload =
        settled[7].status === 'fulfilled' ? settled[7].value : null;

      // [Dashboard Charts] consultation-completion 호출 결과(상담 현황 추이/예약 vs 완료 차트용)
      if (settled[4].status === 'rejected') {
        console.warn('[Dashboard Charts] consultation-completion 요청 실패 (rejected):', settled[4].reason);
      } else {
        console.log('[Dashboard Charts] consultation-completion 응답:', {
          ok: consultationPayload != null,
          hasMonthly: Array.isArray(consultationPayload?.monthlyData),
          hasDaily: Array.isArray(consultationPayload?.dailyData)
        });
      }

      let totalConsultants = 0;
      let totalClients = 0;
      let totalMappings = 0;
      let activeMappings = 0;
      let consultantRatingStats = { totalRatings: 0, averageScore: 0, topConsultants: [] };
      let consultationStats = {
        totalCompleted: 0,
        completionRate: 0,
        averageCompletionTime: 0,
        dailyData: [],
        weeklyData: [],
        monthlyData: [],
        yearlyData: [],
        consultantStatistics: []
      };

      if (consultantsRes.ok) {
        const d = await consultantsRes.json();
        // with-vacation count는 비활성 포함 — KPI는 활성만
        const raw = Array.isArray(d?.data)
          ? d.data
          : (d?.data?.consultants || d?.consultants || []);
        totalConsultants = selectActiveConsultants(raw).length;
      }
      // P0-a: with-mapping-info 응답의 count만 KPI. 매칭 큐는 전용 로더가 채운다.
      if (clientsRes.ok) {
        const d = await clientsRes.json();
        totalClients = d?.data?.count || d?.count || 0;
      }
      const loadMatchingQueue = loadUnassignedClientsAndConsultantsRef.current;
      if (typeof loadMatchingQueue === 'function') {
        await loadMatchingQueue();
      }
      if (mappingStatsPayload != null) {
        const statsData = mappingStatsPayload?.data != null
          ? mappingStatsPayload.data
          : mappingStatsPayload;
        totalMappings = Number(statsData?.totalMappings) || 0;
        activeMappings = Number(statsData?.activeMappings) || 0;
      }
      setMappingsListForSessionBurn(resolveSessionBurnMappingList(mappingsListPayload));
      if (ratingRes.ok) {
        const d = await ratingRes.json();
        if (d.success && d.data) {
          consultantRatingStats = {
            totalRatings: d.data.totalRatings || 0,
            averageScore: d.data.averageScore || 0,
            topConsultants: d.data.topConsultants || []
          };
        }
      }
      if (consultationPayload != null) {
        const payload =
          consultationPayload?.data != null ? consultationPayload.data : consultationPayload;
        consultationStats = {
          totalCompleted: payload.totalCompleted ?? 0,
          completionRate: payload.completionRate ?? 0,
          completionRateChange: payload.completionRateChange != null ? payload.completionRateChange : null,
          averageCompletionTime: payload.averageCompletionTime ?? 0,
          dailyData: Array.isArray(payload.dailyData) ? payload.dailyData : [],
          weeklyData: Array.isArray(payload.weeklyData) ? payload.weeklyData : [],
          monthlyData: Array.isArray(payload.monthlyData) ? payload.monthlyData : [],
          yearlyData: Array.isArray(payload.yearlyData) ? payload.yearlyData : [],
          consultantStatistics: Array.isArray(payload.statistics) ? payload.statistics : []
        };
        console.log('[Dashboard Charts] consultation-completion payload:', {
          dailyDataLength: consultationStats.dailyData?.length ?? 0,
          weeklyDataLength: consultationStats.weeklyData?.length ?? 0,
          monthlyDataLength: consultationStats.monthlyData?.length ?? 0,
          yearlyDataLength: consultationStats.yearlyData?.length ?? 0,
          monthlySample: consultationStats.monthlyData?.[0],
          weeklySample: consultationStats.weeklyData?.[0]
        });
      } else {
        console.warn('[Dashboard Charts] consultation-completion 응답이 없어 차트 데이터를 미적용');
      }

      if (newClientsPayload != null) {
        const payload =
          newClientsPayload?.data != null ? newClientsPayload.data : newClientsPayload;
        setNewClientStats({
          items: Array.isArray(payload?.items) ? payload.items : [],
          growthRate: payload?.growthRate != null ? Number(payload.growthRate) : null
        });
      } else {
        setNewClientStats({ items: [], growthRate: null });
      }

      if (dowPayload != null) {
        const payload = dowPayload?.data != null ? dowPayload.data : dowPayload;
        setConsultationsByDow({
          items: Array.isArray(payload?.items) ? payload.items : [],
          peakDayOfWeek: payload?.peakDayOfWeek != null
            ? Number(payload.peakDayOfWeek)
            : null,
          peakCount: payload?.peakCount != null ? Number(payload.peakCount) : null
        });
      } else {
        setConsultationsByDow({ items: [], peakDayOfWeek: null, peakCount: null });
      }

      setStats({
        totalConsultants,
        totalClients,
        totalMappings,
        activeMappings,
        consultantRatingStats,
        consultationStats
      });
    } catch (error) {
      console.error('통계 데이터 로드 실패:', error);
      showToast('통계 데이터 로드에 실패했습니다.', 'danger');
    } finally {
      hasLoadedStatsOnceRef.current = true;
      if (!silent) {
        setInflowDowLoading(false);
        setLoading(false);
      }
    }
  }, [showToast]);

  // PR-O: refund-statistics / duplicate-mappings 는 ADMIN-only — STAFF 호출 스킵 (콘솔 403 방지)
  const loadRefundStats = useCallback(async() => {
    const viewer = propUser || sessionUser;
    if (!RoleUtils.isAdmin(viewer)) {
      return;
    }
    try {
      const headers = { 'Content-Type': 'application/json', ...getDefaultApiHeaders() };
      const response = await fetch(API_ADMIN_REFUND_STATISTICS, { headers, credentials: 'include' });
      if (response.ok) {
        const data = await response.json();
        const summary = data?.data?.summary ?? data?.summary;
        if (summary) {
          setRefundStats({
            totalRefundCount: summary.totalRefundCount ?? 0,
            totalRefundedSessions: summary.totalRefundedSessions ?? 0,
            totalRefundAmount: summary.totalRefundAmount ?? 0,
            averageRefundPerCase: summary.averageRefundPerCase ?? 0
          });
        }
      }
    } catch (error) {
      console.error('환불 통계 로드 실패:', error);
    }
  }, [propUser, sessionUser]);

  const loadUnassignedClientsAndConsultants = useCallback(async() => {
    setMatchingQueueLoading(true);
    try {
      const clientsRes = await adminClientsWithMappingGetAll();
      const clientsRaw = clientsRes?.clients ?? clientsRes?.data?.clients ?? [];
      const clients = Array.isArray(clientsRaw) ? clientsRaw : [];
      const unassigned = filterManualMatchingQueueClients(clients);
      setUnassignedClients(unassigned);
    } catch (error) {
      console.error('미배정 내담자 로드 실패:', error);
      notificationManager.error(error?.message || t('admin:dashboard.error.unassignedLoad'));
      setUnassignedClients([]);
    } finally {
      setMatchingQueueLoading(false);
    }
  }, [t]);

  loadUnassignedClientsAndConsultantsRef.current = loadUnassignedClientsAndConsultants;

  /**
   * 결제 대기 KPI — GET pending-payment only (sidebar PENDING_PAYMENT SSOT).
   * PAYMENT_CONFIRMED / 회기추가 입금대기는 포함하지 않음.
   */
  const loadPendingPaymentStats = useCallback(async() => {
    try {
      const mappingData = await adminPendingPaymentMappingsGetAll();
      const { count, totalAmount } = aggregatePendingPaymentStats(mappingData);
      setPendingPaymentStats({ count, totalAmount });
    } catch (error) {
      console.error('결제 대기 통계 로드 실패:', error);
      notificationManager.error(
        error?.message || t('admin:dashboard.error.pendingPaymentLoad')
      );
      setPendingPaymentStats({ count: 0, totalAmount: 0 });
    }
  }, [t]);

  /**
   * 입금 확인 대기 위젯 — pending-deposit + session-extension (KPI와 별도 라벨).
   */
  const loadPendingDepositQueue = useCallback(async() => {
    try {
      const [mappingData, extensionData] = await Promise.all([
        adminPendingDepositMappingsGetAll(),
        adminSessionExtensionPendingPaymentGetAll()
      ]);
      const rawMappings = mappingData?.mappings
        ?? mappingData?.data?.mappings
        ?? (Array.isArray(mappingData) ? mappingData : []);
      const rawExtensions = extensionData?.requests
        ?? extensionData?.data?.requests
        ?? (Array.isArray(extensionData) ? extensionData : []);
      const pendingList = buildDepositPendingQueue(
        Array.isArray(rawMappings) ? rawMappings : [],
        Array.isArray(rawExtensions) ? rawExtensions : []
      );
      setPendingDepositList(pendingList);
    } catch (error) {
      console.error('입금 확인 대기 목록 로드 실패:', error);
      notificationManager.error(error?.message || t('admin:dashboard.error.pendingDepositLoad'));
      setPendingDepositList([]);
    }
  }, [t]);

  const loadPendingPaymentAndDepositSections = useCallback(async() => {
    await Promise.all([
      loadPendingPaymentStats(),
      loadPendingDepositQueue()
    ]);
  }, [loadPendingPaymentStats, loadPendingDepositQueue]);

  /**
   * KPI/통계 구역 개별 새로고침.
   * silent loadStats만 사용 — AdminCommonLayout blank/전체 loading 금지.
   */
  const handleKpiStatsRefresh = useCallback(async() => {
    setStatsRefreshing(true);
    try {
      await Promise.all([
        loadStats({ silent: true }),
        loadTodayStats(),
        loadPendingPaymentAndDepositSections()
      ]);
    } finally {
      setStatsRefreshing(false);
    }
  }, [loadStats, loadTodayStats, loadPendingPaymentAndDepositSections]);

  const loadSchedulePendingList = useCallback(async() => {
    try {
      const data = await adminSchedulesListGet(ADMIN_SCHEDULES_TENTATIVE_PENDING_QUERY);
      const rawSchedules =
        data?.schedules ?? data?.data?.schedules ?? (Array.isArray(data) ? data : []);
      const tentativeList = Array.isArray(rawSchedules) ? rawSchedules : [];
      setSchedulePendingList(tentativeList);
    } catch (error) {
      console.error('가예약 목록 로드 실패:', error);
      notificationManager.error(error?.message || DASHBOARD_SCHEDULE_PENDING_LIST_LOAD_ERROR);
      setSchedulePendingList([]);
    }
  }, []);

  const refreshAfterDepositConfirmation = useCallback(async() => {
    await Promise.all([
      loadPendingPaymentAndDepositSections(),
      loadStats()
    ]);
    window.dispatchEvent(new CustomEvent(DEPOSIT_QUEUE_REFRESH_EVENT));
  }, [loadPendingPaymentAndDepositSections, loadStats]);

  const handleDepositPendingAction = useCallback((item) => {
    if (item.sourceType === DEPOSIT_SOURCE_TYPES.SESSION_EXTENSION) {
      setSessionExtensionPaymentRequest(item);
      return;
    }
    setDepositModalMapping({ ...item, id: item.sourceId });
  }, []);

  const cancelSessionExtensionRequest = useCallback(async(item) => {
    const requestId = item?.sourceId ?? item?.id;
    if (requestId == null) {
      return false;
    }
    const confirmed = await confirm({
      message: SESSION_EXTENSION_UI.CANCEL_CONFIRM_MESSAGE,
      variant: 'danger'
    });
    if (!confirmed) {
      return false;
    }
    setSessionExtensionCancellingId(String(item.id ?? requestId));
    try {
      const result = await StandardizedApi.post(
        API_ENDPOINTS.ADMIN.SESSION_EXTENSIONS.CANCEL(requestId),
        { reason: SESSION_EXTENSION_UI.CANCEL_REASON }
      );
      if (result?.success === false) {
        throw new Error(result.message || '회기 추가 요청 취소에 실패했습니다.');
      }
      notificationManager.success(SESSION_EXTENSION_UI.CANCEL_SUCCESS);
      setSessionExtensionPaymentRequest(null);
      await refreshAfterDepositConfirmation();
      return true;
    } catch (error) {
      console.error('회기 추가 요청 취소 실패:', error);
      notificationManager.error(
        error?.message || '회기 추가 요청 취소에 실패했습니다.'
      );
      return false;
    } finally {
      setSessionExtensionCancellingId('');
    }
  }, [confirm, refreshAfterDepositConfirmation]);

  const handleDepositPendingCancel = useCallback((item) => {
    cancelSessionExtensionRequest(item);
  }, [cancelSessionExtensionRequest]);

  const handleAutoCompleteSchedules = async() => {
    setAutoCompleteLoading(true);
    try {
      const response = await csrfTokenManager.post(API_ADMIN_SCHEDULES_AUTO_COMPLETE);
      if (response.ok) {
        const result = await response.json();
        showToast(result.message || t('admin:dashboard.autoComplete.success'));
        loadStats();
      } else {
        const err = await response.json();
        showToast(err.message || t('admin:dashboard.autoComplete.failed'), 'danger');
      }
    } catch (error) {
      console.error('스케줄 자동 완료 처리 실패:', error);
      showToast(t('admin:dashboard.autoComplete.failed'), 'danger');
    } finally {
      setAutoCompleteLoading(false);
    }
  };

  const handleAutoCompleteWithReminder = async() => {
    setAutoCompleteWithReminderLoading(true);
    try {
      const response = await csrfTokenManager.post(
        API_ADMIN_SCHEDULES_AUTO_COMPLETE_WITH_REMINDER
      );
      if (response.ok) {
        const result = await response.json();
        showToast(result.message || t('admin:dashboard.autoCompleteReminder.success'));
        loadStats();
      } else {
        const err = await response.json();
        showToast(err.message || t('admin:dashboard.autoCompleteReminder.failed'), 'danger');
      }
    } catch (error) {
      console.error('스케줄 자동 완료 처리 및 알림 실패:', error);
      showToast(t('admin:dashboard.autoCompleteReminder.failed'), 'danger');
    } finally {
      setAutoCompleteWithReminderLoading(false);
    }
  };

  const handleMergeDuplicateMappings = async() => {
    // PR-O: duplicate-mappings GET·merge 는 ADMIN-only — STAFF 는 호출하지 않음
    if (!RoleUtils.isAdmin(propUser || sessionUser)) {
      return;
    }
    setMergeDuplicateLoading(true);
    try {
      const checkResponse = await fetch(API_ADMIN_DUPLICATE_MAPPINGS);
      if (!checkResponse.ok) {
        showToast(t('admin:dashboard.duplicate.fetchFailed'), 'danger');
        return;
      }
      const checkResult = await checkResponse.json();
      if (checkResult.count === 0) {
        showToast(t('admin:dashboard.duplicate.empty'));
        return;
      }
      const confirmed = await confirm({
        message: t('admin:dashboard.duplicate.confirmMerge', { count: checkResult.count }),
        variant: 'warning'
      });
      if (!confirmed) return;
      const response = await csrfTokenManager.post(API_ADMIN_MERGE_DUPLICATE_MAPPINGS);
      if (response.ok) {
        const result = await response.json();
        showToast(result.message || t('admin:dashboard.duplicate.mergeSuccess'));
        loadStats();
        if (!HIDE_DASHBOARD_MENUS) {
          loadRefundStats();
        }
      } else {
        const err = await response.json();
        showToast(err.message || t('admin:dashboard.duplicate.mergeFailed'), 'danger');
      }
    } catch (error) {
      console.error('중복 매칭 통합 실패:', error);
      showToast('중복 배정 통합에 실패했습니다.', 'danger');
    } finally {
      setMergeDuplicateLoading(false);
    }
  };

  useEffect(() => {
    loadStats();
    // P0-b: 숨김 환불 위젯용 API는 마운트에서 호출하지 않음
    if (!HIDE_DASHBOARD_MENUS) {
      loadRefundStats();
    }
    loadPendingPaymentAndDepositSections();
    loadSchedulePendingList();
    // P0-a: 매칭 큐는 loadStats가 부르는 전용 로더가 채운다 (마운트에서 중복 호출 금지)
    // P0-c: today/statistics는 세션 준비 effect + refresh 핸들러에서만 호출
  }, [
    loadStats,
    loadRefundStats,
    loadPendingPaymentAndDepositSections,
    loadSchedulePendingList
  ]);

  /** 상담사/내담자 등록·예약 확정 등 시 KPI/today/대기 섹션만 silent refetch (layout blank 금지) */
  useEffect(() => {
    const handler = () => {
      loadStats({ silent: true });
      loadTodayStats();
      loadSchedulePendingList();
      loadPendingPaymentAndDepositSections();
    };
    window.addEventListener('admin-dashboard-refresh-stats', handler);
    return () => window.removeEventListener('admin-dashboard-refresh-stats', handler);
  }, [loadStats, loadTodayStats, loadSchedulePendingList, loadPendingPaymentAndDepositSections]);

  /** 탭 포커스 복귀 시 KPI silent 재조회 (layout loading 금지) */
  useEffect(() => {
    const handler = () => {
      if (document.visibilityState === 'visible') {
        loadStats({ silent: true });
      }
    };
    document.addEventListener('visibilitychange', handler);
    return () => document.removeEventListener('visibilitychange', handler);
  }, [loadStats]);

  /** 세션 준비 시 오늘 통계 로드 보장 (첫 로딩에 sessionUser 지연으로 loadTodayStats 미호출 방지) */
  useEffect(() => {
    if (sessionLoading) return;
    const user = propUser || sessionUser;
    if (user?.role) loadTodayStats();
  }, [sessionLoading, propUser, sessionUser, loadTodayStats]);

  /** 상담사 통합데이터 전용: 월별 선택 시 consultation-completion?period=YYYY-MM 호출 */
  useEffect(() => {
    if (integratedDataPeriodType !== 'month') {
      setIntegratedDataConsultationStats(null);
      return;
    }
    let cancelled = false;
    const period = `${integratedDataYear}-${String(integratedDataMonth).padStart(2, '0')}`;
    StandardizedApi.get(API_ADMIN_STATISTICS_CONSULTATION_COMPLETION, { period })
      .then((d) => {
        if (cancelled) return;
        const payload = d?.data != null ? d.data : d;
        if (payload && Array.isArray(payload.statistics)) {
          setIntegratedDataConsultationStats({ consultantStatistics: payload.statistics });
        } else {
          setIntegratedDataConsultationStats({ consultantStatistics: [] });
        }
      })
      .catch(() => {
        if (!cancelled) {
          setIntegratedDataConsultationStats({ consultantStatistics: [] });
        }
      });
    return () => {
      cancelled = true;
    };
  }, [integratedDataPeriodType, integratedDataYear, integratedDataMonth]);

  /** 상담사 별 통합데이터: 평점(topConsultants) + 완료 통계(consultantStatistics)를 consultantId 기준 머지. 표시 이름은 API 복호화된 consultantName 사용. */
  const completionListForIntegrated = integratedDataPeriodType === 'month' && integratedDataConsultationStats
    ? (integratedDataConsultationStats.consultantStatistics || [])
    : (stats.consultationStats?.consultantStatistics || []);

  const consultantIntegratedData = (() => {
    const byConsultantId = new Map();
    const completionList = completionListForIntegrated;
    completionList.forEach((s, idx) => {
      const key = s.consultantId != null ? String(s.consultantId) : `noid-c-${idx}`;
      const completedCount = toSafeNumber(s.completedCount, 0);
      const totalCount = toSafeNumber(s.totalCount, 0);
      const completionRate =
        s.completionRate != null
          ? toSafeNumber(s.completionRate, 0)
          : totalCount > 0
            ? Math.round((completedCount / totalCount) * 100)
            : 0;
      byConsultantId.set(key, {
        consultantName: s.consultantName || '-',
        consultantId: s.consultantId,
        rating: null,
        completedCount,
        totalCount,
        completionRate
      });
    });
    const topList = stats.consultantRatingStats?.topConsultants || [];
    topList.forEach((c, idx) => {
      const key = c.consultantId != null ? String(c.consultantId) : `noid-r-${idx}`;
      const ratingRaw = c.averageHeartScore ?? c.averageScore;
      const rating = ratingRaw != null ? toSafeNumber(ratingRaw, NaN) : NaN;
      if (byConsultantId.has(key)) {
        const row = byConsultantId.get(key);
        row.rating = Number.isFinite(rating) ? rating : null;
        if ((c.consultantName != null && c.consultantName !== '-') && (row.consultantName == null || row.consultantName === '-')) {
          row.consultantName = c.consultantName;
        }
      } else {
        byConsultantId.set(key, {
          consultantName: c.consultantName || '-',
          consultantId: c.consultantId,
          rating: Number.isFinite(rating) ? rating : null,
          completedCount: 0,
          totalCount: 0,
          completionRate: 0
        });
      }
    });
    return Array.from(byConsultantId.values())
      .sort((a, b) => (b.completedCount - a.completedCount) || ((b.rating ?? 0) - (a.rating ?? 0)))
      .slice(0, 10);
  })();

  /**
   * §D 회기 소진율 — ACTIVE 매핑 가중 집계.
   * 이름: mapping.consultantName 없으면 통합데이터 rows 에서 consultantId 로 폴백.
   */
  const sessionBurnRateItems = (() => {
    const nameByConsultantId = new Map();
    consultantIntegratedData.forEach((row) => {
      if (row?.consultantId == null) {
        return;
      }
      const name = row.consultantName;
      if (name != null && name !== '' && name !== '-') {
        nameByConsultantId.set(String(row.consultantId), name);
      }
    });
    return aggregateConsultantSessionBurnRates(mappingsListForSessionBurn, {
      statusActive: MAPPING_STATUS_ACTIVE,
      nameByConsultantId
    });
  })();

  /** 순위 변동 감지: 이전 순위와 비교해 rankUp/rankDown Set 갱신 후 ref 업데이트, 2초 뒤 펄스 클래스용 Set 초기화 */
  const integratedDataRankSignature = consultantIntegratedData.map((r) => r.consultantId).join(',');
  useEffect(() => {
    const current = consultantIntegratedData.map((row, i) => ({ consultantId: row.consultantId, rank: i + 1 }));
    const prev = previousRankByConsultantIdRef.current;
    const rankUp = new Set();
    const rankDown = new Set();
    current.forEach(({ consultantId, rank }) => {
      if (consultantId == null) return;
      const prevRank = prev.get(consultantId);
      if (prevRank != null && prevRank !== rank) {
        if (rank < prevRank) rankUp.add(consultantId);
        else rankDown.add(consultantId);
      }
    });
    const nextMap = new Map(current.map(({ consultantId, rank }) => [consultantId, rank]).filter(([id]) => id != null));
    previousRankByConsultantIdRef.current = nextMap;
    setIntegratedDataRankUpSet(rankUp);
    setIntegratedDataRankDownSet(rankDown);
    const t = setTimeout(() => {
      setIntegratedDataRankUpSet(new Set());
      setIntegratedDataRankDownSet(new Set());
    }, 2000);
    return () => clearTimeout(t);
  }, [integratedDataRankSignature]);

  const handleLogout = useCallback(async() => {
    try {
      await logout();
    } catch (e) {
      console.error('로그아웃 실패:', e);
    }
  }, [logout]);

  const formatGrowthBadge = useCallback((growthRate) => {
    if (growthRate == null || !Number.isFinite(Number(growthRate))) {
      return null;
    }
    const rate = Number(growthRate);
    if (rate === 0) {
      return '변동 없음';
    }
    return `${rate > 0 ? '+' : ''}${rate}%`;
  }, []);

  const kpiSparklineWeekly = useMemo(() => {
    const weeklyRows = stats.consultationStats?.weeklyData;
    return {
      booked: extractSparklineValues(weeklyRows, 'bookedCount'),
      completed: extractSparklineValues(weeklyRows, 'completedCount')
    };
  }, [stats.consultationStats?.weeklyData]);

  const HEADER_ICON_SIZE = 20;

  const headerActions = (
      <div className="mg-v2-ad-b0kla__header-actions">
        <MGButton
          type="button"
          variant="primary"
          size="small"
          className={buildErpMgButtonClassName({
            variant: 'primary',
            size: 'sm',
            loading: false,
            className: 'mg-v2-ad-b0kla__header-primary-btn'
          })}
          loadingText={ERP_MG_BUTTON_LOADING_TEXT}
          onClick={() => navigate(ADMIN_ROUTES.INTEGRATED_SCHEDULE)}
          aria-label={t('common:dashboard-v2.AdminDashboardV2.t_b2cb2d40')}
          title={t('common:dashboard-v2.AdminDashboardV2.t_b2cb2d40')}
          preventDoubleClick={false}
        >
          <Calendar size={HEADER_ICON_SIZE} strokeWidth={2} aria-hidden />
        </MGButton>
        <MGButton
          type="button"
          variant="ghost"
          size="small"
          className={buildErpMgButtonClassName({
            variant: 'ghost',
            size: 'sm',
            loading: statsRefreshing,
            className: 'mg-v2-ad-b0kla__header-primary-btn'
          })}
          loadingText={ERP_MG_BUTTON_LOADING_TEXT}
          onClick={handleKpiStatsRefresh}
          disabled={statsRefreshing}
          loading={statsRefreshing}
          preventDoubleClick={false}
          aria-label={t('common.actions.refresh')}
          data-testid={DASHBOARD_KPI_ZONE_REFRESH_TEST_ID}
        >
          <RefreshCw size={14} aria-hidden="true" />
        </MGButton>
      </div>
    );

  const mainContent = (
    <div className="mg-v2-ad-b0kla" data-testid="admin-dashboard-v2-page">
      <div className="mg-v2-ad-b0kla__container">
    <ContentArea>
      <ContentHeader
        title={t('admin:dashboard.v2.title')}
        subtitle={t('admin:dashboard.subtitle')}
        actions={headerActions}
      />

      {/* KPI 4블록 — Compact KpiFlipCard (G1-02) */}
      <section
        className="mg-v2-dashboard-kpi-zone mg-v2-dashboard-kpi-zone--compact"
        aria-labelledby="admin-dashboard-kpi-zone-title"
      >
        <h2 id="admin-dashboard-kpi-zone-title" className="sr-only">
          {t('admin:dashboard.v2.title')}
        </h2>
        <div className="mg-v2-kpi-flip-row" role="list" aria-label="핵심 KPI">
        <KpiFlipCard
          id={DASHBOARD_KPI_IDS.TODAY_BOOKINGS}
          label="금일 예약"
          value={`${toSafeNumber(todayStats.bookedToday, 0) + toSafeNumber(todayStats.confirmedToday, 0)}건`}
          summary={`예약 ${toSafeNumber(todayStats.bookedToday, 0)} · 확정 ${toSafeNumber(todayStats.confirmedToday, 0)}`}
          variant="orange"
          sparklineData={kpiSparklineWeekly.booked}
          trendBadge={formatGrowthBadge(todayStats.bookedGrowthRate)}
          trendAriaLabel={buildTrendAriaLabel(todayStats.bookedGrowthRate)}
          backContent={
            <ul className="mg-v2-kpi-flip-card__back-list">
              <li className="mg-v2-kpi-flip-card__back-list-item">
                <span>완료</span>
                <strong>{toSafeNumber(todayStats.completedToday, 0)}건</strong>
              </li>
              <li className="mg-v2-kpi-flip-card__back-list-item">
                <span>진행 중</span>
                <strong>{toSafeNumber(todayStats.inProgressToday, 0)}건</strong>
              </li>
            </ul>
          }
          ctaLabel="일정 보기"
          onCtaClick={() => navigate(ADMIN_ROUTES.INTEGRATED_SCHEDULE)}
          isFlipped={flippedKpiId === DASHBOARD_KPI_IDS.TODAY_BOOKINGS}
          onFlip={handleKpiFlip}
        />
        <KpiFlipCard
          id={DASHBOARD_KPI_IDS.PENDING_PAYMENT}
          label={PENDING_PAYMENT_KPI_LABEL}
          value={`${toSafeNumber(pendingPaymentStats.count, 0)}건`}
          summary={`대기 금액 ${toSafeNumber(pendingPaymentStats.totalAmount, 0).toLocaleString()}원`}
          variant="blue"
          backContent={
            <p>가계약 결제 대기(PENDING_PAYMENT) 건입니다. 통합 스케줄 「결제 대기」와 동일합니다.</p>
          }
          ctaLabel="통합 스케줄"
          onCtaClick={() => navigate(ADMIN_ROUTES.INTEGRATED_SCHEDULE)}
          isFlipped={flippedKpiId === DASHBOARD_KPI_IDS.PENDING_PAYMENT}
          onFlip={handleKpiFlip}
        />
        <KpiFlipCard
          id={DASHBOARD_KPI_IDS.NO_SHOW}
          label="노쇼"
          value={`${toSafeNumber(todayStats.cancelledToday, 0)}건`}
          summary="금일 취소·노쇼"
          variant="gray"
          backContent={
            <p>금일 취소된 일정 건수입니다.</p>
          }
          ctaLabel="알림 센터"
          onCtaClick={() => navigate(ADMIN_ROUTES.NOTIFICATIONS)}
          isFlipped={flippedKpiId === DASHBOARD_KPI_IDS.NO_SHOW}
          onFlip={handleKpiFlip}
        />
        <KpiFlipCard
          id={DASHBOARD_KPI_IDS.ACTIVE_SESSIONS}
          label="활성"
          value={`${toSafeNumber(stats.activeMappings, 0)}건`}
          summary={`전체 배정 ${toSafeNumber(stats.totalMappings, 0)}건`}
          variant="green"
          sparklineData={kpiSparklineWeekly.completed}
          trendBadge={formatGrowthBadge(stats.consultationStats?.completionRateChange)}
          trendAriaLabel={buildTrendAriaLabel(stats.consultationStats?.completionRateChange)}
          backContent={
            <p>현재 활성 상태의 배정 세션입니다.</p>
          }
          ctaLabel="배정 관리"
          onCtaClick={() => navigate(`${ADMIN_ROUTES.MAPPING_MANAGEMENT}?status=ACTIVE`)}
          isFlipped={flippedKpiId === DASHBOARD_KPI_IDS.ACTIVE_SESSIONS}
          onFlip={handleKpiFlip}
        />
        </div>
      </section>

      {/* 오늘 할 일 — KPI 직후, 심층 차트·관리 타일 이전 */}
      <ManualMatchingQueue
        items={unassignedClients.map((client) => ({
          id: client.id,
          clientName: client.name || '-',
          clientMeta: client.email || '배정 없음'
        }))}
        viewAllHref={ADMIN_ROUTES.MAPPING_MANAGEMENT}
        loading={matchingQueueLoading}
      />

      <div className="mg-v2-content-detail-row">
        <DepositPendingList
          items={pendingDepositList}
          onItemAction={handleDepositPendingAction}
          onItemCancel={handleDepositPendingCancel}
          processingItemId={sessionExtensionCancellingId}
        />
        <SchedulePendingList
          items={schedulePendingList.map((s) => ({
            id: String(s.id),
            clientName: s.clientName,
            consultantName: s.consultantName
          }))}
          viewAllHref={ADMIN_ROUTES.INTEGRATED_SCHEDULE}
        />
      </div>

      <ContentCard className="mg-v2-content-card--pipeline">
        <AdminMetricsVisualization
          variant="grid"
          loading={loading}
          stats={{
            totalMappings: stats.totalMappings,
            pendingDepositCount: pendingDepositList.length,
            activeMappings: stats.activeMappings,
            schedulePendingCount: schedulePendingList.length
          }}
        />
      </ContentCard>

      <div className="mg-v2-content-growth-row">
        <div className="mg-v2-content-growth-row__left">
          <AdminDashboardVisualizationGroup
            consultationStats={stats.consultationStats}
            loading={loading}
            darkResolved={darkResolved}
            newClientStats={newClientStats}
            consultationsByDow={consultationsByDow}
            inflowDowLoading={inflowDowLoading}
            totalClients={stats.totalClients}
          />
        </div>
        <div className="mg-v2-ad-b0kla__card">
          <h3 className="mg-v2-ad-b0kla__counselor-title">{t('common:dashboard-v2.AdminDashboardV2.t_8d3e51bd')}</h3>
          <p className="mg-v2-ad-b0kla__counselor-subtitle">{t('common:dashboard-v2.AdminDashboardV2.t_a785fe0e')}</p>
          <div className="mg-v2-ad-b0kla__integrated-data-period">
            <span className="mg-v2-ad-b0kla__integrated-data-period-label">{t('common:dashboard-v2.AdminDashboardV2.t_11d00e88')}</span>
            <div className="mg-v2-ad-b0kla__integrated-data-period-tabs">
              <MGButton
                type="button"
                aria-pressed={integratedDataPeriodType === 'all'}
                className={buildErpMgButtonClassName({
                  variant: 'primary',
                  size: 'sm',
                  loading: false,
                  className: `mg-v2-ad-b0kla__pill mg-v2-ad-b0kla__pill--sm ${integratedDataPeriodType === 'all' ? 'mg-v2-ad-b0kla__pill--active' : ''}`
                })}
                loadingText={ERP_MG_BUTTON_LOADING_TEXT}
                onClick={() => setIntegratedDataPeriodType('all')}
                preventDoubleClick={false}
              >
                {t('admin.labels.all')}
              </MGButton>
              <MGButton
                type="button"
                aria-pressed={integratedDataPeriodType === 'month'}
                className={buildErpMgButtonClassName({
                  variant: 'primary',
                  size: 'sm',
                  loading: false,
                  className: `mg-v2-ad-b0kla__pill mg-v2-ad-b0kla__pill--sm ${integratedDataPeriodType === 'month' ? 'mg-v2-ad-b0kla__pill--active' : ''}`
                })}
                loadingText={ERP_MG_BUTTON_LOADING_TEXT}
                onClick={() => setIntegratedDataPeriodType('month')}
                preventDoubleClick={false}
              >
                {t('common:dashboard-v2.AdminDashboardV2.t_12966a35')}
              </MGButton>
              <MGButton
                type="button"
                aria-pressed={integratedDataPeriodType === 'year'}
                className={buildErpMgButtonClassName({
                  variant: 'primary',
                  size: 'sm',
                  loading: false,
                  className: `mg-v2-ad-b0kla__pill mg-v2-ad-b0kla__pill--sm ${integratedDataPeriodType === 'year' ? 'mg-v2-ad-b0kla__pill--active' : ''}`
                })}
                loadingText={ERP_MG_BUTTON_LOADING_TEXT}
                onClick={() => setIntegratedDataPeriodType('year')}
                preventDoubleClick={false}
              >
                {t('common:dashboard-v2.AdminDashboardV2.t_219c86c5')}
              </MGButton>
            </div>
            {integratedDataPeriodType === 'month' && (
              <div className="mg-v2-ad-b0kla__integrated-data-month-picker">
                <select
                  aria-label={t('common:dashboard-v2.AdminDashboardV2.t_b35716f4')}
                  value={integratedDataYear}
                  onChange={(e) => setIntegratedDataYear(Number(e.target.value))}
                  className="mg-v2-ad-b0kla__select mg-v2-ad-b0kla__select--sm"
                >
                  {Array.from({ length: 5 }, (_, i) => new Date().getFullYear() - i).map((y) => (
                    <option key={y} value={y}>{y}년</option>
                  ))}
                </select>
                <select
                  aria-label={t('common:dashboard-v2.AdminDashboardV2.t_681272a5')}
                  value={integratedDataMonth}
                  onChange={(e) => setIntegratedDataMonth(Number(e.target.value))}
                  className="mg-v2-ad-b0kla__select mg-v2-ad-b0kla__select--sm"
                >
                  {Array.from({ length: 12 }, (_, i) => i + 1).map((m) => (
                    <option key={m} value={m}>{m}월</option>
                  ))}
                </select>
              </div>
            )}
          </div>
          <div className="mg-v2-ad-b0kla__integrated-data-view-toggle">
            <SegmentedTabs
              ariaLabel={t('common:dashboard-v2.AdminDashboardV2.t_207726af')}
              items={[
                { value: 'table', label: t('common:dashboard-v2.AdminDashboardV2.t_fac1ca9e') },
                { value: 'graph', label: t('common:dashboard-v2.AdminDashboardV2.t_dde8c315') },
                { value: 'progress', label: t('common:dashboard-v2.AdminDashboardV2.t_24f72a6f') },
              ]}
              activeValue={integratedDataView}
              onChange={setIntegratedDataView}
              size="sm"
              className="mg-v2-ad-b0kla__pill-toggle"
            />
          </div>
          <div className="mg-v2-ad-b0kla__integrated-data-wrap">
            {consultantIntegratedData.length > 0 ? (
              <>
                {integratedDataView === 'table' && (
                  <>
                    <div className="mg-v2-ad-b0kla__integrated-data-header">
                      <span className="mg-v2-ad-b0kla__integrated-data-th mg-v2-ad-b0kla__integrated-data-th--rank">{t('common:dashboard-v2.AdminDashboardV2.t_d15876f1')}</span>
                      <span className="mg-v2-ad-b0kla__integrated-data-th">{t('common:dashboard-v2.AdminDashboardV2.t_55daf2fa')}</span>
                      <span className="mg-v2-ad-b0kla__integrated-data-th">{t('common:dashboard-v2.AdminDashboardV2.t_d2473dd4')}</span>
                      <span className="mg-v2-ad-b0kla__integrated-data-th">{t('common:dashboard-v2.AdminDashboardV2.t_34e293ee')}</span>
                      <span className="mg-v2-ad-b0kla__integrated-data-th">{t('common:dashboard-v2.AdminDashboardV2.t_611cadb3')}</span>
                    </div>
                    <div className="mg-v2-ad-b0kla__counselor-list mg-v2-ad-b0kla__integrated-data-list">
                      {consultantIntegratedData.map((row, index) => {
                        const rankUp = row.consultantId != null && integratedDataRankUpSet.has(row.consultantId);
                        const rankDown = row.consultantId != null && integratedDataRankDownSet.has(row.consultantId);
                        const rowClass = [
                          'mg-v2-ad-b0kla__integrated-data-row',
                          rankUp && 'mg-v2-ad-b0kla__integrated-data-row--rank-up',
                          rankDown && 'mg-v2-ad-b0kla__integrated-data-row--rank-down'
                        ].filter(Boolean).join(' ');
                        return (
                        <div
                          key={`${row.consultantName}-${row.consultantId ?? ''}`}
                          className={rowClass}
                        >
                          <span className="mg-v2-ad-b0kla__integrated-data-rank">{index + 1}</span>
                          <span className="mg-v2-ad-b0kla__counselor-name">{maskEncryptedDisplay(row.consultantName, '상담사')}</span>
                          <span className="mg-v2-ad-b0kla__counselor-rating">
                            {row.rating != null ? Number(row.rating).toFixed(1) : '-'}
                          </span>
                          <span className="mg-v2-ad-b0kla__integrated-data-cell">{`${toSafeNumber(row.completedCount, 0)}건`}</span>
                          <span className="mg-v2-ad-b0kla__integrated-data-cell">{`${toSafeNumber(row.completionRate, 0)}%`}</span>
                        </div>
                        );
                      })}
                    </div>
                  </>
                )}
                {integratedDataView === 'graph' && (
                  <div className="mg-v2-ad-b0kla__chart-placeholder mg-v2-ad-b0kla__chart-wrapper mg-v2-ad-b0kla__integrated-chart-wrapper">
                    <Chart
                      type={CHART_TYPES.BAR}
                      data={{
                        labels: consultantIntegratedData.map((d, i) => `${i + 1}위 ${maskEncryptedDisplay(d.consultantName, '상담사')}`),
                        datasets: [
                          {
                            label: '완료 건수',
                            data: consultantIntegratedData.map((d) => d.completedCount),
                            backgroundColor: statusSeriesColors.completed,
                            borderColor: statusSeriesColors.completed,
                            borderWidth: 1,
                            borderRadius: 4
                          }
                        ]
                      }}
                      height="220px"
                      options={{
                        maintainAspectRatio: false,
                        plugins: {
                          legend: { display: false },
                          tooltip: {
                            ...chartJsTooltipOptions,
                            callbacks: {
                              label: (ctx) => {
                                const d = consultantIntegratedData[ctx.dataIndex];
                                return [
                                  `완료: ${toSafeNumber(d.completedCount, 0)}건`,
                                  `완료율: ${toSafeNumber(d.completionRate, 0)}%`
                                ];
                              }
                            }
                          }
                        },
                        scales: {
                          ...chartJsScaleOptions,
                          x: {
                            ...chartJsScaleOptions.x,
                            ticks: {
                              ...chartJsScaleOptions.x.ticks,
                              maxRotation: 45,
                              minRotation: 0
                            }
                          }
                        }
                      }}
                    />
                  </div>
                )}
                {integratedDataView === 'progress' && (
                  <div className="mg-v2-ad-b0kla__integrated-progress-list">
                    {consultantIntegratedData.map((row, index) => {
                      const rank = index + 1;
                      const rate = Math.min(100, Math.max(0, Number(row.completionRate) || 0));
                      const rankUp = row.consultantId != null && integratedDataRankUpSet.has(row.consultantId);
                      const rankDown = row.consultantId != null && integratedDataRankDownSet.has(row.consultantId);
                      const progressRowClass = [
                        'mg-v2-ad-b0kla__integrated-progress-row',
                        rankUp && 'mg-v2-ad-b0kla__integrated-progress-row--rank-up',
                        rankDown && 'mg-v2-ad-b0kla__integrated-progress-row--rank-down'
                      ].filter(Boolean).join(' ');
                      return (
                        <div
                          key={`${row.consultantName}-${row.consultantId ?? ''}`}
                          className={progressRowClass}
                        >
                          <span className="mg-v2-ad-b0kla__integrated-progress-rank">{rank}위</span>
                          <span className="mg-v2-ad-b0kla__integrated-progress-name" title={maskEncryptedDisplay(row.consultantName, '상담사')}>
                            {maskEncryptedDisplay(row.consultantName, '상담사')}
                          </span>
                          <div
                            className="mg-v2-ad-b0kla__integrated-progress-track"
                            role="progressbar"
                            aria-valuenow={rate}
                            aria-valuemin={0}
                            aria-valuemax={100}
                            aria-label={`${maskEncryptedDisplay(row.consultantName, '상담사')} 상담사 완료율 ${rate}%`}
                          >
                            <div
                              className="mg-v2-ad-b0kla__integrated-progress-fill"
                              style={{ width: `${rate}%` }}
                            />
                          </div>
                          <span className="mg-v2-ad-b0kla__integrated-progress-value">{rate}%</span>
                        </div>
                      );
                    })}
                  </div>
                )}
              </>
            ) : (
              <p className="mg-v2-ad-b0kla__counselor-empty mg-v2-ad-b0kla__integrated-data-empty">
                {t('common:dashboard-v2.AdminDashboardV2.t_312e7722')}
              </p>
            )}
          </div>

          {/*
            P1 (2026-06-06) — §A 누적 상담 건수 (집계 기간 = '전체' 일 때만 노출).
            CumulativeConsultantCountsChart: 가로 막대 그래프 + 정확한 카운트(99+ 축약 없음).
            상담사 명단은 통합데이터 rows 에서 가져오고, count 는 useCumulativeConsultantCounts 훅 결과 사용.
          */}
          {integratedDataPeriodType === 'all' && consultantIntegratedData.length > 0 && (
            <section
              className="mg-v2-ad-b0kla__cumulative-section"
              aria-label={t('admin:dashboard.consultationStats.cumulativeTitle', {
                defaultValue: '누적 상담 건수'
              })}
            >
              <h4 className="mg-v2-ad-b0kla__cumulative-title">
                {t('admin:dashboard.consultationStats.cumulativeTitle', {
                  defaultValue: '누적 상담 건수'
                })}
              </h4>
              <CumulativeConsultantCountsChart
                consultants={consultantIntegratedData
                  .filter((row) => row.consultantId != null)
                  .map((row) => ({
                    id: row.consultantId,
                    name: row.consultantName,
                    isActive: true
                  }))}
                getConsultantColor={getConsultantColor}
                consultantCounts={cumulativeConsultantCounts}
                sectionClassName="mg-v2-cumulative-chart mg-v2-ad-b0kla__cumulative-chart"
                titleClassName="sr-only"
                maskName={(name) => maskEncryptedDisplay(name, '상담사')}
              />
            </section>
          )}

          {/*
            R6 (2026-06-06) Phase 3-B — §B 월별 상담 건수 (집계 기간 = '월별' 일 때만 노출).
            integratedDataYear/Month 기준 — 사용자가 선택한 월. ConsultantCountsBadgeList 재사용.
          */}
          {integratedDataPeriodType === 'month' && consultantIntegratedData.length > 0 && (
            <section
              className="mg-v2-ad-b0kla__monthly-counts-section"
              aria-label={t('admin:dashboard.consultationStats.monthlyTitle', {
                defaultValue: '월별 상담 건수'
              })}
            >
              <h4 className="mg-v2-ad-b0kla__monthly-counts-title">
                {t('admin:dashboard.consultationStats.monthlyTitle', {
                  defaultValue: '월별 상담 건수'
                })}
              </h4>
              <ConsultantCountsBadgeList
                consultants={consultantIntegratedData
                  .filter((row) => row.consultantId != null)
                  .map((row) => ({
                    id: row.consultantId,
                    name: row.consultantName,
                    isActive: true
                  }))}
                getConsultantColor={getConsultantColor}
                consultantCounts={monthlyConsultantCountsForCard}
                consultantCountsMonth={integratedDataMonth}
                mode="monthly"
                titleClassName="sr-only"
                itemsClassName="mg-v2-legend-items mg-v2-consultant-legend mg-v2-ad-b0kla__monthly-counts-items"
              />
            </section>
          )}

          {/*
            R6 (2026-06-06) Phase 3-B — §C 상담일지 누락 (모든 탭 — 항상 노출).
            currentYear/Month 기준. items === null (첫 응답 미수신) 시 컴포넌트가 자동 숨김.
            MissingConsultationLogsList variant='dashboard' — 「지난 일정의 모든 상담일지가 작성되었습니다」 placeholder.
          */}
          <section
            className="mg-v2-ad-b0kla__missing-logs-section"
            aria-label={t('admin:dashboard.consultationStats.missingLogsTitle', {
              defaultValue: '상담일지 누락'
            })}
          >
            <h4 className="mg-v2-ad-b0kla__missing-logs-title">
              {t('admin:dashboard.consultationStats.missingLogsTitle', {
                defaultValue: '상담일지 누락'
              })}
            </h4>
            <MissingConsultationLogsList
              items={missingConsultationLogsForCard}
              variant="dashboard"
              sectionClassName="mg-v2-ad-b0kla__missing-logs-body mg-v2-legend-missing-logs"
              showTitle={false}
              onDateChipClick={handleMissingLogDateChipClick}
              dateChipsDisabled={missingLogChipResolving}
            />
          </section>

          {/*
            §D 회기 소진율 (2026-07-29) — ACTIVE 매핑 used/total 가중 집계.
            목록은 mappings 첫 페이지. 건수 KPI는 mappings/stats.
          */}
          <SessionBurnRateSection items={sessionBurnRateItems} />
        </div>
      </div>

      {!HIDE_DASHBOARD_MENUS && (
      <ContentSection
        title={t('common:dashboard-v2.AdminDashboardV2.t_ac9f714d')}
        subtitle="최근 1개월 환불 통계"
      >
        <div className="mg-stats-grid mg-stats-grid--display-only">
          <StatCard
            icon={<Icon name="RECEIPT" size="LG" color="TRANSPARENT" />}
            value={`${toSafeNumber(refundStats.totalRefundCount, 0)}건`}
            label={t('common:dashboard-v2.AdminDashboardV2.t_e07e5754')}
          />
          <StatCard
            icon={<FaCalendarAlt />}
            value={`${toSafeNumber(refundStats.totalRefundedSessions, 0)}회`}
            label={t('common:dashboard-v2.AdminDashboardV2.t_7362540d')}
          />
          <StatCard
            icon={<Icon name="DOLLAR_SIGN" size="LG" color="TRANSPARENT" />}
            value={`${toSafeNumber(refundStats.totalRefundAmount, 0).toLocaleString()}원`}
            label={t('common:dashboard-v2.AdminDashboardV2.t_ca5c157c')}
          />
          <StatCard
            icon={<Icon name="TRENDING_UP" size="LG" color="TRANSPARENT" />}
            value={`${toSafeNumber(refundStats.averageRefundPerCase, 0).toLocaleString()}원`}
            label={t('common:dashboard-v2.AdminDashboardV2.t_5c45c1f3')}
          />
        </div>
        <div className="mg-v2-ad-b0kla__refund-cta">
          <MGButton
            type="button"
            variant="primary"
            className={buildErpMgButtonClassName({ variant: 'primary', size: 'md', loading: false })}
            loadingText={ERP_MG_BUTTON_LOADING_TEXT}
            onClick={() => navigate(`${ADMIN_ROUTES.MAPPING_MANAGEMENT}?tab=refunds`)}
          >
            {DASHBOARD_REFUND_SECTION_CTA_LABEL}
          </MGButton>
        </div>
      </ContentSection>
      )}

      <WeeklyReservationsWidget />
      <ExpectedVisitsWidget />

      <ContentSection
        title={t('common:dashboard-v2.AdminDashboardV2.t_e05c0827')}
        subtitle="시스템 관리 및 설정 기능"
      >
        <div className="mg-v2-ad-b0kla__admin-grid">
          <AdminMgmtNavCard
            to={ADMIN_ROUTES.USER_MANAGEMENT}
            icon={Users}
            tone="blue"
            label={t('admin.labels.userManagement')}
            description={t('common:dashboard-v2.AdminDashboardV2.t_5b997a6e')}
          />
          <AdminMgmtNavCard
            to={ADMIN_ROUTES.INTEGRATED_SCHEDULE}
            icon={CalendarDays}
            tone="green"
            label={t('common:dashboard-v2.AdminDashboardV2.t_d67bbae4')}
            description={t('common:dashboard-v2.AdminDashboardV2.t_bc774ca3')}
          />
          <AdminMgmtNavCard
            to={ADMIN_ROUTES.CONSULTATION_LOGS}
            icon={ClipboardList}
            tone="orange"
            label={t('common:dashboard-v2.AdminDashboardV2.t_f00037ae')}
            description={t('common:dashboard-v2.AdminDashboardV2.t_da19d0b8')}
          />
          {!HIDE_ADMIN_CARD_IDS.has('sessions') && (
            <AdminMgmtNavCard
              to={ADMIN_ROUTES.MAPPING_MANAGEMENT}
              icon={Target}
              tone="gray"
              label={t('common:dashboard-v2.AdminDashboardV2.t_be89c264')}
              description={t('common:dashboard-v2.AdminDashboardV2.t_6d774c2e')}
            />
          )}
          {!HIDE_ADMIN_CARD_IDS.has('schedule-auto-complete') && (
            <AdminMgmtActionCard
              onClick={handleAutoCompleteSchedules}
              loading={autoCompleteLoading}
              icon={CheckCircle}
              tone="green"
              label={t('common:dashboard-v2.AdminDashboardV2.t_7ad7a72d')}
              description={t('common:dashboard-v2.AdminDashboardV2.t_b1698575')}
            />
          )}
          {!HIDE_ADMIN_CARD_IDS.has('schedule-complete-reminder') && (
            <AdminMgmtActionCard
              onClick={handleAutoCompleteWithReminder}
              loading={autoCompleteWithReminderLoading}
              icon={BellRing}
              tone="orange"
              label={t('common:dashboard-v2.AdminDashboardV2.t_4a726da5')}
              description={t('common:dashboard-v2.AdminDashboardV2.t_d9e01adc')}
            />
          )}
          {!HIDE_ADMIN_CARD_IDS.has('consultant-comprehensive') && (
            <AdminMgmtNavCard
              to={ADMIN_ROUTES.CONSULTANT_COMPREHENSIVE}
              icon={UserCog}
              tone="blue"
              label={t('admin.labels.consultantManagement')}
              description={t('common:dashboard-v2.AdminDashboardV2.t_880e9dbb')}
            />
          )}
          {!HIDE_ADMIN_CARD_IDS.has('client-comprehensive') && canManageClients && (
            <AdminMgmtNavCard
              to={ADMIN_ROUTES.CLIENT_COMPREHENSIVE}
              icon={UserRound}
              tone="green"
              label={t('admin.labels.clientManagement')}
              description={t('common:dashboard-v2.AdminDashboardV2.t_9ee4da97')}
            />
          )}
          <AdminMgmtNavCard
            to={ADMIN_ROUTES.MAPPING_MANAGEMENT}
            icon={Link2}
            tone="orange"
            label={t('common:dashboard-v2.AdminDashboardV2.t_fd7633e1')}
            description={t('common:dashboard-v2.AdminDashboardV2.t_04f1992b')}
          />
          {!HIDE_ADMIN_CARD_IDS.has('schedule-management') && (
            <AdminMgmtNavCard
              to={ADMIN_ROUTES.INTEGRATED_SCHEDULE}
              icon={Calendar}
              tone="green"
              label={t('common:dashboard-v2.AdminDashboardV2.t_6ddcca42')}
              description={t('common:dashboard-v2.AdminDashboardV2.t_ad9cf841')}
            />
          )}
          {!HIDE_ADMIN_CARD_IDS.has('user-management') && PermissionChecks.canManageUsers(userPermissions) && (
            <AdminMgmtNavCard
              to={ADMIN_ROUTES.USER_MANAGEMENT}
              icon={Users}
              tone="blue"
              label={t('admin.labels.userManagement')}
              description={t('common:dashboard-v2.AdminDashboardV2.t_fbc2c417')}
            />
          )}
          <AdminMgmtNavCard
            to={ADMIN_ROUTES.COMMON_CODES}
            icon={Tags}
            tone="gray"
            label={t('common:dashboard-v2.AdminDashboardV2.t_8314805e')}
            description={t('common:dashboard-v2.AdminDashboardV2.t_7af6ac13')}
          />
          <AdminMgmtNavCard
            to={ADMIN_ROUTES.SHOP_PRODUCTS}
            icon={Package}
            tone="orange"
            label={t('common:dashboard-v2.AdminDashboardV2.t_72264d4a')}
            description={t('common:dashboard-v2.AdminDashboardV2.t_fa7e1261')}
          />
          <AdminMgmtNavCard
            to={ADMIN_ROUTES.NOTIFICATIONS}
            icon={Megaphone}
            tone="blue"
            label={t('common:dashboard-v2.AdminDashboardV2.t_78fd5c8c')}
            description={t('common:dashboard-v2.AdminDashboardV2.t_0b3b105a')}
          />
          {!HIDE_ADMIN_CARD_IDS.has('dashboards') && (
            <AdminMgmtNavCard
              to={ADMIN_ROUTES.DASHBOARD}
              icon={LayoutDashboard}
              tone="gray"
              label={t('common:dashboard-v2.AdminDashboardV2.t_d8189860')}
              description={t('common:dashboard-v2.AdminDashboardV2.t_4d9e086e')}
            />
          )}
          <AdminMgmtNavCard
            to={ADMIN_ROUTES.SYSTEM_CONFIG}
            icon={Settings}
            tone="gray"
            label={t('admin.labels.systemSettings')}
            description="OpenAI API 키 및 시스템 설정을 관리합니다"
          />
          {!HIDE_ADMIN_CARD_IDS.has('cache-monitoring') && (
            <AdminMgmtNavCard
              to={ADMIN_ROUTES.CACHE_MONITORING}
              icon={Database}
              tone="gray"
              label={t('common:dashboard-v2.AdminDashboardV2.t_487a67da')}
              description={t('common:dashboard-v2.AdminDashboardV2.t_1b5bff7b')}
            />
          )}
          {!HIDE_ADMIN_CARD_IDS.has('security-monitoring') && (
            <AdminMgmtNavCard
              to={ADMIN_ROUTES.SECURITY_MONITORING}
              icon={Shield}
              tone="orange"
              label={t('common:dashboard-v2.AdminDashboardV2.t_131144ac')}
              description={t('common:dashboard-v2.AdminDashboardV2.t_af541421')}
            />
          )}
          <AdminMgmtNavCard
            to={ADMIN_ROUTES.API_PERFORMANCE}
            icon={Activity}
            tone="green"
            label={t('common:dashboard-v2.AdminDashboardV2.t_f0b0eec7')}
            description={t('common:dashboard-v2.AdminDashboardV2.t_684e9439')}
          />
          <AdminMgmtNavCard
            to={ADMIN_ROUTES.MESSAGES}
            icon={MessageCircle}
            tone="blue"
            label={t('common:dashboard-v2.AdminDashboardV2.t_e10a5e2d')}
            description={t('common:dashboard-v2.AdminDashboardV2.t_2d82c7b9')}
          />
          <AdminMgmtNavCard
            to={ADMIN_ROUTES.PSYCH_ASSESSMENTS}
            icon={Brain}
            tone="orange"
            label={t('common:dashboard-v2.AdminDashboardV2.t_244d1631')}
            description={t('common:dashboard-v2.AdminDashboardV2.t_83b39c2e')}
          />
          {!HIDE_ADMIN_CARD_IDS.has('wellness') && (
            <AdminMgmtNavCard
              to="/admin/wellness"
              icon={Sparkles}
              tone="green"
              label={t('common:dashboard-v2.AdminDashboardV2.t_50acf7af')}
              description={t('common:dashboard-v2.AdminDashboardV2.t_af000453')}
            />
          )}
          {!HIDE_ADMIN_CARD_IDS.has('merge-duplicate-mappings') && (
            <AdminMgmtActionCard
              onClick={handleMergeDuplicateMappings}
              loading={mergeDuplicateLoading}
              icon={Merge}
              tone="orange"
              label={t('common:dashboard-v2.AdminDashboardV2.t_405c91bb')}
              description={t('common:dashboard-v2.AdminDashboardV2.t_4ab1f2f3')}
            />
          )}
        </div>
      </ContentSection>

      {showToastState && (
        <div className={`mg-toast mg-toast-${toastType}`}>
          <div className="mg-toast-header">
            <strong className="me-auto">{t('admin.labels.notification')}</strong>
            <MGButton
              type="button"
              className={buildErpMgButtonClassName({ variant: 'outline', size: 'md', loading: false, className: 'mg-toast-close' })}
              loadingText={ERP_MG_BUTTON_LOADING_TEXT}
              onClick={() => setShowToastState(false)}
              preventDoubleClick={false}
              aria-label={t('common:dashboard-v2.AdminDashboardV2.t_d7556ddd')}
            >
              ×
            </MGButton>
          </div>
          <div className="mg-toast-body">{toDisplayString(toastMessage, '')}</div>
        </div>
      )}

      {/* 모달들 */}
      {showSpecialtyManagement && (
        <SpecialtyManagementModal
          isOpen={showSpecialtyManagement}
          onClose={() => setShowSpecialtyManagement(false)}
        />
      )}
      {showPerformanceMetrics && (
        <PerformanceMetricsModal
          isOpen={showPerformanceMetrics}
          onClose={() => setShowPerformanceMetrics(false)}
        />
      )}
      {showRecurringExpense && (
        <RecurringExpenseModal
          isOpen={showRecurringExpense}
          onClose={() => setShowRecurringExpense(false)}
        />
      )}
      {showErpReport && (
        <ErpReportModal isOpen={showErpReport} onClose={() => setShowErpReport(false)} />
      )}
      <MappingDepositModal
        isOpen={!!depositModalMapping}
        onClose={() => setDepositModalMapping(null)}
        mapping={depositModalMapping || {}}
        onDepositConfirmed={async() => {
          setDepositModalMapping(null);
          await refreshAfterDepositConfirmation();
        }}
      />
      <SessionExtensionPaymentConfirmModal
        isOpen={Boolean(sessionExtensionPaymentRequest)}
        request={sessionExtensionPaymentRequest}
        onClose={() => setSessionExtensionPaymentRequest(null)}
        onConfirmed={refreshAfterDepositConfirmation}
        onCancelRequest={cancelSessionExtensionRequest}
        isCancelling={Boolean(
          sessionExtensionPaymentRequest
          && sessionExtensionCancellingId
          && String(sessionExtensionCancellingId) === String(sessionExtensionPaymentRequest.id)
        )}
      />

      {/* AI 모니터링(시스템 모니터링) */}
      {!HIDE_DASHBOARD_MENUS && RoleUtils.isAdmin(propUser || sessionUser) && (
        <AdminDashboardMonitoring user={propUser || sessionUser} />
      )}

    </ContentArea>
      </div>
    </div>
  );

  const dashboardLoadingText = t('common:dashboard-v2.AdminDashboardV2.t_06e61b86');

  return (
    <>
      <AdminCommonLayout
        loading={sessionLoading || loading}
        loadingText={dashboardLoadingText}
        searchValue={searchValue}
        onSearchChange={setSearchValue}
        onBellClick={() => navigate(ADMIN_ROUTES.MESSAGES)}
        onLogout={handleLogout}
      >
        {mainContent}
      </AdminCommonLayout>
      <ConfirmModal />
      {missingLogModalOpen && missingLogModalSchedule && (
        <ConsultationLogModal
          isOpen={missingLogModalOpen}
          onClose={handleMissingLogModalClose}
          onSave={handleMissingLogModalSave}
          scheduleData={missingLogModalSchedule}
          isAdmin={isConsultationLogBodyManager(dashboardUser)}
        />
      )}
    </>
  );
};

export default AdminDashboardV2;
