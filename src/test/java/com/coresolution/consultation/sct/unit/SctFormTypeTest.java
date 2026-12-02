package com.coresolution.consultation.sct.unit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.coresolution.consultation.sct.constant.SctConstants;
import com.coresolution.consultation.sct.constant.SctFormType;
import com.coresolution.consultation.util.ClientMessageSanitizer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * {@link SctFormType#fromCode(String)} 엄격 매칭·한국어 메시지 회귀.
 *
 * @author MindGarden
 * @since 2026-12-02
 */
class SctFormTypeTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "ISCT-50", "ISCT-S50", "ISCT-M50", "ADULT", "ADOLESCENT", "CHILD"
    })
    @DisplayName("canonical 코드만 허용")
    void fromCode_acceptsCanonical(String code) {
        assertEquals(code, SctFormType.fromCode(code).code());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "ISCT_S50", "isct-s50", "ISCT-Y50", "ISCT_Y50", "ISCT_50", "adult", "Adult"
    })
    @DisplayName("별칭·대소문자·Y50 거부")
    void fromCode_rejectsAliasesAndUnknown(String code) {
        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> SctFormType.fromCode(code));
        assertEquals(SctConstants.MSG_UNSUPPORTED_FORM_TYPE, ex.getMessage());
        assertFalse(ex.getMessage().contains("Unknown SCT formType"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t"})
    @DisplayName("blank/null 도 한국어 거부")
    void fromCode_rejectsBlank(String code) {
        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> SctFormType.fromCode(code));
        assertEquals(SctConstants.MSG_UNSUPPORTED_FORM_TYPE, ex.getMessage());
    }

    @Test
    @DisplayName("한국어 메시지는 ClientMessageSanitizer 를 통과하고 영문 원문은 차단")
    void koreanMessage_passesSanitizer_englishUnknownBlocked() {
        String korean = ClientMessageSanitizer.toClientMessage(
                SctConstants.MSG_UNSUPPORTED_FORM_TYPE, "fallback");
        assertEquals(SctConstants.MSG_UNSUPPORTED_FORM_TYPE, korean);

        String sanitized = ClientMessageSanitizer.toClientMessage(
                "Unknown SCT formType: ISCT_S50", "지원하지 않는 값입니다.");
        assertEquals("지원하지 않는 값입니다.", sanitized);
        assertFalse(sanitized.contains("Unknown SCT formType"));
    }

    @Test
    @DisplayName("online/child/v4 플래그")
    void bandFlags() {
        assertTrue(SctFormType.ISCT_50.isOnlineSupported());
        assertTrue(SctFormType.ISCT_S50.isV4());
        assertFalse(SctFormType.ADULT.isOnlineSupported());
        assertTrue(SctFormType.CHILD.isChildBand());
        assertFalse(SctFormType.ISCT_50.isChildBand());
    }
}
