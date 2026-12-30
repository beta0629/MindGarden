package com.coresolution.consultation.service;

import java.time.LocalDate;

/**
 * 이용 기간이 끝난 월 정액의 남은 회기 소멸. 환불 전표는 만들지 않는다.
 *
 * @author CoreSolution
 * @since 2026-12-29
 */
public interface MonthlySubscriptionExpiryService {

    /**
     * 모든 활성 테넌트를 차례로 처리한다. 한 테넌트가 실패해도 나머지는 계속한다.
     *
     * @param today 기준일 (Asia/Seoul)
     * @return 전체 집계
     */
    ExpiryResult expireForAllActiveTenants(LocalDate today);

    /**
     * 테넌트 하나를 처리한다. 매핑마다 트랜잭션이 따로이며 다시 실행해도 결과가 같다.
     *
     * @param tenantId 테넌트 ID
     * @param today    기준일 (Asia/Seoul)
     * @return 집계
     */
    ExpiryResult expireForTenant(String tenantId, LocalDate today);

    /**
     * 처리 집계.
     *
     * @param expiredMappings 소멸·종료한 매핑 수
     * @param expiredSessions 소멸한 회기 수
     * @param postponed       끝나지 않은 상담이 있어 미룬 매핑 수
     * @param failed          실패한 매핑·테넌트 수
     */
    record ExpiryResult(int expiredMappings, int expiredSessions, int postponed, int failed) {

        /** 처리한 것이 없는 결과. */
        public static final ExpiryResult EMPTY = new ExpiryResult(0, 0, 0, 0);

        /**
         * 두 집계를 더한다.
         *
         * @param other 다른 집계
         * @return 합계
         */
        public ExpiryResult plus(ExpiryResult other) {
            return new ExpiryResult(
                    expiredMappings + other.expiredMappings,
                    expiredSessions + other.expiredSessions,
                    postponed + other.postponed,
                    failed + other.failed);
        }
    }
}
