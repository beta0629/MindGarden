package com.coresolution.consultation.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.constant.ShopCatalogCategory;
import com.coresolution.consultation.constant.ShopCatalogSkuConstants;
import com.coresolution.consultation.constant.ShopSessionCountConstants;
import com.coresolution.consultation.entity.CommonCode;
import com.coresolution.consultation.repository.CommonCodeRepository;
import com.coresolution.consultation.dto.shop.ShopCatalogPackageIdentity;
import com.coresolution.consultation.dto.shop.admin.ShopCatalogPackageContentRequest;
import com.coresolution.consultation.dto.shop.admin.ShopCatalogPackageFeeItem;
import com.coresolution.consultation.dto.shop.admin.ShopCatalogSkuAdminDetail;
import com.coresolution.consultation.dto.shop.admin.ShopCatalogSkuUpsertRequest;
import com.coresolution.consultation.service.ShopCatalogPackageOfferResolver;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.ShopCatalogSku;
import com.coresolution.consultation.entity.ShopCatalogSkuPriceHistory;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.repository.UserRepository;
import com.coresolution.consultation.exception.EntityNotFoundException;
import com.coresolution.consultation.repository.ShopCatalogSkuPriceHistoryRepository;
import com.coresolution.consultation.repository.ShopCatalogSkuRepository;
import com.coresolution.consultation.service.ShopCatalogSkuCodeGenerator;
import com.coresolution.consultation.service.ShopCatalogSkuThumbnailService;
import com.coresolution.consultation.dto.shop.admin.ShopCatalogSkuAdminItem;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * {@link AdminShopCatalogSkuServiceImpl} 단위 테스트.
 *
 * @author MindGarden
 * @since 2026-05-19
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AdminShopCatalogSkuServiceImpl")
class AdminShopCatalogSkuServiceImplTest {

    private static final String TENANT = "tenant-admin-shop";
    private static final String THUMB = "/api/v1/files/shop-catalog-thumbnails/test.png";
    private static final String FIELD_CODE = "GENERAL";
    private static final Long CONSULTANT_ID = 42L;

    @Mock
    private ShopCatalogSkuRepository shopCatalogSkuRepository;

    @Mock
    private CommonCodeRepository commonCodeRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private ShopCatalogSkuPriceHistoryRepository shopCatalogSkuPriceHistoryRepository;

    @Mock
    private ShopCatalogSkuCodeGenerator shopCatalogSkuCodeGenerator;

    @Mock
    private ShopCatalogSkuThumbnailService shopCatalogSkuThumbnailService;

    @Mock
    private ShopCatalogPackageOfferResolver shopCatalogPackageOfferResolver;

    @InjectMocks
    private AdminShopCatalogSkuServiceImpl adminShopCatalogSkuService;

    @BeforeEach
    void stubSpecialtyCode() {
        CommonCode code = new CommonCode();
        code.setCodeValue(FIELD_CODE);
        code.setCodeGroup(ShopCatalogSkuConstants.FIELD_CODE_GROUP_CONSULTATION);
        code.setIsActive(true);
        code.setIsDeleted(false);
        lenient().when(commonCodeRepository.findByTenantIdAndCodeGroupAndCodeValue(
                TENANT, ShopCatalogSkuConstants.FIELD_CODE_GROUP_CONSULTATION, FIELD_CODE))
                .thenReturn(Optional.of(code));
        User consultant = new User();
        consultant.setId(CONSULTANT_ID);
        consultant.setTenantId(TENANT);
        consultant.setRole(UserRole.CONSULTANT);
        consultant.setIsActive(true);
        consultant.setIsDeleted(false);
        lenient().when(userRepository.findByTenantIdAndId(TENANT, CONSULTANT_ID))
                .thenReturn(Optional.of(consultant));
    }

    private static ShopCatalogSkuUpsertRequest upsert(
            String skuCode,
            long unitPriceMinor) {
        return upsert(skuCode, unitPriceMinor, 10);
    }

    private static ShopCatalogSkuUpsertRequest upsert(
            String skuCode,
            long unitPriceMinor,
            Integer sessionCount) {
        return new ShopCatalogSkuUpsertRequest(
                skuCode,
                "패키지",
                null,
                unitPriceMinor,
                "KRW",
                ShopCatalogCategory.CONSULTATION,
                THUMB,
                true,
                true,
                0,
                sessionCount,
                FIELD_CODE,
                CONSULTANT_ID,
                false,
                null);
    }

    private static ShopCatalogSku existingSku(Long id) {
        ShopCatalogSku row = new ShopCatalogSku();
        row.setId(id);
        row.setTenantId(TENANT);
        row.setSkuCode("PKG-01");
        row.setTitle("패키지");
        row.setUnitPriceMinor(10000L);
        row.setCurrency("KRW");
        row.setCatalogVisible(true);
        row.setActive(true);
        row.setSortOrder(0);
        row.setThumbnailUrl(THUMB);
        row.setSessionCount(ShopSessionCountConstants.MIN_SESSION_COUNT);
        return row;
    }

    @Test
    @DisplayName("patchCatalogVisible — 존재하지 않으면 EntityNotFoundException")
    void patchCatalogVisible_whenMissing_throwsNotFound() {
        when(shopCatalogSkuRepository.findByIdAndTenantIdAndIsDeletedFalse(eq(9L), eq(TENANT)))
                .thenReturn(Optional.empty());

        assertThrows(EntityNotFoundException.class,
                () -> adminShopCatalogSkuService.patchCatalogVisible(TENANT, 9L, true));
    }

