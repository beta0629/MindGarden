package com.coresolution.consultation.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.coresolution.consultation.repository.CommonCodeRepository;
import com.coresolution.consultation.repository.LegacyRolePermissionRepository;
import com.coresolution.consultation.repository.PermissionRepository;
import com.coresolution.consultation.service.DynamicPermissionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

/**
 * {@code permissionExists} 캐시 — true 만 캐시하고 false(미존재·오류)는 캐시하지 않는다.
 *
 * <p>실제 Spring 캐시 프록시({@link EnableCaching})로 {@code unless} 동작을 확인한다.</p>
 *
 * @author MindGarden
 * @since 2026-12-08
 */
@SpringJUnitConfig(DynamicPermissionServiceImplPermissionExistsCacheTest.CacheTestConfig.class)
@DisplayName("DynamicPermissionServiceImpl — permissionExists 음성 캐시 금지")
class DynamicPermissionServiceImplPermissionExistsCacheTest {

    private static final String CODE = "OPS_SYSTEM_CONFIG";

    @Autowired
    private DynamicPermissionService dynamicPermissionService;

    @Autowired
    private PermissionRepository permissionRepository;

    @Autowired
    private CacheManager cacheManager;

    @BeforeEach
    void setUp() {
        reset(permissionRepository);
        cacheManager.getCacheNames().forEach(name -> cacheManager.getCache(name).clear());
    }

    @Test
    @DisplayName("false 는 캐시되지 않아 시드 후 다음 호출에서 true 로 바뀐다")
    void falseResult_isNotCached() {
        when(permissionRepository.existsByPermissionCode(CODE)).thenReturn(false, true);

        assertThat(dynamicPermissionService.permissionExists(CODE)).isFalse();
        assertThat(dynamicPermissionService.permissionExists(CODE)).isTrue();

        verify(permissionRepository, times(2)).existsByPermissionCode(CODE);
    }

    @Test
    @DisplayName("true 는 캐시되어 재조회하지 않는다")
    void trueResult_isCached() {
        when(permissionRepository.existsByPermissionCode(CODE)).thenReturn(true);

        assertThat(dynamicPermissionService.permissionExists(CODE)).isTrue();
        assertThat(dynamicPermissionService.permissionExists(CODE)).isTrue();

        verify(permissionRepository, times(1)).existsByPermissionCode(CODE);
    }

    @Test
    @DisplayName("조회 오류(false 반환)도 캐시되지 않는다")
    void errorResult_isNotCached() {
        when(permissionRepository.existsByPermissionCode(CODE))
                .thenThrow(new IllegalStateException("db-down"))
                .thenReturn(true);

        assertThat(dynamicPermissionService.permissionExists(CODE)).isFalse();
        assertThat(dynamicPermissionService.permissionExists(CODE)).isTrue();

        verify(permissionRepository, times(2)).existsByPermissionCode(CODE);
    }

    /**
     * {@code @Configuration} 을 붙이지 않는다 — 앱 {@code @ComponentScan} 이 테스트 클래스패스까지 스캔해
     * 전체 {@code @SpringBootTest} 컨텍스트에 {@link DynamicPermissionService} 빈이 중복 등록된다.
     */
    @EnableCaching
    static class CacheTestConfig {

        @Bean
        CacheManager cacheManager() {
            return new ConcurrentMapCacheManager();
        }

        @Bean
        PermissionRepository permissionRepository() {
            return Mockito.mock(PermissionRepository.class);
        }

        @Bean
        DynamicPermissionService dynamicPermissionService(
                PermissionRepository permissionRepository, CacheManager cacheManager) {
            return new DynamicPermissionServiceImpl(
                    permissionRepository,
                    Mockito.mock(LegacyRolePermissionRepository.class),
                    Mockito.mock(Environment.class),
                    Mockito.mock(CommonCodeRepository.class),
                    cacheManager);
        }
    }
}
