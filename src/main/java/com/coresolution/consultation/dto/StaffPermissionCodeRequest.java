package com.coresolution.consultation.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 센터 STAFF 단일 권한 부여·회수 요청.
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StaffPermissionCodeRequest {

    /** 카탈로그 권한 코드 (예: USER_MANAGE) */
    private String permissionCode;
}
