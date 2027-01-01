/**
 * API 엔드포인트 표준화
/**
 * 
/**
 * @author CoreSolution
/**
 * @version 1.0.0
/**
 * @since 2025-11-28
 */

export const API_ENDPOINTS = {
  DASHBOARD: {
    GET_USER_DASHBOARD: '/api/v1/tenant/dashboards',
    GET_DASHBOARD_BY_ID: (id) => `/api/v1/tenant/dashboards/${id}`,
    
    BRANDING: '/api/v1/admin/branding',
    
    WIDGET_DATA: {
      CONSULTATIONS_OVERALL: '/api/v1/consultations/statistics/overall',
      CONSULTATIONS_TRENDS: '/api/v1/consultations/statistics/trends',
      CONSULTATIONS_SUMMARY: '/api/v1/consultations/summary',
      SYSTEM_NOTIFICATIONS: '/api/v1/system-notifications/active',
      SYSTEM_STATUS: '/api/v1/system/status',
      SYSTEM_PERFORMANCE: '/api/v1/system/performance'
    }
  },

  ADMIN: {
    CONSULTANTS: {
      LIST: '/api/v1/admin/consultants',
      WITH_STATS: '/api/v1/admin/consultants/with-stats',
      WITH_VACATION: '/api/v1/admin/consultants/with-vacation',
      RATING_STATS: '/api/v1/admin/consultant-rating-stats'
    },
    
    CLIENTS: {
      WITH_STATS: '/api/v1/admin/clients/with-stats',
      WITH_MAPPING_INFO: '/api/v1/admin/clients/with-mapping-info',
      /** 내담자별 패키지 결제 이력 (TERMINATED·회기추가 포함) */
      PACKAGE_PAYMENT_HISTORY: (clientId) =>
        `/api/v1/admin/clients/${clientId}/package-payment-history`,
      /** 내담자별 회기 승계 이력 (표시 전용) */
      SESSION_TRANSFER_HISTORY: (clientId) =>
        `/api/v1/admin/clients/${clientId}/session-transfer-history`
    },
    
    MAPPINGS: {
      LIST: '/api/v1/admin/mappings',
      STATS: '/api/v1/admin/mappings/stats',
      // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. getCommonCodes('STATUS_GROUP') 사용
      ACTIVE: '/api/v1/admin/mappings/active',
      PENDING_PAYMENT: '/api/v1/admin/mappings/pending-payment',
      PAYMENT_CONFIRMED: '/api/v1/admin/mappings/payment-confirmed',
      PENDING_DEPOSIT: '/api/v1/admin/mappings/pending-deposit',
      CONFIRM_DEPOSIT: (mappingId) =>
        `/api/v1/admin/mappings/${mappingId}/confirm-deposit`,
      SESSIONS_EXHAUSTED: '/api/v1/admin/mappings/sessions-exhausted',
      // 옵션 B (예약 우선 매칭) 당일 카드 결제 단일 진입점 — confirmPayment + confirmDeposit + approveMapping 자동 연속.
      CHECKOUT_SAME_DAY: (mappingId) => `/api/v1/admin/mappings/${mappingId}/checkout-same-day`,
      // ADVANCE/일반 PENDING_PAYMENT 원샷 결제 확인 + 매칭 활성화 (동일 atomic 코어).
      CONFIRM_AND_ACTIVATE: (mappingId) => `/api/v1/admin/mappings/${mappingId}/confirm-and-activate`,
      // R4 (옵션 B 디러티 PENDING_PAYMENT 정리): 관리자 매칭 강제 종료. PENDING_PAYMENT 매칭은
      // 환불 우회 + paymentStatus REJECTED + 연결된 TENTATIVE_PENDING_PAYMENT 가예약 자동 취소.
      TERMINATE: (mappingId) => `/api/v1/admin/mappings/${mappingId}/terminate`,
      /**
       * 관리자 상태-only 종료 — TERMINATED 전이만 (환불·회기·결제·ERP 변경 없음).
       * TERMINATE(전액 환불) 경로와 분리. ADMIN 전용.
       */
      STATUS_CLOSE: (mappingId) => `/api/v1/admin/mappings/${mappingId}/status-close`,
      /**
       * 가계약(PENDING_PAYMENT) 전용 패키지·가격 수정 — 동일 매핑 write SSOT.
       * 일반 PUT /mappings/{id} 재사용 금지 (ERP·remaining 재계산 경로).
       */
      PENDING_PACKAGE: (mappingId) =>
        `/api/v1/admin/mappings/${mappingId}/pending-package`,
      /** 월 정액 이용 종료일·회기 수 서버 계산 미리보기 (저장하지 않음) */
      MONTHLY_SUBSCRIPTION_PREVIEW: '/api/v1/admin/mappings/monthly-subscription/preview',
      /** 월 정액 환불액 서버 계산 미리보기 (저장하지 않음, ADMIN 전용) */
      MONTHLY_SUBSCRIPTION_REFUND_PREVIEW: (mappingId) =>
        `/api/v1/admin/mappings/monthly-subscription/${mappingId}/refund-preview`,
      /** 회기권 부분 환불 예상액 서버 계산 미리보기 (저장하지 않음, 환불 권한) */
      PARTIAL_REFUND_PREVIEW: (mappingId, refundSessions) =>
        `/api/v1/admin/mappings/${mappingId}/partial-refund-preview?refundSessions=${refundSessions}`,
      DETAIL: (mappingId) => `/api/v1/admin/mappings/${mappingId}`,
      /** 배정 금액 정보 (저장된 환불액 포함, ADMIN·STAFF) */
      AMOUNT_INFO: (mappingId) => `/api/v1/admin/amount-management/mappings/${mappingId}/amount-info`,
      /**
       * desync-cleanup — 스케줄-only 미래 점유 일정 일괄 CANCELLED.
       * 매핑 terminate/환불과 무관. 이미 TERMINATED여도 스케줄만 취소.
       */
      CLEANUP_FUTURE_SCHEDULES: (mappingId) =>
        `/api/v1/admin/mappings/${mappingId}/cleanup-future-schedules`,
      // 옵션 B R4 — 디러티 PENDING_PAYMENT 매핑 어드민 수동 정리 (조회/단건/일괄)
      PENDING_PAYMENT_DIRTY: '/api/v1/admin/mappings/pending-payment-dirty',
      CLEANUP_PENDING_PAYMENT: (mappingId) =>
        `/api/v1/admin/mappings/${mappingId}/cleanup-pending-payment`,
      PENDING_PAYMENT_DIRTY_BULK_CLEANUP:
        '/api/v1/admin/mappings/pending-payment-dirty/bulk-cleanup',
      /** 회기 승계 미리보기 (상담사 이전 transfer 와 별도) */
      SESSION_SUCCESSION_PREVIEW: (sourceMappingId) =>
        `/api/v1/admin/mappings/${sourceMappingId}/session-succession/preview`,
      /** 패키지 회기 상담사 배분 GET/PUT/DELETE */
      SESSION_ALLOCATIONS: (mappingId) =>
        `/api/v1/admin/mappings/${mappingId}/session-allocations`,
      /** 회기 승계 실행 */
      SESSION_SUCCESSION: (sourceMappingId) =>
        `/api/v1/admin/mappings/${sourceMappingId}/session-succession`,
      /** 매핑별 회기 승계 이력 (표시 전용) */
      SESSION_TRANSFER_HISTORY: (mappingId) =>
        `/api/v1/admin/mappings/${mappingId}/session-transfer-history`
    },

    /**
     * 통합 사용자 관리 KPI — count-only (풀 mappings/schedules 금지).
     * @see docs/project-management/ADMIN_DASHBOARD_PERF_AUDIT_20260907.md P1-a
     */
    USER_MANAGEMENT: {
      KPI_COUNTS: '/api/v1/admin/user-management/kpi-counts'
    },

    /**
     * 통합 사용자 관리 KPI — count-only (풀 mappings/schedules 금지).
     * @see docs/project-management/ADMIN_DASHBOARD_PERF_AUDIT_20260907.md P1-a
     */
    USER_MANAGEMENT: {
      KPI_COUNTS: '/api/v1/admin/user-management/kpi-counts'
    },

    /** 상담사가 배분받은 패키지 (일정 등록 내담자 선택용) */
    SESSION_ALLOCATIONS: {
      CONSULTANT: (consultantId) =>
        `/api/v1/admin/session-allocations/consultant/${consultantId}`,
      /** 진행 중 패키지 배분 요약(통합스케줄 카드용) */
      SUMMARY: '/api/v1/admin/session-allocations/summary'
    },

    /**
     * 관리자 일정 — 배정 변경(회기 정정). ADMIN only.
     * Base: /api/v1/admin/schedules/{id}/reassign-mapping
     */
    SCHEDULES: {
      REASSIGN_MAPPING: (scheduleId) =>
        `/api/v1/admin/schedules/${scheduleId}/reassign-mapping`,
      REASSIGN_MAPPING_CANDIDATES: (scheduleId) =>
        `/api/v1/admin/schedules/${scheduleId}/reassign-mapping/candidates`,
      REASSIGN_MAPPING_PREVIEW: (scheduleId) =>
        `/api/v1/admin/schedules/${scheduleId}/reassign-mapping/preview`,
      REASSIGN_MAPPING_HISTORY: (scheduleId) =>
        `/api/v1/admin/schedules/${scheduleId}/reassign-mapping/history`
    },

    /** 회기 동기화 — ACTIVE→SESSIONS_EXHAUSTED 등 상태 정합 (desync-status CTA) */
    SESSION_SYNC: {
      VALIDATE_MAPPING: (mappingId) => `/api/v1/admin/session-sync/validate/${mappingId}`
    },

    SESSION_EXTENSIONS: {
      REQUESTS: '/api/v1/admin/session-extensions/requests',
      PENDING_PAYMENT: '/api/v1/admin/session-extensions/pending-payment',
      CONFIRM_PAYMENT: (requestId) =>
        `/api/v1/admin/session-extensions/requests/${requestId}/confirm-payment`,
      CANCEL: (requestId) =>
        `/api/v1/admin/session-extensions/requests/${requestId}/cancel`
    },
    
    STATISTICS: {
      OVERALL: '/api/v1/admin/statistics/overall',
      TRENDS: '/api/v1/admin/statistics/trends',
      CHART_DATA: '/api/v1/admin/statistics/chart-data',
      RECENT_ACTIVITY: '/api/v1/admin/statistics/recent-activity',
      CONSULTATION_COMPLETION: '/api/v1/admin/statistics/consultation-completion',
      NEW_CLIENTS: '/api/v1/admin/statistics/new-clients',
      CONSULTATIONS_BY_DAY_OF_WEEK: '/api/v1/admin/statistics/consultations-by-day-of-week',
      WEEKLY_RESERVATIONS: '/api/v1/admin/statistics/weekly-reservations',
      VACATION: '/api/v1/admin/vacation-statistics',
      REFUND: '/api/v1/admin/refund-statistics'
    },
    
    WIDGETS: {
      TODAY_STATS: '/api/v1/admin/today-stats',
      PENDING_DEPOSIT_STATS: '/api/v1/admin/pending-deposit-stats',
      SYSTEM_STATUS: '/api/v1/admin/system-status'
    },

    DUPLICATE_CHECK: {
      EMAIL: '/api/v1/admin/duplicate-check/email',
      PHONE: '/api/v1/admin/duplicate-check/phone'
    }
  },
  
  SYSTEM: {
    NOTIFICATIONS: {
      // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. getCommonCodes('STATUS_GROUP') 사용
      ACTIVE: '/api/v1/system-notifications/active',
      LIST: '/api/v1/system-notifications'
    },
    
    MONITORING: {
      STATUS: '/api/v1/system/status',
      PERFORMANCE: '/api/v1/system/performance'
    }
  },
  
  AUTH: {
    CURRENT_USER: '/api/v1/auth/current-user',
    LOGIN: '/api/v1/auth/login',
    LOGOUT: '/api/v1/auth/logout'
  },

  /** 내담자 맥락 프로필 SSOT (상담일지 모달 등) */
  CLIENT_CONTEXT: {
    CONTEXT_PROFILE: (clientId) => `/api/v1/clients/${clientId}/context-profile`
  },

  /** 상담사 스코프 (본인 consultantId 강제 — 관리자 전용 경로의 403 대체) */
  CONSULTANT_RECORDS: {
    ASSIGNED_CLIENTS: (consultantId) =>
      `/api/v1/admin/consultant-records/${consultantId}/clients`
  },
  
  COMMON_CODE: {
    LIST: '/api/v1/common-codes',
    BY_GROUP: '/api/v1/common-codes/group'
  }
};

