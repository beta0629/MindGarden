package com.coresolution.consultation.repository;

import com.coresolution.consultation.entity.ConsultantClientMapping;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;

/**
 * {@link ConsultantClientMappingLockRepository} 구현 (Spring Data 프래그먼트).
 *
 * @author CoreSolution
 * @since 2026-12-29
 */
public class ConsultantClientMappingLockRepositoryImpl implements ConsultantClientMappingLockRepository {

    private final EntityManager entityManager;

    public ConsultantClientMappingLockRepositoryImpl(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public void refreshWithLock(ConsultantClientMapping mapping) {
        if (mapping == null || !entityManager.contains(mapping)) {
            return;
        }
        entityManager.flush();
        entityManager.refresh(mapping, LockModeType.PESSIMISTIC_WRITE);
    }
}
