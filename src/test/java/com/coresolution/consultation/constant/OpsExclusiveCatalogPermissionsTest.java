package com.coresolution.consultation.constant;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * {@link OpsExclusiveCatalogPermissions} / {@link AdminOnlyCatalogPermissions} 경계 단위 테스트.
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@DisplayName("OpsExclusiveCatalogPermissions")
class OpsExclusiveCatalogPermissionsTest {

    @Test
    @DisplayName("OPS_SYSTEM_CONFIG 는 OpsExclusive · AdminOnly CODES 에는 없음")
    void opsSystemConfig_isOpsExclusive_notAdminOnly() {
        assertThat(OpsExclusiveCatalogPermissions.isOpsExclusive(
                OpsExclusiveCatalogPermissions.OPS_SYSTEM_CONFIG)).isTrue();
        assertThat(AdminOnlyCatalogPermissions.isAdminOnlyRestricted(
                OpsExclusiveCatalogPermissions.OPS_SYSTEM_CONFIG)).isFalse();
        assertThat(AdminOnlyCatalogPermissions.CODES)
                .doesNotContain(OpsExclusiveCatalogPermissions.OPS_SYSTEM_CONFIG);
    }

    @Test
    @DisplayName("USER_MANAGE 등 AdminOnly 는 OpsExclusive 아님")
    void adminOnly_notOpsExclusive() {
        assertThat(OpsExclusiveCatalogPermissions.isOpsExclusive(
                AdminOnlyCatalogPermissions.USER_MANAGE)).isFalse();
        assertThat(OpsExclusiveCatalogPermissions.isOpsExclusive(
                AdminOnlyCatalogPermissions.SYSTEM_CONFIGURATION)).isFalse();
    }

    @Test
    @DisplayName("OpsExclusiveAccess.isOpsExclusive 위임")
    void opsExclusiveAccess_delegates() {
        assertThat(OpsExclusiveAccess.isOpsExclusive(
                OpsExclusiveCatalogPermissions.OPS_SYSTEM_CONFIG)).isTrue();
        assertThat(OpsExclusiveAccess.PLATFORM_OPS_ONLY_ROUTE_PATTERNS).isNotEmpty();
    }
}
