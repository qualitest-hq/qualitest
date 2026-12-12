package com.qualitest.flow.node.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import com.qualitest.api.result.DebugHttpForwardResult;
import com.qualitest.api.script.ApiRequestScriptService;
import com.qualitest.api.script.ApiScriptContext;
import com.qualitest.api.script.ApiScriptExecutionResult;
import com.qualitest.api.script.ApiScriptSupport;
import com.qualitest.api.service.IDebugHttpForwardService;
import com.qualitest.api.util.ExpectedResponseKindSupport;
import com.qualitest.flow.context.AssetExtractPersistService;
import com.qualitest.flow.context.CompareRuleEvaluator;
import com.qualitest.flow.context.EnvExtractPersistService;
import com.qualitest.flow.context.ExtractApplicator;
import com.qualitest.flow.context.FlowRunContext;
import com.qualitest.flow.context.JsonPathFacade;
import com.qualitest.flow.context.PlaceholderResolver;
import com.qualitest.flow.exception.FlowErrorCode;
import com.qualitest.flow.exception.FlowExecutionException;
import com.qualitest.flow.http.BuiltHttpRequest;
import com.qualitest.flow.http.HttpResponseBodyMediaSupport;
import com.qualitest.flow.http.HttpResponseBodyParser;
import com.qualitest.flow.http.HttpRetryUntilSupport;
import com.qualitest.flow.http.HttpStepDetailsDesensitizer;
import com.qualitest.flow.http.SuccessCheckResolver;
import com.qualitest.flow.model.FlowNodeType;
import com.qualitest.flow.model.GraphNode;
import com.qualitest.flow.node.StepError;
import com.qualitest.flow.node.StepResult;
import com.qualitest.flow.run.RunStatus;
import com.qualitest.project.auth.ProjectAuthConfigSupport;
import com.qualitest.project.domain.TestProjectApi;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * HTTP 类节点共用执行骨架：单轮脚本/转发/响应解析、重试循环、状态与业务码判定、extracts 与步骤报告组装。
 */
public abstract class AbstractHttpStepHandler extends AbstractStubNodeHandler {

    protected final FlowNodeType flowNodeType;
    protected final IDebugHttpForwardService debugHttpForwardService;
    protected final ApiRequestScriptService apiRequestScriptService;
    protected final AssetExtractPersistService assetExtractPersistService;
    protected final EnvExtractPersistService envExtractPersistService;

    protected AbstractHttpStepHandler(
            FlowNodeType flowNodeType,
            IDebugHttpForwardService debugHttpForwardService,
            ApiRequestScriptService apiRequestScriptService,
            AssetExtractPersistService assetExtractPersistService,
            EnvExtractPersistService envExtractPersistService) {
        super(flowNodeType);
        this.flowNodeType = flowNodeType;
        this.debugHttpForwardService = debugHttpForwardService;
        this.apiRequestScriptService = apiRequestScriptService;
        this.assetExtractPersistService = assetExtractPersistService;
        this.envExtractPersistService = envExtractPersistService;
    }

    /** 步骤报告中的 HTTP 明细是否脱敏 */
    protected abstract boolean desensitizeHttpDetails();

    /** 业务码解析是否按外联节点默认关闭 */
    protected abstract boolean externalNodeForSuccessCheck();

    /** 子类请求准备结果：成功产出组包请求与可选接口视图，失败直接返回早退步骤结果 */
    protected record PreparedHttpRequest(
            BuiltHttpRequest built, TestProjectApi effectiveApi, StepResult earlyFailure) {

        static PreparedHttpRequest ok(BuiltHttpRequest built, TestProjectApi effectiveApi) {
            return new PreparedHttpRequest(built, effectiveApi, null);
        }

        static PreparedHttpRequest fail(StepResult failure) {
            return new PreparedHttpRequest(null, null, failure);
        }
    }

    /** 准备单轮 HTTP 请求（项目节点加载 API 并组包；外联节点校验权限并组包） */
    protected abstract PreparedHttpRequest prepareRequest(
            FlowRunContext ctx, GraphNode node, String incomingEdgeId, String nodeName,
            Map<String, Object> data, long startTimeMs);

