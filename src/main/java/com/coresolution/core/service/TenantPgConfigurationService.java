package com.coresolution.core.service;

import com.coresolution.core.domain.enums.ApprovalStatus;
import com.coresolution.core.domain.enums.PgConfigurationStatus;
import com.coresolution.core.domain.enums.PgProvider;
import com.coresolution.core.dto.*;

import java.util.List;

/**
 * 테넌트 PG 설정 서비스 인터페이스
 * 
 * @author CoreSolution
 * @version 1.0.0
 * @since 2025-01-XX
 */
public interface TenantPgConfigurationService {
    
    // ==================== 테넌트 PG 설정 관리 ====================
    
    /**
     * 테넌트 PG 설정 목록 조회
     */
    List<TenantPgConfigurationResponse> getConfigurations(String tenantId, PgConfigurationStatus status, ApprovalStatus approvalStatus);

    /**
     * 운영 포털용 PG 설정 목록.
     * {@code tenantId} 가 있으면 해당 테넌트 비삭제 설정, 없으면 전체 비삭제 설정.
     *
     * @param tenantId 센터 ID (선택)
     * @return PG 설정 목록 (시크릿 마스킹)
     */
    List<TenantPgConfigurationResponse> listConfigurationsForOps(String tenantId);
    
    /**
     * 테넌트 PG 설정 상세 조회
     */
    TenantPgConfigurationDetailResponse getConfigurationDetail(String tenantId, String configId);
    
    /**
     * 테넌트 PG 설정 생성
     */
    TenantPgConfigurationResponse createConfiguration(String tenantId, TenantPgConfigurationRequest request, String requestedBy);
    
    /**
     * 테넌트 PG 설정 수정
     */
    TenantPgConfigurationResponse updateConfiguration(String tenantId, String configId, TenantPgConfigurationRequest request);

    /**
     * PG 설정 테스트 모드만 즉시 갱신한다.
     * 전체 PUT 과 달리 승인/상태 리셋 없이 {@code testMode} 필드만 변경한다.
     * IAMPORT 에서 {@code testMode=false} 로 전환 시 settings_json 에 라이브 channelKey 가 없으면 거부(fail-closed).
     *
     * @param tenantId 테넌트 ID
     * @param configId PG 설정 ID
     * @param testMode 테스트 모드 여부
     * @return 갱신된 PG 설정
     * @throws IllegalArgumentException 설정 없음 또는 라이브 channelKey 누락
     */
    TenantPgConfigurationResponse patchTestMode(String tenantId, String configId, Boolean testMode);

    /**
     * 포트원 웹훅 시크릿만 즉시 갱신한다.
     * 전체 PUT 과 달리 승인/상태/testMode 를 변경하지 않고 settings_json 의
     * {@code portoneWebhookSecret} 만 암호화 저장한다.
     *
     * @param tenantId 테넌트 ID
     * @param configId PG 설정 ID
     * @param webhookSecret 웹훅 시크릿 평문 ({@code whsec_} + 표준 Base64, 공백 불가)
     * @return 갱신된 PG 설정 (시크릿 마스킹)
     * @throws IllegalArgumentException 설정 없음, 시크릿 공백, 또는 {@code whsec_}+Base64 형식이 아님.
     *         예외 메시지에는 시크릿 평문을 넣지 않는다.
     */
    TenantPgConfigurationResponse patchWebhookSecret(String tenantId, String configId, String webhookSecret);
    
    /**
     * 테넌트 PG 설정 soft delete.
     *
     * @param tenantId 테넌트 ID
     * @param configId PG 설정 ID
     * @param confirmed ACTIVE 상태 삭제 확인({@code ?confirm=true} 또는 {@code X-Confirm-Delete=true})
     * @throws com.coresolution.consultation.exception.EntityNotFoundException 설정 없음
     * @throws IllegalStateException ACTIVE 인데 confirmed=false
     */
    void deleteConfiguration(String tenantId, String configId, boolean confirmed);
    
    // ==================== 운영 포털 승인 관리 ====================
    
    /**
     * 승인 대기 중인 PG 설정 목록 조회
     */
    List<TenantPgConfigurationResponse> getPendingApprovals(String tenantId, PgProvider pgProvider);
    
    /**
     * PG 설정 승인
     */
    TenantPgConfigurationResponse approveConfiguration(String configId, PgConfigurationApproveRequest request);
    
    /**
     * PG 설정 거부
     */
    TenantPgConfigurationResponse rejectConfiguration(String configId, PgConfigurationRejectRequest request);
    
    /**
     * PG 설정 활성화
     */
    TenantPgConfigurationResponse activateConfiguration(String configId, String activatedBy);
    
    /**
     * PG 설정 비활성화
     */
    TenantPgConfigurationResponse deactivateConfiguration(String configId, String deactivatedBy);
    
    // ==================== PG 연결 테스트 ====================
    
    /**
     * PG 연결 테스트
     */
    ConnectionTestResponse testConnection(String tenantId, String configId);
    
    /**
     * PG 연결 테스트 (승인 전)
     */
    ConnectionTestResponse testConnectionBeforeApproval(String configId);
    
    // ==================== 결제 시스템 통합용 ====================
    
    /**
     * 테넌트의 활성화된 PG 설정 목록 조회
     * 결제 시스템에서 사용할 활성화되고 승인된 PG 설정을 조회
     * 
     * @param tenantId 테넌트 ID
     * @param pgProvider PG 제공자 (선택적, null이면 모든 활성화된 설정 반환)
     * @return 활성화된 PG 설정 목록
     */
    List<TenantPgConfigurationResponse> getActiveConfigurations(String tenantId, PgProvider pgProvider);
    
    /**
     * 테넌트의 특정 PG 제공자에 대한 활성화된 설정 조회
     * 결제 시스템에서 특정 PG 제공자의 설정을 사용할 때 호출
     * 
     * @param tenantId 테넌트 ID
     * @param pgProvider PG 제공자
     * @return 활성화된 PG 설정 상세 (없으면 null)
     */
    TenantPgConfigurationDetailResponse getActiveConfigurationByProvider(String tenantId, PgProvider pgProvider);

    /**
     * 포트원 V2 브라우저 SDK 용 공개 클라이언트 설정(시크릿 제외).
     * ACTIVE+APPROVED IAMPORT 설정이 필요하며, testMode 에 맞는 channelKey 가 없으면 예외.
     *
     * @param tenantId 테넌트 ID
     * @return 클라이언트 설정
     * @throws IllegalStateException ACTIVE IAMPORT 없거나 channelKey/storeId 누락
     */
    PortOneClientConfigResponse getActivePortOneClientConfig(String tenantId);
}

