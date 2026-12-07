package com.qualitest.flow.exception;

import com.qualitest.plugin.PluginErrorCode;
import com.qualitest.plugin.PluginException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * 测 PluginFlowErrorMapper：插件原因码 → 跑流错误码的唯一映射。
 *
 * 边界：CLI_UNREACHABLE / INVOKE_FAILED 为「执行失败」，其余全部为「不可用」；null 异常按执行失败。
 *
 * 单跑：mvn test -DskipTests=false -pl qualitest-system -am -Dtest=PluginFlowErrorMapperTest
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class PluginFlowErrorMapperTest {

    /**
     * 前提：除 CLI_UNREACHABLE / INVOKE_FAILED 外的每个原因码。
     * 期望：插件步骤映射为 TF_NODE_CAPABILITY_UNAVAILABLE，快照映射为 TF_SNAPSHOT_PLUGIN_UNAVAILABLE。
     */
    @ParameterizedTest
    @Order(1)
    @EnumSource(value = PluginErrorCode.class, mode = EnumSource.Mode.EXCLUDE,
            names = {"CLI_UNREACHABLE", "INVOKE_FAILED"})
    @DisplayName("不可用类原因码")
    void unavailableCodes(PluginErrorCode code) {
        PluginException e = new PluginException(code, "x");
        assertEquals(FlowErrorCode.TF_NODE_CAPABILITY_UNAVAILABLE, PluginFlowErrorMapper.forPluginAction(e));
        assertEquals(FlowErrorCode.TF_SNAPSHOT_PLUGIN_UNAVAILABLE, PluginFlowErrorMapper.forCheckpoint(e));
    }

    /**
     * 前提：CLI_UNREACHABLE / INVOKE_FAILED。
     * 期望：插件步骤 TF_PLUGIN_ACTION_FAILED，快照 TF_SNAPSHOT_FAILED。
     */
    @ParameterizedTest
    @Order(2)
    @EnumSource(value = PluginErrorCode.class, names = {"CLI_UNREACHABLE", "INVOKE_FAILED"})
    @DisplayName("执行失败类原因码")
    void failedCodes(PluginErrorCode code) {
        PluginException e = new PluginException(code, "x");
        assertEquals(FlowErrorCode.TF_PLUGIN_ACTION_FAILED, PluginFlowErrorMapper.forPluginAction(e));
        assertEquals(FlowErrorCode.TF_SNAPSHOT_FAILED, PluginFlowErrorMapper.forCheckpoint(e));
    }

    /**
     * 前提：异常为 null。
     * 期望：按执行失败处理。
     */
    @Test
    @Order(3)
    @DisplayName("null 按执行失败")
    void nullException() {
        assertFalse(PluginFlowErrorMapper.isUnavailable(null));
        assertEquals(FlowErrorCode.TF_PLUGIN_ACTION_FAILED, PluginFlowErrorMapper.forPluginAction(null));
    }
}