    @Override
    public StepResult execute(FlowRunContext ctx, GraphNode node, String incomingEdgeId) {
        long startTimeMs = System.currentTimeMillis();
        Map<String, Object> data = node.getData() != null ? node.getData() : Map.of();
        String nodeName = resolveNodeName(node);
        HttpRetryUntilSupport.Resolved retry = HttpRetryUntilSupport.resolve(data);

        try {
            return executeAttempts(ctx, node, incomingEdgeId, nodeName, data, startTimeMs, retry);
        } catch (FlowExecutionException e) {
            return failed(node, incomingEdgeId, nodeName, startTimeMs, ctx,
                    e.getErrorCode(), e.getMessage());
        } catch (Exception e) {
            return failed(node, incomingEdgeId, nodeName, startTimeMs, ctx,
                    FlowErrorCode.TF_STEP_ERROR, e.getMessage() != null ? e.getMessage() : "HTTP 步骤异常");
        }
    }

    private StepResult executeAttempts(
            FlowRunContext ctx, GraphNode node, String incomingEdgeId, String nodeName,
            Map<String, Object> data, long startTimeMs, HttpRetryUntilSupport.Resolved retry) {
        List<Map<String, Object>> attemptSummaries = new ArrayList<>();
        int max = Math.max(1, retry.maxAttempts());
        for (int attempt = 1; attempt <= max; attempt++) {
            if (attempt > 1) {
                StepResult interrupted = sleepBetweenAttempts(
                        retry.intervalMs(), node, incomingEdgeId, nodeName, startTimeMs, ctx);
                if (interrupted != null) {
                    return attachRetryReportIfNeeded(
                            interrupted, retry, attempt - 1, attemptSummaries, startTimeMs);
                }
            }
            boolean allowExtractsNow = max == 1;
            StepResult last = executeOnce(
                    ctx, node, incomingEdgeId, nodeName, data, startTimeMs, allowExtractsNow, retry);
            attemptSummaries.add(HttpRetryUntilSupport.attemptSummary(attempt, last));

            boolean passed = RunStatus.PASSED.getCode().equals(last.getStatus());
            boolean retryable = HttpRetryUntilSupport.isRetryable(last);
            boolean terminal = passed || !retryable || attempt >= max;
            if (!terminal) {
                continue;
            }
            if (!allowExtractsNow) {
                last = commitDeferredExtracts(last, data, ctx, node);
            }
            return attachRetryReportIfNeeded(last, retry, attempt, attemptSummaries, startTimeMs);
        }
        throw new IllegalStateException("HTTP retry loop exited without result");
    }

