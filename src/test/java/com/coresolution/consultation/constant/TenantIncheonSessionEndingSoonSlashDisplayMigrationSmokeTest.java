package com.coresolution.consultation.constant;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 인천 테넌트 SESSION_ENDING_SOON 「담당 선생님과 상의하여」 slash-display Flyway(104) 스모크.
 *
 * <p>파일 정적 검사 + REPLACE 체인을 Java 로 재현해 대표 본문에서 「선생님」 0 을 확인한다.</p>
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@DisplayName("인천 SMS SESSION_ENDING_SOON slash-display Flyway (104)")
class TenantIncheonSessionEndingSoonSlashDisplayMigrationSmokeTest {

    private static final Path MIGRATION_PATH = Path.of(
        "src/main/resources/db/migration/"
            + "V20261208_104__tenant_incheon_session_ending_soon_slash_display.sql");

    private static final List<String> INCHEON_OVERRIDE_KEYS = List.of(
        "CONSULTATION_CONFIRMED",
        "RESERVATION_REMINDER_D2",
        "RESERVATION_IMMEDIATE_SINGLE",
        "RESERVATION_IMMEDIATE_LATE",
        "INITIAL_GUIDE_OFFLINE",
        "PAYMENT_COMPLETED",
        "INITIAL_GUIDE_ONLINE",
        "CONSULTATION_REMINDER",
        "SCHEDULE_CHANGED",
        "SESSION_ENDING_SOON",
        "CONSULTATION_CANCELLED");

    /** Step 2 REPLACE 쌍 (안쪽부터 적용되는 순서). */
    private static final Pattern REPLACE_PAIR = Pattern.compile(
        "^\\s*'([^']+)',\\s*'([^']*)'\\),\\s*$", Pattern.MULTILINE);

    @Test
    @DisplayName("V20261208_104 — 인천·SMS_TEMPLATE 한정, 님과 패턴, 멱등 LIKE, INSERT·글로벌 없음")
    void migrationScopeAndIdempotency() throws Exception {
        assertThat(Files.exists(MIGRATION_PATH)).isTrue();
        String sql = Files.readString(MIGRATION_PATH);

        assertThat(sql).contains("tenant_id = 'tenant-incheon-counseling-001'");
        assertThat(sql).contains("code_group = 'SMS_TEMPLATE'");
        assertThat(sql).contains("code_value = 'SESSION_ENDING_SOON'");
        assertThat(sql).contains("'담당 선생님과 상의하여'");
        assertThat(sql).contains("'{{consultantSlashDisplay}}님과 상의하여'");
        assertThat(sql).contains("LIKE '%선생님%'");
        assertThat(sql).containsIgnoringCase("멱등");
        for (String key : INCHEON_OVERRIDE_KEYS) {
            assertThat(sql).as("11키 포함: " + key).contains("'" + key + "'");
        }

        assertThat(sql).contains("'consultantSlashDisplay'");
        assertThat(sql).contains("JSON_ARRAY_APPEND(");
        assertThat(sql).contains("NOT JSON_CONTAINS(");

        assertThat(sql).doesNotContainPattern("(?im)^\\s*INSERT\\b");
        assertThat(sql).doesNotContainPattern("(?im)^\\s*DELETE\\b");
        assertThat(sql).doesNotContain("tenant_id IS NULL");
        // 와/과 조사 직결 금지 (formatSlashDisplay 는 조사 없음)
        assertThat(sql).doesNotContain("{{consultantSlashDisplay}}과");
        assertThat(sql).doesNotContain("{{consultantSlashDisplay}}와");
    }

    @Test
    @DisplayName("Step 2 REPLACE 체인 재현 — 대표 본문 「선생님」 0, 자연스러운 님과/님께")
    void replaceChain_removesAllTeacherLiterals() throws Exception {
        String sql = Files.readString(MIGRATION_PATH);
        String step2 = sql.substring(sql.indexOf("-- Step 2"), sql.indexOf("-- Step 3"));
        Matcher m = REPLACE_PAIR.matcher(step2);
        List<String[]> pairs = new ArrayList<>();
        while (m.find()) {
            pairs.add(new String[] {m.group(1), m.group(2)});
        }
        assertThat(pairs).as("Step 2 REPLACE 쌍").hasSize(13);
        assertThat(pairs.get(pairs.size() - 1)[0]).as("마지막은 단독 선생님 catch-all").isEqualTo("선생님");

        assertThat(apply(pairs, "남은 회기는 1회입니다. 이후 일정은 담당 선생님과 상의하여 정해 주세요."))
            .isEqualTo("남은 회기는 1회입니다. 이후 일정은 {{consultantSlashDisplay}}님과 상의하여 정해 주세요.");
        assertThat(apply(pairs, "문의는 담당 선생님께 해 주세요."))
            .isEqualTo("문의는 {{consultantSlashDisplay}}님께 해 주세요.");
        assertThat(apply(pairs, "({{consultantName}} 선생님) 상담선생님: 확인"))
            .isEqualTo("({{consultantSlashDisplay}}) 담당: 확인");
        assertThat(apply(pairs, "{{consultantName}} 상담선생님과 일정이 취소되었습니다."))
            .isEqualTo("{{consultantSlashDisplay}}님과 일정이 취소되었습니다.");
        assertThat(apply(pairs, "({{consultantSlashDisplay}} 선생님)"))
            .isEqualTo("({{consultantSlashDisplay}})");
        assertThat(apply(pairs, "{{consultantSlashDisplay}} 선생님과 상담이 확정되었습니다."))
            .isEqualTo("{{consultantSlashDisplay}}님과 상담이 확정되었습니다.");
        assertThat(apply(pairs, "{{consultantName}}선생님께 문의"))
            .isEqualTo("{{consultantSlashDisplay}}님께 문의");

        for (String body : List.of(
                "담당선생님과 상의", "상담 선생님 안내", "상담선생님 안내", "선생님과 함께",
                "{{consultantName}}선생님", "{{consultantSlashDisplay}}선생님",
                "{{consultantName}} 상담선생님과 일정", "{{consultantSlashDisplay}}선생님과 일정")) {
            String out = apply(pairs, body);
            assertThat(out).as(body).doesNotContain("선생님");
            assertThat(out).as("조사 직결 금지: " + body)
                .doesNotContain("{{consultantSlashDisplay}}과")
                .doesNotContain("{{consultantSlashDisplay}}께");
            assertThat(apply(pairs, out)).as("재적용 멱등: " + body).isEqualTo(out);
        }
    }

    private static String apply(List<String[]> pairs, String body) {
        String out = body;
        for (String[] pair : pairs) {
            out = out.replace(pair[0], pair[1]);
        }
        return out;
    }
}
