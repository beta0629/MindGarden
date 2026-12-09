package com.coresolution.core.service.impl;

import com.coresolution.consultation.constant.AdminOnlyCatalogPermissions;
import com.coresolution.consultation.constant.ErpRestrictedPermissions;
import com.coresolution.consultation.constant.OpsExclusiveCatalogPermissions;
import com.coresolution.consultation.constant.PermissionGrantUserFacingMessages;
import com.coresolution.consultation.exception.EntityNotFoundException;
import com.coresolution.consultation.service.DynamicPermissionService;
import com.coresolution.core.domain.RolePermission;
import com.coresolution.core.domain.TenantRole;
import com.coresolution.core.dto.RolePermissionRequest;
import com.coresolution.core.dto.RolePermissionResponse;
import com.coresolution.core.repository.RolePermissionRepository;
import com.coresolution.core.repository.TenantRoleRepository;
import com.coresolution.core.security.TenantAccessControlService;
import com.coresolution.core.service.RolePermissionService;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 역할 권한 관리 서비스 구현체
 *
 * <p>테넌트 격리: {@link TenantAccessControlService#validateTenantAccess} 로 TenantContext 불일치는
 * AccessDeniedException(403). 역할/권한 미존재·교차테넌트는 {@link EntityNotFoundException}(404) 로
 * 존재 여부를 누설하지 않는다 (fail-closed).
 *
 * @author CoreSolution
 * @version 1.1.0
 * @since 2025-01-XX
 */
@Slf4j
@Service
@Transactional
@RequiredArgsConstructor
public class RolePermissionServiceImpl implements RolePermissionService {

    private static final String ENTITY_TENANT_ROLE = "역할";
    private static final String ENTITY_ROLE_PERMISSION = "역할 권한";
    private static final String ENTITY_PERMISSION_CATALOG = "권한";

    private final RolePermissionRepository permissionRepository;
    private final TenantRoleRepository tenantRoleRepository;
    private final TenantAccessControlService accessControlService;
    private final DynamicPermissionService dynamicPermissionService;

    @Override
    @Transactional(readOnly = true)
    public List<RolePermissionResponse> getPermissions(String tenantId, String tenantRoleId) {
        log.debug("역할 권한 목록 조회: tenantId={}, tenantRoleId={}", tenantId, tenantRoleId);

        accessControlService.validateTenantAccess(tenantId);
        requireRoleInTenant(tenantId, tenantRoleId);

        List<RolePermission> permissions = permissionRepository.findByTenantRoleId(tenantRoleId);

        return permissions.stream()
            .map(this::toResponse)
            .collect(Collectors.toList());
    }

    @Override
    public RolePermissionResponse addPermission(String tenantId, String tenantRoleId,
                                               RolePermissionRequest request, String grantedBy) {
        log.info("권한 추가: tenantId={}, tenantRoleId={}, permissionCode={}",
            tenantId, tenantRoleId, request.getPermissionCode());

        accessControlService.validateTenantAccess(tenantId);
        requireRoleInTenant(tenantId, tenantRoleId);
        rejectRestrictedPermissionCode(request.getPermissionCode());
        requirePermissionInCatalog(request.getPermissionCode());

        // 중복 확인
        if (permissionRepository.existsByTenantRoleIdAndPermissionCode(tenantRoleId, request.getPermissionCode())) {
            throw new RuntimeException("이미 존재하는 권한입니다: " + request.getPermissionCode());
        }

        // 권한 생성
        RolePermission permission = RolePermission.builder()
            .tenantRoleId(tenantRoleId)
            .permissionCode(request.getPermissionCode())
            .scope(request.getScope())
            .policyJson(request.getPolicyJson())
            .grantedBy(grantedBy)
            .grantedAt(LocalDateTime.now())
            .notes(request.getNotes())
            .createdAt(LocalDateTime.now())
            .updatedAt(LocalDateTime.now())
            .build();

        RolePermission saved = permissionRepository.save(permission);

        log.info("권한 추가 완료: permissionId={}", saved.getId());
        return toResponse(saved);
    }

    @Override
    public RolePermissionResponse updatePermission(String tenantId, Long permissionId,
                                                  RolePermissionRequest request, String updatedBy) {
        log.info("권한 수정: tenantId={}, permissionId={}", tenantId, permissionId);

        accessControlService.validateTenantAccess(tenantId);

        RolePermission permission = requirePermissionInTenant(tenantId, permissionId);

        // 권한 코드 변경 시 제한·중복 확인
        if (request.getPermissionCode() != null
            && !request.getPermissionCode().equals(permission.getPermissionCode())) {
            rejectRestrictedPermissionCode(request.getPermissionCode());
            requirePermissionInCatalog(request.getPermissionCode());
            if (permissionRepository.existsByTenantRoleIdAndPermissionCode(
                permission.getTenantRoleId(), request.getPermissionCode())) {
                throw new RuntimeException("이미 존재하는 권한 코드입니다: " + request.getPermissionCode());
            }
        }

        // 권한 정보 업데이트
        if (request.getPermissionCode() != null) {
            permission.setPermissionCode(request.getPermissionCode());
        }
        if (request.getScope() != null) {
            permission.setScope(request.getScope());
        }
        if (request.getPolicyJson() != null) {
            permission.setPolicyJson(request.getPolicyJson());
        }
        if (request.getNotes() != null) {
            permission.setNotes(request.getNotes());
        }
        permission.setUpdatedAt(LocalDateTime.now());

        RolePermission updated = permissionRepository.save(permission);

        log.info("권한 수정 완료: permissionId={}", permissionId);
        return toResponse(updated);
    }

    @Override
    public void removePermission(String tenantId, Long permissionId, String deletedBy) {
        log.info("권한 삭제: tenantId={}, permissionId={}", tenantId, permissionId);

        accessControlService.validateTenantAccess(tenantId);

        RolePermission permission = requirePermissionInTenant(tenantId, permissionId);

        permissionRepository.delete(permission);

        log.info("권한 삭제 완료: permissionId={}", permissionId);
    }

    /**
     * ErpRestricted / AdminOnly 코드는 테넌트 역할에 부여·변경할 수 없다 (권한 상승 차단).
     *
     * @param permissionCode 권한 코드
     * @throws AccessDeniedException 제한 코드인 경우
     */
    private void rejectRestrictedPermissionCode(String permissionCode) {
        if (permissionCode == null) {
            return;
        }
        if (OpsExclusiveCatalogPermissions.isOpsExclusive(permissionCode)) {
            log.warn("테넌트 역할 권한 쓰기 거부: OpsExclusive code={}", permissionCode);
            throw new AccessDeniedException(
                    PermissionGrantUserFacingMessages.MSG_OPS_EXCLUSIVE_NOT_GRANTABLE_TO_TENANT_ROLE);
        }
        if (ErpRestrictedPermissions.isErpRestricted(permissionCode)
                || AdminOnlyCatalogPermissions.isAdminOnlyRestricted(permissionCode)) {
            log.warn("테넌트 역할 권한 쓰기 거부: ErpRestricted/AdminOnly code={}", permissionCode);
            throw new AccessDeniedException(
                    PermissionGrantUserFacingMessages.MSG_ADMIN_ONLY_NOT_GRANTABLE_TO_NON_ADMIN_ROLE);
        }
    }

    /**
     * 권한 카탈로그({@code permissions})에 등록된 코드인지 확인한다.
     *
     * @param permissionCode 권한 코드
     * @throws EntityNotFoundException 카탈로그에 없는 코드(누락 포함)
     */
    private void requirePermissionInCatalog(String permissionCode) {
        if (permissionCode == null || !dynamicPermissionService.permissionExists(permissionCode)) {
            throw new EntityNotFoundException(ENTITY_PERMISSION_CATALOG, permissionCode);
        }
    }

    /**
     * 역할이 요청 테넌트에 속하는지 확인. 미존재·교차테넌트는 동일하게 404 (존재 누설 방지).
     *
     * @param tenantId 요청 테넌트 ID (컨트롤러 TenantContext)
     * @param tenantRoleId 역할 ID
     * @return 테넌트에 속한 역할
     * @throws EntityNotFoundException 역할 없음 또는 다른 테넌트 소속
     */
    private TenantRole requireRoleInTenant(String tenantId, String tenantRoleId) {
        TenantRole role = tenantRoleRepository.findByTenantRoleIdAndIsDeletedFalse(tenantRoleId)
            .orElseThrow(() -> new EntityNotFoundException(ENTITY_TENANT_ROLE, tenantRoleId));

        if (!tenantId.equals(role.getTenantId())) {
            // 교차 테넌트도 not-found 와 동일 — 타 테넌트 역할 존재 여부 비공개
            throw new EntityNotFoundException(ENTITY_TENANT_ROLE, tenantRoleId);
        }
        return role;
    }

    /**
     * 테넌트 스코프 권한 조회. 미존재·교차테넌트는 404.
     *
     * @param tenantId 요청 테넌트 ID
     * @param permissionId 권한 PK
     * @return 테넌트 소속 권한
     * @throws EntityNotFoundException 권한 없음 또는 테넌트 불일치
     */
    private RolePermission requirePermissionInTenant(String tenantId, Long permissionId) {
        return permissionRepository.findByIdAndTenantId(permissionId, tenantId)
            .orElseThrow(() -> new EntityNotFoundException(ENTITY_ROLE_PERMISSION, permissionId));
    }

    /**
     * RolePermission을 RolePermissionResponse로 변환
     */
    private RolePermissionResponse toResponse(RolePermission permission) {
        return RolePermissionResponse.builder()
            .id(permission.getId())
            .tenantRoleId(permission.getTenantRoleId())
            .permissionCode(permission.getPermissionCode())
            .scope(permission.getScope())
            .policyJson(permission.getPolicyJson())
            .grantedBy(permission.getGrantedBy())
            .grantedAt(permission.getGrantedAt())
            .notes(permission.getNotes())
            .build();
    }
}

