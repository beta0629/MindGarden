package com.coresolution.consultation.util;

import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.User;

/**
 * STAFF 응답에서 결제 참조번호(PG/merchant reference)만 숨기는 가시성 헬퍼.
 *
 * <p>금액({@code packagePrice}/{@code paymentAmount}/{@code pgAmount} 등)·연락처·매핑/회기 정보는
 * 그대로 두고, {@code paymentReference} 및 샵 주문 {@code paymentId} 같은 결제 참조만 STAFF 에게
 * null 로 내린다.</p>
 *
 * <p><b>Fail-closed:</b> 역할이 null(미확인)이거나 STAFF(비관리자)이면 숨긴다.
 * JWT {@code ROLE_STAFF} 만 있고 DB {@code User} 가 없어 역할이 null 인 경우에도 원문을 노출하지 않는다.
 * 원문 노출은 역할이 해석된 비-STAFF(ADMIN·CONSULTANT·CLIENT 등)에만 허용한다.</p>
 *
 * <p>역할 문자열을 하드코딩하지 않고 {@link UserRole#isStaff()} / {@link UserRole#isAdmin()} 만 사용한다.</p>
 *
 * @author CoreSolution
 * @since 2026-12-09
 */
public final class PaymentReferenceVisibility {

    private PaymentReferenceVisibility() {
    }

    /**
     * 역할에 따라 결제 참조 원문을 노출하거나 숨긴다.
     *
     * @param role 호출자 역할 (null 이면 숨김 — fail-closed)
     * @param raw  결제 참조 원문 (null 허용)
     * @return 역할 미확인·STAFF(비관리자)이면 null, 그 외(해석된 비-STAFF)는 {@code raw}
     */
    public static String visibleFor(UserRole role, String raw) {
        if (role == null || (role.isStaff() && !role.isAdmin())) {
            return null;
        }
        return raw;
    }

    /**
     * 사용자 역할에 따라 결제 참조 원문을 노출하거나 숨긴다.
     *
     * @param user 호출자 (null 이면 숨김 — fail-closed)
     * @param raw  결제 참조 원문 (null 허용)
     * @return 사용자/역할 미확인·STAFF(비관리자)이면 null, 그 외는 {@code raw}
     */
    public static String visibleFor(User user, String raw) {
        return visibleFor(user != null ? user.getRole() : null, raw);
    }
}
