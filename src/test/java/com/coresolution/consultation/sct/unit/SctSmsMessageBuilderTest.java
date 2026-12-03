package com.coresolution.consultation.sct.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import com.coresolution.consultation.sct.constant.SctConstants;
import com.coresolution.consultation.sct.util.SctSmsMessageBuilder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * SCT SMS LMS 본문·테넌트 동적 브랜드·EUC-KR 바이트·한국어 날짜.
 *
 * @author MindGarden
 * @since 2026-11-27
 */
class SctSmsMessageBuilderTest {

    private static final String SAMPLE_CENTER = "샘플심리상담센터";
    private static final String SHORT_URL = "https://sample.core-solution.co.kr/s/k9P2mX";
    private static final String PUBLIC_URL =
            "https://sample.core-solution.co.kr/public/sct/token-xyz";

    @Test
    @DisplayName("LMS — 테넌트명·양식·기한·문의번호·링크 조립, 하드코딩 센터명 0")
    void lmsInvite_withTenant_assemblesFullBody() {
        LocalDateTime expires = LocalDateTime.of(2026, 12, 9, 23, 59);
        String body = SctSmsMessageBuilder.buildLmsInviteBody(
                SAMPLE_CENTER, "ISCT-50", expires, "02-0000-1111", SHORT_URL);

        assertFalse(body.contains("마인드가든"));
        assertTrue(body.startsWith("[" + SAMPLE_CENTER + "] 안녕하세요, " + SAMPLE_CENTER + "입니다."));
        assertTrue(body.contains("아동·청소년용 문장완성 질문지를 보내드립니다."));
        assertTrue(body.contains("· 작성기한: 12월 9일까지"));
        assertTrue(body.contains("센터(02-0000-1111)로 연락 부탁드립니다."));
        assertTrue(body.contains("▶ 질문지 작성하기\n" + SHORT_URL));
        assertTrue(SctSmsMessageBuilder.eucKrByteLength(body) > SctConstants.SMS_EUC_KR_MAX_BYTES);
    }

    @Test
    @DisplayName("LMS — ISCT-S50/M50 라벨·공개 링크")
    void lmsInvite_isctLabelsAndPublicLink() {
        LocalDateTime expires = LocalDateTime.of(2026, 3, 5, 12, 0);
        String s50 = SctSmsMessageBuilder.buildLmsInviteBody(
                SAMPLE_CENTER, "ISCT-S50", expires, "031-111-2222", PUBLIC_URL);
        assertTrue(s50.contains("성인용(미혼·일반) 문장완성"));
        assertTrue(s50.contains(PUBLIC_URL));
        assertTrue(s50.contains("3월 5일까지"));

        String m50 = SctSmsMessageBuilder.buildLmsInviteBody(
                SAMPLE_CENTER, "ISCT-M50", expires, null, PUBLIC_URL);
        assertTrue(m50.contains("성인 기혼자용 문장완성"));
        assertFalse(m50.contains("마인드가든"));
    }

    @Test
    @DisplayName("LMS — ADULT/ADOLESCENT/CHILD 라벨")
    void lmsInvite_legacyFormTypeLabels() {
        LocalDateTime expires = LocalDateTime.of(2026, 12, 9, 23, 59);
        assertTrue(SctSmsMessageBuilder.buildLmsInviteBody(
                SAMPLE_CENTER, "ADULT", expires, null, PUBLIC_URL).contains("성인용 문장완성"));
        assertTrue(SctSmsMessageBuilder.buildLmsInviteBody(
                SAMPLE_CENTER, "ADOLESCENT", expires, null, PUBLIC_URL).contains("청소년용 문장완성"));
        assertTrue(SctSmsMessageBuilder.buildLmsInviteBody(
                SAMPLE_CENTER, "CHILD", expires, null, PUBLIC_URL).contains("아동용 문장완성"));
    }

    @Test
    @DisplayName("LMS — 문의번호 null/blank 폴백 문구")
    void lmsInvite_emptyOffice_omitsPhoneParentheses() {
        LocalDateTime expires = LocalDateTime.of(2026, 12, 9, 23, 59);
        String expected = "작성 중 궁금한 점이 있으시면 센터로 연락 부탁드립니다.";
        String nullBody = SctSmsMessageBuilder.buildLmsInviteBody(
                SAMPLE_CENTER, "ADULT", expires, null, PUBLIC_URL);
        assertTrue(nullBody.contains(expected));
        assertFalse(nullBody.contains("센터("));

        String blankBody = SctSmsMessageBuilder.buildLmsInviteBody(
                SAMPLE_CENTER, "ADULT", expires, "   ", PUBLIC_URL);
        assertTrue(blankBody.contains(expected));
        assertFalse(blankBody.contains("센터("));
    }