export const buildApiUrl = (endpoint, params = {}) => {
  let url = endpoint;
  
  if (Object.keys(params).length > 0) {
    const searchParams = new URLSearchParams();
    Object.entries(params).forEach(([key, value]) => {
      if (value !== null && value !== undefined) {
        searchParams.append(key, value);
      }
    });
    
    if (searchParams.toString()) {
      url += `?${searchParams.toString()}`;
    }
  }
  
  return url;
};

export const buildDateParams = (date = new Date()) => {
  return {
    date: date.toISOString().split('T')[0]
  };
};

export const buildPeriodParams = (period = 'month') => {
  return {
    period
  };
};

export const COMMON_API_URLS = {
  CONSULTANTS_WITH_VACATION_TODAY: () => 
    buildApiUrl(API_ENDPOINTS.ADMIN.CONSULTANTS.WITH_VACATION, buildDateParams()),
    
  VACATION_STATS_MONTHLY: () => 
    buildApiUrl(API_ENDPOINTS.ADMIN.STATISTICS.VACATION, buildPeriodParams('month')),
    
  ACTIVE_NOTIFICATIONS: () => 
    // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. getCommonCodes('STATUS_GROUP') 사용
    API_ENDPOINTS.SYSTEM.NOTIFICATIONS.ACTIVE
};