    private StepResult executeOnce(
            FlowRunContext ctx, GraphNode node, String incomingEdgeId, String nodeName,
            Map<String, Object> data, long startTimeMs, boolean allowExtracts,
            HttpRetryUntilSupport.Resolved retryCfg) {
        PreparedHttpRequest prepared = prepareRequest(ctx, node, incomingEdgeId, nodeName, data, startTimeMs);
        if (prepared.earlyFailure() != null) {
            return prepared.earlyFailure();
        }
        BuiltHttpRequest built = prepared.built();
        TestProjectApi effectiveApi = prepared.effectiveApi();

        String preRequestScript = trimToNull(data.get("preRequestScript"));
        String postRequestScript = trimToNull(data.get("postRequestScript"));

        ApiScriptExecutionResult preScriptResult = null;
        if (preRequestScript != null) {
            preScriptResult = apiRequestScriptService.executePreIfPresent(
                    preRequestScript, ctx.getFlow(), ctx.getEnv(), Map.of(), built.getForwardParams(),
                    ctx.isExternalHttpPermitted());
            if (!preScriptResult.isSuccess()) {
                return scriptFailed(node, incomingEdgeId, nodeName, startTimeMs, ctx, preScriptResult, "preScript");
            }
        }

        DebugHttpForwardResult forwardResult = debugHttpForwardService.forward(built.getForwardParams());
        long durationMs = Math.max(0, System.currentTimeMillis() - startTimeMs);

        if (!forwardResult.isForwarded()) {
            return failed(node, incomingEdgeId, nodeName, startTimeMs, ctx,
                    FlowErrorCode.TF_STEP_ERROR,
                    forwardResult.getError() != null ? forwardResult.getError() : "HTTP 转发被拒绝");
        }
        if (forwardResult.getError() != null && forwardResult.getErrorCode() != null) {
            FlowErrorCode code = mapForwardError(forwardResult.getErrorCode());
            return failed(node, incomingEdgeId, nodeName, startTimeMs, ctx, code, forwardResult.getError());
        }

        int status = forwardResult.getStatus() != null ? forwardResult.getStatus() : 0;
        Map<String, Object> responseHeaders = toObjectHeaders(forwardResult.getResponseHeaders());
        HttpResponseBodyParser.Parsed parsedBody = HttpResponseBodyParser.parse(
                forwardResult.getBodyText(), forwardResult.getResponseHeaders());
        boolean expectedMatch = effectiveApi == null
                || ExpectedResponseKindSupport.matchesOrSkipByKind(effectiveApi.getResponseConfig(), parsedBody.kind());

        FlowRunContext.HttpResponseSnapshot snapshot = FlowRunContext.HttpResponseSnapshot.builder()
                .status(status)
                .headers(responseHeaders)
                .body(parsedBody.body())
                .bodyText(forwardResult.getBodyText())
                .durationMs(durationMs)
                .responseKind(parsedBody.kind())
                .expectedMatch(expectedMatch)
                .build();
        ctx.putHttpResponse(node.getId(), snapshot);

        ApiScriptExecutionResult postScriptResult = null;
        if (postRequestScript != null) {
            ApiScriptContext.ResponseSnapshot responseSnapshot = ApiScriptSupport.fromForwardResult(
                    status,
                    forwardResult.getStatusText(),
                    forwardResult.getResponseHeaders(),
                    forwardResult.getBodyText(),
                    durationMs);
            postScriptResult = apiRequestScriptService.executePostIfPresent(
                    postRequestScript, ctx.getFlow(), ctx.getEnv(), Map.of(),
                    built.getForwardParams(), responseSnapshot, ctx.isExternalHttpPermitted());
            if (!postScriptResult.isSuccess()) {
                return scriptFailed(node, incomingEdgeId, nodeName, startTimeMs, ctx, postScriptResult, "postScript");
            }
        }

        return buildHttpStepResult(ctx, node, incomingEdgeId, nodeName, data, built, durationMs,
                status, responseHeaders, parsedBody, expectedMatch, snapshot, forwardResult,
                preScriptResult, postScriptResult, effectiveApi, allowExtracts, retryCfg);
    }

    private StepResult sleepBetweenAttempts(
            long intervalMs, GraphNode node, String incomingEdgeId, String nodeName,
            long startTimeMs, FlowRunContext ctx) {
        if (intervalMs <= 0) {
            return null;
        }
        try {
            Thread.sleep(intervalMs);
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return failed(node, incomingEdgeId, nodeName, startTimeMs, ctx,
                    FlowErrorCode.TF_STEP_ERROR, "HTTP 重试等待被中断");
        }
    }

    private StepResult commitDeferredExtracts(
            StepResult result, Map<String, Object> data, FlowRunContext ctx, GraphNode node) {
        if (result == null) {
            return null;
        }
        boolean passed = RunStatus.PASSED.getCode().equals(result.getStatus());
        if (!shouldApplyExtracts(data, passed)) {
            return result;
        }
        FlowRunContext.HttpResponseSnapshot snapshot = ctx.getNodeResponse(node.getId());
        if (snapshot == null) {
            return result;
        }
        JSONArray extractsConfig = toExtractsArray(data.get("extracts"));
        List<JSONObject> applied = ExtractApplicator.apply(extractsConfig, ctx, snapshot);
        if (passed) {
            assetExtractPersistService.persistFromExtractConfig(ctx, extractsConfig, applied);
            envExtractPersistService.persistFromExtractConfig(ctx, extractsConfig, applied);
        }
        return result.toBuilder()
                .extracts(applied)
                .flowAfter(copyFlow(ctx))
                .durationMs(result.getDurationMs())
                .build();
    }

