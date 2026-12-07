package com.coresolution.consultation.service.impl;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import com.coresolution.consultation.constant.AuditAction;
import com.coresolution.consultation.constant.ClientRegistrationConstants;
import com.coresolution.consultation.constant.ProfileImageStorageConstants;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.dto.MyPageEmailChangeRequest;
import com.coresolution.consultation.dto.MyPagePhoneChangeRequest;
import com.coresolution.consultation.dto.MyPageResponse;
import com.coresolution.consultation.dto.MyPageUpdateRequest;
import com.coresolution.consultation.entity.AuditLog;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.entity.UserAddress;
import com.coresolution.consultation.entity.UserSocialAccount;
import com.coresolution.consultation.exception.SmsOtpVerificationFailedException;
import com.coresolution.consultation.repository.UserAddressRepository;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.repository.UserSocialAccountRepository;
import com.coresolution.consultation.service.AuditLogService;
import com.coresolution.consultation.service.ClientProfilePhoneVerificationService;
import com.coresolution.consultation.service.EmailOtpVerificationService;
import com.coresolution.consultation.service.MyPageService;
import com.coresolution.consultation.service.ProfileImageStorageService;
import com.coresolution.consultation.service.RefreshTokenService;
import com.coresolution.consultation.service.SmsOtpVerificationService;
import com.coresolution.consultation.service.UserService;
import com.coresolution.consultation.util.EmailLogMasking;
import com.coresolution.consultation.util.PhoneLogMasking;
import com.coresolution.consultation.util.LoginIdentifierUtils;
import com.coresolution.consultation.util.PersonalDataEncryptionUtil;
import com.coresolution.consultation.util.ProfileImageUrlGuard;
import com.coresolution.core.context.TenantContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class MyPageServiceImpl implements MyPageService {

    private final UserRepository userRepository;
    private final UserSocialAccountRepository userSocialAccountRepository;
    private final UserService userService;
    private final PersonalDataEncryptionUtil encryptionUtil;
    private final UserAddressRepository userAddressRepository;
    private final NotificationChannelPreferenceResolutionService notificationChannelPreferenceResolutionService;
    private final ProfileImageStorageService profileImageStorageService;
    private final SmsOtpVerificationService smsOtpVerificationService;
    private final EmailOtpVerificationService emailOtpVerificationService;
    private final RefreshTokenService refreshTokenService;
    private final AuditLogService auditLogService;
    private final ClientProfilePhoneVerificationService clientProfilePhoneVerificationService;

    /** 이메일 형식 정규식 — Bean Validation 의 {@code @Email} 외 서비스 레이어 2차 가드. */
    private static final java.util.regex.Pattern EMAIL_FORMAT_PATTERN =
            java.util.regex.Pattern.compile("^[\\w.!#$%&'*+/=?`{|}~^-]+@[A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)+$");

    /**
     * 현재 테넌트 컨텍스트와 PK로 사용자를 조회합니다.
     *
     * @param userId 사용자 PK
     * @return 사용자 엔티티
     */
    private User requireUserInCurrentTenant(Long userId) {
        String tenantId = TenantContextHolder.getRequiredTenantId();
        return userRepository.findByTenantIdAndId(tenantId, userId)
                .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다."));
    }

    @Override
    public MyPageResponse getMyPageInfo(Long userId) {
        log.info("🔍 마이페이지 정보 조회: {}", userId);

        User user = requireUserInCurrentTenant(userId);
        String tenantId = TenantContextHolder.getRequiredTenantId();
        
        log.info("🖼️ DB에서 조회한 사용자 프로필 이미지: userId={}, dbImage={}, imageType={}", 
            userId, 
            user.getProfileImageUrl() != null ? 
                user.getProfileImageUrl().substring(0, Math.min(50, user.getProfileImageUrl().length())) + "..." : "null",
            user.getProfileImageUrl() != null && user.getProfileImageUrl().startsWith("data:") ? "base64" : "url");
        
        // 프로필 이미지 우선순위 결정 (User 로드 후 테넌트 스코프 소셜 계정 조회)
        String finalProfileImageUrl;
        String profileImageType;
        String socialProvider = null;
        String socialProfileImage = null;

        // 1. 사용자 프로필 사진 우선
        if (user.getProfileImageUrl() != null && !user.getProfileImageUrl().trim().isEmpty()) {
            log.info("🖼️ 사용자 프로필 이미지 사용: userId={}, imageType={}, imageLength={}",
                userId,
                user.getProfileImageUrl().startsWith("data:") ? "base64" : "url",
                user.getProfileImageUrl().length());
            finalProfileImageUrl = user.getProfileImageUrl();
            profileImageType = "USER_PROFILE";
        } else {
            // 2. SNS 이미지 찾기 (테넌트 격리 쿼리)
            List<UserSocialAccount> socialAccounts =
                    userSocialAccountRepository.findByTenantIdAndUserIdAndIsDeletedFalse(tenantId, userId);
            for (UserSocialAccount account : socialAccounts) {
                String provider = account.getProvider();
                String providerImage = account.getProviderProfileImage();
                if (provider != null && providerImage != null && !providerImage.trim().isEmpty()) {
                    socialProfileImage = providerImage;
                    socialProvider = provider;
                    break;
                }
            }

            if (socialProfileImage != null && !socialProfileImage.trim().isEmpty()) {
                finalProfileImageUrl = socialProfileImage;
                profileImageType = "SOCIAL_IMAGE";
            } else {
                // 3. 기본 아이콘
                finalProfileImageUrl = "/default-avatar.svg";
                profileImageType = "DEFAULT_ICON";
            }
        }
        
        // 암호화된 데이터 복호화
        String decryptedNickname = null;
        String decryptedPhone = null;
        String decryptedGender = null;
        
        try {
            if (user.getNickname() != null && !user.getNickname().trim().isEmpty()) {
                decryptedNickname = encryptionUtil.decrypt(user.getNickname());
            }
            if (user.getPhone() != null && !user.getPhone().trim().isEmpty()) {
                decryptedPhone = encryptionUtil.decrypt(user.getPhone());
            }
            if (user.getGender() != null && !user.getGender().trim().isEmpty()) {
                decryptedGender = encryptionUtil.decrypt(user.getGender());
            }
        } catch (Exception e) {
            log.warn("데이터 복호화 실패, 원본 데이터 사용: {}", e.getMessage());
            decryptedNickname = user.getNickname();
            decryptedPhone = user.getPhone();
            decryptedGender = user.getGender();
        }
        
        // 기본 주소 조회
        String mpPostalCode = null;
        String mpAddress = null;
        String mpAddressDetail = null;
        Optional<UserAddress> primaryAddressOpt = userAddressRepository.findByUserIdAndIsPrimaryTrueAndIsDeletedFalse(userId);
        if (primaryAddressOpt.isPresent()) {
            UserAddress addr = primaryAddressOpt.get();
            mpPostalCode = addr.getPostalCode();
            mpAddress = addr.getFullAddress();
            mpAddressDetail = addr.getDetailAddress();
        }
        
        log.info("🖼️ 최종 프로필 이미지 정보: userId={}, finalImage={}, imageType={}", 
            userId, 
            finalProfileImageUrl != null ? finalProfileImageUrl.substring(0, Math.min(50, finalProfileImageUrl.length())) + "..." : "null",
            profileImageType);

        NotificationChannelPreferenceResolutionService.NotificationChannelProfileSnapshot channelSnap =
            notificationChannelPreferenceResolutionService.buildProfileSnapshot(user);

        boolean phoneVerified = clientProfilePhoneVerificationService.isPhoneVerifiedForPayment(user);
        LocalDateTime phoneVerifiedAt = clientProfilePhoneVerificationService.findPhoneVerifiedAt(user)
                .orElse(null);
        
        return MyPageResponse.builder()
                .id(user.getId())
                .userId(user.getUserId())
                .email(user.getEmail())
                .name(user.getName())
                .nickname(decryptedNickname)
                .phone(decryptedPhone)
                .gender(decryptedGender)
                .postalCode(mpPostalCode)
                .address(mpAddress)
                .addressDetail(mpAddressDetail)
                .profileImage(ProfileImageUrlGuard.sanitizeOutbound(finalProfileImageUrl))
                .profileImageType(profileImageType)
                .socialProvider(socialProvider)
                .socialProfileImage(ProfileImageUrlGuard.sanitizeOutbound(socialProfileImage))
                .role(user.getRole().getValue())
                .grade(user.getGrade())
                .experiencePoints(user.getExperiencePoints())
                .totalConsultations(user.getTotalConsultations())
                .lastLoginAt(user.getLastLoginAt())
                .isActive(user.getIsActive())
                .isEmailVerified(user.getIsEmailVerified())
                .isPhoneVerified(phoneVerified)
                .phoneVerifiedAt(phoneVerifiedAt)
                .createdAt(user.getCreatedAt())
                .updatedAt(user.getUpdatedAt())
                .notificationChannelPreference(channelSnap.notificationChannelPreference())
                .tenantNotificationChannelKakaoAvailable(channelSnap.tenantNotificationChannelKakaoAvailable())
                .tenantNotificationChannelSmsAvailable(channelSnap.tenantNotificationChannelSmsAvailable())
                .tenantDefaultNotificationChannelHint(channelSnap.tenantDefaultNotificationChannelHint())
                .notificationChannelPreferenceUiAdjusted(channelSnap.notificationChannelPreferenceUiAdjusted())
                .build();
    }

    @Override
    public MyPageResponse updateMyPageInfo(Long userId, MyPageUpdateRequest request) {
        log.info("🔧 마이페이지 정보 수정: {}", userId);
        
        User user = requireUserInCurrentTenant(userId);

        // 정보 업데이트 (암호화 처리)
        if (request.getName() != null && !request.getName().trim().isEmpty()) {
            try {
                String encryptedName = encryptionUtil.encrypt(request.getName());
                user.setName(encryptedName);
                log.info("이름 암호화 완료: {} -> {}", request.getName(), encryptedName);
            } catch (Exception e) {
                log.error("이름 암호화 실패: {}", e.getMessage());
                user.setName(request.getName());
            }
        }
        
        if (request.getPhone() != null && !request.getPhone().trim().isEmpty()) {
            String incomingNormalized = LoginIdentifierUtils.normalizeKoreanMobileDigits(request.getPhone());
            String currentNormalized = LoginIdentifierUtils.normalizeKoreanMobileDigits(safeDecryptPhone(user));
            boolean phoneChanged = incomingNormalized == null
                    || currentNormalized == null
                    || !incomingNormalized.equals(currentNormalized);
            try {
                String encryptedPhone = encryptionUtil.encrypt(request.getPhone());
                user.setPhone(encryptedPhone);
                log.info("전화번호 암호화 완료: {} -> {}", request.getPhone(), encryptedPhone);
            } catch (Exception e) {
                log.error("전화번호 암호화 실패: {}", e.getMessage());
                user.setPhone(request.getPhone());
            }
            // PUT 단독 저장은 결제 verified 가 아님. 번호 변경 시 기존 PROFILE 장부 phone_hash 불일치로 fail-closed.
            if (phoneChanged) {
                log.info("마이페이지 PUT 전화번호 변경 → 결제 인증은 CHANGE_PHONE 재검증 필요: userId={}", userId);
            }
        }
        
        if (request.getNickname() != null && !request.getNickname().trim().isEmpty()) {
            try {
                String encryptedNickname = encryptionUtil.encrypt(request.getNickname());
                user.setNickname(encryptedNickname);
                log.info("닉네임 암호화 완료: {} -> {}", request.getNickname(), encryptedNickname);
            } catch (Exception e) {
                log.error("닉네임 암호화 실패: {}", e.getMessage());
                user.setNickname(request.getNickname());
            }
        }
        
        if (request.getGender() != null && !request.getGender().trim().isEmpty()) {
            try {
                String encryptedGender = encryptionUtil.encrypt(request.getGender());
                user.setGender(encryptedGender);
                log.info("성별 암호화 완료: {} -> {}", request.getGender(), encryptedGender);
            } catch (Exception e) {
                log.error("성별 암호화 실패: {}", e.getMessage());
                user.setGender(request.getGender());
            }
        }
        
        if (request.getProfileImage() != null && !request.getProfileImage().isEmpty()) {
            // 2026-06-09 P0 핫픽스: v1.0.6 expo-app · 미리로드 web 사용자가 여전히 base64 dataURI 를
            // 전송하는 회귀를 후방 호환으로 흡수한다. dataURI 면 storage 에 저장한 뒤 URL 만 세팅한다.
            String input = request.getProfileImage();
            String finalUrl;
            if (input.startsWith("data:image/")) {
                finalUrl = profileImageStorageService.storeFromDataUri(
                    user.getTenantId(), user.getId(), input);
                log.info("프로필 이미지 base64 → 파일 자동 변환 완료 (userId={}, url={})",
                    userId, finalUrl);
                String previousUrl = user.getProfileImageUrl();
                if (previousUrl != null
                    && previousUrl.startsWith(ProfileImageStorageConstants.URL_PREFIX)
                    && !previousUrl.equals(finalUrl)) {
                    profileImageStorageService.deleteByUrl(previousUrl);
                }
            } else {
                // URL 입력은 기존 가드 그대로 통과.
                ProfileImageUrlGuard.validateInbound(input);
                finalUrl = input;
            }
            log.info("🖼️ 프로필 이미지 업데이트: userId={}, finalUrlLength={}",
                userId, finalUrl != null ? finalUrl.length() : 0);
            user.setProfileImageUrl(finalUrl);
        }

        if (request.getNotificationChannelPreference() != null
            && (UserRole.CLIENT.equals(user.getRole()) || UserRole.CONSULTANT.equals(user.getRole()))) {
            String normalized = notificationChannelPreferenceResolutionService.normalizeIncomingPreference(
                request.getNotificationChannelPreference(), user.getTenantId());
            user.setNotificationChannelPreference(normalized);
        }
        
        User updatedUser = userRepository.save(user);
        
        // 저장 후 프로필 이미지 확인
        log.info("🖼️ 저장 후 프로필 이미지 확인: userId={}, savedImage={}, imageType={}", 
            userId, 
            updatedUser.getProfileImageUrl() != null ? 
                updatedUser.getProfileImageUrl().substring(0, Math.min(50, updatedUser.getProfileImageUrl().length())) + "..." : "null",
            updatedUser.getProfileImageUrl() != null && updatedUser.getProfileImageUrl().startsWith("data:") ? "base64" : "url");

        // 주소 upsert: 기본 주소 기준
        final String reqAddress = request.getAddress();
        final boolean hasAnyAddressField =
                (reqAddress != null && !reqAddress.trim().isEmpty())
                || (request.getAddressDetail() != null && !request.getAddressDetail().trim().isEmpty())
                || (request.getPostalCode() != null && !request.getPostalCode().trim().isEmpty());

        if (hasAnyAddressField) {
            Optional<UserAddress> primaryOpt = userAddressRepository.findByUserIdAndIsPrimaryTrueAndIsDeletedFalse(userId);

            // 신규 생성이 필요한데 기본 주소 문자열이 없다면 저장을 시도하지 않음 (필수 컬럼 제약 회피)
            if (primaryOpt.isEmpty() && (reqAddress == null || reqAddress.trim().isEmpty())) {
                log.warn("주소 상세/우편번호만 전달되어 기본 주소 생성을 건너뜁니다. userId={}", userId);
            } else {
                UserAddress address = primaryOpt.orElseGet(UserAddress::new);
                address.setUserId(userId);
                // 타입
                if (request.getAddressType() != null && !request.getAddressType().trim().isEmpty()) {
                    address.setAddressType(request.getAddressType());
                } else if (address.getAddressType() == null) {
                    address.setAddressType("HOME");
                }
                // 기본 여부
                if (primaryOpt.isEmpty() || Boolean.TRUE.equals(request.getIsPrimary())) {
                    address.setIsPrimary(true);
                }
                // 전체 주소 문자열을 시/도, 구/군, 동/읍/면으로 분해
                if (reqAddress != null && !reqAddress.trim().isEmpty()) {
                    String[] parsed = parseKoreanAddress(reqAddress.trim());
                    address.setProvince(parsed[0]);
                    address.setCity(parsed[1]);
                    address.setDistrict(parsed[2]);
                }
                if (request.getAddressDetail() != null) {
                    address.setDetailAddress(request.getAddressDetail());
                }
                if (request.getPostalCode() != null) {
                    address.setPostalCode(request.getPostalCode());
                }
                userAddressRepository.save(address);
            }
        }
        log.info("마이페이지 정보 수정 완료: userId={}", userId);
        
        return getMyPageInfo(userId);
    }

    /**
     * 마이페이지 휴대전화 변경(Phase A) 본 구현.
     *
     * <p>흐름:
     * <ol>
     *   <li>본인 조회(테넌트 격리)</li>
     *   <li>{@link LoginIdentifierUtils#normalizeAndValidateKoreanMobileForSms(String)} 로 정규화 + 형식 검증</li>
     *   <li>{@link SmsOtpVerificationService#verifyAndConsume(String, String)} 으로 OTP 단일 사용 검증</li>
     *   <li>{@link UserService#existsPhoneDuplicate(String, String, Long)} 로 tenant 내 중복 검사 (본인 제외)</li>
     *   <li>암호화 저장 + AuditLog ({@link AuditAction#USER_PHONE_CHANGE}) 기록</li>
     * </ol></p>
     */
    @Override
    public MyPageResponse changePhone(Long userId, MyPagePhoneChangeRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("요청 본문이 비어 있습니다.");
        }

        // 1. 본인 조회 (테넌트 격리)
        User user = requireUserInCurrentTenant(userId);
        String tenantId = TenantContextHolder.getRequiredTenantId();

        // 2. 정규화 + 형식 검증 — 잘못된 형식이면 IllegalArgumentException → 400
        String normalizedPhone = LoginIdentifierUtils.normalizeAndValidateKoreanMobileForSms(
                request.getNewPhoneNumber());

        // 3. OTP 검증 — 발송 시 정규화된 번호와 동일 키로 조회. 5분 만료·단일 사용 정책.
        boolean otpValid = smsOtpVerificationService.verifyAndConsume(
                normalizedPhone, request.getVerificationCode());
        if (!otpValid) {
            SmsOtpVerificationFailedException failure = SmsOtpVerificationFailedException.fromStatus(
                    smsOtpVerificationService.getSendStatus(normalizedPhone));
            log.warn("마이페이지 휴대전화 변경 OTP 검증 실패: userId={}, phone={}, locked={}, remainingAttempts={}",
                    userId, PhoneLogMasking.maskForLog(normalizedPhone), failure.isLocked(), failure.getRemainingAttempts());
            throw failure;
        }

        // 4. tenant 내 중복 검사 (본인 제외) — 같은 테넌트에 동일 번호 가진 다른 사용자가 있으면 차단.
        boolean duplicate = userService.existsPhoneDuplicate(normalizedPhone, tenantId, userId);
        if (duplicate) {
            log.warn("마이페이지 휴대전화 변경 중복 차단: userId={}, phone={}", userId, PhoneLogMasking.maskForLog(normalizedPhone));
            throw new IllegalArgumentException(ClientRegistrationConstants.MSG_DUPLICATE_PHONE);
        }

        // 5. 기존(before) 마스킹 — AuditLog metadata 에 PII 평문이 들어가지 않도록 마스킹만 기록.
        String beforeMaskedPhone = maskPhoneDigits(safeDecryptPhone(user));

        // 6. 새 번호 암호화·저장
        String encryptedNewPhone;
        try {
            encryptedNewPhone = encryptionUtil.encrypt(normalizedPhone);
        } catch (Exception e) {
            log.error("새 휴대전화 번호 암호화 실패: userId={}, error={}", userId, e.getMessage());
            throw new IllegalStateException("휴대전화 번호 저장에 실패했습니다.");
        }
        user.setPhone(encryptedNewPhone);
        userRepository.save(user);

        // 6b. 결제 게이트 SSOT — 기존 phone_otp_attempts 에 PROFILE VERIFIED 장부 기록 (users 컬럼 없음)
        clientProfilePhoneVerificationService.recordVerifiedAfterChangePhone(
                tenantId, userId, normalizedPhone);

        // 7. AuditLog 기록 — actor=본인, target=본인, action=USER_PHONE_CHANGE, metadata=마스킹된 before/after.
        String afterMaskedPhone = maskPhoneDigits(normalizedPhone);
        try {
            AuditLog logEntry = AuditLog.builder()
                    .tenantId(tenantId)
                    .actorUserId(userId)
                    .actorRole(user.getRole() != null ? user.getRole().getValue() : null)
                    .targetUserId(userId)
                    .action(AuditAction.USER_PHONE_CHANGE)
                    .entityType("USER")
                    .entityId(userId)
                    .metadataJson(buildPhoneChangeMetadataJson(beforeMaskedPhone, afterMaskedPhone))
                    .build();
            auditLogService.record(logEntry);
        } catch (Exception e) {
            log.warn("USER_PHONE_CHANGE AuditLog 기록 실패(휴대전화 변경은 성공): userId={}, error={}",
                    userId, e.getMessage());
        }

        log.info("마이페이지 휴대전화 변경 완료: userId={}, before={}, after={}",
                userId, beforeMaskedPhone, afterMaskedPhone);

        return getMyPageInfo(userId);
    }

    /**
     * 마이페이지 이메일 변경(Phase B) 본 구현.
     *
     * <p>흐름:
     * <ol>
     *   <li>본인 조회(테넌트 격리)</li>
     *   <li>새 이메일 정규화({@code trim().toLowerCase()}) + 형식 검증</li>
     *   <li>{@link EmailOtpVerificationService#verifyAndConsume(String, String)} 로 OTP 단일
     *       사용 검증</li>
     *   <li>{@link UserRepository#existsByTenantIdAndEmailAndIdNot(String, String, Long)} 로
     *       tenant 내 중복 검사 (본인 제외)</li>
     *   <li>새 이메일 저장 + AuditLog ({@link AuditAction#USER_EMAIL_CHANGE}) 기록</li>
     *   <li>{@link RefreshTokenService#revokeAllUserTokens(Long)} 호출 — JWT 강제 만료</li>
     * </ol></p>
     *
     * <p>HTTP 세션 무효화·SecurityContext clear 는 호출 컨트롤러(ClientProfileController)
     * 가 책임진다 — 트랜잭션 종료와 별개로 즉시 401 을 강제하기 위함.</p>
     */
    @Override
    public MyPageResponse changeEmail(Long userId, MyPageEmailChangeRequest request) {
        if (request == null) {
            throw new IllegalArgumentException("요청 본문이 비어 있습니다.");
        }

        User user = requireUserInCurrentTenant(userId);
        String tenantId = TenantContextHolder.getRequiredTenantId();

        String rawEmail = request.getNewEmail() == null ? null : request.getNewEmail().trim();
        if (rawEmail == null || rawEmail.isEmpty()) {
            throw new IllegalArgumentException("새 이메일을 입력해주세요.");
        }
        String normalizedEmail = rawEmail.toLowerCase();
        if (!EMAIL_FORMAT_PATTERN.matcher(normalizedEmail).matches()) {
            throw new IllegalArgumentException("올바른 이메일 형식이 아닙니다.");
        }

        boolean otpValid = emailOtpVerificationService.verifyAndConsume(
                normalizedEmail, request.getVerificationCode());
        if (!otpValid) {
            log.warn("마이페이지 이메일 변경 OTP 검증 실패: userId={}, email={}",
                    userId, EmailLogMasking.maskForLog(normalizedEmail));
            throw new IllegalArgumentException("인증 코드가 올바르지 않거나 만료되었습니다. 다시 받아 주세요.");
        }

        boolean duplicate = userRepository.existsByTenantIdAndEmailAndIdNot(
                tenantId, normalizedEmail, userId);
        if (duplicate) {
            log.warn("마이페이지 이메일 변경 중복 차단: userId={}, email={}",
                    userId, EmailLogMasking.maskForLog(normalizedEmail));
            throw new IllegalArgumentException("이미 사용 중인 이메일입니다.");
        }

        String beforeMaskedEmail = EmailLogMasking.maskForLog(user.getEmail());

        user.setEmail(normalizedEmail);
        userRepository.save(user);

        String afterMaskedEmail = EmailLogMasking.maskForLog(normalizedEmail);
        try {
            AuditLog logEntry = AuditLog.builder()
                    .tenantId(tenantId)
                    .actorUserId(userId)
                    .actorRole(user.getRole() != null ? user.getRole().getValue() : null)
                    .targetUserId(userId)
                    .action(AuditAction.USER_EMAIL_CHANGE)
                    .entityType("USER")
                    .entityId(userId)
                    .metadataJson(buildEmailChangeMetadataJson(beforeMaskedEmail, afterMaskedEmail))
                    .build();
            auditLogService.record(logEntry);
        } catch (Exception e) {
            log.warn("USER_EMAIL_CHANGE AuditLog 기록 실패(이메일 변경은 성공): userId={}, error={}",
                    userId, e.getMessage());
        }

        try {
            refreshTokenService.revokeAllUserTokens(userId);
        } catch (Exception e) {
            log.warn("이메일 변경 후 refresh token 회수 실패(변경은 성공): userId={}, error={}",
                    userId, e.getMessage());
        }

        log.info("마이페이지 이메일 변경 완료: userId={}, before={}, after={}",
                userId, beforeMaskedEmail, afterMaskedEmail);

        return getMyPageInfo(userId);
    }

    /**
     * AuditLog metadata JSON 본문 생성 — 이메일 변경(Phase B). 정적 키 ({@code before},
     * {@code after}, {@code phase}) 만 포함하므로 외부 JSON 라이브러리 의존 없이 안전하게
     * 직렬화한다.
     */
    private String buildEmailChangeMetadataJson(String beforeMasked, String afterMasked) {
        return "{\"phase\":\"B\",\"before\":"
                + (beforeMasked == null ? "null" : "\"" + escapeJson(beforeMasked) + "\"")
                + ",\"after\":"
                + (afterMasked == null ? "null" : "\"" + escapeJson(afterMasked) + "\"")
                + "}";
    }

    /**
     * 마스킹된 이메일은 ASCII 만 포함하지만, 안전을 위해 {@code "}·{@code \\} 만 최소 이스케이프한다.
     */
    private String escapeJson(String value) {
        if (value == null) {
            return null;
        }
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    /**
     * 저장된 암호문 phone 을 복호화한다. 평문이면 그대로 반환. 실패 시 null.
     */
    private String safeDecryptPhone(User user) {
        if (user == null || user.getPhone() == null || user.getPhone().isBlank()) {
            return null;
        }
        try {
            return encryptionUtil.decrypt(user.getPhone());
        } catch (Exception e) {
            log.debug("기존 휴대전화 복호화 스킵 — 평문 가능성 또는 키 불일치: userId={}", user.getId());
            return user.getPhone();
        }
    }

    /**
     * 휴대전화 번호 끝 4자리만 노출하는 마스킹. AuditLog metadata 및 로그에 안전하게 기록하기 위한 헬퍼.
     *
     * @param raw 원본(정규화 전·후 모두 허용). null/짧으면 {@code null} 반환.
     * @return 마스킹된 문자열 (예: {@code 010-****-5678}) 또는 null
     */
    private String maskPhoneDigits(String raw) {
        if (raw == null) {
            return null;
        }
        String digits = raw.replaceAll("\\D", "");
        if (digits.length() < 8) {
            return null;
        }
        String head = digits.substring(0, Math.min(3, digits.length()));
        String tail = digits.substring(digits.length() - 4);
        return head + "-****-" + tail;
    }

    /**
     * AuditLog metadata JSON 본문 생성. 정적 키 ({@code before}, {@code after}, {@code phase}) 만 포함하므로
     * 외부 JSON 라이브러리 의존 없이 안전하게 직렬화한다.
     */
    private String buildPhoneChangeMetadataJson(String beforeMasked, String afterMasked) {
        return "{\"phase\":\"A\",\"before\":"
                + (beforeMasked == null ? "null" : "\"" + beforeMasked + "\"")
                + ",\"after\":"
                + (afterMasked == null ? "null" : "\"" + afterMasked + "\"")
                + "}";
    }

    /**
     * 한국 주소 문자열을 [시/도, 구/군, 동/읍/면 이하] 3부분으로 단순 분해합니다.
     * 예) "서울특별시 강남구 역삼동" → [서울특별시, 강남구, 역삼동]
     *     "경기도 성남시 분당구 정자동 정자역로 10" → [경기도, 성남시, 분당구 정자동 정자역로 10]
     * 규칙이 불확실한 경우에도 DB 제약을 피하기 위해 최소한의 기본값을 채웁니다.
     */
    private String[] parseKoreanAddress(String fullAddress) {
        if (fullAddress == null) {
            return new String[] {"기타", "기타", "기타"};
        }
        String normalized = fullAddress.replaceAll("\\s+", " ").trim();
        String[] tokens = normalized.split(" ");
        if (tokens.length >= 3) {
            String province = tokens[0];
            String city = tokens[1];
            StringBuilder district = new StringBuilder();
            for (int i = 2; i < tokens.length; i++) {
                if (district.length() > 0) district.append(' ');
                district.append(tokens[i]);
            }
            return new String[] { province, city, district.toString() };
        } else if (tokens.length == 2) {
            return new String[] { tokens[0], tokens[1], "기타" };
        } else if (tokens.length == 1) {
            return new String[] { tokens[0], "기타", "기타" };
        }
        return new String[] {"기타", "기타", "기타"};
    }

    @Override
    public String uploadProfileImage(Long userId, String imageUrl) {
        log.info("🔧 프로필 이미지 업로드: {}", userId);

        // 2026-06-08: base64 dataURI 거부 (회귀 가드). 별도 파일 업로드 API 로 분리.
        ProfileImageUrlGuard.validateInbound(imageUrl);

        User user = requireUserInCurrentTenant(userId);

        user.setProfileImageUrl(imageUrl);
        userRepository.save(user);

        return imageUrl;
    }

    @Override
    public String changePassword(Long userId, String newPassword) {
        log.info("🔧 비밀번호 변경: {}", userId);

        requireUserInCurrentTenant(userId);
        userService.changePassword(userId, newPassword);

        return "비밀번호가 성공적으로 변경되었습니다.";
    }

    @Override
    public String getSocialAccountInfo(Long userId) {
        log.info("🔍 소셜 계정 정보 조회: {}", userId);
        
        requireUserInCurrentTenant(userId);

        // 소셜 계정 정보 반환 (구현 필요)
        return "소셜 계정 정보";
    }

    @Override
    public String linkSocialAccount(Long userId, String socialType, String socialId) {
        log.info("🔧 소셜 계정 연동: {} - {}:{}", userId, socialType, socialId);
        
        // 소셜 계정 연동 로직 구현 필요
        return "소셜 계정이 성공적으로 연동되었습니다.";
    }

    /**
     * 스텁 응답만 반환합니다. 실제 연동 해제 API·테넌트 격리·소셜 행 삭제의 SSOT는
     * {@link com.coresolution.consultation.controller.ClientSocialAccountController} 를 참고하십시오.
     *
     * @deprecated 운영·화면에서는 ClientSocialAccountController 경로를 사용하십시오.
     */
    @Deprecated
    @Override
    public String unlinkSocialAccount(Long userId, String socialType) {
        log.info("🔧 소셜 계정 연동 해제: {} - {}", userId, socialType);
        
        // 소셜 계정 연동 해제 로직 구현 필요
        return "소셜 계정 연동이 해제되었습니다.";
    }

    @Override
    public String deleteAccount(String userId) {
        log.info("🔧 계정 삭제: {}", userId);
        
        String tenantId = TenantContextHolder.getTenantId();
        if (tenantId == null) {
            log.error("❌ tenantId가 설정되지 않았습니다");
            throw new IllegalStateException("tenantId가 설정되지 않았습니다");
        }
        
        User user = userRepository.findByTenantIdAndUserId(tenantId, userId)
                .orElseThrow(() -> new RuntimeException("사용자를 찾을 수 없습니다: " + userId));
        
        user.setIsActive(false);
        userRepository.save(user);
        
        return "계정이 성공적으로 삭제되었습니다.";
    }
}
