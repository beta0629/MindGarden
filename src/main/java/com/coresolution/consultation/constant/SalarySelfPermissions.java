package com.coresolution.consultation.constant;

/**
 * 상담사 본인 급여 조회 권한 코드.
 *
 * <p>{@link ErpRestrictedPermissions} 에 포함하지 않는다. CONSULTANT 가 본인 급여만
 * 조회할 수 있도록 baseline 시드로 부여하며, 소유권 검증은 컨트롤러/서비스가 유지한다.</p>
 *
 * @author MindGarden
 * @since 2026-12-08
 */
public final class SalarySelfPermissions {

    /** 상담사 본인 급여 정산 조회 — ConsultantSalarySelfController 전용 */
    public static final String SALARY_VIEW_OWN = "SALARY_VIEW_OWN";

    private SalarySelfPermissions() {
        // 상수 클래스
    }
}
