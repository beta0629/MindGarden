import React, { useState, useEffect, useCallback } from 'react';
import ClientCard from '../ui/Card/ClientCard';
import { apiGet } from '../../utils/ajax';
import notificationManager from '../../utils/notification';
import csrfTokenManager from '../../utils/csrfTokenManager';
import '../../styles/main.css';

// T5 표준화 2026-05-21: API 경로 리터럴 → 로컬 상수 (운영 게이트 P0)
const API_SCHEDULES_CLIENT_MAPPING_CHECK = '/api/v1/schedules/client/mapping/check';


/**
 * 내담자 선택 컴포넌트
/**
 * - 결제 승인되고 세션이 남은 내담자만 표시
/**
 * - 드래그 앤 드롭 기능 지원
/**
 * - 세션 정보 표시
/**
 * 
/**
 * @author Core Solution
/**
 * @version 1.0.0
/**
 * @since 2024-12-19
 */
const ClientSelector = ({ 
    clients, 
    selectedConsultant, 
    onClientSelect, 
    selectedClient,
    hideFooterCount = false 
}) => {
    const [clientHistory, setClientHistory] = useState({});
    const [loadingHistory, setLoadingHistory] = useState({});
    const [clientMappings, setClientMappings] = useState({});
    const [loadingMappings, setLoadingMappings] = useState({});
/**
     * 컴포넌트 마운트 시 모든 내담자의 매핑 정보 일괄 로드
     */
    useEffect(() => {
        if (clients && clients.length > 0 && selectedConsultant) {
            console.log('🚀 내담자 매핑 정보 일괄 로드 시작:', clients.length, '명');
            loadAllClientMappings(clients);
        }
    }, [clients, selectedConsultant]);

/**
     * 모든 내담자의 매핑 정보를 일괄 로드
     */
    const loadAllClientMappings = useCallback(async(clientsList) => {
        if (!selectedConsultant) return;
        
        try {
            const consultantId = selectedConsultant.originalId || selectedConsultant.id;
            console.log('📊 모든 내담자 매핑 정보 일괄 로드 시작:', { consultantId, clientCount: clientsList.length });
            
            // 표준화 2025-12-08: /api/v1/admin 경로로 통일
            const response = await fetch(`/api/v1/admin/mappings/consultant/${consultantId}/clients`, {
                method: 'GET',
                headers: {
                    'Content-Type': 'application/json'
                },
                credentials: 'include'
            });

            if (response.ok) {
                const responseData = await response.json();
                console.log('📊 API 응답 데이터:', responseData);
                
                // ApiResponse 래퍼 처리: { success: true, data: { mappings: [...], count: N } }
                let mappingsData = [];
                if (responseData && responseData.data) {
                    if (responseData.data.mappings && Array.isArray(responseData.data.mappings)) {
                        mappingsData = responseData.data.mappings;
                    } else if (Array.isArray(responseData.data)) {
                        mappingsData = responseData.data;
                    }
                } else if (Array.isArray(responseData)) {
                    mappingsData = responseData;
                }
                
                
                const mappingsByClientId = {};
                mappingsData.forEach(mapping => {
                    const clientId = mapping.clientId || mapping.client?.id;
                    if (clientId) {
                        mappingsByClientId[clientId] = {
                            hasMapping: true,
                            remainingSessions: mapping.remainingSessions || 0,
                            packageName: mapping.displayPackageName || mapping.packageName || '기본 패키지',
                            // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. getCommonCodes('STATUS_GROUP') 사용
                            mappingStatus: mapping.status || 'ACTIVE',
                            lastSessionDate: mapping.lastSessionDate,
                            totalSessions: mapping.totalSessions || 0,
                            mappingId: mapping.id
                        };
                    }
                });
                
                const allClientMappings = {};
                clientsList.forEach(client => {
                    const clientId = client.originalId || client.id;
                    // 패키지 회기 배분 내담자: 본인 매핑은 없지만 배분 몫으로 예약 가능
                    const allocatedInfo = !mappingsByClientId[clientId] && client.allocated
                        ? {
                            hasMapping: true,
                            remainingSessions: client.remainingSessions || 0,
                            packageName: client.packageName || '',
                            mappingStatus: 'ACTIVE',
                            lastSessionDate: null,
                            totalSessions: client.totalSessions || 0,
                            mappingId: client.mappingId
                        }
                        : null;
                    allClientMappings[clientId] = mappingsByClientId[clientId] || allocatedInfo || {
                        hasMapping: false,
                        remainingSessions: 0,
                        packageName: '매핑 없음',
                        // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. getCommonCodes('STATUS_GROUP') 사용
                        mappingStatus: 'INACTIVE',
                        lastSessionDate: null,
                        totalSessions: 0
                    };
                });
                
                setClientMappings(allClientMappings);
                console.log('📊 모든 내담자 매핑 정보 일괄 로드 완료:', allClientMappings);
            } else {
                console.error('❌ 매핑 정보 일괄 조회 실패:', response.status);
                const defaultMappings = {};
                clientsList.forEach(client => {
                    const clientId = client.originalId || client.id;
                    defaultMappings[clientId] = {
                        hasMapping: false,
                        remainingSessions: 0,
                        packageName: '확인 불가',
                        // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. getCommonCodes('STATUS_GROUP') 사용
                        mappingStatus: 'INACTIVE',
                        lastSessionDate: null,
                        totalSessions: 0
                    };
                });
                setClientMappings(defaultMappings);
            }
        } catch (error) {
            console.error('❌ 내담자 매핑 정보 일괄 로드 오류:', error);
            const defaultMappings = {};
            clientsList.forEach(client => {
                const clientId = client.originalId || client.id;
                defaultMappings[clientId] = {
                    hasMapping: false,
                    remainingSessions: 0,
                    packageName: '확인 불가',
                    // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. getCommonCodes('STATUS_GROUP') 사용
                    mappingStatus: 'INACTIVE',
                    lastSessionDate: null,
                    totalSessions: 0
                };
            });
            setClientMappings(defaultMappings);
        }
    }, [selectedConsultant]);

/**
     * 개별 내담자 매핑 정보 로드 (필요시에만 사용)
     */
    const loadClientMapping = useCallback(async(client) => {
        const clientId = client.originalId || client.id;
        
        if (clientMappings[clientId] || loadingMappings[clientId]) {
            return; // 이미 로드되었거나 로딩 중
        }

        try {
            setLoadingMappings(prev => ({ ...prev, [clientId]: true }));
            console.log('🔍 내담자 매핑 정보 로드 시작:', { clientId, consultantId: selectedConsultant?.originalId || selectedConsultant?.id });
            
            const mappingInfo = await getClientMappingInfo(client);
            
            console.log('📊 내담자 매핑 정보 로드 완료:', mappingInfo);
            setClientMappings(prev => ({ ...prev, [clientId]: mappingInfo }));
        } catch (error) {
            console.error('❌ 내담자 매핑 정보 로드 오류:', error);
            setClientMappings(prev => ({ 
                ...prev, 
                [clientId]: {
                    hasMapping: false,
                    remainingSessions: 0,
                    packageName: '확인 불가',
                    // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. getCommonCodes('STATUS_GROUP') 사용
                    mappingStatus: 'INACTIVE',
                    lastSessionDate: null,
                    totalSessions: 0
                }
            }));
        } finally {
            setLoadingMappings(prev => ({ ...prev, [clientId]: false }));
        }
    }, [clientMappings, loadingMappings, selectedConsultant]);

/**
     * 내담자 상담 히스토리 조회
     */
    const loadClientHistory = async(client) => {
        const clientId = client.originalId || client.id;
        const displayId = client.id; // 표시용 ID (client-34-22 형태)
        
        if (clientHistory[displayId] || loadingHistory[displayId]) {
            return; // 이미 로드되었거나 로딩 중
        }

        try {
            setLoadingHistory(prev => ({ ...prev, [displayId]: true }));
            console.log('📋 내담자 히스토리 조회 시작:', { displayId, clientId });
            
            const response = await apiGet(`/api/v1/consultations/client/${clientId}/history`);
            // apiGet unwrap → 히스토리 페이로드를 직접 사용 (response.success 게이트 금지)
            if (response != null && response.success !== false) {
                const historyPayload = response.data !== undefined ? response.data : response;
                console.log('📋 내담자 히스토리 조회 완료:', historyPayload);
                setClientHistory(prev => ({ ...prev, [displayId]: historyPayload }));
            } else {
                console.warn('📋 내담자 히스토리 조회 실패:', response?.message);
            }
        } catch (error) {
            console.error('📋 내담자 히스토리 조회 오류:', error);
        } finally {
            setLoadingHistory(prev => ({ ...prev, [displayId]: false }));
        }
    };

/**
     * 내담자와 상담사 간의 매핑 확인
     */
    const getClientMappingInfo = async(client) => {
        const API_ENDPOINTS = {
            CHECK_MAPPING: API_SCHEDULES_CLIENT_MAPPING_CHECK
        };
        const MESSAGES = {
            NO_MAPPING: '매핑이 설정되지 않은 내담자입니다.',
            NO_SESSIONS: '남은 세션이 없는 내담자입니다.'
        };
        const MAPPING_STATUS = {
            // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. getCommonCodes('STATUS_GROUP') 사용
            ACTIVE: 'ACTIVE',
            // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. getCommonCodes('STATUS_GROUP') 사용
            INACTIVE: 'INACTIVE'
        };
        
        try {
            console.log('🔍 매핑 정보 확인 시작:', {
                clientId: client.originalId || client.id,
                consultantId: selectedConsultant?.originalId || selectedConsultant?.id,
                apiEndpoint: API_ENDPOINTS.CHECK_MAPPING
            });
            
            const requestBody = {
                clientId: client.originalId || client.id,
                consultantId: selectedConsultant?.originalId || selectedConsultant?.id
            };
            
            console.log('📤 요청 데이터:', requestBody);
            
            const response = await csrfTokenManager.post(API_ENDPOINTS.CHECK_MAPPING, requestBody);

            console.log('📥 응답 상태:', response.status, response.statusText);
            
            if (!response.ok) {
                throw new Error(`HTTP ${response.status}: ${response.statusText}`);
            }

            const data = await response.json();
            console.log('📊 응답 데이터:', data);

            if (data.success) {
                console.log('매핑 정보 확인 성공:', data.data);
                return {
                    hasMapping: data.data.hasMapping,
                    remainingSessions: data.data.remainingSessions || 0,
                    packageName: data.data.displayPackageName || data.data.packageName || '기본 패키지',
                    // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. getCommonCodes('STATUS_GROUP') 사용
                    mappingStatus: data.data.mappingStatus || MAPPING_STATUS.ACTIVE,
                    lastSessionDate: data.data.lastSessionDate,
                    totalSessions: data.data.totalSessions || 0,
                    paymentTiming: data.data.paymentTiming ?? null,
                    engagementType: data.data.engagementType ?? data.data.mappingEngagementType ?? null
                };
            } else {
                console.warn('매핑 정보 확인 실패:', data.message);
                return {
                    hasMapping: false,
                    remainingSessions: 0,
                    packageName: '매핑 없음',
                    // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. getCommonCodes('STATUS_GROUP') 사용
                    mappingStatus: MAPPING_STATUS.INACTIVE,
                    lastSessionDate: null,
                    totalSessions: 0
                };
            }
        } catch (error) {
            console.error('매핑 정보 확인 오류:', error);
            console.error('오류 상세:', error.message);
            return {
                hasMapping: false,
                remainingSessions: 0,
                packageName: '확인 불가',
                // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. getCommonCodes('STATUS_GROUP') 사용
                mappingStatus: MAPPING_STATUS.INACTIVE,
                lastSessionDate: null,
                totalSessions: 0
            };
        }
    };

/**
     * 세션 상태 배지 색상
     */
    const getSessionBadgeColor = (remainingSessions) => {
        if (remainingSessions <= 1) return 'danger';
        if (remainingSessions <= 3) return 'warning';
        return 'success';
    };

/**
     * 내담자 카드 클릭 핸들러
     */
    const handleClientClick = async(client) => {
        const MESSAGES = {
            NO_MAPPING: '매핑이 설정되지 않은 내담자입니다.',
            NO_SESSIONS: '남은 세션이 없는 내담자입니다.'
        };
        
        try {
            const mappingInfo = await getClientMappingInfo(client);
            
            if (!mappingInfo.hasMapping) {
                notificationManager.error(MESSAGES.NO_MAPPING);
                return;
            }
            
            if (mappingInfo.remainingSessions <= 0) {
                notificationManager.error(MESSAGES.NO_SESSIONS);
                return;
            }
            
            const clientWithMapping = {
                ...client,
                mappingInfo
            };
            
            onClientSelect(clientWithMapping);
        } catch (error) {
            console.error('내담자 선택 오류:', error);
            notificationManager.error('내담자 선택 중 오류가 발생했습니다.');
        }
    };

/**
     * 드래그 시작 핸들러
     */
    const handleDragStart = (e, client) => {
        e.dataTransfer.setData('text/plain', JSON.stringify({
            id: client.id,
            type: 'client',
            data: client
        }));
        e.dataTransfer.effectAllowed = 'move';
    };

    if (!clients || clients.length === 0) {
        return (
            <div className="client-selector">
                <div className="no-clients">
                    <div className="no-clients-icon" aria-hidden="true"></div>
                    <p>사용 가능한 내담자가 없습니다.</p>
                    <small>결제가 승인되고 세션이 남은 내담자가 없습니다.</small>
                </div>
            </div>
        );
    }

    return (
        <div className="client-selector">
            <div className="mg-client-cards-grid mg-client-cards-grid--detailed mg-client-cards-grid--schedule-client">
                {clients.map(client => {
                    const clientId = client.originalId || client.id;
                    const mappingInfo = clientMappings[clientId] || {
                        hasMapping: false,
                        remainingSessions: 0,
                        packageName: loadingMappings[clientId] ? '로딩 중' : '확인 중',
                        // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. getCommonCodes('STATUS_GROUP') 사용
                        mappingStatus: 'INACTIVE',
                        lastSessionDate: null,
                        totalSessions: 0
                    };
                    
                    console.log(`🔍 내담자 ${client.name} (ID: ${clientId}) 매핑 정보:`, {
                        mappingInfo,
                        clientMappings: clientMappings[clientId],
                        loadingMappings: loadingMappings[clientId]
                    });
                    
                    const isSelected = selectedClient?.id === client.id;
                    const isAvailable = mappingInfo.hasMapping && mappingInfo.remainingSessions > 0;
                    
                    return (
                        <ClientCard
                            key={client.id}
                            client={{
                                ...client,
                                // ⚠️ 표준화 2025-12-05: 하드코딩된 상태값을 공통코드에서 동적 조회하세요. getCommonCodes('STATUS_GROUP') 사용
                                status: isAvailable ? 'ACTIVE' : 'INACTIVE',
                                totalSessions: mappingInfo.totalSessions || 0,
                                completedSessions: (mappingInfo.totalSessions || 0) - (mappingInfo.remainingSessions || 0),
                                lastConsultationDate: mappingInfo.lastSessionDate,
                                consultantName: selectedConsultant?.name,
                                paymentTiming: mappingInfo.paymentTiming ?? client.paymentTiming,
                                engagementType: mappingInfo.engagementType ?? client.engagementType
                            }}
                            onClick={() => handleClientClick(client)}
                            selected={isSelected}
                            draggable={isAvailable}
                            variant="detailed"
                            showActions={true}
                            showProgress={true}
                            className={!isAvailable ? 'mg-client-card--unavailable' : ''}
                            scheduleClientSelectMode
                            selectDisabled={!isAvailable}
                        />
                    );
                })}
            </div>

            {!hideFooterCount && (
                <div className="client-count">
                    총 {clients.length}명의 내담자
                </div>
            )}
        </div>
    );
};

export default ClientSelector;
