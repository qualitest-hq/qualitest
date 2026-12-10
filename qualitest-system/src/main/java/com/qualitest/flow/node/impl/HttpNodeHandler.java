package com.qualitest.flow.node.impl;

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
import com.qualitest.flow.exception.FlowExecutionException;
import com.qualitest.flow.http.FlowHttpRequestBuilder;
import com.qualitest.flow.http.HttpResponseBodyParser;
import com.qualitest.flow.model.FlowNodeType;
import com.qualitest.flow.model.GraphNode;
import com.qualitest.flow.node.StepResult;
import com.qualitest.project.domain.TestProjectApi;
import com.qualitest.project.service.ITestProjectApiService;
import com.qualitest.project.support.TestProjectApiEffectiveConfigResolver;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 项目 HTTP 节点执行器（type=http）：绑定 testProjectApiId，
 * pre/post 脚本来自节点 data；请求由 {@link FlowHttpRequestBuilder} 合成。
 */
@Component
public class HttpNodeHandler extends AbstractHttpStepHandler {

    private final ITestProjectApiService testProjectApiService;

    public HttpNodeHandler(ITestProjectApiService testProjectApiService,
                           IDebugHttpForwardService debugHttpForwardService,
                           ApiRequestScriptService apiRequestScriptService,
                           AssetExtractPersistService assetExtractPersistService,
                           EnvExtractPersistService envExtractPersistService) {
        super(FlowNodeType.HTTP, debugHttpForwardService, apiRequestScriptService,
                assetExtractPersistService, envExtractPersistService);
        this.testProjectApiService = testProjectApiService;
    }

    @Override
    protected boolean desensitizeHttpDetails() {
        return false;
    }

    @Override
    protected boolean externalNodeForSuccessCheck() {
        return false;
    }

    @Override
    protected StepResult executeOnce(
            FlowRunContext ctx, GraphNode node, String incomingEdgeId, String nodeName,
            Map<String, Object> data, long t0, boolean allowExtracts) {
        Long apiId = parseApiId(data.get("testProjectApiId"));
        TestProjectApi api = testProjectApiService.selectTestProjectApiById(apiId);
        if (api == null) {
            return failed(node, incomingEdgeId, nodeName, t0, ctx,
                    FlowErrorCode.TF_HTTP_UNBOUND, "API 不存在: " + apiId);
        }
        TestProjectApi effectiveApi = TestProjectApiEffectiveConfigResolver.resolve(api).toApiView(api);

        FlowHttpRequestBuilder.BuiltHttpRequest built = FlowHttpRequestBuilder.buildFromProject(ctx, api, data);
        HttpWire wire = new HttpWire(built.getMethod(), built.getUrl(), built.getRequestSnapshot());

        String preRequestScript = stringField(data, "preRequestScript");
        String postRequestScript = stringField(data, "postRequestScript");

        ApiScriptExecutionResult preScriptResult = null;
        if (preRequestScript != null && !preRequestScript.isBlank()) {
            preScriptResult = apiRequestScriptService.executePreIfPresent(
                    preRequestScript,
                    ctx.getFlow(),
                    ctx.getEnv(),
                    Map.of(),
                    built.getForwardParams()
            );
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
        if (postRequestScript != null && !postRequestScript.isBlank()) {
            ApiScriptContext.ResponseSnapshot responseSnapshot = ApiScriptSupport.fromForwardResult(
                    status,
                    forwardResult.getStatusText(),
                    forwardResult.getResponseHeaders(),
                    forwardResult.getBodyText(),
                    durationMs
            );
            postScriptResult = apiRequestScriptService.executePostIfPresent(
                    postRequestScript,
                    ctx.getFlow(),
                    ctx.getEnv(),
                    Map.of(),
                    built.getForwardParams(),
                    responseSnapshot
            );
            if (!postScriptResult.isSuccess()) {
                return scriptFailed(node, incomingEdgeId, nodeName, t0, ctx, postScriptResult, "postScript");
            }
        }

        return buildHttpStepResult(ctx, node, incomingEdgeId, nodeName, data, wire, durationMs,
                status, responseHeaders, parsedBody, forwardResult, preScriptResult, postScriptResult,
                effectiveApi, allowExtracts);
    }

    private static String stringField(Map<String, Object> data, String key) {
        if (data == null || key == null) {
            return null;
        }
        Object raw = data.get(key);
        return raw == null ? null : String.valueOf(raw);
    }

    private static Long parseApiId(Object raw) {
        if (raw == null) {
            throw new FlowExecutionException(FlowErrorCode.TF_HTTP_UNBOUND, "未绑定 testProjectApiId");
        }
        try {
            return Long.parseLong(String.valueOf(raw).trim());
        } catch (NumberFormatException e) {
            throw new FlowExecutionException(FlowErrorCode.TF_HTTP_UNBOUND, "testProjectApiId 无效");
        }
    }
}