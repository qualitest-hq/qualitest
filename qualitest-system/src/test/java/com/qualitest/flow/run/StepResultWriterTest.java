package com.qualitest.flow.run;

import com.qualitest.flow.context.FlowRunContext;
import com.qualitest.flow.context.ResolvedRunScenario;
import com.qualitest.project.domain.TestFlowRunStep;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 测 StepResultWriter：run_config 首步序列化。
 * 边界：details 含 scenarioLoaded 与 flowAfter。
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=StepResultWriterTest
 */
class StepResultWriterTest {

    private final StepResultWriter writer = new StepResultWriter();

    /**
     * 前提：ResolvedRunScenario + ctx 含 env/flow。
     * 期望：stepIndex=0、nodeType=run_config；details 含 scenarioLoaded 与 flowAfter（运行时 flow 桶快照）。
     */
    @Test
    @DisplayName("run_config 步写入 scenarioLoaded 与 flowAfter")
    void toRunConfigStepEntity_writesScenarioLoadedAndFlowAfter() {
        ResolvedRunScenario scenario = ResolvedRunScenario.builder()
                .scenarioId("sc-1")
                .scenarioName("冒烟")
                .testProjectEnvId(200L)
                .inSeed(Map.of("loginUser", "admin"))
                .build();
        FlowRunContext ctx = FlowRunContext.builder()
                .env(Map.of("baseUrl", "https://dev.example.com", "token", "t1"))
                .flow(Map.of("loginUser", "admin", "pollAttempt", 0))
                .build();

        TestFlowRunStep step = writer.toRunConfigStepEntity(9001L, scenario, "开发环境", ctx);

        assertEquals(0L, step.getStepIndex());
        assertEquals(StepResultWriter.NODE_TYPE_RUN_CONFIG, step.getNodeType());
        assertEquals(StepResultWriter.NODE_NAME_RUN_CONFIG, step.getNodeName());
        assertEquals("", step.getNodeId());

        var details = writer.parseStepDetails(step.getStepDetails());
        assertTrue(details.containsKey("scenarioLoaded"));
        assertTrue(details.containsKey("flowAfter"));

        var loaded = details.getJSONObject("scenarioLoaded");
        assertEquals("sc-1", loaded.getString("scenarioId"));
        assertEquals("冒烟", loaded.getString("scenarioName"));
        assertEquals("200", loaded.getString("testProjectEnvId"));
        assertEquals("开发环境", loaded.getString("envName"));
        assertNotNull(loaded.getJSONObject("envSnapshot"));
    }
}
