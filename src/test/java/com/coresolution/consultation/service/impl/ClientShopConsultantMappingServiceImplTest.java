package com.coresolution.consultation.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import com.coresolution.consultation.constant.ConsultationPackageUsageType;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.constant.consultation.ConsultationServiceUserFacingMessages;
import com.coresolution.consultation.dto.shop.ShopConsultantMappingOption;
import com.coresolution.consultation.entity.ConsultantClientMapping;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.service.UserPersonalDataCacheService;
import com.coresolution.consultation.util.PersonalDataEncryptionUtil;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * {@link ClientShopConsultantMappingServiceImpl} 단위 테스트.
 *
 * @author MindGarden
 * @since 2026-05-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ClientShopConsultantMappingServiceImpl")
class ClientShopConsultantMappingServiceImplTest {

    private static final String TENANT = "tenant-shop-mapping";
    private static final Long CLIENT_ID = 42L;

    @Mock
    private ConsultantClientMappingRepository consultantClientMappingRepository;

    @Mock
    private UserPersonalDataCacheService userPersonalDataCacheService;

    @Mock
    private PersonalDataEncryptionUtil encryptionUtil;

    @InjectMocks
    private ClientShopConsultantMappingServiceImpl service;

    @Test
    @DisplayName("listActiveMappingOptions — ACTIVE 매핑·캐시 표시명·패키지 라벨")
    void listActiveMappingOptions_returnsCachedConsultantNameAndLabel() {
        User consultant = consultantUser(7L, "enc-name");
        ConsultantClientMapping active = mapping(101L, consultant, ConsultantClientMapping.MappingStatus.ACTIVE,
                "10회기 패키지");
        ConsultantClientMapping inactive = mapping(102L, consultantUser(8L, "x"),
                ConsultantClientMapping.MappingStatus.INACTIVE, null);

        when(consultantClientMappingRepository.findByClientIdAndStatusNot(
                eq(TENANT), eq(CLIENT_ID), eq(ConsultantClientMapping.MappingStatus.INACTIVE)))
                .thenReturn(new ArrayList<>(List.of(active, inactive)));
        when(userPersonalDataCacheService.getDecryptedUserData(consultant))
                .thenReturn(Map.of("name", "김상담"));

        List<ShopConsultantMappingOption> options =
                service.listActiveMappingOptions(TENANT, CLIENT_ID);

        assertThat(options).hasSize(1);
        assertThat(options.get(0).getMappingId()).isEqualTo(101L);
        assertThat(options.get(0).getConsultantId()).isEqualTo(7L);
        assertThat(options.get(0).getConsultantDisplayName()).isEqualTo("김상담");
        assertThat(options.get(0).getLabel()).isEqualTo("10회기 패키지");
        assertThat(options.get(0).isPreselected()).isTrue();
        assertThat(options.get(0).getUsageType()).isEqualTo("SESSION_PASS");
        verify(encryptionUtil, never()).safeDecrypt(any());
    }

    @Test
    @DisplayName("listActiveMappings — 월 정액도 상담사 연결 판정에 포함한다")
    void listActiveMappings_includesMonthlySubscription() {
        User consultant = consultantUser(7L, "enc-name");
        ConsultantClientMapping pass = mapping(
                101L, consultant, ConsultantClientMapping.MappingStatus.ACTIVE, "10회기 패키지");
        ConsultantClientMapping monthly = mapping(
                102L, consultant, ConsultantClientMapping.MappingStatus.ACTIVE, "월 정액");
        monthly.setUsageType(ConsultationPackageUsageType.MONTHLY_SUBSCRIPTION);
        when(consultantClientMappingRepository.findByClientIdAndStatusNot(
                eq(TENANT), eq(CLIENT_ID), eq(ConsultantClientMapping.MappingStatus.INACTIVE)))
                .thenReturn(List.of(monthly, pass));

        assertThat(service.listActiveMappingIds(TENANT, CLIENT_ID)).containsExactlyInAnyOrder(101L, 102L);
    }