    private static StepResult attachRetryReportIfNeeded(
            StepResult result, HttpRetryUntilSupport.Resolved retry,
            int attemptsDone, List<Map<String, Object>> attemptSummaries, long startTimeMs) {
        if (result == null) {
            return null;
        }
        long totalMs = Math.max(0, System.currentTimeMillis() - startTimeMs);
        boolean reportRetry = retry.needsLoop() || retry.hasUntil()
                || (attemptSummaries != null && attemptSummaries.size() > 1);
        if (!reportRetry) {
            return result.getDurationMs() == totalMs
                    ? result
                    : result.toBuilder().durationMs(totalMs).build();
        }
        Map<String, Object> http = result.getHttp() != null
                ? new LinkedHashMap<>(result.getHttp())
                : new LinkedHashMap<>();
        http.put("retry", HttpRetryUntilSupport.buildRetryReport(retry, attemptsDone, attemptSummaries));
        http.put("durationMs", totalMs);
        return result.toBuilder().http(http).durationMs(totalMs).build();
    }

    private StepResult buildHttpStepResult(
            FlowRunContext ctx, GraphNode node, String incomingEdgeId, String nodeName,
            Map<String, Object> data, BuiltHttpRequest built, long durationMs,
            int status, Map<String, Object> responseHeaders, HttpResponseBodyParser.Parsed parsedBody,
            boolean expectedMatch, FlowRunContext.HttpResponseSnapshot snapshot,
            DebugHttpForwardResult forwardResult,
            ApiScriptExecutionResult preScriptResult, ApiScriptExecutionResult postScriptResult,
            TestProjectApi api, boolean allowExtracts, HttpRetryUntilSupport.Resolved retryCfg) {
        Map<String, Object> httpDetails = buildHttpDetails(
                built, durationMs, status, responseHeaders, parsedBody, expectedMatch,
                forwardResult, preScriptResult, postScriptResult);

        StepResult statusFailed = evaluateStatusCheck(
                data, status, httpDetails, ctx, node, incomingEdgeId, nodeName, durationMs, snapshot, allowExtracts);
        if (statusFailed != null) {
            return statusFailed;
        }

        if (SuccessCheckResolver.ResolvedStatus.isTwoXx(status)) {
            StepResult bizFailed = evaluateBizCodeCheck(
                    data, built, parsedBody.body(), api, httpDetails, ctx, node,
                    incomingEdgeId, nodeName, durationMs, snapshot, allowExtracts);
            if (bizFailed != null) {
                return bizFailed;
            }
        }

        StepResult untilFailed = evaluateUntilOrNull(
                ctx, node, incomingEdgeId, nodeName, data, durationMs, httpDetails,
                snapshot, allowExtracts, retryCfg);
        if (untilFailed != null) {
            return untilFailed;
        }

        return passedHttpStep(node, incomingEdgeId, nodeName, data, durationMs,
                httpDetails, ctx, snapshot, allowExtracts);
    }

    private Map<String, Object> buildHttpDetails(
            BuiltHttpRequest built, long durationMs, int status,
            Map<String, Object> responseHeaders, HttpResponseBodyParser.Parsed parsedBody,
            boolean expectedMatch, DebugHttpForwardResult forwardResult,
            ApiScriptExecutionResult preScriptResult, ApiScriptExecutionResult postScriptResult) {
        Map<String, Object> httpDetails = new LinkedHashMap<>();
        httpDetails.put("nodeType", flowNodeType.getCode());
        httpDetails.put("method", built.getMethod());
        httpDetails.put("url", built.getUrl());
        httpDetails.put("status", status);
        httpDetails.put("request", built.getRequestSnapshot());

        Map<String, Object> responseSnapshot = new LinkedHashMap<>();
        responseSnapshot.put("status", status);
        responseSnapshot.put("headers", responseHeaders);
        responseSnapshot.put("body", parsedBody.body());
        if (parsedBody.isXml()) {
            responseSnapshot.put("bodyText", forwardResult.getBodyText());
        }
        responseSnapshot.put("responseKind", parsedBody.kind());
        responseSnapshot.put("expectedMatch", expectedMatch);
        Map<String, Object> bodyMedia = HttpResponseBodyMediaSupport.buildMarker(forwardResult);
        if (bodyMedia != null) {
            responseSnapshot.put("bodyMedia", bodyMedia);
        }
        httpDetails.put("response", responseSnapshot);
        httpDetails.put("durationMs", durationMs);
        httpDetails.put("responseKind", parsedBody.kind());
        httpDetails.put("expectedMatch", expectedMatch);
        if (preScriptResult != null) {
            httpDetails.put("preScript", preScriptResult.toStepScriptDetails());
        }
        if (postScriptResult != null) {
            httpDetails.put("postScript", postScriptResult.toStepScriptDetails());
        }
        return desensitizeHttpDetails()
                ? HttpStepDetailsDesensitizer.desensitize(httpDetails)
                : httpDetails;
    }