export const ENDPOINT_MAPPING = {
  '/api/v1/admin/consultants/with-vacation': API_ENDPOINTS.ADMIN.CONSULTANTS.WITH_VACATION,
  '/api/v1/admin/clients/with-mapping-info': API_ENDPOINTS.ADMIN.CLIENTS.WITH_MAPPING_INFO,
  '/api/v1/admin/mappings': API_ENDPOINTS.ADMIN.MAPPINGS.LIST,
  '/api/v1/admin/consultant-rating-stats': API_ENDPOINTS.ADMIN.CONSULTANTS.RATING_STATS,
  '/api/v1/admin/vacation-statistics': API_ENDPOINTS.ADMIN.STATISTICS.VACATION,
  '/api/v1/admin/statistics/consultation-completion': API_ENDPOINTS.ADMIN.STATISTICS.CONSULTATION_COMPLETION,
  '/api/v1/admin/statistics/new-clients': API_ENDPOINTS.ADMIN.STATISTICS.NEW_CLIENTS,
  '/api/v1/admin/statistics/consultations-by-day-of-week':
    API_ENDPOINTS.ADMIN.STATISTICS.CONSULTATIONS_BY_DAY_OF_WEEK,
  '/api/v1/admin/statistics/weekly-reservations':
    API_ENDPOINTS.ADMIN.STATISTICS.WEEKLY_RESERVATIONS
};

export const validateEndpoint = (endpoint) => {
  const allEndpoints = Object.values(API_ENDPOINTS)
    .flatMap(category => 
      typeof category === 'object' 
        ? Object.values(category).flatMap(subCategory =>
            typeof subCategory === 'object' 
              ? Object.values(subCategory)
              : [subCategory]
          )
        : [category]
    );
    
  return allEndpoints.includes(endpoint);
};

export const logEndpointUsage = (endpoint) => {
  if (process.env.NODE_ENV === 'development') {
    console.log(`🔗 API 호출: ${endpoint}`);
  }
};

export default API_ENDPOINTS;