    @Test
    @DisplayName("listActiveMappingOptions — 캐시 name 없으면 safeDecrypt 폴백")
    void listActiveMappingOptions_fallsBackToSafeDecrypt() {
        User consultant = consultantUser(9L, "cipherblob");
        ConsultantClientMapping active = mapping(201L, consultant, ConsultantClientMapping.MappingStatus.ACTIVE, null);

        when(consultantClientMappingRepository.findByClientIdAndStatusNot(
                eq(TENANT), eq(CLIENT_ID), eq(ConsultantClientMapping.MappingStatus.INACTIVE)))
                .thenReturn(new ArrayList<>(List.of(active)));
        when(userPersonalDataCacheService.getDecryptedUserData(consultant)).thenReturn(Map.of());
        when(encryptionUtil.safeDecrypt("cipherblob")).thenReturn("복호화상담");

        List<ShopConsultantMappingOption> options =
                service.listActiveMappingOptions(TENANT, CLIENT_ID);

        assertThat(options).hasSize(1);
        assertThat(options.get(0).getConsultantDisplayName()).isEqualTo("복호화상담");
        assertThat(options.get(0).getLabel()).isNull();
        verify(encryptionUtil).safeDecrypt("cipherblob");
    }

    @Test
    @DisplayName("listActiveMappingOptions — 상담사 없으면 기본 표시명")
    void listActiveMappingOptions_whenConsultantNull_usesDefaultDisplayName() {
        ConsultantClientMapping active = mapping(301L, null, ConsultantClientMapping.MappingStatus.ACTIVE, null);

        when(consultantClientMappingRepository.findByClientIdAndStatusNot(
                eq(TENANT), eq(CLIENT_ID), eq(ConsultantClientMapping.MappingStatus.INACTIVE)))
                .thenReturn(new ArrayList<>(List.of(active)));

        List<ShopConsultantMappingOption> options =
                service.listActiveMappingOptions(TENANT, CLIENT_ID);

        assertThat(options).hasSize(1);
        assertThat(options.get(0).getConsultantDisplayName())
                .isEqualTo(ConsultationServiceUserFacingMessages.DEFAULT_CONSULTANT_DISPLAY_NAME);
    }

    @Test
    @DisplayName("listActiveMappingOptions — PENDING_PAYMENT 포함, TERMINATED·INACTIVE 제외")
    void listActiveMappingOptions_includesPendingPaymentExcludesTerminated() {
        User consultant = consultantUser(11L, "enc-name");
        ConsultantClientMapping pending = mapping(401L, consultant,
                ConsultantClientMapping.MappingStatus.PENDING_PAYMENT, "결제대기 패키지");
        ConsultantClientMapping confirmed = mapping(402L, consultant,
                ConsultantClientMapping.MappingStatus.PAYMENT_CONFIRMED, null);
        ConsultantClientMapping terminated = mapping(403L, consultant,
                ConsultantClientMapping.MappingStatus.TERMINATED, null);
        ConsultantClientMapping inactive = mapping(404L, consultant,
                ConsultantClientMapping.MappingStatus.INACTIVE, null);

        when(consultantClientMappingRepository.findByClientIdAndStatusNot(
                eq(TENANT), eq(CLIENT_ID), eq(ConsultantClientMapping.MappingStatus.INACTIVE)))
                .thenReturn(new ArrayList<>(List.of(pending, confirmed, terminated, inactive)));
        when(userPersonalDataCacheService.getDecryptedUserData(consultant))
                .thenReturn(Map.of("name", "이상담"));

        List<ShopConsultantMappingOption> options =
                service.listActiveMappingOptions(TENANT, CLIENT_ID);

        assertThat(options).extracting(ShopConsultantMappingOption::getMappingId)
                .containsExactlyInAnyOrder(401L, 402L);
        assertThat(options).extracting(ShopConsultantMappingOption::getConsultantDisplayName)
                .containsOnly("이상담");
    }

    @Test
    @DisplayName("listActiveMappingOptions — SESSIONS_EXHAUSTED+REFUNDED 포함 (환불 후 재결제)")
    void listActiveMappingOptions_includesSessionsExhaustedRefunded() {
        User consultant = consultantUser(13L, "enc-name");
        ConsultantClientMapping exhausted = mapping(601L, consultant,
                ConsultantClientMapping.MappingStatus.SESSIONS_EXHAUSTED, "소진 패키지");
        exhausted.setPaymentStatus(ConsultantClientMapping.PaymentStatus.REFUNDED);

        when(consultantClientMappingRepository.findByClientIdAndStatusNot(
                eq(TENANT), eq(CLIENT_ID), eq(ConsultantClientMapping.MappingStatus.INACTIVE)))
                .thenReturn(new ArrayList<>(List.of(exhausted)));
        when(userPersonalDataCacheService.getDecryptedUserData(consultant))
                .thenReturn(Map.of("name", "박상담"));

        List<ShopConsultantMappingOption> options =
                service.listActiveMappingOptions(TENANT, CLIENT_ID);

        assertThat(options).hasSize(1);
        assertThat(options.get(0).getMappingId()).isEqualTo(601L);
        assertThat(options.get(0).getConsultantDisplayName()).isEqualTo("박상담");
    }

