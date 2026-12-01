package com.qualitest.flow.subflow;

import com.qualitest.flow.model.GraphJson;
import com.qualitest.flow.model.GraphMeta;
import com.qualitest.flow.model.GraphNode;
import com.qualitest.flow.model.GraphNodePosition;
import com.qualitest.flow.model.GraphRunScenario;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 测 SubflowInputSuggestSupport：按子流入口 inputDecl 建议子流 inputs。
 * 边界：无场景、空 inSeed、无子流入口（场景入口的 inSeed 不再回落）。
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=SubflowInputSuggestSupportTest
 */
class SubflowInputSuggestSupportTest {

  @Test
  @DisplayName("建议 inputs：来自子流入口 inputDecl")
  void suggestInputMappings_fromInputDecl() {
    // 前提：子流入口声明 username/password 两条扁平入参
    // 期望：按声明顺序建议两条 inputs，值为对应流程变量占位符
    Map<String, Object> data = new HashMap<>();
    data.put(
        "inputDecl",
        List.of(
            Map.of("name", "username", "type", "string", "required", true),
            Map.of("name", "password", "type", "string", "required", true)));

    GraphJson graph =
        GraphJson.builder()
            .meta(GraphMeta.builder().build())
            .nodes(
                List.of(
                    GraphNode.builder()
                        .id("sub-entry")
                        .type("subflow-entry")
                        .name("子流入口")
                        .position(GraphNodePosition.builder().x(0).y(0).build())
                        .data(data)
                        .build()))
            .build();

    List<Map<String, String>> mappings = SubflowInputSuggestSupport.suggestInputMappings(graph);
    assertEquals(2, mappings.size());
    assertEquals("username", mappings.get(0).get("name"));
    assertEquals("{{flow.username}}", mappings.get(0).get("value"));
    assertEquals("password", mappings.get(1).get("name"));
  }

  /**
   * 前提：只有场景入口，其首条场景带 inSeed。
   * 期望：不给建议——子流输入只认子流入口 inputDecl，不再回落到场景 inSeed。
   */
  @Test
  @DisplayName("建议 inputs：场景 inSeed 不再回落")
  void suggestInputMappings_ignoresScenarioInSeed() {
    Map<String, Object> data = new HashMap<>();
    data.put(
        "scenarios",
        List.of(
            GraphRunScenario.builder()
                .id("sc-1")
                .name("默认")
                .inSeed(Map.of("orderId", "o-1"))
                .build()));

    GraphJson graph =
        GraphJson.builder()
            .meta(GraphMeta.builder().build())
            .nodes(
                List.of(
                    GraphNode.builder()
                        .id("entry")
                        .type("scenario-entry")
                        .name("入口")
                        .position(GraphNodePosition.builder().x(0).y(0).build())
                        .data(data)
                        .build()))
            .build();

    assertTrue(SubflowInputSuggestSupport.suggestInputMappings(graph).isEmpty());
  }

  @Test
  @DisplayName("建议 inputs：无节点时为空")
  void suggestInputMappings_emptyWhenNoNode() {
    GraphJson graph = GraphJson.builder().meta(GraphMeta.builder().build()).nodes(List.of()).build();
    assertTrue(SubflowInputSuggestSupport.suggestInputMappings(graph).isEmpty());
  }
}
