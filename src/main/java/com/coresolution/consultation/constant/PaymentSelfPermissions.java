package com.coresolution.consultation.constant;

/**
 * 내담자 본인 결제 조회·검증 권한 코드.
 *
 * <p>{@link ErpRestrictedPermissions} 에 포함하지 않는다. CLIENT 가 본인 결제만
 * 조회·검증할 수 있도록 baseline 시드로 부여하며, 소유권 검증은 컨트롤러가 유지한다.</p>
 *
 * @author MindGarden
 * @since 2026-12-08
 */
public final class PaymentSelfPermissions {

    /** 내담자 본인 결제 단건·결제자별 목록·검증 — PaymentController own-scope 전용 */
    public static final String PAYMENT_VIEW_OWN = "PAYMENT_VIEW_OWN";

    private PaymentSelfPermissions() {
        // 상수 클래스
    }
}
