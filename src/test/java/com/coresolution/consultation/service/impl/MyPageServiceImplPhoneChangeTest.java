package com.coresolution.consultation.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.Optional;
import java.util.UUID;

import com.coresolution.consultation.constant.AuditAction;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.dto.MyPagePhoneChangeRequest;
import com.coresolution.consultation.dto.auth.SmsOtpSendStatus;
import com.coresolution.consultation.entity.AuditLog;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.exception.SmsOtpVerificationFailedException;
import com.coresolution.consultation.repository.UserAddressRepository;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.repository.UserSocialAccountRepository;
import com.coresolution.consultation.service.AuditLogService;
import com.coresolution.consultation.service.ClientProfilePhoneVerificationService;
import com.coresolution.consultation.service.ProfileImageStorageService;
import com.coresolution.consultation.service.SmsOtpVerificationService;
import com.coresolution.consultation.service.UserService;
import com.coresolution.consultation.util.PersonalDataEncryptionUtil;
import com.coresolution.core.context.TenantContextHolder;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * {@code MyPageServiceImpl#changePhone} 단위 테스트 — 정규화·OTP 검증·tenant unique·AuditLog 적재.
 *
 * <p>커버리지:
 * <ul>
 *   <li>정규화: {@code 010-1234-5678} / {@code +821012345678} / {@code 01012345678} 모두 동일 정규형 저장</li>
 *   <li>중복: 동일 tenant 내 다른 사용자가 이미 사용 중인 경우 차단</li>
 *   <li>OTP: 만료·불일치·미발송 모두 거부</li>
 *   <li>AuditLog: {@code USER_PHONE_CHANGE} 로 적재되는지 확인</li>
 * </ul></p>
 *
 * @author MindGarden
 * @since 2026-06-11
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("MyPageServiceImpl 휴대전화 변경(Phase A)")
class MyPageServiceImplPhoneChangeTest {

    // tenant_id 컬럼 길이(36) 한도. UUID(no-dash) 32자 + prefix 4자 = 36자.
    private static final String TENANT = "tph-" + UUID.randomUUID().toString().replace("-", "").substring(0, 32);
    private static final Long USER_ID = 42L;
    private static final String OTP = "123456";
    private static final String NORMALIZED_PHONE = "01012345678";
    private static final String WRONG_OTP = "000000";
    private static final long LOCK_ELAPSED_SECONDS = 60L;

    @Mock
    private UserRepository userRepository;
    @Mock
    private UserSocialAccountRepository userSocialAccountRepository;
    @Mock
    private UserService userService;
    @Mock
    private PersonalDataEncryptionUtil encryptionUtil;
    @Mock
    private UserAddressRepository userAddressRepository;
    @Mock
    private NotificationChannelPreferenceResolutionService notificationChannelPreferenceResolutionService;
    @Mock
    private ProfileImageStorageService profileImageStorageService;
    @Mock
    private SmsOtpVerificationService smsOtpVerificationService;
    @Mock
    private AuditLogService auditLogService;
    @Mock
    private ClientProfilePhoneVerificationService clientProfilePhoneVerificationService;

    @InjectMocks
    private MyPageServiceImpl myPageService;

    @BeforeEach
    void setTenant() {
        TenantContextHolder.setTenantId(TENANT);
        // getMyPageInfo() 가 changePhone 종료 직전에 호출되므로 비-비즈니스 후속 호출들도 nullsafe 응답을 준비.
        lenient().when(userSocialAccountRepository.findByTenantIdAndUserIdAndIsDeletedFalse(eq(TENANT), eq(USER_ID)))
                .thenReturn(Collections.emptyList());
        lenient().when(userAddressRepository.findByUserIdAndIsPrimaryTrueAndIsDeletedFalse(eq(USER_ID)))
                .thenReturn(Optional.empty());
        lenient().when(notificationChannelPreferenceResolutionService.buildProfileSnapshot(any()))
                .thenReturn(new NotificationChannelPreferenceResolutionService.NotificationChannelProfileSnapshot(
                        null, false, false, null, false));
    }

    @AfterEach
    void clearTenant() {
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("정규화: 010-1234-5678 입력 → 01012345678 정규형으로 암호화 호출")
    void normalizesHyphenatedInput() {
        prepareSuccess();
        myPageService.changePhone(USER_ID, request("010-1234-5678", OTP));
        verify(encryptionUtil).encrypt(NORMALIZED_PHONE);
        verify(smsOtpVerificationService).verifyAndConsume(NORMALIZED_PHONE, OTP);
    }

    @Test
    @DisplayName("정규화: +82 10-1234-5678 (E.164) → 01012345678 정규형")
    void normalizesE164Input() {
        prepareSuccess();
        myPageService.changePhone(USER_ID, request("+82 10-1234-5678", OTP));
        verify(encryptionUtil).encrypt(NORMALIZED_PHONE);
        verify(smsOtpVerificationService).verifyAndConsume(NORMALIZED_PHONE, OTP);
    }

    @Test
    @DisplayName("OTP 만료·불일치·미발송 → IllegalArgumentException 던지고 저장 안 함")
    void rejectsInvalidOtp() {
        when(userRepository.findByTenantIdAndId(TENANT, USER_ID)).thenReturn(Optional.of(buildUser()));
        when(smsOtpVerificationService.verifyAndConsume(NORMALIZED_PHONE, OTP)).thenReturn(false);

        assertThatThrownBy(() -> myPageService.changePhone(USER_ID, request(NORMALIZED_PHONE, OTP)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("인증 코드");

        verify(userRepository, never()).save(any());
        verify(auditLogService, never()).record(any());
    }

    @Test
    @DisplayName("같은 tenant 내 다른 사용자가 동일 번호 사용 중이면 IllegalArgumentException")
    void rejectsDuplicatePhoneInSameTenant() {
        when(userRepository.findByTenantIdAndId(TENANT, USER_ID)).thenReturn(Optional.of(buildUser()));
        when(smsOtpVerificationService.verifyAndConsume(NORMALIZED_PHONE, OTP)).thenReturn(true);
        when(userService.existsPhoneDuplicate(NORMALIZED_PHONE, TENANT, USER_ID)).thenReturn(true);

        assertThatThrownBy(() -> myPageService.changePhone(USER_ID, request(NORMALIZED_PHONE, OTP)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("이미 등록된 휴대폰 번호");

        verify(userRepository, never()).save(any());
        verify(auditLogService, never()).record(any());
    }

    @Test
    @DisplayName("AuditLog: USER_PHONE_CHANGE 로 마스킹된 before/after 메타데이터 기록")
    void recordsAuditLogOnSuccess() {
        prepareSuccess();

        myPageService.changePhone(USER_ID, request(NORMALIZED_PHONE, OTP));

        ArgumentCaptor<AuditLog> captor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogService).record(captor.capture());
        AuditLog logged = captor.getValue();

        assertThat(logged.getAction()).isEqualTo(AuditAction.USER_PHONE_CHANGE);
        assertThat(logged.getTenantId()).isEqualTo(TENANT);
        assertThat(logged.getActorUserId()).isEqualTo(USER_ID);
        assertThat(logged.getTargetUserId()).isEqualTo(USER_ID);
        assertThat(logged.getEntityType()).isEqualTo("USER");
        assertThat(logged.getEntityId()).isEqualTo(USER_ID);
        assertThat(logged.getMetadataJson())
                .contains("\"phase\":\"A\"")
                .contains("\"after\":\"010-****-5678\"");
    }

    @Test
    @DisplayName("성공 시 PROFILE phone_otp_attempts VERIFIED 장부 기록")
    void recordsProfileVerifiedLedgerOnSuccess() {
        prepareSuccess();

        myPageService.changePhone(USER_ID, request(NORMALIZED_PHONE, OTP));

        verify(clientProfilePhoneVerificationService)
                .recordVerifiedAfterChangePhone(TENANT, USER_ID, NORMALIZED_PHONE);
        verify(userRepository).save(any(User.class));
    }

    @Test
    @DisplayName("OTP 실패 시 PROFILE 장부 기록 안 함")
    void doesNotRecordProfileLedgerOnInvalidOtp() {
        when(userRepository.findByTenantIdAndId(TENANT, USER_ID)).thenReturn(Optional.of(buildUser()));
        when(smsOtpVerificationService.verifyAndConsume(NORMALIZED_PHONE, OTP)).thenReturn(false);

        assertThatThrownBy(() -> myPageService.changePhone(USER_ID, request(NORMALIZED_PHONE, OTP)))
                .isInstanceOf(IllegalArgumentException.class);

        verify(clientProfilePhoneVerificationService, never())
                .recordVerifiedAfterChangePhone(any(), any(), any());
    }

    @Test
    @DisplayName("오답: 400 분기 예외에 남은 시도 횟수, 잠김 아님")
    void wrongCodeCarriesRemainingAttempts() {
        when(userRepository.findByTenantIdAndId(TENANT, USER_ID)).thenReturn(Optional.of(buildUser()));
        when(smsOtpVerificationService.verifyAndConsume(NORMALIZED_PHONE, OTP)).thenReturn(false);
        when(smsOtpVerificationService.getSendStatus(NORMALIZED_PHONE))
                .thenReturn(SmsOtpSendStatus.available(300L, 30L, 4));

        assertThatThrownBy(() -> myPageService.changePhone(USER_ID, request(NORMALIZED_PHONE, OTP)))
                .isInstanceOfSatisfying(SmsOtpVerificationFailedException.class, ex -> {
                    assertThat(ex.isLocked()).isFalse();
                    assertThat(ex.getRemainingAttempts()).isEqualTo(4);
                    assertThat(ex.getRetryAfterSeconds()).isNull();
                    assertThat(ex.getMessage()).contains("인증 코드");
                });
        verify(userRepository, never()).save(any());
    }

    @Test
    @DisplayName("실제 OTP 저장소: 오답마다 남은 횟수 감소 → 5회째 잠김 + retryAfterSeconds → 잠김 중 재시도도 잠김")
    void fifthWrongCodeLocksAndRetryWhileLockedStaysLocked() {
        MutableClock clock = new MutableClock();
        SmsOtpVerificationServiceImpl realOtp = new SmsOtpVerificationServiceImpl(clock);
        ReflectionTestUtils.setField(myPageService, "smsOtpVerificationService", realOtp);
        when(userRepository.findByTenantIdAndId(TENANT, USER_ID)).thenReturn(Optional.of(buildUser()));
        realOtp.storeCode(NORMALIZED_PHONE, OTP);

        int maxAttempts = SmsOtpVerificationServiceImpl.DEFAULT_MAX_FAILED_ATTEMPTS;
        for (int attempt = 1; attempt < maxAttempts; attempt++) {
            int expectedRemaining = maxAttempts - attempt;
            assertThatThrownBy(() -> myPageService.changePhone(USER_ID, request(NORMALIZED_PHONE, WRONG_OTP)))
                    .isInstanceOfSatisfying(SmsOtpVerificationFailedException.class, ex -> {
                        assertThat(ex.isLocked()).isFalse();
                        assertThat(ex.getRemainingAttempts()).isEqualTo(expectedRemaining);
                    });
        }

        assertThatThrownBy(() -> myPageService.changePhone(USER_ID, request(NORMALIZED_PHONE, WRONG_OTP)))
                .isInstanceOfSatisfying(SmsOtpVerificationFailedException.class, ex -> {
                    assertThat(ex.isLocked()).isTrue();
                    assertThat(ex.getRemainingAttempts()).isZero();
                    assertThat(ex.getRetryAfterSeconds())
                            .isEqualTo(SmsOtpVerificationServiceImpl.DEFAULT_LOCK_SECONDS);
                });

        clock.advanceSeconds(LOCK_ELAPSED_SECONDS);
        assertThatThrownBy(() -> myPageService.changePhone(USER_ID, request(NORMALIZED_PHONE, OTP)))
                .isInstanceOfSatisfying(SmsOtpVerificationFailedException.class, ex -> {
                    assertThat(ex.isLocked()).isTrue();
                    assertThat(ex.getRetryAfterSeconds())
                            .isEqualTo(SmsOtpVerificationServiceImpl.DEFAULT_LOCK_SECONDS - LOCK_ELAPSED_SECONDS);
                });

        verify(userRepository, never()).save(any());
        verify(clientProfilePhoneVerificationService, never())
                .recordVerifiedAfterChangePhone(any(), any(), any());
    }

    // ---------- helpers ----------


    /** 잠김 경과를 흉내 내는 테스트용 시계. */
    private static final class MutableClock extends Clock {
        private Instant now = Instant.parse("2026-09-29T00:00:00Z");

        void advanceSeconds(long seconds) {
            now = now.plusSeconds(seconds);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    private void prepareSuccess() {
        when(userRepository.findByTenantIdAndId(TENANT, USER_ID)).thenReturn(Optional.of(buildUser()));
        when(smsOtpVerificationService.verifyAndConsume(eq(NORMALIZED_PHONE), eq(OTP))).thenReturn(true);
        when(userService.existsPhoneDuplicate(eq(NORMALIZED_PHONE), eq(TENANT), eq(USER_ID))).thenReturn(false);
        when(encryptionUtil.encrypt(NORMALIZED_PHONE)).thenReturn("enc-" + NORMALIZED_PHONE);
        when(userRepository.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(clientProfilePhoneVerificationService.isPhoneVerifiedForPayment(any()))
                .thenReturn(true);
        lenient().when(clientProfilePhoneVerificationService.findPhoneVerifiedAt(any()))
                .thenReturn(Optional.of(java.time.LocalDateTime.now()));
    }

    private MyPagePhoneChangeRequest request(String phone, String code) {
        return MyPagePhoneChangeRequest.builder()
                .newPhoneNumber(phone)
                .verificationCode(code)
                .build();
    }

    private User buildUser() {
        User u = User.builder()
                .userId("u" + USER_ID)
                .email("u" + USER_ID + "@example.com")
                .name("n")
                .role(UserRole.CLIENT)
                .phone("enc-old-phone")
                .isActive(true)
                .build();
        u.setId(USER_ID);
        u.setTenantId(TENANT);
        u.setIsDeleted(false);
        return u;
    }
}
