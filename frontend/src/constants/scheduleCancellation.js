/**
 * 일정 취소 구분 (BE ScheduleCancellationCategory 와 같은 값).
 *
 * @author CoreSolution
 * @since 2026-12-29
 */

export const SCHEDULE_CANCELLATION_CATEGORY = Object.freeze({
  CENTER: 'CENTER',
  CLIENT: 'CLIENT',
  OTHER: 'OTHER'
});

export const SCHEDULE_CANCELLATION_CATEGORY_OPTIONS = Object.freeze([
  { value: SCHEDULE_CANCELLATION_CATEGORY.CENTER, label: '센터 사정' },
  { value: SCHEDULE_CANCELLATION_CATEGORY.CLIENT, label: '내담자 사정' },
  { value: SCHEDULE_CANCELLATION_CATEGORY.OTHER, label: '기타' }
]);

export const SCHEDULE_CANCELLATION_UI = Object.freeze({
  CATEGORY_LABEL: '취소 구분 (선택)',
  CATEGORY_HINT:
    '월 정액은 센터 사정으로 취소했을 때만 같은 주에 다시 예약할 수 있습니다. 취소한 뒤에는 구분을 바꿀 수 없습니다.'
});
