package com.coresolution.consultation.service;

import java.util.List;
import java.util.Map;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.ConsultantClientMapping;

/**
 * 내담자 매핑 목록({@code GET /api/v1/admin/mappings/client}) 응답 페이로드 조립.
 *
 * <p>money-path SSOT: paymentAmount · paymentStatus · productTitle · lineTotalMinor ·
 * paymentProvider · pgAmount · cashDueMinor · orderStatus · pgPaymentStatus ·
 * effectivePaymentStatus 를 매핑·주문·주문라인·Payment 에서 보강한다.
 * 주문/Payment가 있으면 paymentStatus=effective · paymentAmount=pgAmount 로 1차 필드도 덮어쓴다.
 * 값은 존재할 때만 채우고 없으면 null(발명 금지).</p>
 *
 * @author CoreSolution
 * @since 2026-09-17
 */
public interface ClientMappingListPayloadService {

    /**
     * 매핑 엔티티 목록을 API 페이로드 Map 목록으로 변환한다.
     *
     * <p>응답에 {@code paymentReference} 를 실을 때는
     * {@link #buildPayloads(List, UserRole)} 를 사용해 역할별 가시성을 적용한다.
     * 본 오버로드는 집계 전용 등 내부 사용용이다.</p>
     *
     * @param mappings 내담자 매핑 (테넌트 스코프 조회 결과)
     * @return 보강된 매핑 페이로드 목록
     */
    List<Map<String, Object>> buildPayloads(List<ConsultantClientMapping> mappings);

    /**
     * 매핑 페이로드를 조립하고 호출자 역할에 따라 결제 참조를 스크럽한다.
     *
     * <p>{@code paymentReference}/{@code paymentId} 만
     * {@link com.coresolution.consultation.util.PaymentReferenceVisibility} 로 처리한다.
     * 금액 필드는 그대로 둔다. {@code viewerRole} 이 null 이면 fail-closed(숨김).</p>
     *
     * @param mappings   내담자 매핑 (테넌트 스코프 조회 결과)
     * @param viewerRole 호출자 역할 (null 이면 참조 숨김)
     * @return 보강·가시성 적용된 매핑 페이로드 목록
     */
    List<Map<String, Object>> buildPayloads(List<ConsultantClientMapping> mappings, UserRole viewerRole);
}
