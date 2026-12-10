package com.qualitest.flow.node.impl;

import com.qualitest.api.script.ApiRequestScriptService;
import com.qualitest.api.service.IDebugHttpForwardService;
import com.qualitest.flow.context.AssetExtractPersistService;
import com.qualitest.flow.context.EnvExtractPersistService;
import com.qualitest.flow.context.FlowRunContext;
import com.qualitest.flow.exception.FlowErrorCode;
import com.qualitest.flow.exception.FlowExecutionException;
import com.qualitest.flow.http.BuiltHttpRequest;
import com.qualitest.flow.http.FlowHttpRequestBuilder;
import com.qualitest.flow.model.FlowNodeType;
import com.qualitest.flow.model.GraphNode;
import com.qualitest.project.domain.TestProjectApi;
import com.qualitest.project.service.ITestProjectApiService;
import com.qualitest.project.support.TestProjectApiEffectiveConfigResolver;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 项目 HTTP 节点执行器（type=http）：绑定 testProjectApiId，由 {@link FlowHttpRequestBuilder} 合成请求。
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
    protected PreparedHttpRequest prepareRequest(
            FlowRunContext ctx, GraphNode node, String incomingEdgeId, String nodeName,
            Map<String, Object> data, long startTimeMs) {
        Long apiId = parseApiId(data.get("testProjectApiId"));
        TestProjectApi api = testProjectApiService.selectTestProjectApiById(apiId);
        if (api == null) {
            return PreparedHttpRequest.fail(failed(node, incomingEdgeId, nodeName, startTimeMs, ctx,
                    FlowErrorCode.TF_HTTP_UNBOUND, "API 不存在: " + apiId));
        }
        TestProjectApi effectiveApi = TestProjectApiEffectiveConfigResolver.resolve(api).toApiView(api);
        BuiltHttpRequest built = FlowHttpRequestBuilder.buildFromProject(ctx, api, data);
        return PreparedHttpRequest.ok(built, effectiveApi);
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
