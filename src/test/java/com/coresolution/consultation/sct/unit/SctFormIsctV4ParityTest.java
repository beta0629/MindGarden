package com.coresolution.consultation.sct.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import com.coresolution.consultation.sct.constant.SctFormType;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

/**
 * ISCT v4 SSOT JSON 과 Flyway 시드·classpath 리소스 원문 일치 검증.
 *
 * @author MindGarden
 * @since 2026-12-02
 */
class SctFormIsctV4ParityTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final List<String> ONLINE_CODES = List.of("ISCT-50", "ISCT-S50", "ISCT-M50");
    private static final Pattern ITEM_ROW = Pattern.compile(
            "SELECT\\s+(\\d+)\\s+AS\\s+item_no,\\s+'((?:[^']|'')*)'\\s+AS\\s+prompt_text,"
                    + "\\s+'([^']+)'\\s+AS\\s+domain_code,\\s+'((?:[^']|'')*)'\\s+AS\\s+domain_label,"
                    + "[^,]*,[^,]*,\\s*(\\d)\\s+AS\\s+allows_not_applicable,"
                    + "\\s*(\\d+)\\s+AS\\s+sort_order",
            Pattern.CASE_INSENSITIVE);

    @Test
    void seedMatchesIsctV4Ssot_threeOnlineFormsFiftyItems() throws Exception {
        JsonNode ssot;
        try (InputStream in = getClass().getResourceAsStream("/sct/isct_v4_forms.json")) {
            ssot = MAPPER.readTree(in);
        }
        String sql = Files.readString(
                Path.of("src/main/resources/db/migration/V20261202_001__seed_sct_form_isct_v4.sql"),
                StandardCharsets.UTF_8);

        for (String formType : ONLINE_CODES) {
            JsonNode form = ssot.path(formType);
            assertTrue(form.path("online_enabled").asBoolean(), formType + " online");
            JsonNode expectedItems = form.path("items");
            assertEquals(50, expectedItems.size(), formType + " expected 50");

            String block = extractFormBlock(sql, formType);
            Matcher m = ITEM_ROW.matcher(block);
            int count = 0;
            while (m.find()) {
                count++;
                int itemNo = Integer.parseInt(m.group(1));
                String prompt = m.group(2).replace("''", "'");
                String domainCode = m.group(3);
                String domainLabel = m.group(4).replace("''", "'");
                boolean allowsNa = "1".equals(m.group(5));
                int sort = Integer.parseInt(m.group(6));
                assertEquals(itemNo, sort, formType + " sort==itemNo");
                assertFalse(allowsNa, formType + " NA must be 0 item " + itemNo);

                JsonNode exp = expectedItems.get(itemNo - 1);
                assertEquals(itemNo, exp.path("no").asInt());
                assertEquals(exp.path("text").asText(), prompt,
                        formType + " item " + itemNo + " text");

                int part = exp.path("part").asInt();
                assertEquals("PART_" + part, domainCode, formType + " domainCode item " + itemNo);

                JsonNode partMeta = findPart(form.path("parts"), part);
                assertEquals(partMeta.path("manual_label").asText(), domainLabel,
                        formType + " domainLabel item " + itemNo);
                JsonNode range = partMeta.path("range");
                assertTrue(itemNo >= range.get(0).asInt() && itemNo <= range.get(1).asInt(),
                        formType + " item " + itemNo + " in part range");
            }
            assertEquals(50, count, formType + " seed rows");

            assertTrue(block.contains(form.path("sheet_intro").asText().replace("'", "''"))
                            || sql.contains(form.path("sheet_intro").asText().replace("'", "''")),
                    formType + " sheet_intro in seed");
            assertTrue(sql.contains("'" + formType + "'"), formType + " form_type in seed");
        }
        assertFalse(sql.contains("'ISCT-Y50'"), "Y50 not seeded for online");
    }

    @Test
    void classpathResourceByteIdenticalToDocsAttachment() throws Exception {
        byte[] docs = Files.readAllBytes(
                Path.of("docs/project-management/attachments/isct_v4_forms.json"));
        byte[] main;
        try (InputStream in = getClass().getClassLoader()
                .getResourceAsStream("sct/isct_v4_forms.json")) {
            main = in.readAllBytes();
        }
        assertEquals(docs.length, main.length);
        assertEquals(
                java.util.Arrays.hashCode(docs),
                java.util.Arrays.hashCode(main));
    }

    @Test
    void formTypeEnum_onlineSupportedAndCodes() {
        assertEquals("ISCT-50", SctFormType.ISCT_50.code());
        assertEquals("ISCT-S50", SctFormType.ISCT_S50.code());
        assertEquals("ISCT-M50", SctFormType.ISCT_M50.code());
        assertEquals(SctFormType.ISCT_50, SctFormType.fromCode("ISCT-50"));
        assertEquals(SctFormType.ISCT_S50, SctFormType.fromCode("ISCT-S50"));
        assertEquals(SctFormType.ADULT, SctFormType.fromCode("ADULT"));
        assertTrue(SctFormType.ISCT_50.isOnlineSupported());
        assertTrue(SctFormType.ISCT_S50.isOnlineSupported());
        assertTrue(SctFormType.ISCT_M50.isOnlineSupported());
        assertFalse(SctFormType.ADULT.isOnlineSupported());
        assertFalse(SctFormType.ADOLESCENT.isOnlineSupported());
        assertFalse(SctFormType.CHILD.isOnlineSupported());
        assertFalse(SctFormType.ISCT_Y50.isOnlineSupported());
    }

    private static JsonNode findPart(JsonNode parts, int part) {
        for (JsonNode p : parts) {
            if (p.path("part").asInt() == part) {
                return p;
            }
        }
        throw new AssertionError("part " + part + " missing");
    }

    private static String extractFormBlock(String sql, String formType) {
        String[] parts = sql.split("(?=-- ===== )");
        List<String> matches = new ArrayList<>();
        String needle = "form_type = '" + formType + "'";
        for (String part : parts) {
            if (part.contains("-- ===== " + formType)
                    && part.contains("INSERT INTO sct_form_items")
                    && part.contains(needle)) {
                matches.add(part);
            }
        }
        assertEquals(1, matches.size(), "exactly one insert for " + formType);
        return matches.get(0);
    }
}
