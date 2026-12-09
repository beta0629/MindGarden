package com.coresolution.consultation.controller;

import com.coresolution.consultation.entity.User;
import com.coresolution.consultation.service.HealingContentService;
import com.coresolution.consultation.utils.SessionUtils;
import com.coresolution.core.controller.BaseApiController;
import com.coresolution.core.dto.ApiResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 힐링 컨텐츠 컨트롤러
 * 오늘의 힐링, 유머, 따뜻한 말 등을 GPT로 생성
 * 
 * @author MindGarden
 * @version 1.0.0
 * @since 2025-01-22
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/healing") // 표준화 2025-12-05: 레거시 경로 제거
@RequiredArgsConstructor
public class HealingContentController extends BaseApiController {
    
    private final HealingContentService healingContentService;
    
    /**
     * 오늘의 힐링 컨텐츠 조회.
     *
     * <p>컨텐츠 역할 스코프는 세션 사용자 역할만 사용한다. {@code userRole} 파라미터는 FE 호환용으로
     * 받기만 하고 무시한다.</p>
     *
     * @param category        카테고리 (선택)
     * @param ignoredUserRole 신뢰하지 않는 요청 파라미터 (호환용, 무시)
     * @param session         HTTP 세션
     * @return 힐링 컨텐츠
     */
    @GetMapping("/content")
    public ResponseEntity<ApiResponse<Object>> getHealingContent(
            @RequestParam(required = false) String category,
            @RequestParam(name = "userRole", required = false) String ignoredUserRole,
            HttpSession session) {
        User currentUser = SessionUtils.getCurrentUser(session);
        
        if (currentUser == null) {
            throw new org.springframework.security.access.AccessDeniedException("로그인이 필요합니다.");
        }
        
        String sessionRole = currentUser.getRole().name();
        log.info("💚 힐링 컨텐츠 조회 - 사용자 ID: {}, 역할: {}, ignoredUserRole={}, 카테고리: {}", 
                currentUser.getId(), sessionRole, ignoredUserRole, category);
        
        var content = healingContentService.getHealingContent(sessionRole, category);
        
        return success("힐링 컨텐츠를 성공적으로 조회했습니다.", content);
    }
    
    /**
     * 힐링 컨텐츠 새로고침.
     *
     * <p>컨텐츠 역할 스코프는 세션 사용자 역할만 사용한다. {@code userRole} 파라미터는 FE 호환용으로
     * 받기만 하고 무시한다.</p>
     *
     * @param category        카테고리 (선택)
     * @param ignoredUserRole 신뢰하지 않는 요청 파라미터 (호환용, 무시)
     * @param session         HTTP 세션
     * @return 새 힐링 컨텐츠
     */
    @PostMapping("/refresh")
    public ResponseEntity<ApiResponse<Object>> refreshHealingContent(
            @RequestParam(required = false) String category,
            @RequestParam(name = "userRole", required = false) String ignoredUserRole,
            HttpSession session) {
        User currentUser = SessionUtils.getCurrentUser(session);
        
        if (currentUser == null) {
            throw new org.springframework.security.access.AccessDeniedException("로그인이 필요합니다.");
        }
        
        String sessionRole = currentUser.getRole().name();
        log.info("🔄 힐링 컨텐츠 새로고침 - 사용자 ID: {}, 역할: {}, ignoredUserRole={}, 카테고리: {}", 
                currentUser.getId(), sessionRole, ignoredUserRole, category);
        
        var content = healingContentService.generateNewHealingContent(sessionRole, category);
        
        return success("새로운 힐링 컨텐츠를 생성했습니다.", content);
    }
}
