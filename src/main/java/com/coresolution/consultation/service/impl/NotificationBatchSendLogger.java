package com.coresolution.consultation.service.impl;

import java.time.LocalDateTime;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import com.coresolution.consultation.constant.BatchNotificationTemplateCodes;
import com.coresolution.consultation.entity.NotificationBatchSendLog;
import com.coresolution.consultation.repository.NotificationBatchSendLogRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * {@code notification_batch_send_log} 멱등성 로그 기록기.
 *
 * <p>모든 메서드는 {@link Propagation#REQUIRES_NEW} 로 별도 트랜잭션을 사용한다 —
 * 발송 실패·외부 호출 롤백·UNIQUE 키 충돌 시에도 멱등 로그는 반드시 보존된다.
 *
 * @author MindGarden
 * @since 2026-05-23
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationBatchSendLogger {

    private final NotificationBatchSendLogRepository repository;

    /**
     * 발송 직전 로그 행 INSERT (success=false 초기값).
     *
     * <p>UNIQUE 키 충돌 ({@code DataIntegrityViolationException}) 은 멱등 skip 으로 해석하여
     * {@code null} 을 반환한다. 호출자는 null 응답을 발송 skip 신호로 해석한다.
     *
     * @param tenantId             테넌트 ID
     * @param templateCode         템플릿 코드
     * @param targetType           대상 타입 (SCHEDULE/MAPPING/USER)
     * @param targetId             대상 엔티티 PK
     * @param recipientUserId      수신자 users.id
     * @param recipientPhoneMasked 마스킹된 전화번호
     * @return 저장된 로그 또는 {@code null} (멱등 충돌)
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public NotificationBatchSendLog logAttempt(String tenantId, String templateCode,
            String targetType, Long targetId, Long recipientUserId, String recipientPhoneMasked) {
        return logAttempt(tenantId, templateCode, targetType, targetId, recipientUserId,
            BatchNotificationTemplateCodes.TARGET_SLOT_KEY_NONE, recipientPhoneMasked);
    }

    /**
     * 발송 직전 로그 행 INSERT — 예약 리마인드 슬롯 키 포함.
     *
     * <p>UNIQUE {@code (…, target_slot_key)} 충돌은 멱등 skip 으로 해석하여 {@code null} 을 반환한다.
     *
     * @param tenantId             테넌트 ID
     * @param templateCode         템플릿 코드
     * @param targetType           대상 타입 (SCHEDULE/MAPPING/USER)
     * @param targetId             대상 엔티티 PK
     * @param recipientUserId      수신자 users.id
     * @param targetSlotKey        일정 시작 일시 슬롯 키 (슬롯 비적용 시 빈 문자열)
     * @param recipientPhoneMasked 마스킹된 전화번호
     * @return 저장된 로그 또는 {@code null} (멱등 충돌)
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public NotificationBatchSendLog logAttempt(String tenantId, String templateCode,
            String targetType, Long targetId, Long recipientUserId, String targetSlotKey,
            String recipientPhoneMasked) {
        NotificationBatchSendLog entity = NotificationBatchSendLog.builder()
            .templateCode(templateCode)
            .targetType(targetType)
            .targetId(targetId)
            .recipientUserId(recipientUserId)
            .targetSlotKey(targetSlotKey != null
                ? targetSlotKey : BatchNotificationTemplateCodes.TARGET_SLOT_KEY_NONE)
            .recipientPhoneMasked(recipientPhoneMasked)
            .channelUsed(BatchNotificationTemplateCodes.CHANNEL_PENDING)
            .fallbackToSms(Boolean.FALSE)
            .success(Boolean.FALSE)
            .sentAt(LocalDateTime.now())
            .build();
        entity.setTenantId(tenantId);
        try {
            return repository.saveAndFlush(entity);
        } catch (DataIntegrityViolationException e) {
            log.info("멱등성 로그 UNIQUE 충돌 — skip: tenantId={}, templateCode={}, targetType={}, targetId={}, recipientUserId={}, targetSlotKey={}",
                tenantId, templateCode, targetType, targetId, recipientUserId, targetSlotKey);
            return null;
        }
    }

    /**
     * 이벤트성 발송(NotificationService·OTP) 결과를 1행으로 기록한다.
     *
     * <p>멱등 키가 아니므로 {@code target_slot_key} 에 호출마다 고유한 토큰을 넣어 UNIQUE 충돌이 없게 한다.
     * 본문·OTP 코드·평문 전화번호는 받지 않으며, 기록 실패는 발송 흐름을 막지 않도록 삼킨다.
     *
     * @param tenantId             테넌트 ID (없으면 {@link BatchNotificationTemplateCodes#TENANT_ID_UNKNOWN})
     * @param templateCode         템플릿/알림 유형 코드
     * @param targetType           대상 타입
     * @param targetId             대상 PK (없으면 {@link BatchNotificationTemplateCodes#ANONYMOUS_RECIPIENT_USER_ID})
     * @param recipientUserId      수신자 users.id (비로그인이면 null)
     * @param recipientPhoneMasked 마스킹된 전화번호 (없으면 빈 문자열)
     * @param channelUsed          최종 시도 채널
     * @param fallbackToSms        알림톡 실패 후 SMS 폴백 여부
     * @param success              성공 여부
     * @param errorCode            실패 사유 코드 (본문·PII 금지)
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordEvent(String tenantId, String templateCode, String targetType, Long targetId,
            Long recipientUserId, String recipientPhoneMasked, String channelUsed,
            boolean fallbackToSms, boolean success, String errorCode) {
        try {
            NotificationBatchSendLog entity = NotificationBatchSendLog.builder()
                .templateCode(templateCode)
                .targetType(targetType)
                .targetId(targetId != null
                    ? targetId : BatchNotificationTemplateCodes.ANONYMOUS_RECIPIENT_USER_ID)
                .recipientUserId(recipientUserId != null
                    ? recipientUserId : BatchNotificationTemplateCodes.ANONYMOUS_RECIPIENT_USER_ID)
                .targetSlotKey(UUID.randomUUID().toString().replace("-", ""))
                .recipientPhoneMasked(recipientPhoneMasked != null ? recipientPhoneMasked : "")
                .channelUsed(channelUsed)
                .fallbackToSms(fallbackToSms)
                .success(success)
                .errorCode(truncate(errorCode, 50))
                .sentAt(LocalDateTime.now())
                .build();
            entity.setTenantId(tenantId != null && !tenantId.isBlank()
                ? tenantId : BatchNotificationTemplateCodes.TENANT_ID_UNKNOWN);
            repository.saveAndFlush(entity);
        } catch (RuntimeException e) {
            log.warn("이벤트 발송 로그 기록 실패(무시): templateCode={}, targetType={}, error={}",
                templateCode, targetType, e.getClass().getSimpleName());
        }
    }

    /**
     * 발송 결과를 로그 행에 반영한다(별도 트랜잭션).
     *
     * @param logId           로그 PK
     * @param success         성공 여부
     * @param channelUsed     최종 발송 채널 ({@code ALIMTALK}/{@code SMS})
     * @param fallbackToSms   알림톡 실패 → SMS 폴백 여부
     * @param errorCode       에러 코드
     * @param errorMessage    에러 메시지
     * @param solapiGroupId   솔라피 groupId
     * @param solapiMessageId 솔라피 messageId
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void updateResult(Long logId, boolean success, String channelUsed,
            boolean fallbackToSms, String errorCode, String errorMessage,
            String solapiGroupId, String solapiMessageId) {
        repository.findById(logId).ifPresent(entity -> {
            entity.setSuccess(success);
            entity.setChannelUsed(channelUsed);
            entity.setFallbackToSms(fallbackToSms);
            entity.setErrorCode(errorCode);
            entity.setErrorMessage(truncate(errorMessage, 1000));
            entity.setSolapiGroupId(solapiGroupId);
            entity.setSolapiMessageId(solapiMessageId);
            repository.save(entity);
        });
    }

    private String truncate(String value, int max) {
        if (value == null || value.length() <= max) {
            return value;
        }
        return value.substring(0, max);
    }
}
