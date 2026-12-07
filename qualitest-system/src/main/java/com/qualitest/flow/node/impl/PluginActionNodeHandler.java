package com.qualitest.flow.node.impl;

import com.qualitest.flow.context.FlowRunContext;
import com.qualitest.flow.exception.FlowErrorCode;
import com.qualitest.flow.exception.FlowExecutionException;
import com.qualitest.flow.exception.PluginFlowErrorMapper;
import com.qualitest.flow.model.FlowNodeType;
import com.qualitest.flow.model.GraphNode;
import com.qualitest.flow.node.NodeHandler;
import com.qualitest.flow.node.StepError;
import com.qualitest.flow.node.StepResult;
import com.qualitest.flow.run.RunStatus;
import com.qualitest.plugin.PluginException;
import com.qualitest.plugin.invoke.PluginInvokeRequest;
import com.qualitest.plugin.invoke.PluginInvokeResult;
import com.qualitest.plugin.invoke.PluginInvoker;
import com.qualitest.plugin.manifest.PluginActionArgsSchemaSupport;
import com.qualitest.plugin.manifest.PluginActionDataKeys;
import com.qualitest.plugin.manifest.PluginPaletteNode;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * 平台插件步骤执行器：按节点 data 中的 pluginId + paletteNodeId 找到说明书调色板步骤，调用其声明的能力。
 * <p>
 * 节点上的 capability 只作展示；步骤未声明 argsSchema 时为无参数步骤，不传 config。
 * 插件不可用或步骤不存在时步骤直接失败，不会静默跳过；失败都返回 FAILED 步骤，不向外抛异常。
 */
@Component
public class PluginActionNodeHandler implements NodeHandler {

    /** 插件调用器 */
    private final PluginInvoker pluginInvoker;
    /** 调色板步骤解析与 config 校验 */
    private final PluginActionArgsSchemaSupport argsSchemaSupport;

    /** 构造插件步骤执行器 */
    public PluginActionNodeHandler(PluginInvoker pluginInvoker, PluginActionArgsSchemaSupport argsSchemaSupport) {
        this.pluginInvoker = pluginInvoker;
        this.argsSchemaSupport = argsSchemaSupport;
    }

    /** 判断是否为插件步骤节点类型 */
    @Override
    public boolean supports(String type) {
        return FlowNodeType.PLUGIN_ACTION.matches(type);
    }

    /**
     * 执行插件步骤：解析调色板步骤、调用其能力，成功时记录标准输出并返回通过的步骤结果。
     */
    @Override
    public StepResult execute(FlowRunContext ctx, GraphNode node, String incomingEdgeId) {
        long t0 = System.currentTimeMillis();
        String name = AbstractStubNodeHandler.resolveNodeName(node);
        Map<String, Object> data = node != null && node.getData() != null ? node.getData() : Map.of();
        String pluginId = PluginActionDataKeys.str(data, PluginActionDataKeys.PLUGIN_ID);
        String paletteNodeId = PluginActionDataKeys.str(data, PluginActionDataKeys.PALETTE_NODE_ID);
        if (pluginId.isEmpty() || paletteNodeId.isEmpty()) {
            return failed(node, incomingEdgeId, name, t0, ctx,
                    FlowErrorCode.TF_NODE_CAPABILITY_UNAVAILABLE,
                    "pluginAction 须配置 pluginId 与 paletteNodeId");
        }
        if (ctx == null || ctx.getTestProjectEnvId() == null) {
            return failed(node, incomingEdgeId, name, t0, ctx,
                    FlowErrorCode.TF_NODE_CAPABILITY_UNAVAILABLE,
                    "pluginAction 需要已绑定测试环境");
        }
        Optional<PluginPaletteNode> resolved = argsSchemaSupport.resolvePaletteNode(data);
        if (resolved.isEmpty()) {
            return failed(node, incomingEdgeId, name, t0, ctx,
                    FlowErrorCode.TF_NODE_CAPABILITY_UNAVAILABLE,
                    "插件 " + pluginId + " 未登记或调色板步骤 " + paletteNodeId + " 不存在");
        }
        PluginPaletteNode palette = resolved.get();

        try {
            PluginInvokeResult result = pluginInvoker.invoke(PluginInvokeRequest.builder()
                    .projectId(ctx.getTestProjectId())
                    .envId(ctx.getTestProjectEnvId())
                    .runId(ctx.getTestFlowRunId())
                    .pluginId(pluginId)
                    .capability(palette.getCapability())
                    .args(palette.hasArgsSchema() ? configArgs(data) : Map.of())
                    .source("pluginAction:" + paletteNodeId)
                    .build());
            if (result.getStdout() != null && !result.getStdout().isBlank()) {
                ctx.getFlow().put("pluginAction.lastStdout", result.getStdout());
            }
            return StepResult.builder()
                    .nodeId(node.getId())
                    .nodeType(node.getType())
                    .nodeName(name)
                    .edgeId(incomingEdgeId)
                    .status(RunStatus.PASSED.getCode())
                    .durationMs(Math.max(0, System.currentTimeMillis() - t0))
                    .flowAfter(AbstractStubNodeHandler.copyFlow(ctx))
                    .build();
        } catch (PluginException e) {
            return failed(node, incomingEdgeId, name, t0, ctx,
                    PluginFlowErrorMapper.forPluginAction(e),
                    e.getMessage() != null ? e.getMessage() : "插件步骤执行失败");
        } catch (FlowExecutionException e) {
            return failed(node, incomingEdgeId, name, t0, ctx, e.getErrorCode(), e.getMessage());
        } catch (Exception e) {
            return failed(node, incomingEdgeId, name, t0, ctx,
                    FlowErrorCode.TF_PLUGIN_ACTION_FAILED,
                    e.getMessage() != null ? e.getMessage() : "插件步骤执行失败");
        }
    }

    /** 把节点 config 展开为插件调用参数 */
    private static Map<String, Object> configArgs(Map<String, Object> data) {
        Map<String, Object> args = new HashMap<>();
        if (data.get(PluginActionDataKeys.CONFIG) instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> e : map.entrySet()) {
                if (e.getKey() != null) {
                    args.put(String.valueOf(e.getKey()), e.getValue());
                }
            }
        }
        return args;
    }

    /** 构造 FAILED 步骤 */
    private static StepResult failed(
            GraphNode node,
            String incomingEdgeId,
            String name,
            long t0,
            FlowRunContext ctx,
            FlowErrorCode code,
            String message) {
        return StepResult.builder()
                .nodeId(node != null ? node.getId() : null)
                .nodeType(node != null ? node.getType() : FlowNodeType.PLUGIN_ACTION.getCode())
                .nodeName(name)
                .edgeId(incomingEdgeId)
                .status(RunStatus.FAILED.getCode())
                .durationMs(Math.max(0, System.currentTimeMillis() - t0))
                .error(StepError.of(code, message))
                .flowAfter(AbstractStubNodeHandler.copyFlow(ctx))
                .build();
    }
}
