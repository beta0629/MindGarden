package com.coresolution.consultation.constant;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 인천 SESSION_ENDING_SOON remainingSessions 플레이스홀더 Flyway(102) 스모크.
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@DisplayName("인천 SMS SESSION_ENDING_SOON remainingSessions Flyway (102)")
class TenantIncheonSessionEndingSoonRemainingSessionsMigrationSmokeTest {

    private static final Path MIGRATION_PATH = Path.of(
            "src/main/resources/db/migration/"
                    + "V20261209_102__session_ending_soon_remaining_sessions_placeholder.sql");

    @Test
    @DisplayName("V20261209_102 — 인천 본문 치환·variables 멱등, 알림 키 INSERT 없음")
    void migrationScopeAndIdempotency() throws Exception {
        assertThat(Files.exists(MIGRATION_PATH)).isTrue();
        String sql = Files.readString(MIGRATION_PATH);

        assertThat(sql).contains("tenant_id = 'tenant-incheon-counseling-001'");
        assertThat(sql).contains("code_group = 'SMS_TEMPLATE'");
        assertThat(sql).contains("code_value = 'SESSION_ENDING_SOON'");
        assertThat(sql).contains("마지막 1회기");
        assertThat(sql).contains("마지막 {{remainingSessions}}회기");
        assertThat(sql).contains("JSON_QUOTE('remainingSessions')");
        assertThat(sql).contains("NOT JSON_CONTAINS(");
        assertThat(sql).containsIgnoringCase("멱등");

        assertThat(sql).doesNotContainPattern("(?im)^\\s*INSERT\\b");
        assertThat(sql).doesNotContainPattern("(?im)^\\s*DELETE\\b");
    }
}
