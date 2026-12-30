package com.qualitest.flow.openhttp;

import com.qualitest.project.mapper.TestProjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 检查全站 method + path 定位。
 * 只有一个项目占用时返回该项目；多个项目占用同一键时不挑选项目；
 * 未登记 path 和平台保留 path 都视为未占用。
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=OpenHttpRouteRegistryLocateTest
 */
class OpenHttpRouteRegistryLocateTest {

    private TestProjectMapper projectMapper;
    private OpenHttpRouteIndex routeIndex;
    private OpenHttpRouteRegistry registry;

    @BeforeEach
    void setUp() {
        projectMapper = mock(TestProjectMapper.class);
        routeIndex = mock(OpenHttpRouteIndex.class);
        registry = new OpenHttpRouteRegistry(routeIndex, projectMapper);
        when(projectMapper.selectActiveTestProjectIds()).thenReturn(List.of(1L, 2L));
    }

    /**
     * 前提：两个项目里只有项目 1 占用 POST /v3/refund。
     * 期望：判定为已占用，并定位到项目 1。
     */
    @Test
    @DisplayName("全站仅一处占用时定位到该项目")
    void uniqueOccupant_locatesProject() {
        when(routeIndex.occupies(eq(1L), eq("POST"), eq("/v3/refund"))).thenReturn(true);
        when(routeIndex.occupies(eq(2L), eq("POST"), eq("/v3/refund"))).thenReturn(false);

        assertTrue(registry.occupied("POST", "/v3/refund"));
        assertEquals(1L, registry.locateProjectId("POST", "/v3/refund"));
    }

    /**
     * 前提：两个项目都占用 POST /v3/refund。
     * 期望：判定为已占用，但不返回任何一个项目。
     */
    @Test
    @DisplayName("多项目同键不定位")
    void collision_doesNotGuessProject() {
        when(routeIndex.occupies(eq(1L), eq("POST"), eq("/v3/refund"))).thenReturn(true);
        when(routeIndex.occupies(eq(2L), eq("POST"), eq("/v3/refund"))).thenReturn(true);

        assertTrue(registry.occupied("POST", "/v3/refund"));
        assertNull(registry.locateProjectId("POST", "/v3/refund"));
    }

    /**
     * 前提：没有任何项目占用业务 path；另给一条管理面 path。
     * 期望：业务未登记 path 和管理面保留 path 都视为未占用，定位结果为空。
     */
    @Test
    @DisplayName("未登记或保留 path 不占用")
    void unmatchedOrReserved_notOccupied() {
        when(routeIndex.occupies(any(), any(), any())).thenReturn(false);

        assertFalse(registry.occupied("POST", "/v3/refund"));
        assertFalse(registry.occupied("GET", "/project/testProject"));
        assertNull(registry.locateProjectId("POST", "/missing"));
    }
}
