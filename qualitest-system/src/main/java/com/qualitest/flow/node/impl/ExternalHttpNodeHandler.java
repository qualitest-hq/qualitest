package com.qualitest.flow.node.impl;

import com.qualitest.api.script.ApiRequestScriptService;
import com.qualitest.api.service.IDebugHttpForwardService;
import com.qualitest.flow.context.AssetExtractPersistService;
import com.qualitest.flow.context.EnvExtractPersistService;
import com.qualitest.flow.context.FlowRunContext;
import com.qualitest.flow.exception.FlowErrorCode;
import com.qualitest.flow.http.BuiltHttpRequest;
import com.qualitest.flow.http.ExternalHttpRequestBuilder;
import com.qualitest.flow.model.FlowNodeType;
import com.qualitest.flow.model.GraphNode;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 外联 HTTP 节点执行器（type=http-external）：校验外联权限并由 {@link ExternalHttpRequestBuilder} 合成请求，步骤报告脱敏。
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
    protected PreparedHttpRequest prepareRequest(
            FlowRunContext ctx, GraphNode node, String incomingEdgeId, String nodeName,
            Map<String, Object> data, long startTimeMs) {
        if (!ctx.isExternalHttpPermitted()) {
            return PreparedHttpRequest.fail(failed(node, incomingEdgeId, nodeName, startTimeMs, ctx,
                    FlowErrorCode.TF_HTTP_EXTERNAL_DENIED, "无测试流外联 HTTP 权限（flow:external）"));
        }
        BuiltHttpRequest built = ExternalHttpRequestBuilder.build(ctx, data);
        return PreparedHttpRequest.ok(built, null);
    }
}
