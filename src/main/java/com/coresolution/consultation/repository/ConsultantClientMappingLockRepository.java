package com.coresolution.consultation.repository;

import com.coresolution.consultation.entity.ConsultantClientMapping;

/**
 * 매핑 행 비관적 락 재조회 — {@link ConsultantClientMappingRepository} 커스텀 프래그먼트.
 *
 * <p>같은 트랜잭션에서 이미 읽어 둔 매핑은 잠금 조회로도 값이 갱신되지 않으므로, 잠근 채 최신 커밋 값으로 다시
 * 읽는다. 반드시 트랜잭션 안에서 호출한다.</p>
 *
 * @author CoreSolution
 * @since 2026-12-29
 */
public interface ConsultantClientMappingLockRepository {

    /**
     * 매핑을 {@code PESSIMISTIC_WRITE} 로 잠그고 DB 값으로 갱신한다. 저장 대기 중인 변경은 먼저 반영한다.
     *
     * @param mapping 영속 상태의 매핑 (null 이거나 비영속이면 무시)
     */
    void refreshWithLock(ConsultantClientMapping mapping);
}