    @Test
    @DisplayName("create — skuCode 중복이면 IllegalArgumentException")
    void create_whenDuplicateSkuCode_throws() {
        when(shopCatalogSkuRepository.existsByTenantIdAndSkuCodeAndIsDeletedFalse(TENANT, "PKG-01"))
                .thenReturn(true);

        ShopCatalogSkuUpsertRequest request = upsert("PKG-01", 10000L);

        assertThrows(IllegalArgumentException.class,
                () -> adminShopCatalogSkuService.create(TENANT, request));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = {0, -1})
    @DisplayName("create — sessionCount null/0/음수이면 IllegalArgumentException·저장 안 함")
    void create_whenSessionCountInvalid_throwsAndNeverSaves(Integer sessionCount) {
        when(shopCatalogSkuRepository.existsByTenantIdAndSkuCodeAndIsDeletedFalse(TENANT, "PKG-SC"))
                .thenReturn(false);

        ShopCatalogSkuUpsertRequest request = upsert("PKG-SC", 10000L, sessionCount);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> adminShopCatalogSkuService.create(TENANT, request));
        assertEquals(ShopSessionCountConstants.MSG_SESSION_COUNT_REQUIRED, ex.getMessage());
        verify(shopCatalogSkuRepository, never()).save(any());
        verify(shopCatalogSkuPriceHistoryRepository, never()).save(any());
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = {0, -1})
    @DisplayName("update — sessionCount null/0/음수이면 IllegalArgumentException·저장 안 함")
    void update_whenSessionCountInvalid_throwsAndNeverSaves(Integer sessionCount) {
        when(shopCatalogSkuRepository.findByIdAndTenantIdAndIsDeletedFalse(7L, TENANT))
                .thenReturn(Optional.of(existingSku(7L)));

        ShopCatalogSkuUpsertRequest request = upsert("PKG-01", 10000L, sessionCount);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> adminShopCatalogSkuService.update(TENANT, 7L, request));
        assertEquals(ShopSessionCountConstants.MSG_SESSION_COUNT_REQUIRED, ex.getMessage());
        verify(shopCatalogSkuRepository, never()).save(any());
        verify(shopCatalogSkuPriceHistoryRepository, never()).save(any());
    }

    @Test
    @DisplayName("create — skuCode 생략 시 서버 자동 발급")
    void create_whenSkuCodeAbsent_generatesCode() {
        when(shopCatalogSkuCodeGenerator.generateNextCode(TENANT)).thenReturn("SHOP-20260523-001");
        when(shopCatalogSkuRepository.existsByTenantIdAndSkuCodeAndIsDeletedFalse(TENANT, "SHOP-20260523-001"))
                .thenReturn(false);
        when(shopCatalogSkuRepository.save(any(ShopCatalogSku.class))).thenAnswer(inv -> {
            ShopCatalogSku row = inv.getArgument(0);
            row.setId(11L);
            return row;
        });
        when(shopCatalogSkuPriceHistoryRepository.save(any(ShopCatalogSkuPriceHistory.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        ShopCatalogSkuUpsertRequest request = upsert(null, 10000L);
        ShopCatalogSkuAdminDetail detail = adminShopCatalogSkuService.create(TENANT, request);

        assertEquals("SHOP-20260523-001", detail.skuCode());
        ArgumentCaptor<ShopCatalogSku> captor = ArgumentCaptor.forClass(ShopCatalogSku.class);
        verify(shopCatalogSkuRepository).save(captor.capture());
        assertEquals("SHOP-20260523-001", captor.getValue().getSkuCode());
        assertEquals(THUMB, captor.getValue().getThumbnailUrl());
        assertEquals(10, captor.getValue().getSessionCount());
        assertEquals(10, detail.sessionCount());
    }

    @Test
    @DisplayName("create — thumbnailUrl 없어도 저장 성공(이후 multipart 업로드)")
    void create_whenThumbnailMissing_succeeds() {
        when(shopCatalogSkuRepository.existsByTenantIdAndSkuCodeAndIsDeletedFalse(TENANT, "PKG-99"))
                .thenReturn(false);
        when(shopCatalogSkuRepository.save(any(ShopCatalogSku.class))).thenAnswer(inv -> {
            ShopCatalogSku row = inv.getArgument(0);
            row.setId(12L);
            return row;
        });
        when(shopCatalogSkuPriceHistoryRepository.save(any(ShopCatalogSkuPriceHistory.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        ShopCatalogSkuUpsertRequest request = new ShopCatalogSkuUpsertRequest(
                "PKG-99", "패키지", null, 10000L, "KRW", ShopCatalogCategory.CONSULTATION,
                null, false, true, 0, 5, FIELD_CODE, CONSULTANT_ID,
                false, null);

        ShopCatalogSkuAdminDetail detail = adminShopCatalogSkuService.create(TENANT, request);

        assertEquals("PKG-99", detail.skuCode());
        ArgumentCaptor<ShopCatalogSku> captor = ArgumentCaptor.forClass(ShopCatalogSku.class);
        verify(shopCatalogSkuRepository).save(captor.capture());
        assertNull(captor.getValue().getThumbnailUrl());
    }

    @Test
    @DisplayName("update — unit_price_minor 변경 시 이력 1건 저장")
    void update_whenUnitPriceChanges_recordsPriceHistory() {
        ShopCatalogSku row = new ShopCatalogSku();
        row.setId(7L);
        row.setTenantId(TENANT);
        row.setSkuCode("PKG-01");
        row.setTitle("패키지");
        row.setUnitPriceMinor(10000L);
        row.setCurrency("KRW");
        row.setCatalogVisible(true);
        row.setActive(true);
        row.setSortOrder(0);
        row.setThumbnailUrl(THUMB);

        when(shopCatalogSkuRepository.findByIdAndTenantIdAndIsDeletedFalse(7L, TENANT))
                .thenReturn(Optional.of(row));
        when(shopCatalogSkuRepository.save(any(ShopCatalogSku.class))).thenAnswer(inv -> inv.getArgument(0));
        when(shopCatalogSkuPriceHistoryRepository.save(any(ShopCatalogSkuPriceHistory.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        ShopCatalogSkuUpsertRequest request = upsert("OTHER-CODE", 12000L);

        adminShopCatalogSkuService.update(TENANT, 7L, request);

        ArgumentCaptor<ShopCatalogSkuPriceHistory> captor = ArgumentCaptor.forClass(ShopCatalogSkuPriceHistory.class);
        verify(shopCatalogSkuPriceHistoryRepository).save(captor.capture());
        assertEquals(7L, captor.getValue().getSkuId());
        assertEquals("PKG-01", captor.getValue().getSkuCode());
        assertEquals(12000L, captor.getValue().getUnitPriceMinor());
        assertEquals("PKG-01", row.getSkuCode());
    }

    @Test
    @DisplayName("update — unit_price_minor 동일하면 이력 skip")
    void update_whenUnitPriceUnchanged_skipsPriceHistory() {
        ShopCatalogSku row = new ShopCatalogSku();
        row.setId(8L);
        row.setTenantId(TENANT);
        row.setSkuCode("PKG-02");
        row.setTitle("패키지2");
        row.setUnitPriceMinor(5000L);
        row.setCurrency("KRW");
        row.setCatalogVisible(true);
        row.setActive(true);
        row.setSortOrder(0);
        row.setThumbnailUrl(THUMB);

        when(shopCatalogSkuRepository.findByIdAndTenantIdAndIsDeletedFalse(8L, TENANT))
                .thenReturn(Optional.of(row));
        when(shopCatalogSkuRepository.save(any(ShopCatalogSku.class))).thenAnswer(inv -> inv.getArgument(0));

        ShopCatalogSkuUpsertRequest request = upsert("PKG-02", 5000L);

        adminShopCatalogSkuService.update(TENANT, 8L, request);

        verify(shopCatalogSkuPriceHistoryRepository, never()).save(any());
    }

    @Test
    @DisplayName("patchCatalogVisible — 노출 true인데 thumbnail 없으면 IllegalArgumentException")
    void patchCatalogVisible_whenVisibleWithoutThumbnail_throws() {
        ShopCatalogSku row = new ShopCatalogSku();
        row.setId(5L);
        row.setTenantId(TENANT);
        row.setCatalogVisible(false);
        when(shopCatalogSkuRepository.findByIdAndTenantIdAndIsDeletedFalse(5L, TENANT))
                .thenReturn(Optional.of(row));

        assertThrows(IllegalArgumentException.class,
                () -> adminShopCatalogSkuService.patchCatalogVisible(TENANT, 5L, true));
        verify(shopCatalogSkuRepository, never()).save(any());
    }

    @Test
    @DisplayName("patchCatalogVisible — catalogVisible 반영")
    void patchCatalogVisible_updatesFlag() {
        ShopCatalogSku row = new ShopCatalogSku();
        row.setId(3L);
        row.setTenantId(TENANT);
        row.setCatalogVisible(false);
        row.setThumbnailUrl(THUMB);
        when(shopCatalogSkuRepository.findByIdAndTenantIdAndIsDeletedFalse(3L, TENANT))
                .thenReturn(Optional.of(row));
        when(shopCatalogSkuRepository.save(any(ShopCatalogSku.class))).thenAnswer(inv -> inv.getArgument(0));

        adminShopCatalogSkuService.patchCatalogVisible(TENANT, 3L, true);

        ArgumentCaptor<ShopCatalogSku> captor = ArgumentCaptor.forClass(ShopCatalogSku.class);
        verify(shopCatalogSkuRepository).save(captor.capture());
        assertEquals(true, captor.getValue().getCatalogVisible());
    }

    @Test
    @DisplayName("uploadThumbnail — 저장 URL 반영")
    void uploadThumbnail_setsThumbnailUrl() {
        ShopCatalogSku row = new ShopCatalogSku();
        row.setId(4L);
        row.setTenantId(TENANT);
        row.setSkuCode("PKG-04");
        row.setTitle("상품");
        row.setUnitPriceMinor(1000L);
        row.setCurrency("KRW");
        row.setCatalogVisible(true);
        row.setActive(true);
        row.setSortOrder(0);

        when(shopCatalogSkuRepository.findByIdAndTenantIdAndIsDeletedFalse(4L, TENANT))
                .thenReturn(Optional.of(row));
        when(shopCatalogSkuThumbnailService.storeThumbnail(eq(TENANT), eq(4L), any()))
                .thenReturn(THUMB);
        when(shopCatalogSkuRepository.save(any(ShopCatalogSku.class))).thenAnswer(inv -> inv.getArgument(0));

        ShopCatalogSkuAdminDetail detail = adminShopCatalogSkuService.uploadThumbnail(TENANT, 4L, null);

        assertEquals(THUMB, detail.thumbnailUrl());
        assertEquals(THUMB, row.getThumbnailUrl());
    }

    @Test
    @DisplayName("updatePackageContent — 이름·단가·회기는 요금 행에서 복사하고 설명만 저장")
    void updatePackageContent_copiesIdentityFromFeeAndKeepsDescription() {
        when(shopCatalogPackageOfferResolver.requireIdentity(TENANT, "PACKAGE_001"))
                .thenReturn(new ShopCatalogPackageIdentity(
                        "PACKAGE_001", "10회기", 150000L, 10, true, true, null));
        when(shopCatalogSkuRepository
                .findByTenantIdAndSourcePackageCodeAndIsDeletedFalseOrderByIdAsc(TENANT, "PACKAGE_001"))
                .thenReturn(List.of());
        when(shopCatalogSkuCodeGenerator.generateNextCode(TENANT)).thenReturn("SHOP-FEE-1");
        when(shopCatalogSkuRepository.save(any(ShopCatalogSku.class))).thenAnswer(inv -> {
            ShopCatalogSku saved = inv.getArgument(0);
            saved.setId(8L);
            return saved;
        });

        ShopCatalogPackageFeeItem item = adminShopCatalogSkuService.updatePackageContent(
                TENANT,
                "PACKAGE_001",
                new ShopCatalogPackageContentRequest(
                        "상담 안내", false, 2, ShopCatalogCategory.CONSULTATION, FIELD_CODE, CONSULTANT_ID, 3,
                        false, null));

        ArgumentCaptor<ShopCatalogSku> captor = ArgumentCaptor.forClass(ShopCatalogSku.class);
        verify(shopCatalogSkuRepository).save(captor.capture());
        ShopCatalogSku saved = captor.getValue();
        assertEquals("PACKAGE_001", saved.getSourcePackageCode());
        assertEquals(3, saved.getValidityMonths());
        assertEquals(3, item.validityMonths());
        assertEquals("10회기", saved.getTitle());
        assertEquals(150000L, saved.getUnitPriceMinor());
        assertEquals(10, saved.getSessionCount());
        assertEquals("상담 안내", saved.getDescriptionText());
        assertEquals(false, saved.getCatalogVisible());
        assertEquals("10회기", item.packageName());
        assertEquals(150000L, item.unitPriceMinor());
    }

    @Test
    @DisplayName("updatePackageContent — 이미지 없이 노출하면 저장하지 않는다")
    void updatePackageContent_visibleWithoutThumbnail_throws() {
        when(shopCatalogPackageOfferResolver.requireIdentity(TENANT, "PACKAGE_001"))
                .thenReturn(new ShopCatalogPackageIdentity(
                        "PACKAGE_001", "10회기", 150000L, 10, true, true, null));
        when(shopCatalogSkuRepository
                .findByTenantIdAndSourcePackageCodeAndIsDeletedFalseOrderByIdAsc(TENANT, "PACKAGE_001"))
                .thenReturn(List.of());
        when(shopCatalogSkuCodeGenerator.generateNextCode(TENANT)).thenReturn("SHOP-FEE-1");

        assertThrows(IllegalArgumentException.class, () -> adminShopCatalogSkuService.updatePackageContent(
                TENANT,
                "PACKAGE_001",
                new ShopCatalogPackageContentRequest(
                        "상담 안내", true, 0, ShopCatalogCategory.CONSULTATION, FIELD_CODE, CONSULTANT_ID, null,
                        false, null)));
        verify(shopCatalogSkuRepository, never()).save(any());
    }

    @Test
    @DisplayName("updatePackageContent — CONSULTATION 은 상담사 id 가 없으면 저장하지 않는다")
    void updatePackageContent_consultationWithoutConsultant_throws() {
        when(shopCatalogPackageOfferResolver.requireIdentity(TENANT, "PACKAGE_001"))
                .thenReturn(new ShopCatalogPackageIdentity(
                        "PACKAGE_001", "10회기", 150000L, 10, true, true, null));
        when(shopCatalogSkuRepository
                .findByTenantIdAndSourcePackageCodeAndIsDeletedFalseOrderByIdAsc(TENANT, "PACKAGE_001"))
                .thenReturn(List.of());
        when(shopCatalogSkuCodeGenerator.generateNextCode(TENANT)).thenReturn("SHOP-FEE-1");

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> adminShopCatalogSkuService.updatePackageContent(
                        TENANT,
                        "PACKAGE_001",
                        new ShopCatalogPackageContentRequest(
                                "상담 안내", false, 0, ShopCatalogCategory.CONSULTATION, FIELD_CODE, null, null,
                                false, null)));
        assertEquals(ShopCatalogSkuConstants.CONSULTANT_REQUIRED_MESSAGE, ex.getMessage());
        verify(shopCatalogSkuRepository, never()).save(any());
    }

    @Test
    @DisplayName("updatePackageContent — CONSULTATION 은 테넌트 상담사 id 를 저장한다")
    void updatePackageContent_consultation_savesConsultantId() {
        when(shopCatalogPackageOfferResolver.requireIdentity(TENANT, "PACKAGE_001"))
                .thenReturn(new ShopCatalogPackageIdentity(
                        "PACKAGE_001", "10회기", 150000L, 10, true, true, null));
        when(shopCatalogSkuRepository
                .findByTenantIdAndSourcePackageCodeAndIsDeletedFalseOrderByIdAsc(TENANT, "PACKAGE_001"))
                .thenReturn(List.of());
        when(shopCatalogSkuCodeGenerator.generateNextCode(TENANT)).thenReturn("SHOP-FEE-1");
        when(shopCatalogSkuRepository.save(any(ShopCatalogSku.class))).thenAnswer(inv -> inv.getArgument(0));

        ShopCatalogPackageFeeItem item = adminShopCatalogSkuService.updatePackageContent(
                TENANT,
                "PACKAGE_001",
                new ShopCatalogPackageContentRequest(
                        "상담 안내", false, 0, ShopCatalogCategory.CONSULTATION, FIELD_CODE, CONSULTANT_ID, null,
                        false, null));

        ArgumentCaptor<ShopCatalogSku> captor = ArgumentCaptor.forClass(ShopCatalogSku.class);
        verify(shopCatalogSkuRepository).save(captor.capture());
        assertEquals(CONSULTANT_ID, captor.getValue().getConsultantId());
        assertEquals(CONSULTANT_ID, item.consultantId());
    }

    @Test
    @DisplayName("updatePackageContent — ASSESSMENT 는 상담사를 저장하지 않는다")
    void updatePackageContent_assessment_clearsConsultant() {
        CommonCode exam = new CommonCode();
        exam.setCodeValue("MMPI");
        exam.setCodeGroup(ShopCatalogSkuConstants.FIELD_CODE_GROUP_ASSESSMENT);
        exam.setIsActive(true);
        exam.setIsDeleted(false);
        when(commonCodeRepository.findByTenantIdAndCodeGroupAndCodeValue(
                TENANT, ShopCatalogSkuConstants.FIELD_CODE_GROUP_ASSESSMENT, "MMPI"))
                .thenReturn(Optional.of(exam));
        when(shopCatalogPackageOfferResolver.requireIdentity(TENANT, "PACKAGE_EXAM"))
                .thenReturn(new ShopCatalogPackageIdentity(
                        "PACKAGE_EXAM", "검사", 20000L, 1, true, true, null));
        when(shopCatalogSkuRepository
                .findByTenantIdAndSourcePackageCodeAndIsDeletedFalseOrderByIdAsc(TENANT, "PACKAGE_EXAM"))
                .thenReturn(List.of());
        when(shopCatalogSkuCodeGenerator.generateNextCode(TENANT)).thenReturn("SHOP-FEE-EXAM");
        when(shopCatalogSkuRepository.save(any(ShopCatalogSku.class))).thenAnswer(inv -> inv.getArgument(0));

        ShopCatalogPackageFeeItem item = adminShopCatalogSkuService.updatePackageContent(
                TENANT,
                "PACKAGE_EXAM",
                new ShopCatalogPackageContentRequest(
                        "검사 안내", false, 0, ShopCatalogCategory.ASSESSMENT, "MMPI", CONSULTANT_ID, null,
                        false, null));

        ArgumentCaptor<ShopCatalogSku> captor = ArgumentCaptor.forClass(ShopCatalogSku.class);
        verify(shopCatalogSkuRepository).save(captor.capture());
        assertNull(captor.getValue().getConsultantId());
        assertNull(item.consultantId());
        verify(userRepository, never()).findByTenantIdAndId(any(), any());
    }

    @Test
    @DisplayName("patchPackageCatalogVisible — 기존 ASSESSMENT SKU 는 노출 토글 후에도 ASSESSMENT 유지")
    void patchPackageCatalogVisible_keepsExistingAssessment() {
        ShopCatalogSku existing = new ShopCatalogSku();
        existing.setId(21L);
        existing.setTenantId(TENANT);
        existing.setSkuCode("SHOP-ASSESS-1");
        existing.setSourcePackageCode("PACKAGE_EXAM");
        existing.setTitle("검사");
        existing.setUnitPriceMinor(20000L);
        existing.setSessionCount(1);
        existing.setCatalogCategory(ShopCatalogCategory.ASSESSMENT);
        existing.setCatalogVisible(false);
        existing.setThumbnailUrl(THUMB);
        existing.setActive(true);
        when(shopCatalogPackageOfferResolver.requireIdentity(TENANT, "PACKAGE_EXAM"))
                .thenReturn(new ShopCatalogPackageIdentity(
                        "PACKAGE_EXAM", "검사", 20000L, 1, true, true, null));
        when(shopCatalogSkuRepository
                .findByTenantIdAndSourcePackageCodeAndIsDeletedFalseOrderByIdAsc(TENANT, "PACKAGE_EXAM"))
                .thenReturn(List.of(existing));
        when(shopCatalogSkuRepository.save(any(ShopCatalogSku.class))).thenAnswer(inv -> inv.getArgument(0));

        adminShopCatalogSkuService.patchPackageCatalogVisible(TENANT, "PACKAGE_EXAM", true);

        ArgumentCaptor<ShopCatalogSku> captor = ArgumentCaptor.forClass(ShopCatalogSku.class);
        verify(shopCatalogSkuRepository).save(captor.capture());
        assertEquals(ShopCatalogCategory.ASSESSMENT, captor.getValue().getCatalogCategory());
        assertEquals(true, captor.getValue().getCatalogVisible());
    }

    @Test
    @DisplayName("updatePackageContent — identity.catalogCategory=ASSESSMENT 이면 SKU 가 ASSESSMENT")
    void updatePackageContent_identityAssessment_setsAssessment() {
        CommonCode exam = new CommonCode();
        exam.setCodeValue("MMPI");
        exam.setCodeGroup(ShopCatalogSkuConstants.FIELD_CODE_GROUP_ASSESSMENT);
        exam.setIsActive(true);
        exam.setIsDeleted(false);
        when(commonCodeRepository.findByTenantIdAndCodeGroupAndCodeValue(
                TENANT, ShopCatalogSkuConstants.FIELD_CODE_GROUP_ASSESSMENT, "MMPI"))
                .thenReturn(Optional.of(exam));
        when(shopCatalogPackageOfferResolver.requireIdentity(TENANT, "PACKAGE_EXAM"))
                .thenReturn(new ShopCatalogPackageIdentity(
                        "PACKAGE_EXAM", "검사", 20000L, 1, true, true, ShopCatalogCategory.ASSESSMENT));
        when(shopCatalogSkuRepository
                .findByTenantIdAndSourcePackageCodeAndIsDeletedFalseOrderByIdAsc(TENANT, "PACKAGE_EXAM"))
                .thenReturn(List.of());
        when(shopCatalogSkuCodeGenerator.generateNextCode(TENANT)).thenReturn("SHOP-FEE-EXAM");
        when(shopCatalogSkuRepository.save(any(ShopCatalogSku.class))).thenAnswer(inv -> inv.getArgument(0));

        adminShopCatalogSkuService.updatePackageContent(
                TENANT,
                "PACKAGE_EXAM",
                new ShopCatalogPackageContentRequest(
                        "검사 안내", false, 0, null, "MMPI", null, null, false, null));

        ArgumentCaptor<ShopCatalogSku> captor = ArgumentCaptor.forClass(ShopCatalogSku.class);
        verify(shopCatalogSkuRepository).save(captor.capture());
        assertEquals(ShopCatalogCategory.ASSESSMENT, captor.getValue().getCatalogCategory());
    }

    @Test
    @DisplayName("updatePackageContent — identity.catalogCategory=null 이면 기존 ASSESSMENT 유지")
    void updatePackageContent_nullIdentityCategory_keepsExistingAssessment() {
        CommonCode exam = new CommonCode();
        exam.setCodeValue("MMPI");
        exam.setCodeGroup(ShopCatalogSkuConstants.FIELD_CODE_GROUP_ASSESSMENT);
        exam.setIsActive(true);
        exam.setIsDeleted(false);
        when(commonCodeRepository.findByTenantIdAndCodeGroupAndCodeValue(
                TENANT, ShopCatalogSkuConstants.FIELD_CODE_GROUP_ASSESSMENT, "MMPI"))
                .thenReturn(Optional.of(exam));
        ShopCatalogSku existing = new ShopCatalogSku();
        existing.setId(22L);
        existing.setTenantId(TENANT);
        existing.setSkuCode("SHOP-ASSESS-2");
        existing.setSourcePackageCode("PACKAGE_EXAM");
        existing.setTitle("검사");
        existing.setUnitPriceMinor(20000L);
        existing.setSessionCount(1);
        existing.setCatalogCategory(ShopCatalogCategory.ASSESSMENT);
        existing.setCatalogVisible(false);
        existing.setActive(true);
        when(shopCatalogPackageOfferResolver.requireIdentity(TENANT, "PACKAGE_EXAM"))
                .thenReturn(new ShopCatalogPackageIdentity(
                        "PACKAGE_EXAM", "검사", 20000L, 1, true, true, null));
        when(shopCatalogSkuRepository
                .findByTenantIdAndSourcePackageCodeAndIsDeletedFalseOrderByIdAsc(TENANT, "PACKAGE_EXAM"))
                .thenReturn(List.of(existing));
        when(shopCatalogSkuRepository.save(any(ShopCatalogSku.class))).thenAnswer(inv -> inv.getArgument(0));

        adminShopCatalogSkuService.updatePackageContent(
                TENANT,
                "PACKAGE_EXAM",
                new ShopCatalogPackageContentRequest(
                        "검사 안내", false, 0, null, "MMPI", null, null, false, null));

        ArgumentCaptor<ShopCatalogSku> captor = ArgumentCaptor.forClass(ShopCatalogSku.class);
        verify(shopCatalogSkuRepository).save(captor.capture());
        assertEquals(ShopCatalogCategory.ASSESSMENT, captor.getValue().getCatalogCategory());
    }

    @Test
    @DisplayName("findOrCreateLinked — 신규 생성 시 identity 카테고리를 사용한다")
    void findOrCreateLinked_createUsesIdentityCategory() {
        CommonCode exam = new CommonCode();
        exam.setCodeValue("MMPI");
        exam.setCodeGroup(ShopCatalogSkuConstants.FIELD_CODE_GROUP_ASSESSMENT);
        exam.setIsActive(true);
        exam.setIsDeleted(false);
        when(commonCodeRepository.findByTenantIdAndCodeGroupAndCodeValue(
                TENANT, ShopCatalogSkuConstants.FIELD_CODE_GROUP_ASSESSMENT, "MMPI"))
                .thenReturn(Optional.of(exam));
        when(shopCatalogPackageOfferResolver.requireIdentity(TENANT, "PACKAGE_EXAM"))
                .thenReturn(new ShopCatalogPackageIdentity(
                        "PACKAGE_EXAM", "검사", 20000L, 1, true, true, ShopCatalogCategory.ASSESSMENT));
        when(shopCatalogSkuRepository
                .findByTenantIdAndSourcePackageCodeAndIsDeletedFalseOrderByIdAsc(TENANT, "PACKAGE_EXAM"))
                .thenReturn(List.of());
        when(shopCatalogSkuCodeGenerator.generateNextCode(TENANT)).thenReturn("SHOP-FEE-NEW");
        when(shopCatalogSkuRepository.save(any(ShopCatalogSku.class))).thenAnswer(inv -> {
            ShopCatalogSku saved = inv.getArgument(0);
            saved.setId(30L);
            return saved;
        });

        adminShopCatalogSkuService.updatePackageContent(
                TENANT,
                "PACKAGE_EXAM",
                new ShopCatalogPackageContentRequest(
                        "검사 안내", false, 0, null, "MMPI", null, null, false, null));

        ArgumentCaptor<ShopCatalogSku> captor = ArgumentCaptor.forClass(ShopCatalogSku.class);
        verify(shopCatalogSkuRepository).save(captor.capture());
        assertEquals(ShopCatalogCategory.ASSESSMENT, captor.getValue().getCatalogCategory());
        assertEquals("SHOP-FEE-NEW", captor.getValue().getSkuCode());
    }

    @Test
    @DisplayName("listPackageFees — 내담자 전용 SKU(OFFER_·비노출)는 미연결 목록에서 제외")
    void listPackageFees_excludesClientOfferSku() {
        when(shopCatalogPackageOfferResolver.listActivePackages(TENANT)).thenReturn(List.of());
        ShopCatalogSku legacy = new ShopCatalogSku();
        legacy.setId(1L);
        legacy.setSkuCode("LEGACY-1");
        legacy.setTitle("직접 등록");
        legacy.setUnitPriceMinor(50000L);
        legacy.setCatalogVisible(false);
        ShopCatalogSku offer = new ShopCatalogSku();
        offer.setId(2L);
        offer.setSkuCode("OFFER_ABC123");
        offer.setTitle("전용");
        offer.setUnitPriceMinor(40000L);
        offer.setCatalogVisible(false);
        when(shopCatalogSkuRepository.findByTenantIdAndIsDeletedFalseOrderBySortOrderAscIdAsc(TENANT))
                .thenReturn(List.of(legacy, offer));

        var response = adminShopCatalogSkuService.listPackageFees(TENANT);

        assertEquals(1, response.unlinkedSkus().size());
        assertEquals("LEGACY-1", response.unlinkedSkus().get(0).skuCode());
    }

    private static ShopCatalogSku offerSku(Long id) {
        ShopCatalogSku row = existingSku(id);
        row.setSkuCode(com.coresolution.consultation.constant.ShopClientOfferConstants.SKU_CODE_PREFIX + "ZZ1");
        row.setCatalogVisible(false);
        return row;
    }

    @Test
    @DisplayName("listAllForTenant — 내담자 전용 SKU 는 제외")
    void listAllForTenant_excludesClientOfferSku() {
        when(shopCatalogSkuRepository.findByTenantIdAndIsDeletedFalseOrderBySortOrderAscIdAsc(TENANT))
                .thenReturn(java.util.List.of(existingSku(1L), offerSku(2L)));

        var items = adminShopCatalogSkuService.listAllForTenant(TENANT);

        assertEquals(1, items.size());
        assertEquals("PKG-01", items.get(0).skuCode());
    }

    @Test
    @DisplayName("patchCatalogVisible — 내담자 전용 SKU 노출 전환은 거부, 저장 없음")
    void patchCatalogVisible_clientOfferSku_rejected() {
        when(shopCatalogSkuRepository.findByIdAndTenantIdAndIsDeletedFalse(eq(2L), eq(TENANT)))
                .thenReturn(Optional.of(offerSku(2L)));

        assertThrows(EntityNotFoundException.class,
                () -> adminShopCatalogSkuService.patchCatalogVisible(TENANT, 2L, true));
        verify(shopCatalogSkuRepository, never()).save(any());
    }

    @Test
    @DisplayName("update — 내담자 전용 SKU 수정은 거부, 저장 없음")
    void update_clientOfferSku_rejected() {
        when(shopCatalogSkuRepository.findByIdAndTenantIdAndIsDeletedFalse(eq(2L), eq(TENANT)))
                .thenReturn(Optional.of(offerSku(2L)));

        assertThrows(EntityNotFoundException.class,
                () -> adminShopCatalogSkuService.update(TENANT, 2L, upsert("PKG-01", 10000L)));
        verify(shopCatalogSkuRepository, never()).save(any());
    }

    @Test
    @DisplayName("목록 응답에 연결된 상담 패키지 코드(sourcePackageCode)를 담는다")
    void listAllForTenant_includesSourcePackageCode() {
        ShopCatalogSku linked = existingSku(11L);
        linked.setSourcePackageCode("PACKAGE001");
        ShopCatalogSku unlinked = existingSku(12L);
        when(shopCatalogSkuRepository.findByTenantIdAndIsDeletedFalseOrderBySortOrderAscIdAsc(TENANT))
                .thenReturn(List.of(linked, unlinked));

        List<ShopCatalogSkuAdminItem> items = adminShopCatalogSkuService.listAllForTenant(TENANT);

        assertEquals("PACKAGE001", items.get(0).sourcePackageCode());
        assertNull(items.get(1).sourcePackageCode());
    }

    private void stubAssessmentFieldCode() {
        CommonCode exam = new CommonCode();
        exam.setCodeValue("MMPI");
        exam.setCodeGroup(ShopCatalogSkuConstants.FIELD_CODE_GROUP_ASSESSMENT);
        exam.setIsActive(true);
        exam.setIsDeleted(false);
        when(commonCodeRepository.findByTenantIdAndCodeGroupAndCodeValue(
                TENANT, ShopCatalogSkuConstants.FIELD_CODE_GROUP_ASSESSMENT, "MMPI"))
                .thenReturn(Optional.of(exam));
    }

    private static ShopCatalogSkuUpsertRequest assessmentUpsert(String skuCode, Integer sessionCount) {
        return new ShopCatalogSkuUpsertRequest(
                skuCode, "MMPI 검사", null, 30000L, "KRW", ShopCatalogCategory.ASSESSMENT,
                THUMB, true, true, 0, sessionCount, "MMPI", null, false, null);
    }

    @Test
    @DisplayName("create — ASSESSMENT 회기 0 저장 성공 (1 로 올리지 않음)")
    void create_assessmentZeroSessions_persistsZero() {
        stubAssessmentFieldCode();
        when(shopCatalogSkuRepository.existsByTenantIdAndSkuCodeAndIsDeletedFalse(TENANT, "ASSESS-0"))
                .thenReturn(false);
        when(shopCatalogSkuRepository.save(any(ShopCatalogSku.class))).thenAnswer(inv -> {
            ShopCatalogSku row = inv.getArgument(0);
            row.setId(40L);
            return row;
        });
        when(shopCatalogSkuPriceHistoryRepository.save(any(ShopCatalogSkuPriceHistory.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        ShopCatalogSkuAdminDetail detail =
                adminShopCatalogSkuService.create(TENANT, assessmentUpsert("ASSESS-0", 0));

        ArgumentCaptor<ShopCatalogSku> captor = ArgumentCaptor.forClass(ShopCatalogSku.class);
        verify(shopCatalogSkuRepository).save(captor.capture());
        assertEquals(0, captor.getValue().getSessionCount());
        assertEquals(ShopCatalogCategory.ASSESSMENT, captor.getValue().getCatalogCategory());
        assertEquals(0, detail.sessionCount());
        assertEquals(ShopSessionCountConstants.PACKAGE_TYPE_SINGLE, detail.packageType());
    }

    @Test
    @DisplayName("create — ASSESSMENT 회기 음수는 검사 전용 메시지로 거부")
    void create_assessmentNegativeSessions_rejected() {
        when(shopCatalogSkuRepository.existsByTenantIdAndSkuCodeAndIsDeletedFalse(TENANT, "ASSESS-NEG"))
                .thenReturn(false);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> adminShopCatalogSkuService.create(TENANT, assessmentUpsert("ASSESS-NEG", -1)));
        assertEquals(ShopSessionCountConstants.MSG_ASSESSMENT_SESSION_COUNT_REQUIRED, ex.getMessage());
        verify(shopCatalogSkuRepository, never()).save(any());
    }

    @Test
    @DisplayName("getForAdmin — 저장된 ASSESSMENT 회기 0 은 0 으로 응답")
    void getForAdmin_assessmentZero_notCoerced() {
        ShopCatalogSku row = existingSku(41L);
        row.setCatalogCategory(ShopCatalogCategory.ASSESSMENT);
        row.setSessionCount(0);
        when(shopCatalogSkuRepository.findByIdAndTenantIdAndIsDeletedFalse(41L, TENANT))
                .thenReturn(Optional.of(row));

        assertEquals(0, adminShopCatalogSkuService.getForAdmin(TENANT, 41L).sessionCount());
    }

    @Test
    @DisplayName("patchPackageCatalogVisible — 카테고리 미기재 요금(회기 0)도 연결 SKU 가 ASSESSMENT 면 노출 허용")
    void patchPackageCatalogVisible_assessmentZeroSessionsWithoutExtraCategory_allowed() {
        ShopCatalogSku existing = new ShopCatalogSku();
        existing.setId(42L);
        existing.setTenantId(TENANT);
        existing.setSkuCode("SHOP-ASSESS-0");
        existing.setSourcePackageCode("PACKAGE_EXAM");
        existing.setTitle("검사");
        existing.setUnitPriceMinor(20000L);
        existing.setSessionCount(0);
        existing.setCatalogCategory(ShopCatalogCategory.ASSESSMENT);
        existing.setCatalogVisible(false);
        existing.setThumbnailUrl(THUMB);
        existing.setActive(true);
        when(shopCatalogPackageOfferResolver.requireIdentity(TENANT, "PACKAGE_EXAM"))
                .thenReturn(new ShopCatalogPackageIdentity(
                        "PACKAGE_EXAM", "검사", 20000L, 0, true, false, null));
        when(shopCatalogSkuRepository
                .findByTenantIdAndSourcePackageCodeAndIsDeletedFalseOrderByIdAsc(TENANT, "PACKAGE_EXAM"))
                .thenReturn(List.of(existing));
        when(shopCatalogSkuRepository.save(any(ShopCatalogSku.class))).thenAnswer(inv -> inv.getArgument(0));

        adminShopCatalogSkuService.patchPackageCatalogVisible(TENANT, "PACKAGE_EXAM", true);

        ArgumentCaptor<ShopCatalogSku> captor = ArgumentCaptor.forClass(ShopCatalogSku.class);
        verify(shopCatalogSkuRepository).save(captor.capture());
        assertEquals(0, captor.getValue().getSessionCount());
        assertEquals(true, captor.getValue().getCatalogVisible());
    }

    @Test
    @DisplayName("patchPackageCatalogVisible — CONSULTATION 연결 요금 회기 0 은 노출 거부")
    void patchPackageCatalogVisible_consultationZeroSessions_rejected() {
        ShopCatalogSku existing = existingSku(43L);
        existing.setSourcePackageCode("PACKAGE_CONS");
        existing.setCatalogCategory(ShopCatalogCategory.CONSULTATION);
        when(shopCatalogPackageOfferResolver.requireIdentity(TENANT, "PACKAGE_CONS"))
                .thenReturn(new ShopCatalogPackageIdentity(
                        "PACKAGE_CONS", "상담", 20000L, 0, true, false, null));
        when(shopCatalogSkuRepository
                .findByTenantIdAndSourcePackageCodeAndIsDeletedFalseOrderByIdAsc(TENANT, "PACKAGE_CONS"))
                .thenReturn(List.of(existing));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> adminShopCatalogSkuService.patchPackageCatalogVisible(TENANT, "PACKAGE_CONS", true));
        assertEquals(ShopCatalogSkuConstants.PACKAGE_NOT_SELLABLE_MESSAGE, ex.getMessage());
        verify(shopCatalogSkuRepository, never()).save(any());
    }

    private static ShopCatalogSkuUpsertRequest assessmentUpsertWithFieldCode(
            String skuCode,
            Integer sessionCount,
            String fieldCode) {
        return new ShopCatalogSkuUpsertRequest(
                skuCode, "심리 검사", null, 30000L, "KRW", ShopCatalogCategory.ASSESSMENT,
                THUMB, true, true, 0, sessionCount, fieldCode, null, false, null);
    }

    @Test
    @DisplayName("create — ASSESSMENT fieldCode null 이면 저장 성공·공통코드 조회 없음")
    void create_assessmentBlankFieldCode_persistsNull() {
        when(shopCatalogSkuRepository.existsByTenantIdAndSkuCodeAndIsDeletedFalse(TENANT, "ASSESS-FC-NULL"))
                .thenReturn(false);
        when(shopCatalogSkuRepository.save(any(ShopCatalogSku.class))).thenAnswer(inv -> {
            ShopCatalogSku row = inv.getArgument(0);
            row.setId(50L);
            return row;
        });
        when(shopCatalogSkuPriceHistoryRepository.save(any(ShopCatalogSkuPriceHistory.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        ShopCatalogSkuAdminDetail detail = adminShopCatalogSkuService.create(
                TENANT, assessmentUpsertWithFieldCode("ASSESS-FC-NULL", 0, null));

        ArgumentCaptor<ShopCatalogSku> captor = ArgumentCaptor.forClass(ShopCatalogSku.class);
        verify(shopCatalogSkuRepository).save(captor.capture());
        assertNull(captor.getValue().getFieldCode());
        assertNull(detail.fieldCode());
        verify(commonCodeRepository, never()).findByTenantIdAndCodeGroupAndCodeValue(any(), any(), any());
    }

    @Test
    @DisplayName("create — ASSESSMENT fieldCode blank 이면 저장 성공·공통코드 조회 없음")
    void create_assessmentBlankFieldCodeString_persistsNull() {
        when(shopCatalogSkuRepository.existsByTenantIdAndSkuCodeAndIsDeletedFalse(TENANT, "ASSESS-FC-BLANK"))
                .thenReturn(false);
        when(shopCatalogSkuRepository.save(any(ShopCatalogSku.class))).thenAnswer(inv -> {
            ShopCatalogSku row = inv.getArgument(0);
            row.setId(51L);
            return row;
        });
        when(shopCatalogSkuPriceHistoryRepository.save(any(ShopCatalogSkuPriceHistory.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        ShopCatalogSkuAdminDetail detail = adminShopCatalogSkuService.create(
                TENANT, assessmentUpsertWithFieldCode("ASSESS-FC-BLANK", 0, "  "));

        assertNull(detail.fieldCode());
        verify(commonCodeRepository, never()).findByTenantIdAndCodeGroupAndCodeValue(any(), any(), any());
    }

    @Test
    @DisplayName("create — ASSESSMENT 유효 fieldCode(MMPI) 저장 성공")
    void create_assessmentValidFieldCode_persistsCode() {
        stubAssessmentFieldCode();
        when(shopCatalogSkuRepository.existsByTenantIdAndSkuCodeAndIsDeletedFalse(TENANT, "ASSESS-MMPI"))
                .thenReturn(false);
        when(shopCatalogSkuRepository.save(any(ShopCatalogSku.class))).thenAnswer(inv -> {
            ShopCatalogSku row = inv.getArgument(0);
            row.setId(52L);
            return row;
        });
        when(shopCatalogSkuPriceHistoryRepository.save(any(ShopCatalogSkuPriceHistory.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        ShopCatalogSkuAdminDetail detail = adminShopCatalogSkuService.create(
                TENANT, assessmentUpsertWithFieldCode("ASSESS-MMPI", 0, "MMPI"));

        ArgumentCaptor<ShopCatalogSku> captor = ArgumentCaptor.forClass(ShopCatalogSku.class);
        verify(shopCatalogSkuRepository).save(captor.capture());
        assertEquals("MMPI", captor.getValue().getFieldCode());
        assertEquals("MMPI", detail.fieldCode());
    }

    @Test
    @DisplayName("update — ASSESSMENT 유효 fieldCode(MMPI) 저장 성공")
    void update_assessmentValidFieldCode_persistsCode() {
        stubAssessmentFieldCode();
        ShopCatalogSku existing = existingSku(53L);
        existing.setSkuCode("ASSESS-UPD");
        existing.setCatalogCategory(ShopCatalogCategory.ASSESSMENT);
        existing.setSessionCount(0);
        existing.setFieldCode(null);
        when(shopCatalogSkuRepository.findByIdAndTenantIdAndIsDeletedFalse(53L, TENANT))
                .thenReturn(Optional.of(existing));
        when(shopCatalogSkuRepository.save(any(ShopCatalogSku.class))).thenAnswer(inv -> inv.getArgument(0));

        ShopCatalogSkuAdminDetail detail = adminShopCatalogSkuService.update(
                TENANT, 53L, assessmentUpsertWithFieldCode("ASSESS-UPD", 0, "MMPI"));

        assertEquals("MMPI", detail.fieldCode());
        ArgumentCaptor<ShopCatalogSku> captor = ArgumentCaptor.forClass(ShopCatalogSku.class);
        verify(shopCatalogSkuRepository).save(captor.capture());
        assertEquals("MMPI", captor.getValue().getFieldCode());
    }

    @Test
    @DisplayName("getForAdmin — ASSESSMENT fieldCode null 이 그대로 노출")
    void getForAdmin_assessmentNullFieldCode_exposed() {
        ShopCatalogSku row = existingSku(54L);
        row.setCatalogCategory(ShopCatalogCategory.ASSESSMENT);
        row.setSessionCount(0);
        row.setFieldCode(null);
        when(shopCatalogSkuRepository.findByIdAndTenantIdAndIsDeletedFalse(54L, TENANT))
                .thenReturn(Optional.of(row));

        assertNull(adminShopCatalogSkuService.getForAdmin(TENANT, 54L).fieldCode());
    }

    @Test
    @DisplayName("updatePackageContent — ASSESSMENT fieldCode null 이면 저장 성공")
    void updatePackageContent_assessmentBlankFieldCode_persistsNull() {
        when(shopCatalogPackageOfferResolver.requireIdentity(TENANT, "PACKAGE_EXAM_NULL"))
                .thenReturn(new ShopCatalogPackageIdentity(
                        "PACKAGE_EXAM_NULL", "검사", 20000L, 0, true, true, ShopCatalogCategory.ASSESSMENT));
        when(shopCatalogSkuRepository
                .findByTenantIdAndSourcePackageCodeAndIsDeletedFalseOrderByIdAsc(TENANT, "PACKAGE_EXAM_NULL"))
                .thenReturn(List.of());
        when(shopCatalogSkuCodeGenerator.generateNextCode(TENANT)).thenReturn("SHOP-ASSESS-NULL");
        when(shopCatalogSkuRepository.save(any(ShopCatalogSku.class))).thenAnswer(inv -> inv.getArgument(0));

        ShopCatalogPackageFeeItem item = adminShopCatalogSkuService.updatePackageContent(
                TENANT,
                "PACKAGE_EXAM_NULL",
                new ShopCatalogPackageContentRequest(
                        "검사 안내", false, 0, ShopCatalogCategory.ASSESSMENT, null, null, null,
                        false, null));

        ArgumentCaptor<ShopCatalogSku> captor = ArgumentCaptor.forClass(ShopCatalogSku.class);
        verify(shopCatalogSkuRepository).save(captor.capture());
        assertNull(captor.getValue().getFieldCode());
        assertNull(item.fieldCode());
        verify(commonCodeRepository, never()).findByTenantIdAndCodeGroupAndCodeValue(any(), any(), any());
    }

    @Test
    @DisplayName("create — CONSULTATION fieldCode blank 이면 거부")
    void create_consultationBlankFieldCode_rejected() {
        when(shopCatalogSkuRepository.existsByTenantIdAndSkuCodeAndIsDeletedFalse(TENANT, "PKG-FC-BLANK"))
                .thenReturn(false);

        ShopCatalogSkuUpsertRequest request = new ShopCatalogSkuUpsertRequest(
                "PKG-FC-BLANK", "패키지", null, 10000L, "KRW", ShopCatalogCategory.CONSULTATION,
                THUMB, true, true, 0, 10, null, CONSULTANT_ID, false, null);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> adminShopCatalogSkuService.create(TENANT, request));
        assertEquals(ShopCatalogSkuConstants.FIELD_CODE_REQUIRED_MESSAGE, ex.getMessage());
        verify(shopCatalogSkuRepository, never()).save(any());
    }
}
