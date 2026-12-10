package com.qualitest.flow.node.impl;

import cn.hutool.core.convert.Convert;
import cn.hutool.core.util.StrUtil;
import com.qualitest.api.result.DebugHttpForwardResult;
import com.qualitest.api.script.ApiRequestScriptService;
import com.qualitest.api.script.ApiScriptContext;
import com.qualitest.api.script.ApiScriptExecutionResult;
import com.qualitest.api.script.ApiScriptSupport;
import com.qualitest.api.service.IDebugHttpForwardService;
import com.qualitest.flow.context.AssetExtractPersistService;
import com.qualitest.flow.context.EnvExtractPersistService;
import com.qualitest.flow.context.FlowRunContext;
import com.qualitest.flow.exception.FlowErrorCode;
import com.qualitest.flow.http.ExternalHttpRequestBuilder;
import com.qualitest.flow.http.HttpResponseBodyParser;
import com.qualitest.flow.model.FlowNodeType;
import com.qualitest.flow.model.GraphNode;
import com.qualitest.flow.node.StepResult;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 外联 HTTP 节点执行器（type=http-external）：读节点 url/method/requestValue，
 * pre/post 脚本来自节点 data，步骤报告脱敏。
 */
@Component
public class ExternalHttpNodeHandler extends AbstractHttpStepHandler {

    public ExternalHttpNodeHandler(IDebugHttpForwardService debugHttpForwardService,
                                   ApiRequestScriptService apiRequestScriptService,
                                   AssetExtractPersistService assetExtractPersistService,
                                   EnvExtractPersistService envExtractPersistService) {
        super(FlowNodeType.HTTP_EXTERNAL, debugHttpForwardService, apiRequestScriptService,
                assetExtractPersistService, envExtractPersistService);
    }

    @Override
    protected boolean desensitizeHttpDetails() {
        return true;
    }

    @Override
    protected boolean externalNodeForSuccessCheck() {
        return true;
    }

    @Override
    protected StepResult executeOnce(
            FlowRunContext ctx, GraphNode node, String incomingEdgeId, String nodeName,
            Map<String, Object> data, long t0, boolean allowExtracts) {
        if (!ctx.isExternalHttpPermitted()) {
            return failed(node, incomingEdgeId, nodeName, t0, ctx,
                    FlowErrorCode.TF_HTTP_EXTERNAL_DENIED, "无测试流外联 HTTP 权限（flow:external）");
        }

        ExternalHttpRequestBuilder.BuiltHttpRequest built = ExternalHttpRequestBuilder.build(ctx, data);
        HttpWire wire = new HttpWire(built.getMethod(), built.getUrl(), built.getRequestSnapshot());

        ApiScriptExecutionResult preScriptResult = null;
        String preScript = StrUtil.trimToNull(Convert.toStr(data.get("preRequestScript")));
        if (preScript != null) {
            preScriptResult = apiRequestScriptService.executePreIfPresent(
                    preScript, ctx.getFlow(), ctx.getEnv(), Map.of(), built.getForwardParams());
            if (!preScriptResult.isSuccess()) {
                return scriptFailed(node, incomingEdgeId, nodeName, t0, ctx, preScriptResult, "preScript");
            }
        }

        DebugHttpForwardResult forwardResult = debugHttpForwardService.forward(built.getForwardParams());
        long durationMs = System.currentTimeMillis() - t0;

        if (!forwardResult.isForwarded()) {
            return failed(node, incomingEdgeId, nodeName, durationMs, ctx,
                    FlowErrorCode.TF_STEP_ERROR,
                    forwardResult.getError() != null ? forwardResult.getError() : "HTTP 转发被拒绝");
        }
        if (forwardResult.getError() != null && forwardResult.getErrorCode() != null) {
            FlowErrorCode code = mapForwardError(forwardResult.getErrorCode());
            return failed(node, incomingEdgeId, nodeName, durationMs, ctx, code, forwardResult.getError());
        }

        int status = forwardResult.getStatus() != null ? forwardResult.getStatus() : 0;
        Map<String, Object> responseHeaders = toObjectHeaders(forwardResult.getResponseHeaders());
        HttpResponseBodyParser.Parsed parsedBody = HttpResponseBodyParser.parse(
                forwardResult.getBodyText(), forwardResult.getResponseHeaders());

        FlowRunContext.HttpResponseSnapshot snapshot = FlowRunContext.HttpResponseSnapshot.builder()
                .status(status)
                .headers(responseHeaders)
                .body(parsedBody.body())
                .bodyText(forwardResult.getBodyText())
                .durationMs(durationMs)
                .build();
        ctx.putHttpResponse(node.getId(), snapshot);

        ApiScriptExecutionResult postScriptResult = null;
        String postScript = StrUtil.trimToNull(Convert.toStr(data.get("postRequestScript")));
        if (postScript != null) {
            ApiScriptContext.ResponseSnapshot responseSnapshot = ApiScriptSupport.fromForwardResult(
                    status,
                    forwardResult.getStatusText(),
                    forwardResult.getResponseHeaders(),
                    forwardResult.getBodyText(),
                    durationMs
            );
            postScriptResult = apiRequestScriptService.executePostIfPresent(
                    postScript, ctx.getFlow(), ctx.getEnv(), Map.of(),
                    built.getForwardParams(), responseSnapshot);
            if (!postScriptResult.isSuccess()) {
                return scriptFailed(node, incomingEdgeId, nodeName, t0, ctx, postScriptResult, "postScript");
            }
        }

        return buildHttpStepResult(ctx, node, incomingEdgeId, nodeName, data, wire, durationMs,
                status, responseHeaders, parsedBody, forwardResult, preScriptResult, postScriptResult,
                null, allowExtracts);
    }
}