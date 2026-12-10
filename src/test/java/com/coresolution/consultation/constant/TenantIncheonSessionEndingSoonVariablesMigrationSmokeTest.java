package com.coresolution.consultation.constant;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 인천 SESSION_ENDING_SOON variables slash-display Flyway(105) 및
 * remainingSessions 플레이스홀더(102) 스모크.
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@DisplayName("인천 SMS SESSION_ENDING_SOON variables Flyway (105)")
class TenantIncheonSessionEndingSoonVariablesMigrationSmokeTest {

    private static final Path MIGRATION_PATH = Path.of(
            "src/main/resources/db/migration/"
                    + "V20261208_105__tenant_incheon_session_ending_soon_variables_slash_display.sql");

    private static final Path REMAINING_SESSIONS_MIGRATION_PATH = Path.of(
            "src/main/resources/db/migration/"
                    + "V20261209_102__session_ending_soon_remaining_sessions_placeholder.sql");

    @Test
    @DisplayName("V20261208_105 — 인천·SESSION_ENDING_SOON variables 멱등, INSERT·글로벌 없음")
    void migrationScopeAndIdempotency() throws Exception {
        assertThat(Files.exists(MIGRATION_PATH)).isTrue();
        String sql = Files.readString(MIGRATION_PATH);

        assertThat(sql).contains("tenant_id = 'tenant-incheon-counseling-001'");
        assertThat(sql).contains("code_group = 'SMS_TEMPLATE'");
        assertThat(sql).contains("code_value = 'SESSION_ENDING_SOON'");
        assertThat(sql).contains("'consultantSlashDisplay'");
        assertThat(sql).contains("JSON_ARRAY_APPEND(");
        assertThat(sql).contains("NOT JSON_CONTAINS(");
        assertThat(sql).containsIgnoringCase("멱등");

        assertThat(sql).doesNotContainPattern("(?im)^\\s*INSERT\\b");
        assertThat(sql).doesNotContainPattern("(?im)^\\s*DELETE\\b");
        assertThat(sql).doesNotContain("tenant_id IS NULL");
    }

    @Test
    @DisplayName("V20261209_102 — remainingSessions 변수·본문 치환 멱등, V004 미수정")
    void remainingSessionsPlaceholderMigration_presentAndScoped() throws Exception {
        assertThat(Files.exists(REMAINING_SESSIONS_MIGRATION_PATH)).isTrue();
        String sql = Files.readString(REMAINING_SESSIONS_MIGRATION_PATH);

        assertThat(sql).contains("{{remainingSessions}}");
        assertThat(sql).contains("JSON_QUOTE('remainingSessions')");
        assertThat(sql).contains("tenant-incheon-counseling-001");
        assertThat(sql).doesNotContainPattern("(?im)^\\s*INSERT\\b");
    }
}