    private StepResult evaluateStatusCheck(
            Map<String, Object> data, int status, Map<String, Object> httpDetails,
            FlowRunContext ctx, GraphNode node, String incomingEdgeId, String nodeName,
            long durationMs, FlowRunContext.HttpResponseSnapshot snapshot, boolean allowExtracts) {
        SuccessCheckResolver.ResolvedStatus statusCheck = SuccessCheckResolver.resolveStatus(data);
        Map<String, Object> statusCheckReport = new LinkedHashMap<>();
        statusCheckReport.put("mode", statusCheck.getMode());
        if (!statusCheck.getSuccessValues().isEmpty()) {
            statusCheckReport.put("successValues", statusCheck.getSuccessValues());
        }
        boolean statusPassed = statusCheck.passes(status);
        statusCheckReport.put("passed", statusPassed);
        httpDetails.put("statusCheck", statusCheckReport);
        if (statusPassed) {
            return null;
        }
        List<JSONObject> appliedExtracts = maybeApplyExtracts(data, ctx, snapshot, false, allowExtracts);
        return httpStepResult(node, incomingEdgeId, nodeName, durationMs, httpDetails, appliedExtracts, ctx,
                RunStatus.FAILED.getCode(),
                StepError.of(FlowErrorCode.TF_HTTP_STATUS, "HTTP " + status));
    }

    private StepResult evaluateBizCodeCheck(
            Map<String, Object> data, BuiltHttpRequest built, Object body, TestProjectApi api,
            Map<String, Object> httpDetails, FlowRunContext ctx, GraphNode node,
            String incomingEdgeId, String nodeName, long durationMs,
            FlowRunContext.HttpResponseSnapshot snapshot, boolean allowExtracts) {
        String apiPath = api != null ? api.getApiPath() : null;
        if (apiPath == null || apiPath.isBlank()) {
            apiPath = extractPathFromUrl(built.getUrl());
        }
        String conventionJson = ProjectAuthConfigSupport.resolveResponseConventionJson(
                apiPath, ctx.getProjectAuthProfiles());
        SuccessCheckResolver.ResolvedBizCode check = SuccessCheckResolver.resolveBizCode(
                data, externalNodeForSuccessCheck(), conventionJson);
        if (!check.shouldApply()) {
            return null;
        }
        String codeAbs = JsonPathFacade.toAbsolutePath(check.getCodePath());
        String msgAbs = JsonPathFacade.toAbsolutePath(check.getMessagePath());
        Object actualCode = PlaceholderResolver.simpleJsonPath(body, codeAbs);
        Object messageObj = PlaceholderResolver.simpleJsonPath(body, msgAbs);
        String message = messageObj != null ? String.valueOf(messageObj) : null;
        boolean passed = check.isSuccess(actualCode);

        Map<String, Object> bizCheck = new LinkedHashMap<>();
        bizCheck.put("codePath", check.getCodePath());
        bizCheck.put("actualCode", actualCode);
        bizCheck.put("successValues", check.successValuesForReport());
        bizCheck.put("passed", passed);
        if (message != null && !message.isBlank()) {
            bizCheck.put("message", message);
        }
        if (actualCode == null) {
            bizCheck.put("parseMissed", true);
            bizCheck.put("bodySnippet", bodySnippet(body, 200));
        }
        httpDetails.put("bizCheck", bizCheck);
        if (passed) {
            return null;
        }
        List<JSONObject> appliedExtracts = maybeApplyExtracts(data, ctx, snapshot, false, allowExtracts);
        String errorMsg = formatBizCodeFailure(actualCode, message, check.getCodePath(), body);
        return httpStepResult(node, incomingEdgeId, nodeName, durationMs, httpDetails, appliedExtracts, ctx,
                RunStatus.FAILED.getCode(),
                StepError.of(FlowErrorCode.TF_BIZ_CODE, errorMsg));
    }