    @Test
    @DisplayName("listActiveMappingOptions — ACTIVE+REFUNDED 포함")
    void listActiveMappingOptions_includesActiveRefunded() {
        User consultant = consultantUser(14L, "enc-name");
        ConsultantClientMapping activeRefunded = mapping(701L, consultant,
                ConsultantClientMapping.MappingStatus.ACTIVE, "부분환불 패키지");
        activeRefunded.setPaymentStatus(ConsultantClientMapping.PaymentStatus.REFUNDED);

        when(consultantClientMappingRepository.findByClientIdAndStatusNot(
                eq(TENANT), eq(CLIENT_ID), eq(ConsultantClientMapping.MappingStatus.INACTIVE)))
                .thenReturn(new ArrayList<>(List.of(activeRefunded)));
        when(userPersonalDataCacheService.getDecryptedUserData(consultant))
                .thenReturn(Map.of("name", "최상담"));

        List<ShopConsultantMappingOption> options =
                service.listActiveMappingOptions(TENANT, CLIENT_ID);

        assertThat(options).extracting(ShopConsultantMappingOption::getMappingId)
                .containsExactly(701L);
    }

    @Test
    @DisplayName("listActiveMappingOptions — TERMINATED·CANCELLED 제외")
    void listActiveMappingOptions_excludesTerminatedAndCancelled() {
        User consultant = consultantUser(15L, "enc-name");
        ConsultantClientMapping terminated = mapping(801L, consultant,
                ConsultantClientMapping.MappingStatus.TERMINATED, null);
        ConsultantClientMapping cancelled = mapping(802L, consultant,
                ConsultantClientMapping.MappingStatus.CANCELLED, null);
        terminated.setPaymentStatus(ConsultantClientMapping.PaymentStatus.REFUNDED);
        cancelled.setPaymentStatus(ConsultantClientMapping.PaymentStatus.REFUNDED);

        when(consultantClientMappingRepository.findByClientIdAndStatusNot(
                eq(TENANT), eq(CLIENT_ID), eq(ConsultantClientMapping.MappingStatus.INACTIVE)))
                .thenReturn(new ArrayList<>(List.of(terminated, cancelled)));

        assertThat(service.listActiveMappingOptions(TENANT, CLIENT_ID)).isEmpty();
    }

    @Test
    @DisplayName("listActiveMappingOptions — ACTIVE+SESSIONS_EXHAUSTED 시 ACTIVE만 preselected")
    void listActiveMappingOptions_activePlusSessionsExhausted_onlyActivePreselected() {
        User consultant = consultantUser(16L, "enc-name");
        ConsultantClientMapping active = mapping(901L, consultant,
                ConsultantClientMapping.MappingStatus.ACTIVE, "현재 패키지");
        ConsultantClientMapping exhausted = mapping(902L, consultant,
                ConsultantClientMapping.MappingStatus.SESSIONS_EXHAUSTED, "소진 패키지");

        when(consultantClientMappingRepository.findByClientIdAndStatusNot(
                eq(TENANT), eq(CLIENT_ID), eq(ConsultantClientMapping.MappingStatus.INACTIVE)))
                .thenReturn(new ArrayList<>(List.of(active, exhausted)));
        when(userPersonalDataCacheService.getDecryptedUserData(consultant))
                .thenReturn(Map.of("name", "김상담"));

        List<ShopConsultantMappingOption> options =
                service.listActiveMappingOptions(TENANT, CLIENT_ID);

        assertThat(options).hasSize(2);
        assertThat(options).filteredOn(ShopConsultantMappingOption::isPreselected)
                .extracting(ShopConsultantMappingOption::getMappingId)
                .containsExactly(901L);
        assertThat(options).filteredOn(o -> !o.isPreselected())
                .extracting(ShopConsultantMappingOption::getMappingId)
                .containsExactly(902L);
    }

