package com.qualitest.flow.contract;

import com.qualitest.flow.model.GraphJson;
import com.qualitest.flow.model.GraphNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 测 FlowContractDefaults：跨类型落库补写与 NO_RETURN 体。
 * 边界：meta.schemaVersion 由建图端写入，本类不再补写；HTTP/子流专属默认见各自测试。
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=FlowContractDefaultsTest
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class FlowContractDefaultsTest {

    /**
     * 前提：返回缺 from、入口缺 maxSteps。
     * 期望：两者均被补齐。
     */
    @Test
    @Order(1)
    @DisplayName("落库补 from / maxSteps")
    void applySaveDefaults_fillsFromAndMaxSteps() {
        GraphNode ret = new GraphNode();
        ret.setId("r1");
        ret.setType("http-return");
        ret.setData(new LinkedHashMap<>());

        GraphNode entry = new GraphNode();
        entry.setId("e1");
        entry.setType("http-entry");
        entry.setData(new LinkedHashMap<>());

        GraphJson graph = new GraphJson();
        graph.setNodes(new ArrayList<>(List.of(entry, ret)));

        assertTrue(FlowContractDefaults.applySaveDefaults(graph));
        assertEquals(FlowContractDefaults.DEFAULT_FROM, ret.getData().get("from"));
        assertEquals(FlowContractDefaults.DEFAULT_MAX_STEPS, entry.getData().get("maxSteps"));
    }

    /**
     * 前提：返回已有 from、入口已有 maxSteps。
     * 期望：无改动。
     */
    @Test
    @Order(2)
    @DisplayName("已有 from / maxSteps 时不改写")
    void applySaveDefaults_noopWhenAlreadyFilled() {
        GraphNode ret = new GraphNode();
        ret.setId("r1");
        ret.setType("http-return");
        ret.setData(new LinkedHashMap<>(Map.of("from", "flow.out")));

        GraphNode entry = new GraphNode();
        entry.setId("e1");
        entry.setType("http-entry");
        entry.setData(new LinkedHashMap<>(Map.of("maxSteps", 50)));

        GraphJson graph = new GraphJson();
        graph.setNodes(new ArrayList<>(List.of(entry, ret)));

        assertFalse(FlowContractDefaults.applySaveDefaults(graph));
        assertEquals("flow.out", ret.getData().get("from"));
        assertEquals(50, entry.getData().get("maxSteps"));
    }

    /**
     * 前提：调用 defaultNoReturnBody。
     * 期望：code/message 为契约常量。
     */
    @Test
    @Order(3)
    @DisplayName("NO_RETURN 业务对象形状")
    void defaultNoReturnBody_shape() {
        Map<String, Object> body = FlowContractDefaults.defaultNoReturnBody();
        assertEquals(FlowContractDefaults.NO_RETURN_CODE, body.get("code"));
        assertEquals(FlowContractDefaults.NO_RETURN_MESSAGE, body.get("message"));
    }
}
