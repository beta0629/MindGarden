package com.coresolution.consultation.controller;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Method;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * FE 호출처 0 인 UserController 쓰기·중복검사 엔드포인트·ConsultantController schedule stub 제거 회귀.
 *
 * @author MindGarden
 * @since 2026-12-07
 */
@DisplayName("삭제된 User/Consultant 쓰기 엔드포인트 핸들러 없음")
class UserControllerDeletedEndpointsTest {

    @Test
    @DisplayName("UserController — account/restore/verify-email/experience/consultations/last-login 메서드 없음")
    void userController_removedWriteHandlersAbsent() {
        assertNoMethod(UserController.class, "deleteAccount");
        assertNoMethod(UserController.class, "restoreAccount");
        assertNoMethod(UserController.class, "verifyEmail");
        assertNoMethod(UserController.class, "addExperience");
        assertNoMethod(UserController.class, "incrementConsultations");
        assertNoMethod(UserController.class, "updateLastLogin");
    }

    @Test
    @DisplayName("UserController — password/reset-password/duplicate-check 메서드 없음")
    void userController_passwordAndDuplicateHandlersAbsent() {
        assertNoMethod(UserController.class, "changePassword");
        assertNoMethod(UserController.class, "resetPassword");
        assertNoMethod(UserController.class, "checkEmailDuplicate");
        assertNoMethod(UserController.class, "checkNicknameDuplicate");
        assertNoMethod(UserController.class, "checkPhoneDuplicate");
    }

    @Test
    @DisplayName("UserController — getProfileImage 메서드 없음")
    void userController_profileImageHandlerAbsent() {
        assertNoMethod(UserController.class, "getProfileImage");
    }

    @Test
    @DisplayName("ConsultantController — register/update/deleteSchedule stub 메서드 없음")
    void consultantController_scheduleStubsAbsent() {
        assertNoMethod(ConsultantController.class, "registerSchedule");
        assertNoMethod(ConsultantController.class, "updateSchedule");
        assertNoMethod(ConsultantController.class, "deleteSchedule");
    }

    private static void assertNoMethod(Class<?> type, String name) {
        for (Method method : type.getDeclaredMethods()) {
            if (method.getName().equals(name)) {
                throw new AssertionError(type.getSimpleName() + "#" + name + " 가 아직 존재합니다");
            }
        }
        assertThatThrownBy(() -> type.getMethod(name))
                .isInstanceOf(NoSuchMethodException.class);
    }
}
