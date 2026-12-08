package com.coresolution.consultation.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * PaymentTestController 삭제 회귀 — 클래스가 소스/클래스패스에 없어야 한다.
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@DisplayName("PaymentTestController — removed")
class PaymentTestControllerLocalOnlyTest {

    @Test
    @DisplayName("PaymentTestController 클래스가 존재하지 않음")
    void paymentTestController_classAbsent() {
        try {
            Class.forName("com.coresolution.consultation.controller.PaymentTestController");
            throw new AssertionError("PaymentTestController must be deleted");
        } catch (ClassNotFoundException expected) {
            assertThat(expected).isNotNull();
        }
    }

    @Test
    @DisplayName("소스 파일도 존재하지 않음")
    void paymentTestController_sourceAbsent() throws IOException {
        Path source = Path.of("src/main/java/com/coresolution/consultation/controller/PaymentTestController.java");
        assertThat(Files.exists(source)).isFalse();
    }
}
