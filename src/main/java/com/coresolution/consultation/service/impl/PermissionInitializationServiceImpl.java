package com.coresolution.consultation.service.impl;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import com.coresolution.consultation.constant.UserRole;
import com.coresolution.consultation.entity.CommonCode;
import com.coresolution.consultation.entity.Permission;
import com.coresolution.consultation.entity.RolePermission;
import com.coresolution.consultation.repository.CommonCodeRepository;
import com.coresolution.consultation.repository.PermissionRepository;
import com.coresolution.consultation.repository.LegacyRolePermissionRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.coresolution.consultation.service.PermissionInitializationService;
import com.coresolution.core.context.TenantContextHolder;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 권한 초기화 서비스 구현체
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PermissionInitializationServiceImpl implements PermissionInitializationService {
    
    private final PermissionRepository permissionRepository;
    private final LegacyRolePermissionRepository rolePermissionRepository;
    private final CommonCodeRepository commonCodeRepository;
    private final ObjectMapper objectMapper;
    
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, timeout = 300)
    public void initializeDefaultPermissions() {
        log.info("기본 권한 초기화 시작");
        
        // 기본 권한 정의
        List<Permission> defaultPermissions = List.of(
            // ERP 관련 권한
            Permission.of("ERP_ACCESS", "ERP 접근", "ERP"),
            Permission.of("INTEGRATED_FINANCE_VIEW", "통합 재무 조회", "ERP"),
            Permission.of("SALARY_MANAGE", "급여 관리", "ERP"),
            Permission.of("TAX_MANAGE", "세금 관리", "ERP"),
            Permission.of("REFUND_MANAGE", "환불 관리", "ERP"),
            Permission.of("PURCHASE_REQUEST_VIEW", "구매 요청 조회", "ERP"),
            Permission.of("APPROVAL_MANAGE", "승인 관리", "ERP"),
            Permission.of("ITEM_MANAGE", "아이템 관리", "ERP"),
            Permission.of("BUDGET_MANAGE", "예산 관리", "ERP"),
            
            // 관리자 권한
            Permission.of("ADMIN_DASHBOARD_VIEW", "관리자 대시보드 조회", "ADMIN"),
            Permission.of("USER_MANAGE", "사용자 관리", "ADMIN"),
            Permission.of("CONSULTANT_MANAGE", "상담사 관리", "ADMIN"),
            Permission.of("CLIENT_MANAGE", "내담자 관리", "ADMIN"),
            Permission.of("MAPPING_MANAGE", "매핑 관리", "ADMIN"),
            Permission.of("ALL_BRANCHES_VIEW", "모든 지점 조회", "ADMIN"),
            Permission.of("BRANCH_DETAILS_VIEW", "지점 상세 조회", "ADMIN"),
            
            // 스케줄 관련 권한
            Permission.of("SCHEDULE_MANAGE", "스케줄 관리", "SCHEDULE"),
            Permission.of("SCHEDULE_CREATE", "스케줄 생성", "SCHEDULE"),
            Permission.of("SCHEDULE_MODIFY", "스케줄 수정", "SCHEDULE"),
            Permission.of("SCHEDULE_DELETE", "스케줄 삭제", "SCHEDULE"),
            
            // 상담일지 관련 권한
            Permission.of("CONSULTATION_RECORD_VIEW", "상담일지 조회", "CONSULTATION"),
            Permission.of("CONSULTATION_RECORD_CREATE", "상담일지 작성", "CONSULTATION"),
            Permission.of("CONSULTATION_RECORD_MODIFY", "상담일지 수정", "CONSULTATION"),
            Permission.of("ADMIN_CONSULTATION_VIEW", "관리자 상담 이력 조회", "CONSULTATION"),
            
            // 통계 관련 권한
            Permission.of("STATISTICS_VIEW", "통계 조회", "STATISTICS"),
            Permission.of("REPORT_VIEW", "보고서 조회", "STATISTICS"),
            Permission.of("FINANCIAL_VIEW", "재무 통계 조회", "STATISTICS"),
            Permission.of("CONSULTATION_STATISTICS_VIEW", "상담 통계 조회", "STATISTICS"),
            
            // 매핑 관련 권한 (MAPPING_MANAGE는 ADMIN 블록에 정의됨 — permission_code UK 중복 방지)
            Permission.of("MAPPING_VIEW", "매핑 조회", "MAPPING"),
            
            // 급여 관리 권한 (SALARY_MANAGE는 ERP 블록에 정의됨 — UK 중복 방지)
            Permission.of("SALARY_VIEW", "급여 조회", "SALARY"),
            Permission.of("SALARY_CALCULATE", "급여 계산", "SALARY"),
            
            // 시스템 관리 권한
            Permission.of("SYSTEM_CONFIGURATION", "시스템 설정", "SYSTEM"),
            Permission.of("USER_ROLE_MANAGEMENT", "사용자 역할 관리", "SYSTEM"),
            Permission.of("PERMISSION_MANAGEMENT", "권한 관리", "SYSTEM"),
            Permission.of("SYSTEM_NOTIFICATION_MANAGE", "시스템 공지 관리", "SYSTEM")
        );
        
        Map<String, Permission> uniqueByCode = new LinkedHashMap<>();
        for (Permission permission : defaultPermissions) {
            uniqueByCode.putIfAbsent(permission.getPermissionCode(), permission);
        }
        List<Permission> dedupedPermissions = new ArrayList<>(uniqueByCode.values());
        if (dedupedPermissions.size() < defaultPermissions.size()) {
            log.info("기본 권한 정의 중 permission_code 중복 {}건 제거(멱등·UK 방지)",
                    defaultPermissions.size() - dedupedPermissions.size());
        }
        
        // 배치 저장으로 변경하여 트랜잭션 시간 단축
        List<Permission> permissionsToSave = new ArrayList<>();
        for (Permission permission : dedupedPermissions) {
            if (!permissionRepository.existsByPermissionCode(permission.getPermissionCode())) {
                permissionsToSave.add(permission);
            }
        }
        
        if (!permissionsToSave.isEmpty()) {
            try {
                permissionRepository.saveAll(permissionsToSave);
                log.info("기본 권한 초기화 완료: {}개 생성", permissionsToSave.size());
            } catch (DataIntegrityViolationException e) {
                log.warn("기본 권한 일괄 저장 무결성 제약 — 건별 저장으로 폴백: {}", e.getMostSpecificCause().getMessage());
                int inserted = 0;
                for (Permission permission : permissionsToSave) {
                    if (permissionRepository.existsByPermissionCode(permission.getPermissionCode())) {
                        continue;
                    }
                    try {
                        permissionRepository.save(permission);
                        inserted++;
                    } catch (DataIntegrityViolationException ex) {
                        log.debug("권한 스킵(이미 존재 또는 동시 삽입): code={}",
                                permission.getPermissionCode());
                    }
                }
                log.info("기본 권한 초기화 폴백 완료: {}개 신규 삽입", inserted);
            }
        } else {
            log.info("기본 권한 초기화 완료: 모든 권한이 이미 존재함");
        }
    }
    
    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW, timeout = 300)
    public void initializeDefaultRolePermissions() {
        log.info("기본 역할별 권한 매핑 초기화 시작");
        
        // ADMIN 권한 (공통코드에서 동적 조회)
        // 2026-06 4종 SSOT: BRANCH_SUPER_ADMIN/HQ_ADMIN/SUPER_HQ_ADMIN/HQ_MASTER/BRANCH_ADMIN 등
        // 레거시 역할 권한 초기화 리스트는 V20251204_001 에서 common_codes 가 비활성화되었고
        // createRolePermissions 가 본 메서드에서 호출되지 않으므로 제거(미사용 dead code).
        List<String> adminPermissions = getPermissionsFromCommonCode("ADMIN_PERMISSIONS");

        // CONSULTANT 권한 (제한적) — CREATE/MODIFY_SCHEDULES·MANAGE_SCHEDULE 시드 제외(PR-F)
        // MAPPING_VIEW 유지: 센터 전체 GET /admin/mappings 는 manager 게이트로 403 이지만,
        // self-scoped GET /admin/mappings/consultant/{id}/clients 에 필요. 시드 revoke Flyway 금지.
        List<String> consultantPermissions = List.of(
            "ACCESS_SCHEDULE_MANAGEMENT",
            "ACCESS_CONSULTATION_RECORDS", "CREATE_CONSULTATION_RECORDS",
            "ACCESS_STATISTICS", "VIEW_CONSULTATION_STATISTICS", "STATISTICS_VIEW", "MAPPING_VIEW"
        );
        
        // CLIENT 권한 (최소한)
        List<String> clientPermissions = List.of(
            "ACCESS_CONSULTATION_RECORDS"
        );
        
        // 권한 매핑 생성 (표준화 2025-12-05: 표준 역할만 사용)
        // 각 역할별 권한 매핑을 독립적으로 실행하여 하나의 실패가 다른 것에 영향을 주지 않도록 함
        // 타임아웃 방지를 위해 각각 try-catch로 처리
        try {
            createRolePermissions(UserRole.ADMIN.name(), adminPermissions);
        } catch (Exception e) {
            log.error("❌ ADMIN 권한 매핑 실패 (계속 진행): {}", e.getMessage(), e);
        }
        
        // STAFF: 관리 메뉴 접근, 메시지 관리/조회, 매핑·통계 조회
        // (SYSTEM_CONFIGURATION / REFUND_MANAGE / MAPPING_MANAGE 는 AdminOnly — 시드 제외)
        List<String> staffPermissions = List.of(
            "MENU_GROUP_COMMON", "MENU_GROUP_ADMIN",
            "API_ACCESS_AUTH", "API_ACCESS_MENU", "API_ACCESS_USER", "VIEW_OWN_PROFILE",
            "MESSAGE_MANAGE", "MESSAGE_VIEW",
            "MAPPING_VIEW", "STATISTICS_VIEW"
        );
        try {
            createRolePermissions(UserRole.STAFF.name(), staffPermissions);
        } catch (Exception e) {
            log.error("❌ STAFF 권한 매핑 실패 (계속 진행): {}", e.getMessage(), e);
        }
        
        try {
            createRolePermissions(UserRole.CONSULTANT.name(), consultantPermissions);
        } catch (Exception e) {
            log.error("❌ CONSULTANT 권한 매핑 실패 (계속 진행): {}", e.getMessage(), e);
        }
        
        try {
            createRolePermissions(UserRole.CLIENT.name(), clientPermissions);
        } catch (Exception e) {
            log.error("❌ CLIENT 권한 매핑 실패 (계속 진행): {}", e.getMessage(), e);
        }
        
        log.info("기본 역할별 권한 매핑 초기화 완료");
    }
    
    /**
     * 공통코드에서 권한 목록 동적 조회
     * @param codeGroup 권한 공통코드 그룹
     * @return 권한 코드 목록
     */
    private List<String> getPermissionsFromCommonCode(String codeGroup) {
        try {
            log.info("📋 공통코드에서 권한 조회: {}", codeGroup);
            
            List<CommonCode> permissions = commonCodeRepository.findByCodeGroupAndIsActiveTrueOrderBySortOrderAsc(codeGroup);
            
            List<String> permissionCodes = permissions.stream()
                .filter(code -> isAutoGrantPermission(code.getExtraData()))
                .map(CommonCode::getCodeValue)
                .collect(Collectors.toList());
            
            log.info("✅ 공통코드 권한 조회 완료: {} → {}개", codeGroup, permissionCodes.size());
            return permissionCodes;
            
        } catch (Exception e) {
            log.error("❌ 공통코드 권한 조회 실패: {}", codeGroup, e);
            
            // 폴백: 최소 필수 권한 반환
            return getMinimalAdminPermissions();
        }
    }
    
    /**
     * auto_grant 여부 확인
     */
    private boolean isAutoGrantPermission(String extraData) {
        if (extraData == null || extraData.trim().isEmpty()) {
            return true; // 기본값: 자동 부여
        }
        
        try {
            @SuppressWarnings("unchecked")
            java.util.Map<String, Object> data = objectMapper.readValue(extraData, java.util.Map.class);
            Object autoGrant = data.get("auto_grant");
            
            if (autoGrant instanceof Boolean) {
                return (Boolean) autoGrant;
            } else if (autoGrant instanceof String) {
                return Boolean.parseBoolean((String) autoGrant);
            }
            
            return true; // 기본값
            
        } catch (Exception e) {
            log.warn("extra_data 파싱 실패, 자동 부여로 처리: {}", extraData);
            return true;
        }
    }
    
    /**
     * 최소 필수 ADMIN 권한 (공통코드 실패 시 폴백)
     * 표준화 2025-12-08: ERP_ACCESS 권한 추가 (관리자는 ERP 접근 가능해야 함)
     * 시스템 공지·메시지 관리 접근 가능하도록 SYSTEM_NOTIFICATION_MANAGE, MESSAGE_MANAGE 포함
     */
    private List<String> getMinimalAdminPermissions() {
        return List.of(
            "DASHBOARD_VIEW",
            "USER_MANAGE",
            "CLIENT_MANAGE",
            "CONSULTANT_MANAGE",
            "MAPPING_VIEW",
            "STATISTICS_VIEW",
            "ERP_ACCESS",
            "SYSTEM_NOTIFICATION_MANAGE",
            "MESSAGE_MANAGE"
        );
    }
    
    @Override
    public void initializePermissionSystem() {
        log.info("🚀 권한 시스템 초기화 시작");
        
        try {
            // 이미 초기화되어 있으면 건너뛰기
            if (isPermissionSystemInitialized()) {
                log.info("✅ 권한 시스템이 이미 초기화되어 있음 - 건너뛰기");
                return;
            }
            
            log.info("🔄 권한 시스템 초기화 필요 - 기본 권한 생성 중...");
            
            // 각 초기화 작업을 별도 트랜잭션으로 분리하여 타임아웃 방지
            try {
                initializeDefaultPermissions();
            } catch (Exception e) {
                log.error("❌ 기본 권한 초기화 실패 (계속 진행): {}", e.getMessage(), e);
                // 실패해도 계속 진행
            }
            
            try {
                initializeDefaultRolePermissions();
            } catch (Exception e) {
                log.error("❌ 역할별 권한 매핑 초기화 실패: {}", e.getMessage(), e);
                // 실패해도 계속 진행
            }
            
            log.info("✅ 권한 시스템 초기화 완료");
        } catch (Exception e) {
            log.error("❌ 권한 시스템 초기화 실패", e);
            // 초기화 실패해도 애플리케이션은 계속 실행
        }
    }
    
    @Override
    public boolean isPermissionSystemInitialized() {
        try {
            // 빠른 체크: 특정 권한이 존재하는지만 확인 (count()는 느릴 수 있음)
            boolean hasSystemNotificationPermission = permissionRepository.existsByPermissionCode("SYSTEM_NOTIFICATION_MANAGE");
            boolean hasErpAccessPermission = permissionRepository.existsByPermissionCode("ERP_ACCESS");
            boolean hasAdminDashboardPermission = permissionRepository.existsByPermissionCode("ADMIN_DASHBOARD_VIEW");
            
            // 핵심 권한 3개가 모두 존재하면 초기화된 것으로 간주
            boolean initialized = hasSystemNotificationPermission && hasErpAccessPermission && hasAdminDashboardPermission;
            
            if (initialized) {
                log.info("✅ 권한 시스템이 이미 초기화되어 있음 (핵심 권한 존재 확인)");
            } else {
                log.info("⚠️ 권한 시스템 초기화 필요 (핵심 권한 누락: SYSTEM_NOTIFICATION={}, ERP_ACCESS={}, ADMIN_DASHBOARD={})", 
                    hasSystemNotificationPermission, hasErpAccessPermission, hasAdminDashboardPermission);
            }
            
            return initialized;
            
        } catch (Exception e) {
            log.error("권한 시스템 초기화 상태 확인 중 오류", e);
            // 오류 발생 시 안전하게 초기화 진행
            return false;
        }
    }
    
    /**
     * 특정 역할에 권한들을 부여
     */
    private void createRolePermissions(String roleName, List<String> permissionCodes) {
        int createdCount = 0;
        int skippedCount = 0;
        List<RolePermission> permissionsToSave = new java.util.ArrayList<>();
        List<String> uniqueCodes = permissionCodes.stream().distinct().collect(Collectors.toList());
        if (uniqueCodes.size() < permissionCodes.size()) {
            log.debug("{} 역할 권한 목록 중복 코드 {}건 제거", roleName,
                    permissionCodes.size() - uniqueCodes.size());
        }
        
        for (String permissionCode : uniqueCodes) {
            // STAFF MAPPING_VIEW/STATISTICS_VIEW: baseline만 시드·재활성화 (tenant override 비활성 유지)
            boolean staffViewBaselineOnly = UserRole.STAFF.name().equals(roleName)
                    && ("MAPPING_VIEW".equals(permissionCode) || "STATISTICS_VIEW".equals(permissionCode));
            if (staffViewBaselineOnly) {
                var baselinePermission = rolePermissionRepository
                        .findBaselineByRoleNameAndPermissionCode(roleName, permissionCode);
                if (baselinePermission.isEmpty()) {
                    RolePermission rolePermission = RolePermission.grant(roleName, permissionCode, "SYSTEM");
                    permissionsToSave.add(rolePermission);
                    createdCount++;
                    log.debug("역할권한 baseline 생성 예정: {} - {}", roleName, permissionCode);
                } else if (!Boolean.TRUE.equals(baselinePermission.get().getIsActive())) {
                    baselinePermission.get().setIsActive(true);
                    baselinePermission.get().setUpdatedAt(java.time.LocalDateTime.now());
                    permissionsToSave.add(baselinePermission.get());
                    createdCount++;
                    log.debug("역할권한 baseline 활성화 예정: {} - {}", roleName, permissionCode);
                } else {
                    skippedCount++;
                    log.debug("역할권한 baseline 이미 존재: {} - {}", roleName, permissionCode);
                }
                continue;
            }

            // 권한이 존재하는지 확인 (is_active 상태와 관계없이)
            boolean exists = rolePermissionRepository.existsByRoleNameAndPermissionCode(roleName, permissionCode);
            
            if (!exists) {
                // 권한이 없으면 새로 생성 (배치 저장을 위해 리스트에 추가)
                RolePermission rolePermission = RolePermission.grant(roleName, permissionCode, "SYSTEM");
                permissionsToSave.add(rolePermission);
                createdCount++;
                log.debug("역할권한 생성 예정: {} - {}", roleName, permissionCode);
            } else {
                // 권한이 있으면 활성화 상태로 업데이트 (비활성화된 권한을 활성화)
                var existingPermission = rolePermissionRepository.findByRoleNameAndPermissionCode(roleName, permissionCode);
                if (existingPermission.isPresent() && !existingPermission.get().getIsActive()) {
                    existingPermission.get().setIsActive(true);
                    existingPermission.get().setUpdatedAt(java.time.LocalDateTime.now());
                    permissionsToSave.add(existingPermission.get());
                    createdCount++;
                    log.debug("역할권한 활성화 예정: {} - {}", roleName, permissionCode);
                } else {
                    skippedCount++;
                    log.debug("역할권한 이미 존재: {} - {}", roleName, permissionCode);
                }
            }
        }
        
        // 배치 저장 (동시 기동·중복 시 UK 대비 폴백)
        if (!permissionsToSave.isEmpty()) {
            try {
                rolePermissionRepository.saveAll(permissionsToSave);
            } catch (DataIntegrityViolationException e) {
                log.warn("{} 역할권한 일괄 저장 무결성 제약 — 건별 저장: {}", roleName,
                        e.getMostSpecificCause().getMessage());
                for (RolePermission rp : permissionsToSave) {
                    try {
                        if (!rolePermissionRepository.existsByRoleNameAndPermissionCode(rp.getRoleName(),
                                rp.getPermissionCode())) {
                            rolePermissionRepository.save(rp);
                        }
                    } catch (DataIntegrityViolationException ex) {
                        log.debug("역할권한 스킵: {} - {}", rp.getRoleName(), rp.getPermissionCode());
                    }
                }
            }
        }
        
        log.info("{} 권한 매핑 완료: {}개 생성/활성화, {}개 스킵", roleName, createdCount, skippedCount);
    }
}
