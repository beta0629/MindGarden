package com.coresolution.consultation.constant;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 인천 테넌트 SMS slash-display Flyway DATA 마이그레이션 파일 스모크.
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@DisplayName("인천 SMS slash-display Flyway")
class TenantIncheonSmsSlashDisplayMigrationSmokeTest {

    private static final Path MIGRATION_PATH = Path.of(
        "src/main/resources/db/migration/"
            + "V20261208_102__tenant_incheon_sms_templates_consultant_slash_display.sql");

    private static final Pattern SESSION_ENDING_SOON_WHERE = Pattern.compile(
        "code_value\\s*=\\s*'SESSION_ENDING_SOON'",
        Pattern.CASE_INSENSITIVE);

    @Test
    @DisplayName("V20261208_102 — 인천 7키 REPLACE·멱등 LIKE·SESSION_ENDING_SOON 미대상")
    void tenantIncheonSlashDisplayMigrationPresent() throws Exception {
        assertThat(Files.exists(MIGRATION_PATH)).isTrue();
        String sql = Files.readString(MIGRATION_PATH);

        assertThat(sql).contains("tenant_id = 'tenant-incheon-counseling-001'");
        assertThat(sql).contains("code_group = 'SMS_TEMPLATE'");

        assertThat(sql).contains("REPLACE(");
        assertThat(sql).contains("'{{consultantName}}/원장'");
        assertThat(sql).contains("'{{consultantSlashDisplay}}'");
        assertThat(sql).contains("'{{consultantName}} 상담사'");

        assertThat(sql).contains("code_value = 'CONSULTATION_CONFIRMED'");
        assertThat(sql).contains("code_value = 'RESERVATION_REMINDER_D2'");
        assertThat(sql).contains("code_value = 'RESERVATION_IMMEDIATE_SINGLE'");
        assertThat(sql).contains("code_value = 'RESERVATION_IMMEDIATE_LATE'");
        assertThat(sql).contains("code_value = 'INITIAL_GUIDE_OFFLINE'");
        assertThat(sql).contains("code_value = 'PAYMENT_COMPLETED'");
        assertThat(sql).contains("code_value = 'INITIAL_GUIDE_ONLINE'");

        assertThat(sql).contains("LIKE '%{{consultantName}}/원장%'");
        assertThat(sql).contains("LIKE '%{{consultantName}} 상담사%'");
        assertThat(sql).containsIgnoringCase("멱등");

        assertThat(SESSION_ENDING_SOON_WHERE.matcher(sql).find())
            .as("SESSION_ENDING_SOON must not appear as a code_value WHERE target")
            .isFalse();
        assertThat(sql).containsIgnoringCase("SESSION_ENDING_SOON");
        assertThat(sql).containsIgnoringCase("Left unchanged");

        // 주석의 "INSERT 없음" 문구는 허용 — 실제 INSERT 문만 금지
        assertThat(sql).doesNotContainPattern("(?im)^\\s*INSERT\\b");
    }
}
