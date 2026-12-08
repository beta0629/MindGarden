package com.coresolution.consultation.service.impl;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import com.coresolution.consultation.constant.BatchNotificationTemplateCodes;
import com.coresolution.consultation.constant.NotificationChannelPreferenceCode;
import com.coresolution.consultation.constant.NotificationPhysicalChannel;
import com.coresolution.consultation.dto.EmailRequest;
import com.coresolution.consultation.entity.Alert;
import com.coresolution.consultation.entity.CommonCode;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.repository.AlertRepository;
import com.coresolution.consultation.repository.CommonCodeRepository;
import com.coresolution.consultation.service.CommonCodeService;
import com.coresolution.consultation.service.EmailService;
import com.coresolution.consultation.service.KakaoAlimTalkService;
import com.coresolution.consultation.service.NotificationService;
import com.coresolution.consultation.service.SmsAuthService;
import com.coresolution.consultation.service.SmsTemplateService;
import com.coresolution.consultation.service.TenantKakaoAlimtalkSettingsService;
import com.coresolution.consultation.util.ConsultantTitleFormatter;
import com.coresolution.consultation.util.EmailLogMasking;
import com.coresolution.consultation.util.NameLogMasking;
import com.coresolution.consultation.util.PersonalDataEncryptionUtil;
import com.coresolution.consultation.util.PhoneLogMasking;
import com.coresolution.core.context.TenantContextHolder;
import org.springframework.stereotype.Service;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 통합 알림 서비스 구현
 * - 사용자 설정에 따른 알림 방식 자동 선택
 * - 카카오 알림톡 → SMS → 이메일 순서로 대체 발송
 * <p>
 * Phase1 채널 라우팅 우선순위(요약): {@code users.notification_channel_preference}가
 * {@link NotificationChannelPreferenceCode#TENANT_DEFAULT}일 때는 기존과 같이
 * {@link NotificationPriority}(HIGH/MEDIUM)별 1·2순위를 적용한다.
 * {@code KAKAO}/{@code SMS} 명시 시 해당 채널을 먼저 시도하고, 테넌트 인프라·레거시
 * {@code notification_preferences}(sms_disabled, kakao 문자열 등)로 채널 시도가 불가하면
 * {@link NotificationChannelPreferenceCode#TENANT_DEFAULT}와 동일한 순서로 폴백한다
 * ({@link NotificationChannelPreferenceResolutionService}).
 * </p>
 * 
 * @author MindGarden
 * @version 1.0.0
 * @since 2025-09-17
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationServiceImpl implements NotificationService {
    
    private static final String CODE_GROUP_ALIMTALK_BIZ_TEMPLATE_CODE = "ALIMTALK_BIZ_TEMPLATE_CODE";
    private static final String SEND_LOG_ERROR_ALIMTALK_FAILED = "ALIMTALK_FAILED";
    private static final String SEND_LOG_ERROR_SMS_FAILED = "SMS_FAILED";
    private static final String SEND_LOG_ERROR_SMS_SKIPPED = "SMS_SKIPPED";
    
    private final KakaoAlimTalkService kakaoAlimTalkService;
    private final CommonCodeRepository commonCodeRepository;
    private final CommonCodeService commonCodeService;
    private final SmsAuthService smsAuthService;
    private final SmsTemplateService smsTemplateService;
    private final EmailService emailService;
    private final AlertRepository alertRepository;
    private final PersonalDataEncryptionUtil encryptionUtil;
    private final TenantKakaoAlimtalkSettingsService tenantKakaoAlimtalkSettingsService;
    private final NotificationChannelPreferenceResolutionService channelPreferenceResolutionService;
    private final NotificationBatchSendLogger sendLogger;
    
    @Override
    public boolean sendNotification(User user, NotificationType notificationType, NotificationPriority priority, String... params) {
        if (user == null) {
            log.warn("⚠️ 알림 발송 실패: 사용자 정보가 없습니다");
            return false;
        }
        
        try {
            log.info("📤 통합 알림 발송: userId={}, 사용자={}, 타입={}, 우선순위={}",
                user.getId(), NameLogMasking.maskForLog(user.getName()), notificationType, priority);
            
            boolean emailEnabled = isEmailEnabled(user);
            
            // 전화번호 복호화
            String phoneNumber = getDecryptedPhoneNumber(user);
            
            // 우선순위에 따른 알림 발송
            switch (priority) {
                case HIGH:
                case MEDIUM:
                    if (dispatchByResolvedChannelOrder(user, notificationType, priority, phoneNumber, params)) {
                        return true;
                    }
                    break;
                    
                case LOW:
                    // 이메일 발송
                    if (emailEnabled && user.getEmail() != null) {
                        String emailSubject = buildEmailSubject(notificationType);
                        String emailMessage = buildEmailMessage(notificationType, params);
                        boolean success = sendEmail(user.getEmail(), emailSubject, emailMessage);
                        if (success) {
                            log.info("✅ 이메일 발송 성공: userId={}, 사용자={}",
                                    user.getId(), NameLogMasking.maskForLog(user.getName()));
                            return true;
                        }
                    }
                    break;
            }
            
            // 모든 방법 실패 시 시스템 내 알림으로 대체
            log.warn("⚠️ 모든 알림 방법 실패 - 시스템 내 알림으로 대체: userId={}, 사용자={}",
                    user.getId(), NameLogMasking.maskForLog(user.getName()));
            return sendSystemNotification(user, notificationType, params);
            
        } catch (Exception e) {
            log.error("❌ 통합 알림 발송 실패: userId={}, 사용자={}, 타입={}",
                    user.getId(), NameLogMasking.maskForLog(user.getName()), notificationType, e);
            return false;
        }
    }
    
    @Override
    public boolean sendConsultationConfirmed(User user, String consultantName, String consultationDate, String consultationTime) {
        return sendConsultationConfirmed(user, consultantName, "", consultationDate, consultationTime);
    }

    @Override
    public boolean sendConsultationConfirmed(User user, String consultantName, String consultantTitle,
                                             String consultationDate, String consultationTime) {
        return sendNotification(user, NotificationType.CONSULTATION_CONFIRMED, NotificationPriority.HIGH,
            consultantName, consultationDate, consultationTime, nullToEmpty(consultantTitle));
    }
    
    @Override
    public boolean sendConsultationCancelled(User user, String consultantName, String cancelledReservationDateTime) {
        return sendConsultationCancelled(user, consultantName, "", cancelledReservationDateTime);
    }

    @Override
    public boolean sendConsultationCancelled(User user, String consultantName, String consultantTitle,
                                             String cancelledReservationDateTime) {
        return sendNotification(user, NotificationType.CONSULTATION_CANCELLED, NotificationPriority.HIGH,
            consultantName, cancelledReservationDateTime, nullToEmpty(consultantTitle));
    }
    
    @Override
    public boolean sendConsultationReminder(User user, String consultantName, String consultationTime) {
        return sendConsultationReminder(user, consultantName, "", consultationTime);
    }

    @Override
    public boolean sendConsultationReminder(User user, String consultantName, String consultantTitle,
                                            String consultationTime) {
        return sendNotification(user, NotificationType.CONSULTATION_REMINDER, NotificationPriority.HIGH,
            consultantName, consultationTime, nullToEmpty(consultantTitle));
    }
    
    @Override
    public boolean sendRefundCompleted(User user, int refundSessions, long refundAmount) {
        return sendNotification(user, NotificationType.REFUND_COMPLETED, NotificationPriority.MEDIUM, 
                              String.valueOf(refundSessions), String.format("%,d", refundAmount));
    }
    
    @Override
    public boolean sendScheduleChanged(User user, String consultantName, String oldDateTime, String newDateTime) {
        return sendScheduleChanged(user, consultantName, "", oldDateTime, newDateTime);
    }

    @Override
    public boolean sendScheduleChanged(User user, String consultantName, String consultantTitle,
                                       String oldDateTime, String newDateTime) {
        return sendNotification(user, NotificationType.SCHEDULE_CHANGED, NotificationPriority.HIGH,
            consultantName, oldDateTime, newDateTime, nullToEmpty(consultantTitle));
    }
    
    @Override
    public boolean sendPaymentCompleted(User user, long paymentAmount, String packageName, String consultantName) {
        return sendPaymentCompleted(user, paymentAmount, packageName, consultantName, "");
    }

    @Override
    public boolean sendPaymentCompleted(User user, long paymentAmount, String packageName,
                                        String consultantName, String consultantTitle) {
        return sendNotification(user, NotificationType.PAYMENT_COMPLETED, NotificationPriority.MEDIUM,
            String.format("%,d", paymentAmount), packageName, consultantName, nullToEmpty(consultantTitle));
    }

    private static String nullToEmpty(String value) {
        return value != null ? value : "";
    }
    
    /**
     * 단일 resolve: 선호·테넌트 인프라·레거시 {@code notification_preferences}를 반영한 순서로 알림톡·SMS 시도.
     *
     * @param user             수신 사용자
     * @param notificationType 알림 유형
     * @param priority         HIGH 또는 MEDIUM
     * @param phoneNumber      복호화된 전화번호
     * @param params           템플릿 인자
     * @return 한 채널이라도 성공하면 true
     */
    private boolean dispatchByResolvedChannelOrder(User user, NotificationType notificationType,
            NotificationPriority priority, String phoneNumber, String... params) {
        NotificationChannelPreferenceCode pref = NotificationChannelPreferenceCode.fromStored(
            user.getNotificationChannelPreference());
        String tenantId = TenantContextHolder.getTenantId();
        List<NotificationPhysicalChannel> order = channelPreferenceResolutionService.resolveDeliveryOrder(
            pref, priority, isKakaoAlimTalkEnabled(user), isSmsEnabled(user), tenantId);
        boolean alimTalkAttempted = false;
        for (NotificationPhysicalChannel ch : order) {
            if (ch == NotificationPhysicalChannel.KAKAO && phoneNumber != null) {
                Map<String, String> alimTalkParams = buildAlimTalkParams(notificationType, params);
                injectRecipientNameIfAbsent(alimTalkParams, user);
                boolean alimTalkSent = sendKakaoAlimTalk(phoneNumber, notificationType, alimTalkParams);
                alimTalkAttempted = true;
                recordSendLog(user, notificationType, BatchNotificationTemplateCodes.CHANNEL_ALIMTALK,
                        false, alimTalkSent, alimTalkSent ? null : SEND_LOG_ERROR_ALIMTALK_FAILED, phoneNumber);
                if (alimTalkSent) {
                    log.info("✅ 카카오 알림톡 발송 성공: userId={}, 사용자={}",
                            user.getId(), NameLogMasking.maskForLog(user.getName()));
                    return true;
                }
            } else if (ch == NotificationPhysicalChannel.SMS && phoneNumber != null) {
                String smsMessage = buildSmsMessage(notificationType, params, user);
                if (smsMessage == null) {
                    // SMS_TEMPLATE 공통코드 미시드 → 의미 없는 fallback 발송 차단(2026-05-23 라운드).
                    // 알림톡 검수 통과 후 자연 해소되며, 인앱·푸시 채널은 영향 없음.
                    log.info("SMS 발송 skip — SMS_TEMPLATE 미발견: userId={}, type={}",
                            user.getId(), notificationType.name());
                    recordSendLog(user, notificationType, BatchNotificationTemplateCodes.CHANNEL_SMS,
                            alimTalkAttempted, false, SEND_LOG_ERROR_SMS_SKIPPED, phoneNumber);
                    continue;
                }
                boolean smsSent = sendSms(phoneNumber, smsMessage);
                String smsErrorCode = null;
                if (!smsSent) {
                    // 테스트 모드는 실실패/재시도 대상이 아님 — SSOT 에러코드 사용
                    String detail = smsAuthService.consumeLastErrorDetail();
                    if (BatchNotificationTemplateCodes.ERROR_CODE_SMS_TEST_MODE_NOT_SENT.equals(detail)) {
                        smsErrorCode = BatchNotificationTemplateCodes.ERROR_CODE_SMS_TEST_MODE_NOT_SENT;
                    } else {
                        smsErrorCode = SEND_LOG_ERROR_SMS_FAILED;
                    }
                }
                recordSendLog(user, notificationType, BatchNotificationTemplateCodes.CHANNEL_SMS,
                        alimTalkAttempted, smsSent, smsErrorCode, phoneNumber);
                if (smsSent) {
                    log.info("✅ SMS 발송 성공: userId={}, 사용자={}",
                            user.getId(), NameLogMasking.maskForLog(user.getName()));
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * NotificationService 경로 채널 시도 결과를 {@code notification_batch_send_log} 에 1행 남긴다.
     * 본문·변수·평문 전화번호는 기록하지 않는다(마스킹 번호·사유 코드만).
     */
    private void recordSendLog(User user, NotificationType type, String channel, boolean fallbackToSms,
            boolean success, String errorCode, String phoneNumber) {
        try {
            sendLogger.recordEvent(
                    TenantContextHolder.getTenantId(),
                    type.name(),
                    BatchNotificationTemplateCodes.TARGET_TYPE_NOTIFICATION,
                    user.getId(),
                    user.getId(),
                    PhoneLogMasking.maskForLog(phoneNumber),
                    channel,
                    fallbackToSms,
                    success,
                    errorCode);
        } catch (RuntimeException e) {
            log.warn("알림 발송 로그 기록 실패(무시): userId={}, type={}", user.getId(), type.name());
        }
    }
    
    /**
     * 사용자의 카카오 알림톡 사용 설정 확인
     */
    private boolean isKakaoAlimTalkEnabled(User user) {
        // 카카오 로그인 사용자이거나 알림톡 수신 동의한 경우
        return user.getSocialProvider() != null && "kakao".equalsIgnoreCase(user.getSocialProvider()) ||
               (user.getNotificationPreferences() != null && user.getNotificationPreferences().contains("kakao"));
    }
    
    /**
     * 사용자의 SMS 사용 설정 확인
     */
    private boolean isSmsEnabled(User user) {
        // 기본적으로 SMS 허용 (옵트아웃 방식)
        return user.getNotificationPreferences() == null || 
               !user.getNotificationPreferences().contains("sms_disabled");
    }
    
    /**
     * 사용자의 이메일 사용 설정 확인
     */
    private boolean isEmailEnabled(User user) {
        // 기본적으로 이메일 허용 (옵트아웃 방식)
        return user.getNotificationPreferences() == null || 
               !user.getNotificationPreferences().contains("email_disabled");
    }
    
    /**
     * 복호화된 전화번호 가져오기
     */
    private String getDecryptedPhoneNumber(User user) {
        try {
            if (user.getPhone() != null && !user.getPhone().trim().isEmpty()) {
                return encryptionUtil.decrypt(user.getPhone());
            }
        } catch (Exception e) {
            log.warn("전화번호 복호화 실패: userId={}, 사용자={}",
                    user.getId(), NameLogMasking.maskForLog(user.getName()), e);
        }
        return null;
    }
    
    /**
     * 카카오 알림톡 파라미터 구성
     */
    private Map<String, String> buildAlimTalkParams(NotificationType type, String[] params) {
        Map<String, String> alimTalkParams = new HashMap<>();
        
        switch (type) {
            case CONSULTATION_CONFIRMED:
                if (params.length >= 3) {
                    alimTalkParams.put("consultantName", params[0]);
                    alimTalkParams.put("consultationDate", params[1]);
                    alimTalkParams.put("consultationTime", params[2]);
                }
                break;
                
            case CONSULTATION_REMINDER:
                if (params.length >= 2) {
                    alimTalkParams.put("consultantName", params[0]);
                    alimTalkParams.put("consultationTime", params[1]);
                }
                break;
            
            case CONSULTATION_CANCELLED:
                if (params.length >= 2) {
                    alimTalkParams.put("consultantName", params[0]);
                    alimTalkParams.put("cancelledDateTime", params[1]);
                }
                break;
                
            case REFUND_COMPLETED:
                if (params.length >= 2) {
                    alimTalkParams.put("refundSessions", params[0]);
                    alimTalkParams.put("refundAmount", params[1]);
                }
                break;
                
            case SCHEDULE_CHANGED:
                if (params.length >= 3) {
                    alimTalkParams.put("consultantName", params[0]);
                    alimTalkParams.put("oldDateTime", params[1]);
                    alimTalkParams.put("newDateTime", params[2]);
                }
                break;
                
            case PAYMENT_COMPLETED:
                if (params.length >= 3) {
                    alimTalkParams.put("paymentAmount", params[0]);
                    alimTalkParams.put("packageName", params[1]);
                    alimTalkParams.put("consultantName", params[2]);
                }
                break;
                
        }
        
        return alimTalkParams;
    }
    
    /**
     * 비즈 템플릿 코드 결정 우선순위 (§11.4, {@code tenant_kakao_alimtalk_settings} §11.3 SSOT):
     * <ol>
     *   <li>테넌트 DB 설정 테이블의 해당 알림 유형 컬럼이 비어있지 않으면 그 값</li>
     *   <li>공통코드 ALIMTALK_BIZ_TEMPLATE_CODE (테넌트 행 → 코어 행, codeLabel)</li>
     *   <li>{@link NotificationType#name()}</li>
     * </ol>
     *
     * @param type 알림 유형
     * @return 카카오 API용 템플릿 코드
     */
    private String resolveAlimTalkBizTemplateCode(NotificationType type) {
        try {
            String tenantId = TenantContextHolder.getTenantId();
            if (tenantId != null && !tenantId.isEmpty()) {
                Optional<String> fromSettingsTable = tenantKakaoAlimtalkSettingsService.findBizTemplateCodeOverride(
                    tenantId, type);
                if (fromSettingsTable.isPresent()) {
                    return fromSettingsTable.get();
                }
                Optional<CommonCode> tenantRow = commonCodeRepository.findTenantCodeByGroupAndValue(
                    tenantId, CODE_GROUP_ALIMTALK_BIZ_TEMPLATE_CODE, type.name());
                if (tenantRow.isPresent() && tenantRow.get().getCodeLabel() != null
                        && !tenantRow.get().getCodeLabel().isBlank()) {
                    return tenantRow.get().getCodeLabel().trim();
                }
            }
            Optional<CommonCode> coreRow = commonCodeRepository.findCoreCodeByGroupAndValue(
                CODE_GROUP_ALIMTALK_BIZ_TEMPLATE_CODE, type.name());
            if (coreRow.isPresent() && coreRow.get().getCodeLabel() != null
                    && !coreRow.get().getCodeLabel().isBlank()) {
                return coreRow.get().getCodeLabel().trim();
            }
        } catch (Exception e) {
            log.debug("ALIMTALK_BIZ_TEMPLATE_CODE 조회 실패, 내부 키 사용: type={}, {}", type.name(), e.getMessage());
        }
        return type.name();
    }
    
    /**
     * 카카오 알림톡 발송
     */
    private boolean sendKakaoAlimTalk(String phoneNumber, NotificationType type, Map<String, String> params) {
        try {
            String apiTemplateCode = resolveAlimTalkBizTemplateCode(type);
            return kakaoAlimTalkService.sendAlimTalk(phoneNumber, apiTemplateCode, type.name(), params);
        } catch (Exception e) {
            log.error("카카오 알림톡 발송 실패", e);
            return false;
        }
    }
    
    /**
     * SMS 메시지 구성 (DB 템플릿 기반).
     *
     * <p>{@link SmsTemplateService} 가 SMS_TEMPLATE 공통코드(테넌트 override → 글로벌)
     * 에서 {@code type.name()} 키에 매칭되는 본문을 조회하고 named 변수
     * ({@code {{varName}}}) + positional ({@code {0}}) 자리표시자를 모두 치환한다.
     * row 가 없으면 의미 없는 fallback 본문을 발송하지 않도록 {@code null} 을 반환하여
     * 호출자가 SMS 채널을 skip 하도록 한다(2026-05-23 핫픽스 정책 보존).
     *
     * @param type   알림 유형
     * @param params 변수 치환 인자 (positional, 레거시 호환)
     * @return SMS 본문, 또는 SMS_TEMPLATE 미시드 시 {@code null}
     */
    private String buildSmsMessage(NotificationType type, String[] params, User recipient) {
        try {
            String tenantId = TenantContextHolder.getTenantId();

            // 2단계 게이트(글로벌 + 종목별, V20260603_002 + SmsDispatchFlagKeys) — 사용자 결정(2026-05-27,
            // 옵션 C). 양쪽 모두 ON 일 때만 발송. 어드민 수동 발송·인증 OTP 는 본 경로 비경유 → 우회.
            if (!smsTemplateService.isAutoDispatchEnabledFor(type.name(), tenantId)) {
                String reason = smsTemplateService.isGlobalAutoDispatchEnabled()
                        ? "template_off"
                        : "global_off";
                log.info("[SMS_GATE] templateKey={} tenant={} skip reason={}",
                        type.name(), tenantId, reason);
                return null;
            }

            Map<String, String> variables = buildSmsTemplateVariables(type, params);
            injectRecipientNameIfAbsent(variables, recipient);
            Optional<String> rendered = smsTemplateService.renderForType(
                    type.name(), tenantId, variables, params);
            if (rendered.isPresent()) {
                return rendered.get();
            }
        } catch (Exception e) {
            log.error("SMS 템플릿 조회 실패: type={}", type.name(), e);
        }

        // SMS_TEMPLATE 미시드 / 본문 비어있음 — 의미 없는 fallback 발송 차단.
        // 호출자(dispatchByResolvedChannelOrder) 가 null 체크 후 SMS 채널 skip → 다음 채널 시도.
        log.warn("SMS_TEMPLATE 미발견 또는 빈 본문: type={} → SMS 폴백 skip", type.name());
        return null;
    }

    /**
     * NotificationType 별 String[] params 를 named 변수 map 으로 변환한다.
     *
     * <p>알림톡 변수명({@link #buildAlimTalkParams(NotificationType, String[])})과 동일한
     * 키 네이밍을 사용하되, SMS 전용으로 {@code consultantTitle}/{@code consultantSlashDisplay} 를
     * 추가한다. 알림톡 params 의 {@code consultantName} 은 이름만 유지한다.
     *
     * @param type   알림 유형
     * @param params positional 인자 배열 (직함은 유형별 마지막 선택 인자)
     * @return named 변수 map (positional 자리표시자도 호환을 위해 함께 적용된다)
     */
    private Map<String, String> buildSmsTemplateVariables(NotificationType type, String[] params) {
        Map<String, String> variables = new HashMap<>(buildAlimTalkParams(type, params));
        String consultantName = variables.getOrDefault(BatchNotificationTemplateCodes.VAR_CONSULTANT_NAME, "");
        String consultantTitle = extractConsultantTitleParam(type, params);
        variables.put(BatchNotificationTemplateCodes.VAR_CONSULTANT_TITLE, consultantTitle);
        variables.put(BatchNotificationTemplateCodes.VAR_CONSULTANT_SLASH_DISPLAY,
            ConsultantTitleFormatter.formatSlashDisplay(consultantName, consultantTitle));
        return variables;
    }

    /**
     * 유형별 params 배열 끝의 선택 직함 인자를 추출한다.
     *
     * @param type   알림 유형
     * @param params positional 인자
     * @return 직함 (없으면 빈 문자열)
     */
    private String extractConsultantTitleParam(NotificationType type, String[] params) {
        if (params == null) {
            return "";
        }
        int titleIndex;
        switch (type) {
            case CONSULTATION_CONFIRMED:
                titleIndex = 3;
                break;
            case CONSULTATION_REMINDER:
            case CONSULTATION_CANCELLED:
                titleIndex = 2;
                break;
            case SCHEDULE_CHANGED:
            case PAYMENT_COMPLETED:
                titleIndex = 3;
                break;
            default:
                return "";
        }
        if (params.length <= titleIndex) {
            return "";
        }
        return nullToEmpty(params[titleIndex]).trim();
    }

    /**
     * 수신자 이름을 {@code clientName} 변수로 일괄 주입한다 (없을 때만).
     *
     * <p>{@link #buildAlimTalkParams}/{@link #buildSmsTemplateVariables} 의 type 별 매핑이
     * {@code clientName} 키를 명시적으로 채우지 않는 알림 유형이 다수 있다
     * (예: CONSULTATION_CONFIRMED · REMINDER · SCHEDULE_CHANGED · PAYMENT_COMPLETED).
     * 어드민 UI 에서 테넌트 override 본문에 {@code {{clientName}}} 자리표시자가 포함된 경우,
     * 발송 대상 User 의 이름이 자동으로 채워지도록 한다.</p>
     *
     * <p>{@code putIfAbsent} 사용 — type 별 매핑이 이미 {@code clientName} 을 채운 경우 덮어쓰지 않는다.</p>
     *
     * @param variables 변수 map (in-place 수정)
     * @param recipient 발송 대상 User (null 안전)
     */
    private void injectRecipientNameIfAbsent(Map<String, String> variables, User recipient) {
        if (variables == null || recipient == null) {
            return;
        }
        String name = recipient.getName();
        if (name == null || name.isBlank()) {
            return;
        }
        variables.putIfAbsent("clientName", name);
    }
    
    /**
     * 이메일 제목 구성
     */
    private String buildEmailSubject(NotificationType type) {
        switch (type) {
            case CONSULTATION_CONFIRMED: return "[마인드가든] 상담 확정 안내";
            case CONSULTATION_REMINDER: return "[마인드가든] 상담 리마인더";
            case CONSULTATION_CANCELLED: return "[마인드가든] 상담 예약 취소 안내";
            case REFUND_COMPLETED: return "[마인드가든] 환불 완료 안내";
            case SCHEDULE_CHANGED: return "[마인드가든] 상담 일정 변경 안내";
            case PAYMENT_COMPLETED: return "[마인드가든] 결제 완료 안내";
            default: return "[마인드가든] 알림";
        }
    }
    
    /**
     * 이메일 메시지 구성 (공통 코드 기반)
     */
    private String buildEmailMessage(NotificationType type, String[] params) {
        // SMS와 동일한 로직으로 공통 코드에서 이메일 템플릿 조회
        // 여기서는 간단히 기본 메시지 반환
        return "마인드가든에서 중요한 알림을 보내드립니다. 자세한 내용은 시스템을 확인해주세요.";
    }
    
    /**
     * SMS 발송 — {@link SmsAuthService#sendNotificationMessage} (테넌트 effective credentials·SmsProvider).
     */
    private boolean sendSms(String phoneNumber, String message) {
        try {
            log.info("📱 SMS 발송: {}", PhoneLogMasking.maskForLog(phoneNumber));
            return smsAuthService.sendNotificationMessage(phoneNumber, message);
        } catch (Exception e) {
            log.error("SMS 발송 실패", e);
            return false;
        }
    }
    
    /**
     * 이메일 발송 (EmailService 활용)
     */
    private boolean sendEmail(String email, String subject, String message) {
        try {
            log.info("📧 이메일 발송: {}", EmailLogMasking.maskForLog(email));
            
            // EmailService를 통한 이메일 발송
            EmailRequest emailRequest = EmailRequest.builder()
                    .toEmail(email)
                    .subject(subject)
                    .content(message)
                    .type("TEXT")
                    .fromEmail("noreply@mindgarden.com")
                    .fromName("마인드가든")
                    .build();
            
            var response = emailService.sendEmail(emailRequest);
            
            if (response.isSuccess()) {
                log.info("✅ 이메일 발송 성공: emailId={}", response.getEmailId());
                return true;
            } else {
                log.error("❌ 이메일 발송 실패: {}", response.getMessage());
                return false;
            }
            
        } catch (Exception e) {
            log.error("이메일 발송 실패", e);
            return false;
        }
    }
    
    /**
     * 시스템 내 알림 발송 (Alert 테이블에 저장)
     */
    private boolean sendSystemNotification(User user, NotificationType type, String[] params) {
        try {
            log.info("🔔 시스템 내 알림 발송: userId={}, 사용자={}, 타입={}",
                    user.getId(), NameLogMasking.maskForLog(user.getName()), type);
            
            // Alert 엔티티 생성
            Alert alert = new Alert();
            alert.setUserId(user.getId());
            alert.setType(type.name());
            String normalPriority = commonCodeService.getCodeValue("ALERT_PRIORITY", "NORMAL");
            String unreadStatus = commonCodeService.getCodeValue("ALERT_STATUS", "UNREAD");
            
            alert.setPriority(normalPriority != null ? normalPriority : "NORMAL");
            alert.setStatus(unreadStatus != null ? unreadStatus : "UNREAD");
            alert.setTitle(buildAlertTitle(type));
            alert.setContent(buildAlertContent(type, params));
            alert.setSummary(buildAlertSummary(type, params));
            alert.setIcon(getAlertIcon(type));
            alert.setColor(getAlertColor(type));
            alert.setIsDismissible(true);
            alert.setAutoDismissSeconds(30); // 30초 후 자동 닫기
            
            // Alert 저장
            alertRepository.save(alert);
            
            log.info("✅ 시스템 내 알림 저장 완료: alertId={}, userId={}, 사용자={}",
                    alert.getId(), user.getId(), NameLogMasking.maskForLog(user.getName()));
            return true;
            
        } catch (Exception e) {
            log.error("시스템 내 알림 발송 실패", e);
            return false;
        }
    }
    
    /**
     * 알림 제목 생성
     */
    private String buildAlertTitle(NotificationType type) {
        switch (type) {
            case CONSULTATION_CONFIRMED: return "상담이 확정되었습니다";
            case CONSULTATION_REMINDER: return "상담 리마인더";
            case CONSULTATION_CANCELLED: return "상담 예약이 취소되었습니다";
            case REFUND_COMPLETED: return "환불이 완료되었습니다";
            case SCHEDULE_CHANGED: return "일정이 변경되었습니다";
            case PAYMENT_COMPLETED: return "결제가 완료되었습니다";
            default: return "마인드가든 알림";
        }
    }
    
    /**
     * 알림 내용 생성
     */
    private String buildAlertContent(NotificationType type, String[] params) {
        switch (type) {
            case CONSULTATION_CONFIRMED:
                return String.format("상담이 확정되었습니다. 상담사: %s, 일시: %s", 
                    params.length > 0 ? params[0] : "상담사", 
                    params.length > 1 ? params[1] : "일시");
            case CONSULTATION_REMINDER:
                return String.format("1시간 후 상담이 예정되어 있습니다. 상담사: %s, 시간: %s", 
                    params.length > 0 ? params[0] : "상담사", 
                    params.length > 1 ? params[1] : "시간");
            case CONSULTATION_CANCELLED:
                return String.format("상담 예약이 취소되었습니다. 상담사: %s, 일시: %s",
                    params.length > 0 ? params[0] : "상담사",
                    params.length > 1 ? params[1] : "일시");
            case REFUND_COMPLETED:
                return String.format("환불이 완료되었습니다. 환불 회기: %s회", 
                    params.length > 0 ? params[0] : "0");
            case SCHEDULE_CHANGED:
                return String.format("상담 일정이 변경되었습니다. 상담사: %s", 
                    params.length > 0 ? params[0] : "상담사");
            case PAYMENT_COMPLETED:
                return String.format("결제가 완료되었습니다. 금액: %s원", 
                    params.length > 0 ? params[0] : "0");
            default:
                return "마인드가든에서 중요한 알림을 보내드립니다.";
        }
    }
    
    /**
     * 알림 요약 생성
     */
    private String buildAlertSummary(NotificationType type, String[] params) {
        return buildAlertContent(type, params).length() > 100 ? 
            buildAlertContent(type, params).substring(0, 100) + "..." : 
            buildAlertContent(type, params);
    }
    
    /**
     * 알림 아이콘 반환
     */
    private String getAlertIcon(NotificationType type) {
        switch (type) {
            case CONSULTATION_CONFIRMED: return "bi-check-circle-fill";
            case CONSULTATION_REMINDER: return "bi-clock-fill";
            case CONSULTATION_CANCELLED: return "bi-x-circle-fill";
            case REFUND_COMPLETED: return "bi-cash-coin";
            case SCHEDULE_CHANGED: return "bi-calendar-event";
            case PAYMENT_COMPLETED: return "bi-credit-card-fill";
            default: return "bi-bell-fill";
        }
    }
    
    /**
     * 알림 색상 반환
     */
    private String getAlertColor(NotificationType type) {
        switch (type) {
            case CONSULTATION_CONFIRMED: return "#28a745";
            case CONSULTATION_REMINDER: return "#ffc107";
            case CONSULTATION_CANCELLED: return "#6c757d";
            case REFUND_COMPLETED: return "#17a2b8";
            case SCHEDULE_CHANGED: return "#fd7e14";
            case PAYMENT_COMPLETED: return "#007bff";
            default: return "#6c757d";
        }
    }
    
    @Override
    public boolean sendEmailNotification(Long userId, String subject, String content, String type) {
        try {
            log.info("📧 이메일 알림 발송: 사용자ID={}, subjectLength={}, 타입={}",
                    userId, subject == null ? 0 : subject.length(), type);
            
            // TODO: 실제 이메일 발송 구현 (SMTP 서버 설정 필요)
            // 현재는 시뮬레이션 모드로 로그만 출력
            log.info("📧 이메일 발송 시뮬레이션:");
            log.info("  - 수신자 ID: {}", userId);
            log.info("  - subjectLength: {}", subject == null ? 0 : subject.length());
            log.info("  - contentLength: {}", content == null ? 0 : content.length());
            log.info("  - 타입: {}", type);
            
            // 시뮬레이션에서는 항상 성공으로 처리
            return true;
            
        } catch (Exception e) {
            log.error("❌ 이메일 알림 발송 실패: 사용자ID={}, 오류: {}", userId, e.getMessage(), e);
            return false;
        }
    }
}
