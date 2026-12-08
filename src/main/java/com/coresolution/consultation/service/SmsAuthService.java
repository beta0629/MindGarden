package com.coresolution.consultation.service;

import java.util.List;
import java.util.Random;
import com.coresolution.consultation.config.SmsProperties;
import com.coresolution.consultation.constant.BatchNotificationTemplateCodes;
import com.coresolution.consultation.dto.TenantSmsEffectiveCredentials;
import com.coresolution.consultation.service.sms.SmsProvider;
import com.coresolution.consultation.util.LoginIdentifierUtils;
import com.coresolution.consultation.util.PhoneLogMasking;
import com.coresolution.core.context.TenantContextHolder;
import org.springframework.stereotype.Service;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * SMS 인증 서비스
 * 비용 절약을 위해 설정 기반으로 동작 제어
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SmsAuthService {

    /**
     * 직전 SMS 발송 시도의 오류 상세(상태코드 + 마스킹 본문). 호출 스레드 단위.
     * caller는 {@link #consumeLastErrorDetail()}로 한 번만 조회한다.
     */
    private static final ThreadLocal<String> LAST_ERROR_DETAIL = new ThreadLocal<>();

    private final SmsProperties smsProperties;
    private final TenantSmsSettingsService tenantSmsSettingsService;
    private final List<SmsProvider> smsProviders;

    /**
     * SMS 인증번호 발송
     * @param phoneNumber 전화번호
     * @return 발송된 인증번호 (테스트 모드에서는 고정값)
     */
    public String sendVerificationCode(String phoneNumber) {
        String normalizedPhone = LoginIdentifierUtils.normalizeAndValidateKoreanMobileForSms(phoneNumber);
        log.info("📱 SMS 인증번호 발송 요청 - 전화번호: {}, SMS 활성화: {}, 테스트 모드: {}",
                PhoneLogMasking.maskForLog(normalizedPhone), isEffectiveSmsEnabled(), smsProperties.isTestMode());

        if (!isEffectiveSmsEnabled()) {
            log.warn("⚠️ SMS 인증이 비활성화되어 있습니다. 설정을 확인해주세요.");
            return null;
        }

        String verificationCode;

        if (smsProperties.isTestMode()) {
            // 테스트 모드: 고정 인증번호 사용 (비용 절약). 인증번호 평문은 로그에 남기지 않음.
            verificationCode = smsProperties.getMockVerificationCode();
            log.info("🧪 테스트 모드: 고정 인증번호 사용 (코드 미로그)");
        } else {
            // 실제 모드: 랜덤 인증번호 생성 및 실제 SMS 발송
            verificationCode = generateVerificationCode();
            boolean sent = sendActualSms(normalizedPhone, verificationCode);

            if (!sent) {
                log.error("❌ SMS 발송 실패");
                return null;
            }

            log.info("✅ SMS 발송 성공(인증번호는 로그에 남기지 않음)");
        }

        return verificationCode;
    }

    /**
     * 인증번호 검증
     * @param phoneNumber 전화번호
     * @param inputCode 입력된 인증번호
     * @param sentCode 발송된 인증번호
     * @return 검증 성공 여부
     */
    public boolean verifyCode(String phoneNumber, String inputCode, String sentCode) {
        String normalizedPhone = LoginIdentifierUtils.normalizeAndValidateKoreanMobileForSms(phoneNumber);
        log.info("🔍 SMS 인증번호 검증 - 전화번호: {}, 입력길이: {}, 발송길이: {}",
                PhoneLogMasking.maskForLog(normalizedPhone),
                inputCode == null ? 0 : inputCode.length(),
                sentCode == null ? 0 : sentCode.length());

        if (inputCode == null || sentCode == null) {
            log.warn("⚠️ 인증번호가 null입니다.");
            return false;
        }

        boolean isValid = inputCode.equals(sentCode);
        log.info("{} SMS 인증번호 검증 결과: {}", isValid ? "✅" : "❌", isValid);

        return isValid;
    }

    /**
     * SMS 인증 설정 상태 확인
     * @return SMS 인증 사용 가능 여부
     */
    public boolean isSmsAuthEnabled() {
        return isEffectiveSmsEnabled();
    }

    /**
     * 전역 {@code sms.auth.enabled} 및 테넌트 SMS on/off를 모두 만족할 때만 true.
     *
     * @return 발송 게이트
     */
    private boolean isEffectiveSmsEnabled() {
        return smsProperties.isEnabled()
            && tenantSmsSettingsService.isSmsEnabledForTenant(TenantContextHolder.getTenantId());
    }

    /**
     * 테스트 모드 여부 확인
     * @return 테스트 모드 여부
     */
    public boolean isTestMode() {
        return smsProperties.isTestMode();
    }

    /**
     * 일반 알림 SMS 발송 (인증번호 외). 테넌트 effective credentials 및 {@code SMS_PROVIDER} 사용.
     *
     * @param phoneNumber 수신 전화번호
     * @param message     발송 본문(호출부에서 템플릿 조립 완료)
     * @return 발송 성공 여부. 테스트 모드에서는 실발송하지 않으며
     *         {@link BatchNotificationTemplateCodes#ERROR_CODE_SMS_TEST_MODE_NOT_SENT} 를 detail 에 남기고 false
     */
    public boolean sendNotificationMessage(String phoneNumber, String message) {
        // 진입 시점에 잔여 detail을 비운다(스레드 재사용 + caller가 미조회한 경우 대비).
        LAST_ERROR_DETAIL.remove();

        if (!isEffectiveSmsEnabled()) {
            log.warn("⚠️ SMS가 비활성화되어 있습니다.");
            LAST_ERROR_DETAIL.set("sms disabled (global or tenant)");
            return false;
        }
        if (smsProperties.isTestMode()) {
            String maskedPhone = PhoneLogMasking.maskForLog(phoneNumber);
            log.info("SMS 테스트 모드 알림 미발송: testMode=true phone={} bodyLength={}",
                    maskedPhone, message == null ? 0 : message.length());
            LAST_ERROR_DETAIL.set(BatchNotificationTemplateCodes.ERROR_CODE_SMS_TEST_MODE_NOT_SENT);
            return false;
        }
        return sendViaConfiguredProvider(phoneNumber, message);
    }

    /**
     * 본문에 비밀이 있는 알림. 테스트 모드 로그에 본문·비밀번호를 남기지 않는다.
     *
     * @param phoneNumber 수신 번호
     * @param message     발송 본문
     * @return 발송 성공. 테스트 모드에서는 실발송하지 않으며
     *         {@link BatchNotificationTemplateCodes#ERROR_CODE_SMS_TEST_MODE_NOT_SENT} 를 detail 에 남기고 false
     */
    public boolean sendConfidentialNotificationMessage(String phoneNumber, String message) {
        LAST_ERROR_DETAIL.remove();
        if (!isEffectiveSmsEnabled()) {
            log.warn("⚠️ SMS가 비활성화되어 있습니다.");
            LAST_ERROR_DETAIL.set("sms disabled (global or tenant)");
            return false;
        }
        if (smsProperties.isTestMode()) {
            log.info("SMS 테스트 모드 비밀 알림 미발송: testMode=true phone={}, bodyLength={}",
                    PhoneLogMasking.maskForLog(phoneNumber),
                    message == null ? 0 : message.length());
            LAST_ERROR_DETAIL.set(BatchNotificationTemplateCodes.ERROR_CODE_SMS_TEST_MODE_NOT_SENT);
            return false;
        }
        return sendViaConfiguredProvider(phoneNumber, message);
    }

    /**
     * 직전 {@link #sendNotificationMessage(String, String)} 호출에서 발생한 오류 상세를 한 번만 조회.
     *
     * <p>caller(예: 어드민 테스트 발송 도구)가 감사로그·응답 errorMessage에 풍부한 진단 정보를
     * 노출하기 위해 사용한다. 동일 스레드 안에서 SMS 호출 직후 한 번만 조회해야 하며,
     * 호출 후 내부 ThreadLocal은 clear 된다.
     *
     * @return 직전 실패 상세(예: {@code "Solapi 403 FORBIDDEN: {…마스킹된 body…}"}) 또는 {@code null}
     */
    public String consumeLastErrorDetail() {
        String value = LAST_ERROR_DETAIL.get();
        LAST_ERROR_DETAIL.remove();
        return value;
    }

    /**
     * 인증번호 생성 (6자리 랜덤 숫자)
     */
    private String generateVerificationCode() {
        Random random = new Random();
        int code = 100000 + random.nextInt(900000); // 100000 ~ 999999
        return String.valueOf(code);
    }

    /**
     * 실제 SMS 발송 (NHN 등 SMS API 연동)
     * 설정된 프로바이더를 사용하여 실제 SMS 발송
     */
    private boolean sendActualSms(String phoneNumber, String verificationCode) {
        log.info("📤 실제 SMS 발송 시작 - 전화번호: {}", PhoneLogMasking.maskForLog(phoneNumber));
        TenantSmsEffectiveCredentials creds = tenantSmsSettingsService.getEffectiveCredentials(
            TenantContextHolder.getTenantId());
        String senderLabel = creds.senderNumber() != null && !creds.senderNumber().isEmpty()
            ? creds.senderNumber()
            : "CoreSolution";
        String message = String.format("[%s] 인증번호는 %s입니다.", senderLabel, verificationCode);
        return sendViaConfiguredProvider(phoneNumber, message);
    }

    /**
     * 테넌트 effective credentials로 선택된 {@link SmsProvider}를 통해 SMS 발송.
     */
    private boolean sendViaConfiguredProvider(String phoneNumber, String message) {
        if (!smsProperties.isProductionMode()) {
            log.warn("⚠️ SMS 프로덕션 모드가 아닙니다. 설정을 확인해주세요.");
            LAST_ERROR_DETAIL.set("sms not in production mode");
            return false;
        }

        TenantSmsEffectiveCredentials creds = tenantSmsSettingsService.getEffectiveCredentials(
            TenantContextHolder.getTenantId());
        String providerName = creds.provider();
        SmsProvider provider = smsProviders.stream()
            .filter(p -> p.getProviderName().equalsIgnoreCase(providerName))
            .findFirst()
            .orElse(null);

        if (provider == null) {
            log.error("❌ SMS 프로바이더를 찾을 수 없습니다: {}", providerName);
            LAST_ERROR_DETAIL.set("sms provider not found: " + providerName);
            return false;
        }

        if (!provider.isConfigured()) {
            log.error("❌ SMS 프로바이더 설정이 완료되지 않았습니다: {}", providerName);
            LAST_ERROR_DETAIL.set("sms provider not configured: " + providerName);
            return false;
        }

        try {
            boolean success = provider.sendSms(phoneNumber, message);

            if (success) {
                log.info("✅ SMS 발송 성공 - 프로바이더: {}", providerName);
            } else {
                String detail = provider.consumeLastErrorDetail();
                log.error("❌ SMS 발송 실패 - 프로바이더: {}, detail: {}", providerName, detail);
                if (detail != null && !detail.isBlank()) {
                    LAST_ERROR_DETAIL.set(detail);
                } else {
                    LAST_ERROR_DETAIL.set("provider returned false (no detail)");
                }
            }

            return success;

        } catch (Exception e) {
            // provider 구현체가 예외를 던졌다면 detail도 함께 끌어오되, 없는 경우 메시지 사용.
            String providerDetail = null;
            try {
                providerDetail = provider.consumeLastErrorDetail();
            } catch (Exception ignored) {
                // 방어적: detail 조회 실패는 무시.
            }
            String detail = providerDetail != null && !providerDetail.isBlank()
                ? providerDetail
                : e.getClass().getSimpleName() + ": " + e.getMessage();
            log.error("❌ SMS 발송 중 오류 발생: {}", e.getMessage(), e);
            LAST_ERROR_DETAIL.set(detail);
            return false;
        }
    }
}
