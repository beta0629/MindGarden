package com.coresolution.consultation.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.dto.CommonCodeResponse;
import com.coresolution.consultation.entity.CodeGroupMetadata;
import com.coresolution.consultation.service.TenantCommonCodeService;
import com.coresolution.consultation.utils.SessionUtils;
import com.coresolution.core.context.TenantContextHolder;
import com.coresolution.core.dto.ApiResponse;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;

/**
 * PR-O — TenantCommonCodeController GET 은 ADMIN·STAFF, 변경은 SYSTEM_CONFIGURATION.
 *
 * @author CoreSolution
 * @since 2026-12-09
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("PR-O TenantCommonCode STAFF read PreAuthorize")
class TenantCommonCodeStaffReadAuthzTest {

    private static final String TENANT_ID = "tenant-pr-o-common-codes";

    @Mock private TenantCommonCodeService tenantCommonCodeService;

    @InjectMocks
    private TenantCommonCodeController controller;

    private MockedStatic<SessionUtils> sessionUtilsStatic;

    @BeforeEach
    void setUp() {
        TenantContextHolder.setTenantId(TENANT_ID);
        sessionUtilsStatic = Mockito.mockStatic(SessionUtils.class);
        sessionUtilsStatic.when(() -> SessionUtils.getTenantId(Mockito.any()))
                .thenReturn(TENANT_ID);
    }

    @AfterEach
    void tearDown() {
        sessionUtilsStatic.close();
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("GET groups / groups/{codeGroup} 호출 시 서비스 도달")
    void getEndpoints_reachService() {
        when(tenantCommonCodeService.getTenantCodeGroups(TENANT_ID)).thenReturn(Collections.emptyList());
        when(tenantCommonCodeService.getTenantCodesByGroup(eq(TENANT_ID), anyString()))
                .thenReturn(Collections.emptyList());

        MockHttpSession session = new MockHttpSession();
        ResponseEntity<ApiResponse<List<CodeGroupMetadata>>> groups = controller.getTenantCodeGroups(session);
        ResponseEntity<ApiResponse<List<CommonCodeResponse>>> codes =
                controller.getTenantCodesByGroup(session, "CONSULTANT_GRADE");

        assertThat(groups.getBody()).isNotNull();
        assertThat(groups.getBody().isSuccess()).isTrue();
        assertThat(codes.getBody()).isNotNull();
        assertThat(codes.getBody().isSuccess()).isTrue();
        verify(tenantCommonCodeService).getTenantCodeGroups(TENANT_ID);
        verify(tenantCommonCodeService).getTenantCodesByGroup(TENANT_ID, "CONSULTANT_GRADE");
    }

    @Test
    @DisplayName("클래스급 PreAuthorize 제거 · GET 은 ADMIN/STAFF · mutating 은 SYSTEM_CONFIGURATION")
    void preAuthorizeAnnotations_splitByHttpMethod() {
        assertThat(TenantCommonCodeController.class.getAnnotation(PreAuthorize.class)).isNull();

        for (Method method : TenantCommonCodeController.class.getDeclaredMethods()) {
            PreAuthorize pre = method.getAnnotation(PreAuthorize.class);
            if (pre == null) {
                continue;
            }
            boolean isGet = method.isAnnotationPresent(GetMapping.class);
            boolean isMutating = method.isAnnotationPresent(PostMapping.class)
                    || method.isAnnotationPresent(PutMapping.class)
                    || method.isAnnotationPresent(PatchMapping.class)
                    || method.isAnnotationPresent(DeleteMapping.class);
            if (isGet) {
                assertThat(pre.value()).contains("ADMIN").contains("STAFF");
            }
            if (isMutating) {
                assertThat(pre.value()).contains("SYSTEM_CONFIGURATION");
            }
        }
    }
}
