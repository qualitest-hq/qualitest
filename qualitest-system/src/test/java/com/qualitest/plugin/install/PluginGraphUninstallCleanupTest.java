package com.qualitest.plugin.install;

import com.qualitest.flow.model.GraphJson;
import com.qualitest.flow.model.GraphNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 测 PluginGraphUninstallCleanup：就地删插件步骤与边、可选清 snapshotBefore，以及文本粗筛。
 *
 * 边界：无关插件保留；不清快照时 snapshotBefore 不动；无关图粗筛不命中。
 *
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=PluginGraphUninstallCleanupTest
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class PluginGraphUninstallCleanupTest {

    /**
     * 前提：图含目标插件步骤、无关插件步骤、一条指向目标的边，以及 http 上 snapshotBefore=true。
     * 期望：删掉目标节点与边；清快照时 http 勾选变 false；无关插件保留。
     */
    @Test
    @Order(1)
    @DisplayName("删插件步骤与边并清 snapshotBefore")
    void strip_removesActionsAndSnapshots() {
        GraphJson g = GraphJson.parse("""
                {
                  "nodes": [
                    {"id":"a","type":"pluginAction","name":"x","data":{"pluginId":"qualitest.x","capability":"a"}},
                    {"id":"b","type":"pluginAction","name":"y","data":{"pluginId":"qualitest.y","capability":"b"}},
                    {"id":"h","type":"http","name":"h","data":{"snapshotBefore":true}}
                  ],
                  "edges": [
                    {"id":"e1","source":"a","target":"h"},
                    {"id":"e2","source":"b","target":"h"}
                  ]
                }
                """);
        PluginGraphUninstallCleanup.Removed r = PluginGraphUninstallCleanup.strip(g, "qualitest.x", true);
        assertTrue(r.any());
        assertEquals(1, r.removedPluginActions());
        assertEquals(1, r.clearedSnapshots());
        assertEquals(2, g.getNodes().size());
        assertEquals(1, g.getEdges().size());
        assertEquals("e2", g.getEdges().get(0).getId());
        GraphNode http = g.getNodes().stream().filter(n -> "h".equals(n.getId())).findFirst().orElseThrow();
        assertEquals(false, http.getData().get("snapshotBefore"));
    }

    /**
     * 前提：图无目标插件；不清快照。
     * 期望：无改动，snapshotBefore 仍为 true。
     */
    @Test
    @Order(2)
    @DisplayName("无关图不改写")
    void strip_noop() {
        GraphJson g = GraphJson.parse("""
                {"nodes":[{"id":"h","type":"http","name":"h","data":{"snapshotBefore":true}}],"edges":[]}
                """);
        PluginGraphUninstallCleanup.Removed r = PluginGraphUninstallCleanup.strip(g, "qualitest.x", false);
        assertFalse(r.any());
        assertEquals(true, g.getNodes().get(0).getData().get("snapshotBefore"));
    }

    /**
     * 前提：图文本既不含插件 id，也不含 snapshotBefore。
     * 期望：粗筛不命中；含插件 id 时命中；仅含快照键时只在需清快照时命中。
     */
    @Test
    @Order(3)
    @DisplayName("文本粗筛")
    void mayNeedCleanup() {
        assertFalse(PluginGraphUninstallCleanup.mayNeedCleanup("{\"nodes\":[]}", "qualitest.x", true));
        assertTrue(PluginGraphUninstallCleanup.mayNeedCleanup("{\"pluginId\":\"qualitest.x\"}", "qualitest.x", false));
        String snap = "{\"snapshotBefore\":true}";
        assertFalse(PluginGraphUninstallCleanup.mayNeedCleanup(snap, "qualitest.x", false));
        assertTrue(PluginGraphUninstallCleanup.mayNeedCleanup(snap, "qualitest.x", true));
    }
}
