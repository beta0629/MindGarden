package com.coresolution.consultation.constant;

/**
 * 권한 부여·회수 거부 시 사용자에게 노출하는 메시지 SSOT.
 *
 * <p>OpsExclusive 와 AdminOnly/ErpRestricted 거부를 분리한다.
 * 컨트롤러는 코드 목록을 붙일 때 마침표 뒤 콜론 이중 구두점이 나지 않게
 * (마침표 제거 후 {@code ": " + codes}) 이어 붙인다.</p>
 *
 * @author CoreSolution
 * @since 2026-12-09
 */
public final class PermissionGrantUserFacingMessages {

    private PermissionGrantUserFacingMessages() {
    }

    public static final String MSG_OPS_EXCLUSIVE_NOT_GRANTABLE_TO_TENANT_ROLE =
            "플랫폼 OPS 전용 권한은 테넌트 역할에 부여할 수 없습니다.";

    public static final String MSG_ADMIN_ONLY_NOT_GRANTABLE_TO_NON_ADMIN_ROLE =
            "관리자가 아닌 역할에는 운영재무·ADMIN 전용 권한을 부여할 수 없습니다.";
}
