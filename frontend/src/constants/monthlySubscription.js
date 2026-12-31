/**
 * 월 정액 패키지 화면 상수. 종료일·회기 수는 서버 계산값만 표시하므로 여기에 산식을 두지 않는다.
 *
 * @author CoreSolution
 * @since 2026-12-29
 */

/** 패키지·매핑 이용 방식 (BE ConsultationPackageUsageType 과 동일). 값이 없으면 회기권 */
export const PACKAGE_USAGE_TYPE = Object.freeze({
  SESSION_PASS: 'SESSION_PASS',
  MONTHLY_SUBSCRIPTION: 'MONTHLY_SUBSCRIPTION'
});

export const PACKAGE_USAGE_TYPE_LABELS = Object.freeze({
  [PACKAGE_USAGE_TYPE.SESSION_PASS]: '회기권',
  [PACKAGE_USAGE_TYPE.MONTHLY_SUBSCRIPTION]: '월 정액'
});

export const PACKAGE_USAGE_TYPE_OPTIONS = Object.freeze(
  Object.entries(PACKAGE_USAGE_TYPE_LABELS).map(([value, label]) => ({ value, label }))
);

/** 상담 요일. 값은 서버와 같은 ISO 요일(1=월 .. 7=일) */
export const CONSULTATION_WEEKDAY_OPTIONS = Object.freeze(
  ['월', '화', '수', '목', '금', '토', '일'].map((label, index) => ({ value: index + 1, label }))
);

/** 남은 회기를 세는 회기권 상태 (BE MonthlySubscriptionDeferredStartService 와 동일) */
export const DEFERRING_SESSION_PASS_STATUS = 'ACTIVE';

export const MONTHLY_SUBSCRIPTION_UI = Object.freeze({
  ALLOCATION_UNAVAILABLE: '월 정액 패키지는 회기 배분을 사용할 수 없습니다.',
  USAGE_TYPE_LABEL: '이용 방식',
  PRODUCT_HINT: '주 1회, 이용 기간의 해당 요일 수만큼 서버가 계산합니다.',
  PERIOD_START_LABEL: '이용 시작일',
  WEEKDAY_LABEL: '상담 요일',
  WEEKDAY_PLACEHOLDER: '시작일을 먼저 고르세요',
  PERIOD_LABEL: '이용 기간',
  SESSIONS_LABEL: '회기 수',
  EXPIRED_LABEL: '소멸',
  EXPIRED_SUFFIX: '회',
  SINGLE_ONLY_HINT: '월 정액은 다른 패키지와 함께 고를 수 없습니다.',
  PREVIEW_GUIDE: '이용 시작일을 고르면 종료일과 회기 수를 보여 드립니다.',
  PREVIEW_LOADING: '이용 기간을 확인하고 있습니다.',
  PREVIEW_FAILED: '이용 기간을 불러오지 못했습니다. 잠시 후 다시 시도해 주세요.',
  PREVIEW_PENDING: '배정하면 확인할 수 있습니다',
  INPUT_REQUIRED: '이용 시작일과 상담 요일을 선택해 주세요.',
  DEFERRED_START_PREFIX: '남은 회기 ',
  DEFERRED_START_SUFFIX: '회 사용 후 시작',
  DEFERRED_GUIDE: '회기를 다 쓴 다음 날부터 한 달 동안 이용합니다. 종료일과 회기 수는 시작일이 정해질 때 계산합니다.',
  DEFERRED_WEEKDAY_PLACEHOLDER: '상담 요일을 고르세요',
  DEFERRED_WEEKDAY_REQUIRED: '상담 요일을 선택해 주세요.',
  DEFERRED_PERIOD_LABEL: '대기 · 회기 소진 후 시작',
  DEFERRED_SESSIONS_LABEL: '시작일이 정해지면 계산합니다',
  REFUND_TITLE: '환불 금액',
  WON_SUFFIX: '원',
  REFUND_HINT: '월 정액은 남은 회기를 한 번에 환불합니다. 결제 금액에서 사용한 회기를 1회 상담 금액으로 빼고 계산합니다.',
  REFUND_LOADING: '환불 금액을 확인하고 있습니다.',
  REFUND_FAILED: '환불 금액을 불러오지 못했습니다. 잠시 후 다시 시도해 주세요.',
  REFUND_BASIS_LABEL: '환불 기준 단회 상품',
  REFUND_BASIS_PLACEHOLDER: '1회기 상담 상품을 선택해 주세요',
  REFUND_BASIS_REQUIRED: '월 정액은 환불 기준 단회 상품을 선택해야 합니다.'
});
