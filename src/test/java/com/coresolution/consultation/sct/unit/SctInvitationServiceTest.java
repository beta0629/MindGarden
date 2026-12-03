package com.coresolution.consultation.sct.unit;

import com.coresolution.consultation.security.pii.PiiTestSecrets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import com.coresolution.consultation.constant.AuditAction;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.AuditLog;
import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.repository.ClientRepository;
import com.coresolution.consultation.repository.ConsultantClientMappingRepository;
import com.coresolution.consultation.service.AuditLogService;
import com.coresolution.consultation.service.SmsAuthService;
import com.coresolution.consultation.sct.constant.SctConstants;
import com.coresolution.consultation.sct.constant.SctInviteStatus;
import com.coresolution.consultation.sct.dto.SctInviteCreateRequest;
import com.coresolution.consultation.sct.entity.SctAccessLog;
import com.coresolution.consultation.sct.entity.SctFormTemplate;
import com.coresolution.consultation.sct.entity.SctInvitation;
import com.coresolution.consultation.sct.entity.SctManagementNoSeq;
import com.coresolution.consultation.sct.exception.SctConflictException;
import com.coresolution.consultation.sct.exception.SctFeatureDisabledException;
import com.coresolution.consultation.sct.entity.SctRotatedTokenHash;
import com.coresolution.consultation.sct.entity.SctShortLink;
import com.coresolution.consultation.sct.repository.SctDomainMemoRepository;
import com.coresolution.consultation.sct.repository.SctFormItemRepository;
import com.coresolution.consultation.sct.repository.SctFormTemplateRepository;
import com.coresolution.consultation.sct.repository.SctInvitationRepository;
import com.coresolution.consultation.sct.repository.SctManagementNoSeqRepository;
import com.coresolution.consultation.sct.repository.SctResponseAnswerRepository;
import com.coresolution.consultation.sct.repository.SctRotatedTokenHashRepository;
import com.coresolution.consultation.sct.service.SctAccessLogService;
import com.coresolution.consultation.sct.service.SctClinicalAccessDeniedAuditWriter;
import com.coresolution.consultation.sct.service.SctConsentService;
import com.coresolution.consultation.sct.service.SctFeatureGuard;
import com.coresolution.consultation.sct.service.SctSettingsService;
import com.coresolution.consultation.sct.service.SctShortLinkService;
import com.coresolution.consultation.sct.service.SctTenantPublicUrlResolver;
import com.coresolution.consultation.sct.service.impl.SctInvitationServiceImpl;
import com.coresolution.consultation.sct.util.SctSmsMessageBuilder;
import com.coresolution.consultation.security.pii.PiiHmacService;
import com.coresolution.core.domain.Tenant;
import com.coresolution.core.repository.TenantRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

/**
 * SCT 초대 — 테넌트 격리·SMS_TEST_MODE·CHILD 거부·관리번호·파기.
 *
 * @author MindGarden
 * @since 2026-11-23
 */
@ExtendWith(MockitoExtension.class)
class SctInvitationServiceTest {

    @Mock private SctFeatureGuard sctFeatureGuard;
    @Mock private SctSettingsService sctSettingsService;
    @Mock private SctFormTemplateRepository formTemplateRepository;
    @Mock private SctFormItemRepository formItemRepository;
    @Mock private SctInvitationRepository invitationRepository;
    @Mock private SctResponseAnswerRepository answerRepository;
    @Mock private SctDomainMemoRepository domainMemoRepository;
    @Mock private SctManagementNoSeqRepository managementNoSeqRepository;
    @Mock private ClientRepository clientRepository;
    @Mock private ConsultantClientMappingRepository mappingRepository;
    @Mock private SmsAuthService smsAuthService;
    @Mock private AuditLogService auditLogService;
    @Mock private SctAccessLogService sctAccessLogService;
    @Mock private SctConsentService sctConsentService;
    @Mock private SctRotatedTokenHashRepository rotatedTokenHashRepository;
    @Mock private SctClinicalAccessDeniedAuditWriter clinicalAccessDeniedAuditWriter;
    @Mock private SctTenantPublicUrlResolver tenantPublicUrlResolver;
    @Mock private SctShortLinkService sctShortLinkService;
    @Mock private TenantRepository tenantRepository;

    @Spy
    private PiiHmacService piiHmacService = PiiTestSecrets.hmacService();

    @InjectMocks
    private SctInvitationServiceImpl invitationService;

    private User admin;
    private User staff;
    private SctFormTemplate template;
    private Tenant sampleTenant;

    @BeforeEach
    void setUp() {
        admin = new User();
        admin.setId(1L);
        admin.setRole(UserRole.ADMIN);
        staff = new User();
        staff.setId(2L);
        staff.setRole(UserRole.STAFF);
        template = SctFormTemplate.builder()
                .id(10L)
                .tenantId("")
                .formType("ISCT-S50")
                .formVersion("v4")
                .title("성인용(미혼·일반)")
                .instructionText("안내")
                .isActive(true)
                .isDeleted(false)
                .build();
        sampleTenant = new Tenant();
        sampleTenant.setTenantId("t1");
        sampleTenant.setName("샘플심리상담센터");
        lenient().when(tenantRepository.findByTenantId("t1")).thenReturn(Optional.of(sampleTenant));
        lenient().when(sctSettingsService.resolvePublicOfficePhone("t1")).thenReturn(null);
        lenient().when(tenantPublicUrlResolver.resolveAbsolutePublicUrl(anyString(), anyString()))
                .thenAnswer(inv -> "https://demo.dev.example.test/public/sct/" + inv.getArgument(1));
        lenient().when(tenantPublicUrlResolver.resolveAbsoluteShortUrl(anyString(), anyString()))
                .thenAnswer(inv -> "https://demo.dev.example.test/s/" + inv.getArgument(1));
        lenient().when(sctShortLinkService.createOrRotate(any(SctInvitation.class)))
                .thenAnswer(inv -> {
                    SctInvitation invitation = inv.getArgument(0);
                    SctShortLink link = SctShortLink.builder()
                            .invitationId(invitation.getId())
                            .shortCode("k9P2mX")
                            .expiresAt(invitation.getTokenExpiresAt())
                            .isActive(true)
                            .build();
                    link.setTenantId(invitation.getTenantId());
                    link.setId(900L);
                    return link;
                });
    }

