package com.coresolution.consultation.dto;

/**
 * 회기권 부분 환불 예상액 미리보기. 실제 전표·회기 차감과 같은
 * {@code calculateRefundableAmount} 산식이며 저장하지 않는다.
 *
 * @param refundSessions 요청한 환불 회기 수
 * @param refundAmount   예상 환불액(원)
 * @author CoreSolution
 * @since 2027-01-01
 */
public record PartialRefundPreviewResponse(int refundSessions, Long refundAmount) {
}
