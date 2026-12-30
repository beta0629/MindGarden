package com.coresolution.consultation.dto;

/**
 * 월 정액 환불 미리보기. 실제 환불·종료와 같은 서버 계산 결과이다.
 *
 * @param refundSessions 환불하면 없어질 남은 회기 수 (남은 회기는 한 번에 환불한다)
 * @param refundAmount   환불액(원). 환불할 수 없으면 null
 * @param blockReason    환불할 수 없는 사유 (사용자 안내 문구). 환불할 수 있으면 null
 * @author CoreSolution
 * @since 2026-12-29
 */
public record MonthlySubscriptionRefundPreviewResponse(
        int refundSessions, Long refundAmount, String blockReason) {
}