    @Test
    @DisplayName("LMS — 센터명 blank → 센터 폴백")
    void lmsInvite_blankCenter_fallsBackToCenter() {
        LocalDateTime expires = LocalDateTime.of(2026, 12, 9, 23, 59);
        String body = SctSmsMessageBuilder.buildLmsInviteBody(
                "  ", "ADULT", expires, null, PUBLIC_URL);
        assertTrue(body.startsWith("[센터] 안녕하세요, 센터입니다."));
        assertFalse(body.contains("마인드가든"));
    }

    @Test
    @DisplayName("한국어 월·일 포맷")
    void koreanMonthDayFormats() {
        LocalDateTime expires = LocalDateTime.of(2026, 12, 9, 23, 59);
        assertEquals("12월 9일", SctSmsMessageBuilder.formatKoreanMonthDaySpaced(expires));
        assertEquals("12월9일", SctSmsMessageBuilder.formatKoreanMonthDayCompact(expires));
    }

    @Test
    @DisplayName("단문 레거시 — 동적 센터명·사무실 번호 없음")
    void shortSmsBody_dynamicCenter_noOfficePhone() {
        LocalDateTime expires = LocalDateTime.of(2026, 12, 9, 23, 59);
        String body = SctSmsMessageBuilder.buildShortSmsBody(
                SAMPLE_CENTER, "ADULT", expires, SHORT_URL);
        assertNotNull(body);
        assertTrue(body.startsWith("[" + SAMPLE_CENTER + "]"));
        assertFalse(body.contains("마인드가든"));
        assertFalse(body.contains("문의"));
        assertTrue(body.contains(SHORT_URL));
        assertTrue(SctSmsMessageBuilder.eucKrByteLength(body) <= SctConstants.SMS_EUC_KR_MAX_BYTES);
    }

    @Test
    @DisplayName("단문 레거시 — blank 센터 → 센터 폴백")
    void shortSmsBody_blankCenter_fallback() {
        LocalDateTime expires = LocalDateTime.of(2026, 12, 9, 23, 59);
        String body = SctSmsMessageBuilder.buildShortSmsBody(null, "ADULT", expires, SHORT_URL);
        assertNotNull(body);
        assertTrue(body.startsWith("[센터]"));
    }

    @Test
    @DisplayName("단문 레거시 — 과도한 URL이면 null")
    void oversizedUrl_returnsNull() {
        String huge = "https://sample.dev.core-solution.co.kr/s/"
                + "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789";
        String body = SctSmsMessageBuilder.buildShortSmsBody(
                SAMPLE_CENTER, "ADOLESCENT", LocalDateTime.of(2026, 12, 23, 23, 59), huge);
        assertNull(body);
        assertTrue(SctSmsMessageBuilder.measureMostCompactShortSmsEucKrBytes(
                SAMPLE_CENTER, "ADOLESCENT", LocalDateTime.of(2026, 12, 23, 23, 59), huge)
                > SctConstants.SMS_EUC_KR_MAX_BYTES);
    }

    @Test
    @DisplayName("ISCT v4 — 단문 제목·LMS 라벨")
    void isctV4TitlesAndLmsLabels() {
        assertEquals("청소년 문장완성",
                SctSmsMessageBuilder.shortTitleForFormType("ISCT-50"));
        assertEquals("성인 문장완성",
                SctSmsMessageBuilder.shortTitleForFormType("ISCT-S50"));
        assertEquals("기혼 문장완성",
                SctSmsMessageBuilder.shortTitleForFormType("ISCT-M50"));
        assertEquals("아동·청소년용", SctSmsMessageBuilder.formTypeLabel("ISCT-50"));
        assertEquals("성인용(미혼·일반)", SctSmsMessageBuilder.formTypeLabel("ISCT-S50"));
        assertEquals("성인 기혼자용", SctSmsMessageBuilder.formTypeLabel("ISCT-M50"));
    }
}
