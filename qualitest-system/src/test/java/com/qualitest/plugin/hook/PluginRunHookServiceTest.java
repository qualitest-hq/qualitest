package com.qualitest.plugin.hook;

import com.alibaba.fastjson2.JSONObject;
import com.qualitest.flow.run.StepResultWriter;
import com.qualitest.plugin.PluginErrorCode;
import com.qualitest.plugin.PluginException;
import com.qualitest.plugin.manifest.PluginHookName;
import com.qualitest.project.domain.TestProjectEnv;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;

/**
 * 测 PluginRunHookService：跑前参数生成与跑后结局透传。
 *
 * 边界：seed.apply 缺 scenarioId 拒跑；clock.set 缺 prepareAt 拒跑；其它能力缺 scenarioId 传空参数；
 * autoReset=false 传 noReset；跑前不传 runOutcome，跑后透传 runOutcome 且无参数工厂。
 *
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=PluginRunHookServiceTest
 */
@ExtendWith(MockitoExtension.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class PluginRunHookServiceTest {

    @Mock
    private PluginHookRunner hookRunner;

    private final TestProjectEnv env = TestProjectEnv.builder().testProjectEnvId(1L).testProjectId(2L).build();

    /** 触发一次跑前调度，截获实际使用的参数工厂，便于单测直接喂 config。 */
    private PluginHookRunner.ArgsFactory capturePrepareArgs() {
        new PluginRunHookService(hookRunner, new StepResultWriter()).runPrepare(env, 9L, s -> { });
        ArgumentCaptor<PluginHookRunner.ArgsFactory> cap = ArgumentCaptor.forClass(PluginHookRunner.ArgsFactory.class);
        verify(hookRunner).run(eq(env), eq(9L), eq(PluginHookName.ON_RUN_PREPARE), cap.capture(), isNull(), any());
        return cap.getValue();
    }

    /**
     * 前提：config 含 scenarioId 且 autoReset=false。
     * 期望：参数含 scenarioId（去空白）与 noReset=true。
     */
    @Test
    @Order(1)
    @DisplayName("跑前参数：scenarioId 与 noReset")
    void prepareArgs_scenarioAndNoReset() {
        Map<String, Object> args = capturePrepareArgs().build("p.seed", "seed.apply",
                JSONObject.of("scenarioId", " s1 ", "autoReset", false));
        assertEquals("s1", args.get("scenarioId"));
        assertEquals(true, args.get("noReset"));
    }

    /**
     * 前提：config 无 scenarioId。
     * 期望：seed.apply 抛 CONFIG_SCHEMA_INVALID；其它能力得空参数。
     */
    @Test
    @Order(2)
    @DisplayName("跑前参数：seed.apply 缺 scenarioId 拒跑")
    void prepareArgs_seedRequiresScenario() {
        PluginHookRunner.ArgsFactory factory = capturePrepareArgs();
        PluginException ex = assertThrows(PluginException.class,
                () -> factory.build("p.seed", "seed.apply", new JSONObject()));
        assertEquals(PluginErrorCode.CONFIG_SCHEMA_INVALID, ex.getErrorCode());
        assertTrue(factory.build("p.other", "x.reset", new JSONObject()).isEmpty());
    }

    /**
     * 前提：config 含 prepareAt（两侧空白）。
     * 期望：clock.set 参数 at 为去空白后的绝对时间。
     */
    @Test
    @Order(3)
    @DisplayName("跑前参数：clock.set 取 prepareAt 为 at")
    void prepareArgs_clockSetUsesPrepareAt() {
        Map<String, Object> args = capturePrepareArgs().build("p.clock", "clock.set",
                JSONObject.of("prepareAt", " 2030-01-01T00:00:00+08:00 "));
        assertEquals("2030-01-01T00:00:00+08:00", args.get("at"));
    }

    /**
     * 前提：config 无 prepareAt。
     * 期望：clock.set 抛 CONFIG_SCHEMA_INVALID。
     */
    @Test
    @Order(4)
    @DisplayName("跑前参数：clock.set 缺 prepareAt 拒跑")
    void prepareArgs_clockSetRequiresPrepareAt() {
        PluginHookRunner.ArgsFactory factory = capturePrepareArgs();
        PluginException ex = assertThrows(PluginException.class,
                () -> factory.build("p.clock", "clock.set", new JSONObject()));
        assertEquals(PluginErrorCode.CONFIG_SCHEMA_INVALID, ex.getErrorCode());
    }

    /**
     * 前提：跑后挂点，结局 aborted。
     * 期望：透传 runOutcome，无参数工厂。
     */
    @Test
    @Order(5)
    @DisplayName("跑后透传 runOutcome")
    void finalize_passesOutcome() {
        new PluginRunHookService(hookRunner, new StepResultWriter()).runFinalize(env, 9L, "aborted", s -> { });
        verify(hookRunner).run(eq(env), eq(9L), eq(PluginHookName.ON_RUN_FINALIZE), isNull(), eq("aborted"), any());
    }
}