    private StepResult passedHttpStep(
            GraphNode node, String incomingEdgeId, String nodeName, Map<String, Object> data,
            long durationMs, Map<String, Object> httpDetails, FlowRunContext ctx,
            FlowRunContext.HttpResponseSnapshot snapshot, boolean allowExtracts) {
        List<JSONObject> appliedExtracts = maybeApplyExtracts(data, ctx, snapshot, true, allowExtracts);
        if (allowExtracts) {
            JSONArray extractsConfig = toExtractsArray(data.get("extracts"));
            assetExtractPersistService.persistFromExtractConfig(ctx, extractsConfig, appliedExtracts);
            envExtractPersistService.persistFromExtractConfig(ctx, extractsConfig, appliedExtracts);
        }
        return httpStepResult(node, incomingEdgeId, nodeName, durationMs, httpDetails, appliedExtracts, ctx,
                RunStatus.PASSED.getCode(), null);
    }

    private StepResult evaluateUntilOrNull(
            FlowRunContext ctx, GraphNode node, String incomingEdgeId, String nodeName,
            Map<String, Object> data, long durationMs, Map<String, Object> httpDetails,
            FlowRunContext.HttpResponseSnapshot snapshot, boolean allowExtracts,
            HttpRetryUntilSupport.Resolved retry) {
        if (retry == null || !retry.hasUntil()) {
            return null;
        }
        List<Map<String, Object>> ruleResults = new ArrayList<>();
        boolean allPassed = true;
        for (JSONObject rule : retry.untilRules()) {
            CompareRuleEvaluator.EvalDetail detail = CompareRuleEvaluator.evalDetailed(rule, ctx);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("left", rule.getString("left"));
            row.put("operator", rule.getOrDefault("operator", "eq"));
            row.put("right", rule.getString("right"));
            row.put("passed", detail.passed());
            row.put("leftActual", AssertNodeHandler.serializeLeftActual(detail.leftActual()));
            ruleResults.add(row);
            if (!detail.passed()) {
                allPassed = false;
            }
        }
        Map<String, Object> untilReport = new LinkedHashMap<>();
        untilReport.put("rules", ruleResults);
        untilReport.put("passed", allPassed);
        httpDetails.put("until", untilReport);
        if (allPassed) {
            return null;
        }
        List<JSONObject> appliedExtracts = maybeApplyExtracts(data, ctx, snapshot, false, allowExtracts);
        return httpStepResult(node, incomingEdgeId, nodeName, durationMs, httpDetails, appliedExtracts, ctx,
                RunStatus.FAILED.getCode(),
                StepError.of(FlowErrorCode.TF_UNTIL_FAILED, "通过条件未满足"));
    }

    private StepResult httpStepResult(
            GraphNode node, String incomingEdgeId, String nodeName, long durationMs,
            Map<String, Object> httpDetails, List<JSONObject> extracts, FlowRunContext ctx,
            String status, StepError error) {
        var builder = StepResult.builder()
                .nodeId(node.getId())
                .nodeType(flowNodeType.getCode())
                .nodeName(nodeName)
                .edgeId(incomingEdgeId)
                .status(status)
                .durationMs(durationMs)
                .http(httpDetails)
                .extracts(extracts)
                .flowAfter(copyFlow(ctx));
        if (error != null) {
            builder.error(error);
        }
        return builder.build();
    }

    private static boolean shouldApplyExtracts(Map<String, Object> data, boolean stepPassed) {
        if (stepPassed) {
            return true;
        }
        return isExtractsOnFailureWrite(data);
    }

    private static boolean isExtractsOnFailureWrite(Map<String, Object> data) {
        if (data == null) {
            return false;
        }
        Object raw = data.get("extractsOnFailure");
        return raw != null && "write".equalsIgnoreCase(String.valueOf(raw).trim());
    }

    private List<JSONObject> maybeApplyExtracts(
            Map<String, Object> data, FlowRunContext ctx,
            FlowRunContext.HttpResponseSnapshot snapshot, boolean stepPassed, boolean allowExtracts) {
        if (!allowExtracts || !shouldApplyExtracts(data, stepPassed)) {
            return List.of();
        }
        JSONArray extractsConfig = toExtractsArray(data.get("extracts"));
        return ExtractApplicator.apply(extractsConfig, ctx, snapshot);
    }

