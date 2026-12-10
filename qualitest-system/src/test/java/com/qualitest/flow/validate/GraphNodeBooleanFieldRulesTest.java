package com.qualitest.flow.validate;

import com.qualitest.ai.scenario.flow.FlowDesignNodeDataKeys;
import com.qualitest.flow.model.FlowNodeType;
import com.qualitest.flow.model.GraphNode;
import com.qualitest.flow.run.GraphNodeAlwaysRunSupport;
import com.qualitest.flow.snapshot.GraphNodeSnapshotSupport;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 测 GraphNodeBooleanFieldRules：alwaysRun / snapshotBefore 的类型白名单、脏值收布尔、运行时只认布尔 true。
 * 边界：纯函数，无 Spring / DB；含穷举允许 type、入口禁止、非布尔报错、
 * AI 白名单含 alwaysRun 的 type 集合须等于 ALWAYS_RUN_ALLOWED_TYPES。
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=GraphNodeBooleanFieldRulesTest
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class GraphNodeBooleanFieldRulesTest {

    /** 期望的 alwaysRun 允许 type 全集；用来锁死 ALWAYS_RUN_ALLOWED_TYPES 不被悄悄改掉 */
    private static final Set<String> EXPECTED_ALWAYS_RUN_TYPES = Set.of(
            "http", "http-external", "script", "assign", "subflow", "delay", "assert", "condition",
            "input", "pluginAction", "http-return", "subflow-return");

    /** 入口类 type：不允许挂 alwaysRun */
    private static final Set<String> ENTRY_TYPES = Set.of(
            "scenario-entry", "http-entry", "subflow-entry", "tcp-entry");

    /**
     * 前提：HTTP 上 alwaysRun 为 "true" / 1 / "false" / 0。
     * 期望：收成真正布尔；无法识别的 "yes" 保持原样。
     */
    @Test
    @Order(1)
    @DisplayName("coerce 常见脏值为布尔")
    void coerceForNodeType_commonDirtyValues() {
        Map<String, Object> data = new HashMap<>();
        data.put(GraphNodeAlwaysRunSupport.KEY_ALWAYS_RUN, "true");
        GraphNodeBooleanFieldRules.coerceForNodeType("http", data);
        assertEquals(Boolean.TRUE, data.get(GraphNodeAlwaysRunSupport.KEY_ALWAYS_RUN));

        data.put(GraphNodeAlwaysRunSupport.KEY_ALWAYS_RUN, 1);
        GraphNodeBooleanFieldRules.coerceForNodeType("http", data);
        assertEquals(Boolean.TRUE, data.get(GraphNodeAlwaysRunSupport.KEY_ALWAYS_RUN));

        data.put(GraphNodeSnapshotSupport.KEY_SNAPSHOT_BEFORE, "false");
        GraphNodeBooleanFieldRules.coerceForNodeType("http", data);
        assertEquals(Boolean.FALSE, data.get(GraphNodeSnapshotSupport.KEY_SNAPSHOT_BEFORE));

        data.put(GraphNodeAlwaysRunSupport.KEY_ALWAYS_RUN, "yes");
        GraphNodeBooleanFieldRules.coerceForNodeType("http", data);
        assertEquals("yes", data.get(GraphNodeAlwaysRunSupport.KEY_ALWAYS_RUN));
    }

    /**
     * 前提：入口节点（scenario-entry）带 alwaysRun="true"。
     * 期望：不 coerce（入口不允许）；校验报不允许设置。
     */
    @Test
    @Order(2)
    @DisplayName("非法节点类型不 coerce 且校验报错")
    void disallowedType_noCoerce_validateError() {
        Map<String, Object> data = new HashMap<>();
        data.put(GraphNodeAlwaysRunSupport.KEY_ALWAYS_RUN, "true");
        GraphNodeBooleanFieldRules.coerceForNodeType("scenario-entry", data);
        assertEquals("true", data.get(GraphNodeAlwaysRunSupport.KEY_ALWAYS_RUN));

        List<String> errors = new ArrayList<>();
        GraphNodeBooleanFieldRules.validate("nodes[0]", "scenario-entry", data, errors);
        assertFalse(errors.isEmpty());
        assertTrue(errors.get(0).contains("不允许设置"));
    }

    /**
     * 前提：tryCoerceBoolean 边界输入。
     * 期望：true/false 族可识别；其它返回 null。
     */
    @Test
    @Order(3)
    @DisplayName("tryCoerceBoolean 边界")
    void tryCoerceBoolean_edges() {
        assertEquals(Boolean.TRUE, GraphNodeBooleanFieldRules.tryCoerceBoolean("TRUE"));
        assertEquals(Boolean.FALSE, GraphNodeBooleanFieldRules.tryCoerceBoolean(0));
        assertNull(GraphNodeBooleanFieldRules.tryCoerceBoolean("maybe"));
        assertNull(GraphNodeBooleanFieldRules.tryCoerceBoolean(2));
    }

    /**
     * 前提：ALWAYS_RUN_ALLOWED_TYPES 当前取值。
     * 期望：恰好等于 EXPECTED_ALWAYS_RUN_TYPES（http/script/assign/subflow/delay/assert/condition/input/pluginAction/http-return/subflow-return）。
     */
    @Test
    @Order(4)
    @DisplayName("alwaysRun 允许集锁死全部业务与返回 type")
    void alwaysRunAllowedTypes_lockedSet() {
        assertEquals(EXPECTED_ALWAYS_RUN_TYPES, GraphNodeBooleanFieldRules.ALWAYS_RUN_ALLOWED_TYPES);
    }

    /**
     * 前提：每个允许 type 带 alwaysRun true/false。
     * 期望：无「不允许设置」。
     */
    @Test
    @Order(5)
    @DisplayName("允许 type 挂 alwaysRun 不报不允许")
    void alwaysRun_allowedTypes_noDisallowError() {
        for (String type : GraphNodeBooleanFieldRules.ALWAYS_RUN_ALLOWED_TYPES) {
            for (Boolean value : List.of(Boolean.TRUE, Boolean.FALSE)) {
                Map<String, Object> data = new HashMap<>();
                data.put(GraphNodeAlwaysRunSupport.KEY_ALWAYS_RUN, value);
                List<String> errors = new ArrayList<>();
                GraphNodeBooleanFieldRules.validate("nodes[0]", type, data, errors);
                assertTrue(
                        errors.stream().noneMatch(e -> e.contains("不允许设置")),
                        () -> type + " value=" + value + " errors=" + errors);
            }
        }
    }

    /**
     * 前提：入口与协议 entry 带 alwaysRun=true。
     * 期望：均报不允许设置。
     */
    @Test
    @Order(6)
    @DisplayName("入口 type 挂 alwaysRun 必报错")
    void alwaysRun_entryTypes_disallowed() {
        for (String type : ENTRY_TYPES) {
            Map<String, Object> data = new HashMap<>();
            data.put(GraphNodeAlwaysRunSupport.KEY_ALWAYS_RUN, Boolean.TRUE);
            List<String> errors = new ArrayList<>();
            GraphNodeBooleanFieldRules.validate("nodes[0]", type, data, errors);
            assertTrue(
                    errors.stream().anyMatch(e -> e.contains("不允许设置")),
                    () -> type + " errors=" + errors);
        }
    }

    /**
     * 前提：允许 type 上 alwaysRun 为字符串 "true" / 数字 1（未 normalize）。
     * 期望：报须为 JSON 布尔。
     */
    @Test
    @Order(7)
    @DisplayName("非布尔 alwaysRun 报须为 JSON 布尔")
    void alwaysRun_nonBoolean_typeError() {
        Map<String, Object> data = new HashMap<>();
        data.put(GraphNodeAlwaysRunSupport.KEY_ALWAYS_RUN, "true");
        List<String> errors = new ArrayList<>();
        GraphNodeBooleanFieldRules.validate("nodes[0]", "http", data, errors);
        assertTrue(errors.stream().anyMatch(e -> e.contains("须为 JSON 布尔")));

        data.put(GraphNodeAlwaysRunSupport.KEY_ALWAYS_RUN, 1);
        errors.clear();
        GraphNodeBooleanFieldRules.validate("nodes[0]", "assert", data, errors);
        assertTrue(errors.stream().anyMatch(e -> e.contains("须为 JSON 布尔")));
    }

    /**
     * 前提：遍历全部 FlowNodeType，收集 AI 白名单含 alwaysRun 的 type。
     * 期望：该集合等于 ALWAYS_RUN_ALLOWED_TYPES（白名单可写 alwaysRun 的 type 必须也是校验允许挂的 type）。
     */
    @Test
    @Order(8)
    @DisplayName("AI 白名单含 alwaysRun 的 type 等于校验允许集")
    void alwaysRun_keysIntersectRules() {
        Set<String> keysWithAlwaysRun = new HashSet<>();
        for (FlowNodeType type : FlowNodeType.values()) {
            String code = type.getCode();
            if (FlowDesignNodeDataKeys.allowedFor(code).contains(GraphNodeAlwaysRunSupport.KEY_ALWAYS_RUN)) {
                keysWithAlwaysRun.add(code);
            }
        }
        assertEquals(GraphNodeBooleanFieldRules.ALWAYS_RUN_ALLOWED_TYPES, keysWithAlwaysRun);
    }

    /**
     * 前提：节点 data.alwaysRun 分别为 true / false / "true" / 1 / 缺省。
     * 期望：仅 Boolean.TRUE 时 isAlwaysRun 为真。
     */
    @Test
    @Order(9)
    @DisplayName("isAlwaysRun 仅认 Boolean.TRUE")
    void isAlwaysRun_onlyBooleanTrue() {
        assertTrue(GraphNodeAlwaysRunSupport.isAlwaysRun(nodeWithAlwaysRun(Boolean.TRUE)));
        assertFalse(GraphNodeAlwaysRunSupport.isAlwaysRun(nodeWithAlwaysRun(Boolean.FALSE)));
        assertFalse(GraphNodeAlwaysRunSupport.isAlwaysRun(nodeWithAlwaysRun("true")));
        assertFalse(GraphNodeAlwaysRunSupport.isAlwaysRun(nodeWithAlwaysRun(1)));
        assertFalse(GraphNodeAlwaysRunSupport.isAlwaysRun(nodeWithAlwaysRun(null)));
        GraphNode empty = new GraphNode();
        empty.setData(new HashMap<>());
        assertFalse(GraphNodeAlwaysRunSupport.isAlwaysRun(empty));
    }

    private static GraphNode nodeWithAlwaysRun(Object value) {
        GraphNode node = new GraphNode();
        Map<String, Object> data = new HashMap<>();
        if (value != null) {
            data.put(GraphNodeAlwaysRunSupport.KEY_ALWAYS_RUN, value);
        }
        node.setData(data);
        return node;
    }
}