    @Test
    @DisplayName("listActiveMappingOptions — 동일 상담사 ACTIVE 2건이면 대표 1건만 preselected")
    void listActiveMappingOptions_twoActive_sameConsultant_onePreselected() {
        User consultant = consultantUser(17L, "enc-name");
        ConsultantClientMapping active1 = mapping(911L, consultant,
                ConsultantClientMapping.MappingStatus.ACTIVE, "패키지A");
        ConsultantClientMapping active2 = mapping(912L, consultant,
                ConsultantClientMapping.MappingStatus.ACTIVE, "패키지B");
        active2.setStartDate(LocalDateTime.of(2026, 6, 1, 10, 0));

        when(consultantClientMappingRepository.findByClientIdAndStatusNot(
                eq(TENANT), eq(CLIENT_ID), eq(ConsultantClientMapping.MappingStatus.INACTIVE)))
                .thenReturn(new ArrayList<>(List.of(active1, active2)));
        when(userPersonalDataCacheService.getDecryptedUserData(consultant))
                .thenReturn(Map.of("name", "김상담"));

        List<ShopConsultantMappingOption> options =
                service.listActiveMappingOptions(TENANT, CLIENT_ID);

        assertThat(options).hasSize(2);
        assertThat(options).filteredOn(ShopConsultantMappingOption::isPreselected)
                .extracting(ShopConsultantMappingOption::getMappingId)
                .containsExactly(912L);
        assertThat(options).extracting(ShopConsultantMappingOption::getConsultantId)
                .containsOnly(17L);
    }

    @Test
    @DisplayName("listActiveMappingOptions — 서로 다른 상담사 ACTIVE 2건이면 preselected 없음")
    void listActiveMappingOptions_twoActive_differentConsultants_noPreselected() {
        User consultantA = consultantUser(18L, "enc-a");
        User consultantB = consultantUser(19L, "enc-b");
        ConsultantClientMapping activeA = mapping(921L, consultantA,
                ConsultantClientMapping.MappingStatus.ACTIVE, "패키지A");
        ConsultantClientMapping activeB = mapping(922L, consultantB,
                ConsultantClientMapping.MappingStatus.ACTIVE, "패키지B");

        when(consultantClientMappingRepository.findByClientIdAndStatusNot(
                eq(TENANT), eq(CLIENT_ID), eq(ConsultantClientMapping.MappingStatus.INACTIVE)))
                .thenReturn(new ArrayList<>(List.of(activeA, activeB)));
        when(userPersonalDataCacheService.getDecryptedUserData(consultantA))
                .thenReturn(Map.of("name", "김상담"));
        when(userPersonalDataCacheService.getDecryptedUserData(consultantB))
                .thenReturn(Map.of("name", "이상담"));

        List<ShopConsultantMappingOption> options =
                service.listActiveMappingOptions(TENANT, CLIENT_ID);

        assertThat(options).hasSize(2);
        assertThat(options).allMatch(o -> !o.isPreselected());
    }

    @Test
    @DisplayName("listActiveMappingIds — 배정 매핑 없으면 빈 목록(NO_MAPPING 회귀)")
    void listActiveMappingIds_whenNoAssigned_returnsEmpty() {
        ConsultantClientMapping terminated = mapping(501L, consultantUser(12L, "x"),
                ConsultantClientMapping.MappingStatus.TERMINATED, null);

        when(consultantClientMappingRepository.findByClientIdAndStatusNot(
                eq(TENANT), eq(CLIENT_ID), eq(ConsultantClientMapping.MappingStatus.INACTIVE)))
                .thenReturn(new ArrayList<>(List.of(terminated)));

        assertThat(service.listActiveMappingIds(TENANT, CLIENT_ID)).isEmpty();
    }

    private static User consultantUser(long id, String encryptedName) {
        User user = User.builder()
                .userId("consultant-" + id)
                .email("c" + id + "@example.com")
                .password("p")
                .name(encryptedName)
                .role(UserRole.CONSULTANT)
                .isActive(true)
                .isPasswordChanged(true)
                .build();
        user.setId(id);
        return user;
    }

    private static ConsultantClientMapping mapping(
            long id,
            User consultant,
            ConsultantClientMapping.MappingStatus status,
            String packageName) {
        ConsultantClientMapping mapping = ConsultantClientMapping.builder()
                .consultant(consultant)
                .status(status)
                .packageName(packageName)
                .startDate(LocalDateTime.of(2026, 5, 1, 10, 0))
                .build();
        mapping.setId(id);
        return mapping;
    }
}
