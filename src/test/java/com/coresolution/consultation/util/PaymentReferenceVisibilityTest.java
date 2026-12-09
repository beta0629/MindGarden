package com.coresolution.consultation.util;

import static org.assertj.core.api.Assertions.assertThat;

import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.User;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link PaymentReferenceVisibility} — STAFF·역할미확인 fail-closed.
 *
 * @author CoreSolution
 * @since 2026-12-09
 */
@DisplayName("PaymentReferenceVisibility — STAFF 결제 참조 가시성")
class PaymentReferenceVisibilityTest {

    private static final String REF = "pay_ref_ABC123";

    @Test
    @DisplayName("STAFF·null 역할은 숨김, ADMIN·CONSULTANT·CLIENT 는 원문")
    void visibleFor_hidesStaffAndNullRole() {
        assertThat(PaymentReferenceVisibility.visibleFor(UserRole.STAFF, REF)).isNull();
        assertThat(PaymentReferenceVisibility.visibleFor(UserRole.ADMIN, REF)).isEqualTo(REF);
        assertThat(PaymentReferenceVisibility.visibleFor(UserRole.CONSULTANT, REF)).isEqualTo(REF);
        assertThat(PaymentReferenceVisibility.visibleFor(UserRole.CLIENT, REF)).isEqualTo(REF);
        assertThat(PaymentReferenceVisibility.visibleFor((UserRole) null, REF)).isNull();
        assertThat(PaymentReferenceVisibility.visibleFor(UserRole.STAFF, null)).isNull();
    }

    @Test
    @DisplayName("User 오버로드 — STAFF·null 사용자는 숨김")
    void visibleFor_userOverload() {
        User staff = new User();
        staff.setRole(UserRole.STAFF);
        User admin = new User();
        admin.setRole(UserRole.ADMIN);

        assertThat(PaymentReferenceVisibility.visibleFor(staff, REF)).isNull();
        assertThat(PaymentReferenceVisibility.visibleFor(admin, REF)).isEqualTo(REF);
        assertThat(PaymentReferenceVisibility.visibleFor((User) null, REF)).isNull();
    }
}