    private void stubManagementNo(String tenantId) {
        when(managementNoSeqRepository.findByTenantIdForUpdate(tenantId))
                .thenReturn(Optional.of(SctManagementNoSeq.builder()
                        .tenantId(tenantId)
                        .nextVal(1L)
                        .build()));
        when(managementNoSeqRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(sctSettingsService.resolveRetentionDays(tenantId)).thenReturn(365);
    }

    @Test
    void featureOff_createThrows404() {
        org.mockito.Mockito.doThrow(new SctFeatureDisabledException("off"))
                .when(sctFeatureGuard).requireEnabled("t1");
        assertThrows(SctFeatureDisabledException.class, () ->
                invitationService.createInvitation("t1", admin,
                        SctInviteCreateRequest.builder()
                                .formType("ISCT-S50").phone("01012345678").build()));
    }

    @Test
    void createChildForm_rejectedWith400() {
        assertThrows(IllegalArgumentException.class, () ->
                invitationService.createInvitation("t1", admin,
                        SctInviteCreateRequest.builder()
                                .formType("CHILD").phone("01012345678").build()));
        verify(invitationRepository, never()).save(any());
    }

    @Test
    void createLegacyAdultForm_rejectedAsOnlineUnsupported() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () ->
                invitationService.createInvitation("t1", admin,
                        SctInviteCreateRequest.builder()
                                .formType("ADULT").phone("01012345678").build()));
        assertEquals(SctConstants.MSG_ONLINE_UNSUPPORTED, ex.getMessage());
        verify(invitationRepository, never()).save(any());
    }

    @Test
    void createLegacyAdolescentForm_rejectedAsOnlineUnsupported() {
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () ->
                invitationService.createInvitation("t1", admin,
                        SctInviteCreateRequest.builder()
                                .formType("ADOLESCENT").phone("01012345678").build()));
        assertEquals(SctConstants.MSG_ONLINE_UNSUPPORTED, ex.getMessage());
        verify(invitationRepository, never()).save(any());
    }

    @Test
    void createUsesSettingsExpiry_andDoesNotMutateExistingExpiresAt() {
        when(sctSettingsService.resolveLinkExpiryDays("t1")).thenReturn(21);
        stubManagementNo("t1");
        when(formTemplateRepository
                .findByTenantIdAndFormTypeAndFormVersionAndIsActiveTrueAndIsDeletedFalse(
                        "", "ISCT-S50", "v4")).thenReturn(Optional.of(template));
        when(smsAuthService.isTestMode()).thenReturn(true);
        when(invitationRepository.save(any())).thenAnswer(inv -> {
            SctInvitation i = inv.getArgument(0);
            if (i.getId() == null) {
                i.setId(55L);
            }
            return i;
        });
        when(auditLogService.record(any())).thenAnswer(i -> i.getArgument(0));

        LocalDateTime before = LocalDateTime.now();
        var created = invitationService.createInvitation("t1", admin,
                SctInviteCreateRequest.builder()
                        .formType("ISCT-S50").phone("01012345678").build());

        ArgumentCaptor<SctInvitation> captor = ArgumentCaptor.forClass(SctInvitation.class);
        verify(invitationRepository, org.mockito.Mockito.atLeastOnce()).save(captor.capture());
        SctInvitation saved = captor.getAllValues().get(0);
        assertTrue(saved.getTokenExpiresAt().isAfter(before.plusDays(20)));
        assertTrue(saved.getTokenExpiresAt().isBefore(before.plusDays(22).plusMinutes(1)));
        assertEquals("SCT-000001", saved.getManagementNo());
        assertEquals("SCT-000001", created.getManagementNo());
        assertFalse(saved.getManagementNo().contains("010"));
        assertFalse(saved.getManagementNo().toLowerCase().contains("name"));
        assertEquals(SctConstants.SMS_RESULT_TEST_MODE_SKIP, created.getSmsDispatchResult());
        verify(smsAuthService, never()).sendNotificationMessage(anyString(), anyString());
        assertTrue(org.springframework.util.StringUtils.hasText(created.getPublicUrl()));
        assertTrue(created.getPublicUrl().startsWith("/public/sct/"));
        assertTrue(org.springframework.util.StringUtils.hasText(created.getToken()));
        assertEquals(Integer.valueOf(21), created.getLinkExpiryDays());
        assertEquals("/s/k9P2mX", created.getShortUrl());
    }

    @Test
    void staffCreate_omitsPublicUrlAndToken() {
        when(sctSettingsService.resolveLinkExpiryDays("t1")).thenReturn(14);
        stubManagementNo("t1");
        when(formTemplateRepository
                .findByTenantIdAndFormTypeAndFormVersionAndIsActiveTrueAndIsDeletedFalse(
                        "", "ISCT-S50", "v4")).thenReturn(Optional.of(template));
        when(smsAuthService.isTestMode()).thenReturn(true);
        when(invitationRepository.save(any())).thenAnswer(inv -> {
            SctInvitation i = inv.getArgument(0);
            if (i.getId() == null) {
                i.setId(56L);
            }
            return i;
        });
        when(auditLogService.record(any())).thenAnswer(i -> i.getArgument(0));

        var created = invitationService.createInvitation("t1", staff,
                SctInviteCreateRequest.builder()
                        .formType("ISCT-S50").phone("01012345678").build());

        assertNull(created.getPublicUrl());
        assertNull(created.getToken());
        assertEquals(SctConstants.SMS_RESULT_TEST_MODE_SKIP, created.getSmsDispatchResult());
        assertEquals("SCT-000001", created.getManagementNo());
    }

    @Test
    void staffReissueLink_denied() {
        SctInvitation existing = SctInvitation.builder()
                .formTemplateId(10L)
                .managementNo("SCT-000008")
                .tokenHash("abc")
                .tokenExpiresAt(LocalDateTime.now().plusDays(3))
                .status(SctInviteStatus.SENT.name())
                .sentByUserId(1L)
                .verifyFailCount(0)
                .build();
        existing.setId(88L);
        existing.setTenantId("t1");

        assertThrows(AccessDeniedException.class,
                () -> invitationService.reissueLink("t1", staff, 88L));
        verify(invitationRepository, never()).save(any());
    }

    @Test
    void staffCannotViewAnswers_withIncludeAnswers() {
        SctInvitation existing = SctInvitation.builder()
                .formTemplateId(10L)
                .managementNo("SCT-000007")
                .tokenHash("abc")
                .tokenExpiresAt(LocalDateTime.of(2026, 12, 1, 0, 0))
                .status(SctInviteStatus.SUBMITTED.name())
                .sentByUserId(1L)
                .verifyFailCount(0)
                .build();
        existing.setId(77L);
        existing.setTenantId("t1");

        when(invitationRepository.findByTenantIdAndIdAndIsDeletedFalse("t1", 77L))
                .thenReturn(Optional.of(existing));

        assertThrows(AccessDeniedException.class,
                () -> invitationService.getInvitation("t1", staff, 77L, true, "1.1.1.1", "ua"));
        verify(clinicalAccessDeniedAuditWriter).record(eq("t1"), eq(staff), eq(existing));
        verify(auditLogService, never()).record(org.mockito.ArgumentMatchers.argThat(log ->
                log != null && AuditAction.SCT_CLINICAL_ACCESS_DENIED.equals(log.getAction())));
        verify(sctAccessLogService, never()).logViewBody(any(), any(), any(), any(), any());
    }

    @Test
    void reissueLink_persistsOldTokenHashBeforeOverwrite() {
        String oldHash = PiiTestSecrets.hmacService().hmacHex("old-opaque-token-value-32bytes!!");
        SctInvitation existing = SctInvitation.builder()
                .formTemplateId(10L)
                .managementNo("SCT-000009")
                .tokenHash(oldHash)
                .tokenExpiresAt(LocalDateTime.now().plusDays(3))
                .status(SctInviteStatus.SENT.name())
                .sentByUserId(1L)
                .verifyFailCount(0)
                .build();
        existing.setId(99L);
        existing.setTenantId("t1");

        when(invitationRepository.findByTenantIdAndIdAndIsDeletedFalse("t1", 99L))
                .thenReturn(Optional.of(existing));
        when(formTemplateRepository.findByIdAndIsDeletedFalse(10L)).thenReturn(Optional.of(template));
        when(rotatedTokenHashRepository.existsByTokenHash(oldHash)).thenReturn(false);
        when(rotatedTokenHashRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(invitationRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(auditLogService.record(any())).thenAnswer(i -> i.getArgument(0));

        var response = invitationService.reissueLink("t1", admin, 99L);

        ArgumentCaptor<SctRotatedTokenHash> rotatedCaptor =
                ArgumentCaptor.forClass(SctRotatedTokenHash.class);
        verify(rotatedTokenHashRepository).save(rotatedCaptor.capture());
        assertEquals(oldHash, rotatedCaptor.getValue().getTokenHash());
        assertEquals(99L, rotatedCaptor.getValue().getInvitationId());
        assertEquals("t1", rotatedCaptor.getValue().getTenantId());
        assertTrue(response.getPublicUrl() != null && response.getPublicUrl().contains("/public/sct/"));
        assertFalse(oldHash.equals(existing.getTokenHash()));
    }

    @Test
    @DisplayName("cancel — 단축 링크 비활성 후 CANCELLED")
    void cancel_deactivatesShortLinks() {
        SctInvitation existing = SctInvitation.builder()
                .formTemplateId(10L)
                .managementNo("SCT-000010")
                .tokenHash("abc")
                .tokenExpiresAt(LocalDateTime.now().plusDays(3))
                .status(SctInviteStatus.SENT.name())
                .sentByUserId(1L)
                .verifyFailCount(0)
                .build();
        existing.setId(55L);
        existing.setTenantId("t1");

        when(invitationRepository.findByTenantIdAndIdAndIsDeletedFalse("t1", 55L))
                .thenReturn(Optional.of(existing));
        when(formTemplateRepository.findByIdAndIsDeletedFalse(10L)).thenReturn(Optional.of(template));
        when(invitationRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(auditLogService.record(any())).thenAnswer(i -> i.getArgument(0));

        var response = invitationService.cancel("t1", staff, 55L);

        assertEquals(SctInviteStatus.CANCELLED.name(), response.getStatus());
        assertEquals(SctInviteStatus.CANCELLED.name(), existing.getStatus());
        verify(sctShortLinkService).deactivateForInvitation("t1", 55L);
    }

    @Test
    void existingInvitationExpiryUnchanged_whenSettingsChange() {
        SctInvitation existing = SctInvitation.builder()
                .formTemplateId(10L)
                .managementNo("SCT-000007")
                .tokenHash("abc")
                .tokenExpiresAt(LocalDateTime.of(2026, 12, 1, 0, 0))
                .status(SctInviteStatus.SUBMITTED.name())
                .sentByUserId(1L)
                .verifyFailCount(0)
                .build();
        existing.setId(77L);
        existing.setTenantId("t1");

        when(sctSettingsService.resolveRetentionDays("t1")).thenReturn(365);
        when(invitationRepository.findByTenantIdAndIdAndIsDeletedFalse("t1", 77L))
                .thenReturn(Optional.of(existing));
        when(formTemplateRepository.findByIdAndIsDeletedFalse(10L))
                .thenReturn(Optional.of(template));
        when(answerRepository.findByTenantIdAndInvitationId("t1", 77L))
                .thenReturn(Collections.emptyList());
        when(formItemRepository.findByFormTemplateIdOrderBySortOrderAsc(10L))
                .thenReturn(Collections.emptyList());
        when(sctAccessLogService.logViewBody(any(), any(), any(), any(), any()))
                .thenReturn(new SctAccessLog());
        when(auditLogService.record(any())).thenAnswer(i -> i.getArgument(0));

        var view = invitationService.getInvitation("t1", admin, 77L, true, "1.1.1.1", "ua");
        assertEquals(LocalDateTime.of(2026, 12, 1, 0, 0), view.getTokenExpiresAt());
        assertEquals("SCT-000007", view.getManagementNo());
        verify(sctAccessLogService).logViewBody(
                eq(existing), eq(1L), eq("ADMIN"), eq("1.1.1.1"), eq("ua"));
    }

    @Test
    void legacyAdultInvitation_stillReadableViaTemplateFk() {
        SctFormTemplate legacyAdult = SctFormTemplate.builder()
                .id(10L)
                .tenantId("")
                .formType("ADULT")
                .formVersion("v3")
                .title("성인용")
                .instructionText("안내")
                .isActive(true)
                .isDeleted(false)
                .build();
        SctInvitation existing = SctInvitation.builder()
                .formTemplateId(10L)
                .managementNo("SCT-000077")
                .tokenHash("legacy-hash")
                .tokenExpiresAt(LocalDateTime.of(2026, 12, 1, 0, 0))
                .status(SctInviteStatus.SUBMITTED.name())
                .sentByUserId(1L)
                .verifyFailCount(0)
                .build();
        existing.setId(770L);
        existing.setTenantId("t1");

        when(sctSettingsService.resolveRetentionDays("t1")).thenReturn(365);
        when(invitationRepository.findByTenantIdAndIdAndIsDeletedFalse("t1", 770L))
                .thenReturn(Optional.of(existing));
        when(formTemplateRepository.findByIdAndIsDeletedFalse(10L))
                .thenReturn(Optional.of(legacyAdult));
        when(answerRepository.findByTenantIdAndInvitationId("t1", 770L))
                .thenReturn(Collections.emptyList());
        when(formItemRepository.findByFormTemplateIdOrderBySortOrderAsc(10L))
                .thenReturn(Collections.emptyList());
        when(sctAccessLogService.logViewBody(any(), any(), any(), any(), any()))
                .thenReturn(new SctAccessLog());
        when(auditLogService.record(any())).thenAnswer(i -> i.getArgument(0));

        var view = invitationService.getInvitation("t1", admin, 770L, true, "1.1.1.1", "ua");
        assertEquals("ADULT", view.getFormType());
        assertEquals("SCT-000077", view.getManagementNo());
    }

    @Test
    void otherTenantId_denied() {
        when(invitationRepository.findByTenantIdAndIdAndIsDeletedFalse("tenant-b", 77L))
                .thenReturn(Optional.empty());

        assertThrows(com.coresolution.consultation.exception.EntityNotFoundException.class,
                () -> invitationService.getInvitation("tenant-b", admin, 77L, false, null, null));
    }

    @Test
    void recordPrintAudit_staffForbidden() {
        SctInvitation existing = SctInvitation.builder()
                .formTemplateId(10L)
                .managementNo("SCT-000010")
                .tokenHash("abc")
                .tokenExpiresAt(LocalDateTime.of(2026, 12, 1, 0, 0))
                .status(SctInviteStatus.SUBMITTED.name())
                .sentByUserId(1L)
                .clientId(100L)
                .verifyFailCount(0)
                .build();
        existing.setId(77L);
        existing.setTenantId("t1");

        when(invitationRepository.findByTenantIdAndIdAndIsDeletedFalse("t1", 77L))
                .thenReturn(Optional.of(existing));

        assertThrows(AccessDeniedException.class,
                () -> invitationService.recordPrintAudit("t1", staff, 77L, "1.2.3.4", "ua"));
        verify(sctAccessLogService, never()).logPrint(any(), any(), any(), any(), any());
    }

    @Test
    void recordPrintAudit_writesPrintAccessAndAuditAction() {
        SctInvitation existing = SctInvitation.builder()
                .formTemplateId(10L)
                .managementNo("SCT-000010")
                .tokenHash("abc")
                .tokenExpiresAt(LocalDateTime.of(2026, 12, 1, 0, 0))
                .status(SctInviteStatus.SUBMITTED.name())
                .sentByUserId(1L)
                .clientId(100L)
                .verifyFailCount(0)
                .build();
        existing.setId(77L);
        existing.setTenantId("t1");

        when(invitationRepository.findByTenantIdAndIdAndIsDeletedFalse("t1", 77L))
                .thenReturn(Optional.of(existing));
        when(sctAccessLogService.logPrint(any(), any(), any(), any(), any()))
                .thenReturn(new SctAccessLog());
        when(auditLogService.record(any())).thenAnswer(i -> i.getArgument(0));

        invitationService.recordPrintAudit("t1", admin, 77L, "1.2.3.4", "ua");

        verify(sctAccessLogService).logPrint(
                eq(existing), eq(1L), eq("ADMIN"), eq("1.2.3.4"), eq("ua"));
        ArgumentCaptor<AuditLog> auditCaptor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogService).record(auditCaptor.capture());
        assertEquals(AuditAction.SCT_RESPONSE_PRINTED, auditCaptor.getValue().getAction());
    }

    @Test
    void unlink_clearsConsultantId_consultantDeniedClinicalAccess() {
        User consultant = new User();
        consultant.setId(8L);
        consultant.setRole(UserRole.CONSULTANT);

        SctInvitation existing = SctInvitation.builder()
                .formTemplateId(10L)
                .clientId(100L)
                .consultantId(8L)
                .mappingId(50L)
                .managementNo("SCT-000020")
                .tokenHash("abc")
                .tokenExpiresAt(LocalDateTime.now().plusDays(1))
                .status(SctInviteStatus.SENT.name())
                .sentByUserId(1L)
                .verifyFailCount(0)
                .build();
        existing.setId(77L);
        existing.setTenantId("t1");

        when(invitationRepository.findByTenantIdAndIdAndIsDeletedFalse("t1", 77L))
                .thenReturn(Optional.of(existing));
        when(invitationRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(auditLogService.record(any())).thenAnswer(i -> i.getArgument(0));
        when(formTemplateRepository.findByIdAndIsDeletedFalse(10L))
                .thenReturn(Optional.of(template));

        invitationService.unlink("t1", admin, 77L);

        ArgumentCaptor<SctInvitation> savedCaptor = ArgumentCaptor.forClass(SctInvitation.class);
        verify(invitationRepository).save(savedCaptor.capture());
        SctInvitation saved = savedCaptor.getValue();
        assertNull(saved.getClientId());
        assertNull(saved.getMappingId());
        assertNull(saved.getConsultantId());

        when(invitationRepository.findByTenantIdAndIdAndIsDeletedFalse("t1", 77L))
                .thenReturn(Optional.of(saved));
        assertThrows(AccessDeniedException.class,
                () -> invitationService.getInvitation("t1", consultant, 77L, false, null, null));
    }

    @Test
    void consultantCannotAccessUnassigned() {
        User consultant = new User();
        consultant.setId(9L);
        consultant.setRole(UserRole.CONSULTANT);

        SctInvitation existing = SctInvitation.builder()
                .formTemplateId(10L)
                .clientId(100L)
                .consultantId(8L)
                .managementNo("SCT-000011")
                .tokenHash("abc")
                .tokenExpiresAt(LocalDateTime.now().plusDays(1))
                .status(SctInviteStatus.SENT.name())
                .sentByUserId(1L)
                .verifyFailCount(0)
                .build();
        existing.setId(77L);
        existing.setTenantId("t1");

        when(invitationRepository.findByTenantIdAndIdAndIsDeletedFalse("t1", 77L))
                .thenReturn(Optional.of(existing));
        when(mappingRepository.findActiveOrExhaustedListByTenantIdAndConsultantIdAndClientId(
                "t1", 9L, 100L)).thenReturn(List.of());

        assertThrows(AccessDeniedException.class,
                () -> invitationService.getInvitation("t1", consultant, 77L, false, null, null));
        verify(clinicalAccessDeniedAuditWriter, never()).record(any(), any(), any());
        verify(clinicalAccessDeniedAuditWriter, never()).record(any(), any(), any(), any());
    }

    @Test
    @DisplayName("비담당 CONSULTANT session-view 403 + SCT_CLINICAL_ACCESS_DENIED 감사")
    void unassignedConsultant_sessionViewDenied_withAudit() {
        User consultant = new User();
        consultant.setId(9L);
        consultant.setRole(UserRole.CONSULTANT);

        when(mappingRepository.findActiveOrExhaustedListByTenantIdAndConsultantIdAndClientId(
                "t1", 9L, 100L)).thenReturn(List.of());

        assertThrows(AccessDeniedException.class,
                () -> invitationService.sessionView("t1", consultant, 100L, null, "1.1.1.1", "ua"));
        verify(clinicalAccessDeniedAuditWriter).record(eq("t1"), eq(consultant), isNull(), eq(100L));
        verify(invitationRepository, never())
                .findFirstByTenantIdAndClientIdAndStatusAndIsDeletedFalseOrderBySubmittedAtDesc(
                        anyString(), anyLong(), anyString());
    }

    @Test
    @DisplayName("담당 CONSULTANT session-view 허용 시 거부 감사 없음")
    void assignedConsultant_sessionView_noDenyAudit() {
        User consultant = new User();
        consultant.setId(9L);
        consultant.setRole(UserRole.CONSULTANT);

        com.coresolution.consultation.entity.ConsultantClientMapping mapping =
                new com.coresolution.consultation.entity.ConsultantClientMapping();
        when(mappingRepository.findActiveOrExhaustedListByTenantIdAndConsultantIdAndClientId(
                "t1", 9L, 100L)).thenReturn(List.of(mapping));

        SctInvitation existing = SctInvitation.builder()
                .formTemplateId(10L)
                .clientId(100L)
                .consultantId(9L)
                .managementNo("SCT-000030")
                .tokenHash("abc")
                .tokenExpiresAt(LocalDateTime.now().plusDays(1))
                .status(SctInviteStatus.SUBMITTED.name())
                .submittedAt(LocalDateTime.now().minusDays(1))
                .sentByUserId(1L)
                .verifyFailCount(0)
                .build();
        existing.setId(88L);
        existing.setTenantId("t1");

        when(invitationRepository
                .findFirstByTenantIdAndClientIdAndStatusAndIsDeletedFalseOrderBySubmittedAtDesc(
                        "t1", 100L, SctInviteStatus.SUBMITTED.name()))
                .thenReturn(Optional.of(existing));
        when(formTemplateRepository.findByIdAndIsDeletedFalse(10L))
                .thenReturn(Optional.of(template));
        when(answerRepository.findByTenantIdAndInvitationId("t1", 88L))
                .thenReturn(Collections.emptyList());
        when(formItemRepository.findByFormTemplateIdOrderBySortOrderAsc(10L))
                .thenReturn(Collections.emptyList());
        when(sctAccessLogService.logSessionView(any(), any(), any(), any(), any()))
                .thenReturn(new SctAccessLog());

        var view = invitationService.sessionView("t1", consultant, 100L, null, "1.1.1.1", "ua");
        assertEquals("SCT-000030", view.getManagementNo());
        verify(clinicalAccessDeniedAuditWriter, never()).record(any(), any(), any());
        verify(clinicalAccessDeniedAuditWriter, never()).record(any(), any(), any(), any());
        verify(sctAccessLogService).logSessionView(
                eq(existing), eq(9L), eq("CONSULTANT"), eq("1.1.1.1"), eq("ua"));
    }

    @Test
    @DisplayName("비담당 CONSULTANT print 403 + SCT_CLINICAL_ACCESS_DENIED 감사")
    void unassignedConsultant_printDenied_withAudit() {
        User consultant = new User();
        consultant.setId(9L);
        consultant.setRole(UserRole.CONSULTANT);

        SctInvitation existing = SctInvitation.builder()
                .formTemplateId(10L)
                .clientId(100L)
                .consultantId(8L)
                .managementNo("SCT-000031")
                .tokenHash("abc")
                .tokenExpiresAt(LocalDateTime.now().plusDays(1))
                .status(SctInviteStatus.SUBMITTED.name())
                .sentByUserId(1L)
                .verifyFailCount(0)
                .build();
        existing.setId(77L);
        existing.setTenantId("t1");

        when(invitationRepository.findByTenantIdAndIdAndIsDeletedFalse("t1", 77L))
                .thenReturn(Optional.of(existing));
        when(mappingRepository.findActiveOrExhaustedListByTenantIdAndConsultantIdAndClientId(
                "t1", 9L, 100L)).thenReturn(List.of());

        assertThrows(AccessDeniedException.class,
                () -> invitationService.recordPrintAudit("t1", consultant, 77L, "1.1.1.1", "ua"));
        verify(clinicalAccessDeniedAuditWriter).record(eq("t1"), eq(consultant), eq(existing));
        verify(sctAccessLogService, never()).logPrint(any(), any(), any(), any(), any());
    }

    @Test
    void destroy_staffForbidden() {
        assertThrows(AccessDeniedException.class,
                () -> invitationService.destroyInvitation("t1", staff, 77L));
    }

    @Test
    void destroy_notEligible_conflict409() {
        SctInvitation existing = SctInvitation.builder()
                .formTemplateId(10L)
                .managementNo("SCT-000012")
                .tokenHash("abc")
                .tokenExpiresAt(LocalDateTime.now().plusDays(1))
                .status(SctInviteStatus.SUBMITTED.name())
                .submittedAt(LocalDateTime.now().minusDays(10))
                .sentByUserId(1L)
                .verifyFailCount(0)
                .build();
        existing.setId(77L);
        existing.setTenantId("t1");

        when(invitationRepository.findByTenantIdAndIdAndIsDeletedFalse("t1", 77L))
                .thenReturn(Optional.of(existing));
        when(sctSettingsService.resolveRetentionDays("t1")).thenReturn(365);

        assertThrows(SctConflictException.class,
                () -> invitationService.destroyInvitation("t1", admin, 77L));
        verify(answerRepository, never()).deleteByTenantIdAndInvitationId(anyString(), any());
    }

    @Test
    void destroy_eligible_deletesAnswersAndKeepsConsentAuditWithoutBody() {
        SctInvitation existing = SctInvitation.builder()
                .formTemplateId(10L)
                .managementNo("SCT-000013")
                .tokenHash("abc")
                .tokenExpiresAt(LocalDateTime.now().minusDays(1))
                .status(SctInviteStatus.SUBMITTED.name())
                .submittedAt(LocalDateTime.now().minusDays(400))
                .sentByUserId(1L)
                .verifyFailCount(0)
                .build();
        existing.setId(77L);
        existing.setTenantId("t1");

        when(invitationRepository.findByTenantIdAndIdAndIsDeletedFalse("t1", 77L))
                .thenReturn(Optional.of(existing));
        when(sctSettingsService.resolveRetentionDays("t1")).thenReturn(365);
        when(domainMemoRepository.findByTenantIdAndInvitationIdAndIsDeletedFalse("t1", 77L))
                .thenReturn(List.of());
        when(invitationRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(auditLogService.record(any())).thenAnswer(i -> i.getArgument(0));

        invitationService.destroyInvitation("t1", admin, 77L);

        verify(answerRepository).deleteByTenantIdAndInvitationId("t1", 77L);
        assertTrue(Boolean.TRUE.equals(existing.getIsDeleted()));
        ArgumentCaptor<AuditLog> auditCaptor = ArgumentCaptor.forClass(AuditLog.class);
        verify(auditLogService).record(auditCaptor.capture());
        AuditLog audit = auditCaptor.getValue();
        assertEquals(AuditAction.SCT_RESPONSE_DESTROYED, audit.getAction());
        assertEquals(1L, audit.getActorUserId());
        assertTrue(audit.getMetadataJson().contains("SCT-000013"));
        assertFalse(audit.getMetadataJson().contains("answer"));
        assertFalse(audit.getMetadataJson().contains("010"));
    }

    @Test
    void isDestroyEligible_requiresSubmittedAndRetentionElapsed() {
        SctInvitation inv = SctInvitation.builder()
                .status(SctInviteStatus.SUBMITTED.name())
                .submittedAt(LocalDateTime.now().minusDays(365))
                .build();
        assertTrue(SctInvitationServiceImpl.isDestroyEligible(inv, 365));
        inv.setSubmittedAt(LocalDateTime.now().minusDays(10));
        assertFalse(SctInvitationServiceImpl.isDestroyEligible(inv, 365));
        inv.setStatus(SctInviteStatus.DRAFT.name());
        inv.setSubmittedAt(LocalDateTime.now().minusDays(400));
        assertFalse(SctInvitationServiceImpl.isDestroyEligible(inv, 365));
    }

    @Test
    @DisplayName("SMS LMS 본문에 단축 절대 URL·테넌트명·양식 라벨 포함")
    void createInvitation_smsBodyUsesAbsoluteShortUrl() {
        when(sctSettingsService.resolveLinkExpiryDays("t1")).thenReturn(14);
        stubManagementNo("t1");
        when(formTemplateRepository
                .findByTenantIdAndFormTypeAndFormVersionAndIsActiveTrueAndIsDeletedFalse(
                        "", "ISCT-S50", "v4")).thenReturn(Optional.of(template));
        when(smsAuthService.isTestMode()).thenReturn(false);
        when(smsAuthService.sendNotificationMessage(anyString(), anyString())).thenReturn(true);
        when(invitationRepository.save(any())).thenAnswer(inv -> {
            SctInvitation i = inv.getArgument(0);
            if (i.getId() == null) {
                i.setId(60L);
            }
            return i;
        });
        when(auditLogService.record(any())).thenAnswer(i -> i.getArgument(0));

        var created = invitationService.createInvitation("t1", admin,
                SctInviteCreateRequest.builder()
                        .formType("ISCT-S50").phone("01012345678").build());

        ArgumentCaptor<String> messageCaptor = ArgumentCaptor.forClass(String.class);
        verify(smsAuthService).sendNotificationMessage(eq("01012345678"), messageCaptor.capture());
        String body = messageCaptor.getValue();
        assertTrue(body.contains("https://demo.dev.example.test/s/k9P2mX"));
        assertTrue(body.contains("샘플심리상담센터"));
        assertFalse(body.contains("마인드가든"));
        assertFalse(body.contains("010-"));
        assertTrue(body.contains("성인용(미혼·일반) 문장완성"));
        assertTrue(body.contains("센터로 연락 부탁드립니다."));
        assertTrue(created.getPublicUrl().startsWith("/public/sct/"));
        assertTrue(created.getAbsoluteShortUrl().startsWith("https://demo.dev.example.test/s/"));
        assertEquals("/s/k9P2mX", created.getShortUrl());
        assertEquals(Integer.valueOf(14), created.getLinkExpiryDays());
        assertEquals(SctConstants.SMS_RESULT_LMS_FALLBACK, created.getSmsDispatchResult());
    }

    @Test
    @DisplayName("TEST_MODE — 외부 발송 없음·SMS_RESULT_TEST_MODE_SKIP")
    void createInvitation_testMode_skipsSend_withAbsoluteLinkAssembled() {
        when(sctSettingsService.resolveLinkExpiryDays("t1")).thenReturn(14);
        stubManagementNo("t1");
        when(formTemplateRepository
                .findByTenantIdAndFormTypeAndFormVersionAndIsActiveTrueAndIsDeletedFalse(
                        "", "ISCT-S50", "v4")).thenReturn(Optional.of(template));
        when(smsAuthService.isTestMode()).thenReturn(true);
        when(invitationRepository.save(any())).thenAnswer(inv -> {
            SctInvitation i = inv.getArgument(0);
            if (i.getId() == null) {
                i.setId(61L);
            }
            return i;
        });
        when(auditLogService.record(any())).thenAnswer(i -> i.getArgument(0));

        var created = invitationService.createInvitation("t1", admin,
                SctInviteCreateRequest.builder()
                        .formType("ISCT-S50").phone("01012345678").build());

        verify(tenantPublicUrlResolver, org.mockito.Mockito.atLeastOnce())
                .resolveAbsoluteShortUrl(eq("t1"), anyString());
        verify(smsAuthService, never()).sendNotificationMessage(anyString(), anyString());
        assertEquals(SctConstants.SMS_RESULT_TEST_MODE_SKIP, created.getSmsDispatchResult());
        assertTrue(created.getPublicUrl().startsWith("/public/sct/"));
        assertEquals("/s/k9P2mX", created.getShortUrl());
    }

    @Test
    @DisplayName("재발송 — 단축 URL 우선 LMS·문의번호 포함")
    void resendSms_shortUrlPreferred_lmsWithOfficePhone() {
        LocalDateTime expires = LocalDateTime.of(2026, 12, 11, 23, 59);
        String prodShort = "https://sample.core-solution.co.kr/s/k9P2mX";
        SctInvitation existing = SctInvitation.builder()
                .formTemplateId(10L)
                .managementNo("SCT-000070")
                .tokenHash(PiiTestSecrets.hmacService().hmacHex("old-token-for-resend-prod-fixture!!"))
                .tokenExpiresAt(expires)
                .targetPhone("01012345678")
                .status(SctInviteStatus.SENT.name())
                .sentByUserId(1L)
                .verifyFailCount(0)
                .build();
        existing.setId(70L);
        existing.setTenantId("t1");

        when(invitationRepository.findByTenantIdAndIdAndIsDeletedFalse("t1", 70L))
                .thenReturn(Optional.of(existing));
        when(formTemplateRepository.findByIdAndIsDeletedFalse(10L)).thenReturn(Optional.of(template));
        when(rotatedTokenHashRepository.existsByTokenHash(anyString())).thenReturn(false);
        when(rotatedTokenHashRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(invitationRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(tenantPublicUrlResolver.resolveAbsoluteShortUrl(eq("t1"), anyString()))
                .thenReturn(prodShort);
        when(sctSettingsService.resolvePublicOfficePhone("t1")).thenReturn("02-1234-5678");
        when(smsAuthService.isTestMode()).thenReturn(false);
        when(smsAuthService.sendNotificationMessage(anyString(), anyString())).thenReturn(true);

        var result = invitationService.resendSms("t1", admin, 70L);

        ArgumentCaptor<String> messageCaptor = ArgumentCaptor.forClass(String.class);
        verify(smsAuthService).sendNotificationMessage(eq("01012345678"), messageCaptor.capture());
        String body = messageCaptor.getValue();
        assertTrue(SctSmsMessageBuilder.eucKrByteLength(body) > SctConstants.SMS_EUC_KR_MAX_BYTES);
        assertTrue(body.contains(prodShort));
        assertTrue(body.contains("12월 11일"));
        assertTrue(body.contains("샘플심리상담센터"));
        assertTrue(body.contains("센터(02-1234-5678)로 연락 부탁드립니다."));
        assertFalse(body.contains("마인드가든"));
        assertEquals(SctConstants.SMS_RESULT_LMS_FALLBACK, result.getSmsDispatchResult());
        verify(sctSettingsService).resolvePublicOfficePhone("t1");
        verify(tenantPublicUrlResolver, org.mockito.Mockito.atLeastOnce())
                .resolveAbsoluteShortUrl(eq("t1"), anyString());
    }

    @Test
    @DisplayName("재발송 — 단축 링크 없으면 공개 URL LMS")
    void resendSms_noShortLink_usesPublicUrlLms() {
        LocalDateTime expires = LocalDateTime.of(2026, 12, 11, 23, 59);
        String publicUrl = "https://sample.dev.core-solution.co.kr/public/sct/token-fixture";
        SctInvitation existing = SctInvitation.builder()
                .formTemplateId(10L)
                .managementNo("SCT-000071")
                .tokenHash(PiiTestSecrets.hmacService().hmacHex("old-token-for-resend-dev-fixture!!!"))
                .tokenExpiresAt(expires)
                .targetPhone("01012345678")
                .status(SctInviteStatus.SENT.name())
                .sentByUserId(1L)
                .verifyFailCount(0)
                .build();
        existing.setId(71L);
        existing.setTenantId("t1");

        when(invitationRepository.findByTenantIdAndIdAndIsDeletedFalse("t1", 71L))
                .thenReturn(Optional.of(existing));
        when(formTemplateRepository.findByIdAndIsDeletedFalse(10L)).thenReturn(Optional.of(template));
        when(rotatedTokenHashRepository.existsByTokenHash(anyString())).thenReturn(false);
        when(rotatedTokenHashRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(invitationRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(sctShortLinkService.createOrRotate(any(SctInvitation.class))).thenReturn(null);
        when(tenantPublicUrlResolver.resolveAbsolutePublicUrl(eq("t1"), anyString()))
                .thenReturn(publicUrl);
        when(sctSettingsService.resolvePublicOfficePhone("t1")).thenReturn(null);
        when(smsAuthService.isTestMode()).thenReturn(false);
        when(smsAuthService.sendNotificationMessage(anyString(), anyString())).thenReturn(true);

        var result = invitationService.resendSms("t1", admin, 71L);

        ArgumentCaptor<String> messageCaptor = ArgumentCaptor.forClass(String.class);
        verify(smsAuthService).sendNotificationMessage(eq("01012345678"), messageCaptor.capture());
        String body = messageCaptor.getValue();
        assertTrue(body.contains(publicUrl));
        assertTrue(body.contains("센터로 연락 부탁드립니다."));
        assertTrue(body.contains("성인용(미혼·일반) 문장완성"));
        assertFalse(body.contains("마인드가든"));
        assertEquals(SctConstants.SMS_RESULT_LMS_FALLBACK, result.getSmsDispatchResult());
        verify(sctSettingsService).resolvePublicOfficePhone("t1");
        verify(tenantPublicUrlResolver, org.mockito.Mockito.atLeastOnce())
                .resolveAbsolutePublicUrl(eq("t1"), anyString());
        verify(tenantPublicUrlResolver, never()).resolveAbsoluteShortUrl(anyString(), anyString());
    }

    @Test
    @DisplayName("단축 URL 조립 실패 — 발송 전 fail-closed")
    void createInvitation_urlResolveFails_beforeSend() {
        when(sctSettingsService.resolveLinkExpiryDays("t1")).thenReturn(14);
        when(managementNoSeqRepository.findByTenantIdForUpdate("t1"))
                .thenReturn(Optional.of(SctManagementNoSeq.builder()
                        .tenantId("t1")
                        .nextVal(1L)
                        .build()));
        when(managementNoSeqRepository.save(any())).thenAnswer(i -> i.getArgument(0));
        when(formTemplateRepository
                .findByTenantIdAndFormTypeAndFormVersionAndIsActiveTrueAndIsDeletedFalse(
                        "", "ISCT-S50", "v4")).thenReturn(Optional.of(template));
        when(invitationRepository.save(any())).thenAnswer(inv -> {
            SctInvitation i = inv.getArgument(0);
            if (i.getId() == null) {
                i.setId(62L);
            }
            return i;
        });
        when(tenantPublicUrlResolver.resolveAbsoluteShortUrl(anyString(), anyString()))
                .thenThrow(new IllegalStateException(
                        "SCT 공개 링크용 테넌트 도메인을 확인할 수 없습니다."));

        assertThrows(IllegalStateException.class, () ->
                invitationService.createInvitation("t1", admin,
                        SctInviteCreateRequest.builder()
                                .formType("ISCT-S50").phone("01012345678").build()));
        verify(smsAuthService, never()).sendNotificationMessage(anyString(), anyString());
        verify(smsAuthService, never()).isTestMode();
    }
}
