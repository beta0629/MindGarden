package com.coresolution.consultation.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import com.coresolution.consultation.entity.RolePermission;
import com.coresolution.consultation.repository.CommonCodeRepository;
import com.coresolution.consultation.repository.LegacyRolePermissionRepository;
import com.coresolution.consultation.repository.PermissionRepository;
import com.coresolution.core.context.TenantContextHolder;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.cache.CacheManager;
import org.springframework.core.env.Environment;

/**
 * setRolePermissions — 요청에 없는 베이스라인 코드를 테넌트 inactive 오버라이드로 회수.
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("DynamicPermissionServiceImpl — setRolePermissions baseline revoke")
class DynamicPermissionServiceImplSetRolePermissionsBaselineRevokeTest {

    private static final String TENANT = "tenant-baseline-revoke";
    private static final String ROLE = "STAFF";
    private static final String BASELINE_CODE = "MAPPING_VIEW";
    private static final String REQUESTED_CODE = "MAPPING_MANAGE";

    @Mock
    private PermissionRepository permissionRepository;

    @Mock
    private LegacyRolePermissionRepository rolePermissionRepository;

    @Mock
    private Environment environment;

    @Mock
    private CommonCodeRepository commonCodeRepository;

    @Mock
    private CacheManager cacheManager;

    @InjectMocks
    private DynamicPermissionServiceImpl service;

    @AfterEach
    void clearTenant() {
        TenantContextHolder.clear();
    }

    @Test
    @DisplayName("베이스라인 코드 미요청 → inactive 테넌트 오버라이드 생성, merge 결과 제외")
    void setRolePermissions_missingBaseline_createsInactiveOverride() {
        TenantContextHolder.setTenantId(TENANT);

        when(rolePermissionRepository.findByTenantIdAndRoleName(TENANT, ROLE))
                .thenReturn(new ArrayList<>());
        when(permissionRepository.existsByPermissionCode(REQUESTED_CODE)).thenReturn(true);
        when(rolePermissionRepository.save(any(RolePermission.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        RolePermission baseline = RolePermission.grant(null, ROLE, BASELINE_CODE, "seed");
        when(rolePermissionRepository.findBaselineByRoleNameAndIsActiveTrue(ROLE))
                .thenReturn(List.of(baseline));

        assertThat(service.setRolePermissions(ROLE, List.of(REQUESTED_CODE))).isTrue();

        ArgumentCaptor<RolePermission> captor = ArgumentCaptor.forClass(RolePermission.class);
        verify(rolePermissionRepository, atLeastOnce()).save(captor.capture());

        Optional<RolePermission> inactive = captor.getAllValues().stream()
                .filter(rp -> BASELINE_CODE.equals(rp.getPermissionCode()))
                .filter(rp -> TENANT.equals(rp.getTenantId()))
                .filter(rp -> Boolean.FALSE.equals(rp.getIsActive()))
                .findFirst();
        assertThat(inactive).isPresent();

        // merge 시뮬레이션: 테넌트 오버라이드 inactive 가 베이스라인을 덮음
        when(rolePermissionRepository.findBaselineByRoleNameAndIsActiveTrue(ROLE))
                .thenReturn(List.of(baseline));
        when(rolePermissionRepository.findByTenantIdAndRoleName(eq(TENANT), eq(ROLE)))
                .thenReturn(List.of(
                        RolePermission.grant(TENANT, ROLE, REQUESTED_CODE, "system"),
                        inactive.get()));

        // getRolePermissions 경로는 merge 를 사용 — hasPermission(role, code) 로 검증
        when(rolePermissionRepository.findByTenantIdAndRoleNameAndPermissionCode(
                        TENANT, ROLE, BASELINE_CODE))
                .thenReturn(Optional.of(inactive.get()));
        assertThat(service.hasPermission(ROLE, BASELINE_CODE)).isFalse();
    }
}
