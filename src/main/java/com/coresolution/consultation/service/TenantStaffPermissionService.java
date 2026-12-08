package com.coresolution.consultation.service;

import com.coresolution.consultation.entity.User;

/**
 * 센터(테넌트) STAFF 단일 권한 부여·회수.
 *
 * <p>역할 전체 덮어쓰기({@code setRolePermissions})가 아니라 카탈로그 코드 1건만 처리한다.
 * 대상 역할은 STAFF 고정. 베이스라인({@code tenant_id IS NULL})은 변경하지 않는다.</p>
 *
 * @author MindGarden
 * @since 2026-12-08
 */
public interface TenantStaffPermissionService {

    /**
     * 현재 테넌트 STAFF 에 단일 권한을 부여한다.
     *
     * @param actor 호출 관리자 (ADMIN)
     * @param tenantId 현재 테넌트 ID
     * @param permissionCode 권한 코드
     * @throws org.springframework.security.access.AccessDeniedException 비관리자 또는 제한 코드 부여
     * @throws IllegalArgumentException 권한 코드 누락·미존재
     * @throws IllegalStateException tenantId 누락
     */
    void grantStaffPermission(User actor, String tenantId, String permissionCode);

    /**
     * 현재 테넌트 STAFF 단일 권한을 회수한다.
     *
     * <p>ErpRestricted/AdminOnly 오버라이드 회수는 오부여 정리를 위해 허용한다.</p>
     *
     * @param actor 호출 관리자 (ADMIN)
     * @param tenantId 현재 테넌트 ID
     * @param permissionCode 권한 코드
     * @throws org.springframework.security.access.AccessDeniedException 비관리자
     * @throws IllegalArgumentException 권한 코드 누락
     * @throws IllegalStateException tenantId 누락
     */
    void revokeStaffPermission(User actor, String tenantId, String permissionCode);
}