    static String formatBizCodeFailure(Object actualCode, String message, String codePath, Object body) {
        if (actualCode != null) {
            return "业务 code=" + actualCode
                    + (message != null && !message.isBlank() ? ": " + message : "");
        }
        return "业务 code=null (codePath=" + (codePath != null ? codePath : "")
                + ", body=" + bodySnippet(body, 200) + ")";
    }

    static String bodySnippet(Object body, int maxLen) {
        if (body == null) {
            return "";
        }
        String s = body instanceof String str ? str : JSON.toJSONString(body);
        if (s.length() <= maxLen) {
            return s;
        }
        return s.substring(0, Math.max(0, maxLen)) + "...";
    }

    protected StepResult scriptFailed(GraphNode node, String incomingEdgeId, String nodeName, long startTimeMs,
                                      FlowRunContext ctx, ApiScriptExecutionResult scriptResult, String phase) {
        long durationMs = Math.max(0, System.currentTimeMillis() - startTimeMs);
        FlowErrorCode code = scriptResult.getErrorCode() != null
                ? scriptResult.getErrorCode()
                : FlowErrorCode.TF_SCRIPT_ERROR;
        Map<String, Object> httpDetails = new LinkedHashMap<>();
        httpDetails.put(phase, scriptResult.toStepScriptDetails());
        String msg = scriptResult.getErrorMessage() != null
                ? scriptResult.getErrorMessage()
                : "脚本执行失败";
        msg = msg + "；可用 api.request.url/method/headers.add、api.request.body=整对象、api.base64Encode、api.jsonParse/jsonStringify、"
                + "签名加密 api.md5/sha256/hmacSha256/rsaSign/aesEncrypt 等（无 btoa/pm/CryptoJS；body 嵌套赋值不回写）";
        return StepResult.builder()
                .nodeId(node.getId())
                .nodeType(flowNodeType.getCode())
                .nodeName(nodeName)
                .edgeId(incomingEdgeId)
                .status(RunStatus.FAILED.getCode())
                .durationMs(durationMs)
                .http(httpDetails)
                .flowAfter(copyFlow(ctx))
                .error(StepError.of(code, msg))
                .build();
    }

    protected StepResult failed(GraphNode node, String incomingEdgeId, String nodeName, long startTimeMs,
                                FlowRunContext ctx, FlowErrorCode code, String message) {
        long durationMs = Math.max(0, System.currentTimeMillis() - startTimeMs);
        return StepResult.builder()
                .nodeId(node.getId())
                .nodeType(flowNodeType.getCode())
                .nodeName(nodeName)
                .edgeId(incomingEdgeId)
                .status(RunStatus.FAILED.getCode())
                .durationMs(durationMs)
                .flowAfter(copyFlow(ctx))
                .error(StepError.of(code, message))
                .build();
    }

    private static String trimToNull(Object raw) {
        if (raw == null) {
            return null;
        }
        String s = String.valueOf(raw).trim();
        return s.isEmpty() ? null : s;
    }

    protected static FlowErrorCode mapForwardError(String errorCode) {
        if ("TIMEOUT".equals(errorCode)) {
            return FlowErrorCode.TF_HTTP_TIMEOUT;
        }
        return FlowErrorCode.TF_STEP_ERROR;
    }

    protected static Map<String, Object> toObjectHeaders(Map<String, String> headers) {
        if (headers == null) {
            return Map.of();
        }
        return new HashMap<>(headers);
    }

    protected static JSONArray toExtractsArray(Object raw) {
        return raw instanceof List<?> list ? JSONArray.from(list) : null;
    }

    protected static String extractPathFromUrl(String url) {
        if (url == null || url.isBlank()) {
            return "/";
        }
        try {
            java.net.URI uri = java.net.URI.create(url.trim());
            String path = uri.getPath();
            return path != null && !path.isBlank() ? path : "/";
        } catch (Exception e) {
            int scheme = url.indexOf("://");
            int start = scheme >= 0 ? url.indexOf('/', scheme + 3) : url.indexOf('/');
            if (start < 0) {
                return "/";
            }
            int q = url.indexOf('?', start);
            return q >= 0 ? url.substring(start, q) : url.substring(start);
        }
    }
}
