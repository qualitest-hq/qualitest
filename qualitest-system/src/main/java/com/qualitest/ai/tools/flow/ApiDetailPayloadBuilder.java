package com.qualitest.ai.tools.flow;

import com.alibaba.fastjson2.JSONObject;
import com.qualitest.ai.tools.FlowDesignApiSummarizer;
import com.qualitest.project.auth.AuthHeaderHintSupport;
import com.qualitest.api.util.ExpectedResponseKindSupport;
import com.qualitest.project.domain.TestProjectApi;
import com.qualitest.project.support.ResponseConventionSupport;
import com.qualitest.project.support.TestProjectApiEffectiveConfigResolver;

/**
 * 组装单条项目接口的造流摘要对象。
 * <p>
 * 输出字段包括：id、method、path、名称与说明、分组、query/path/header/cookie 参数与 body 示例、
 * 响应 schema、期望响应形态、本端响应约定四字段、鉴权提示。
 * 请求参数只从已叠测值的 requestConfig 抽取。
 */
final class ApiDetailPayloadBuilder {

    private ApiDetailPayloadBuilder() {}

    /**
     * @param conventionJson  该接口 path 命中端的响应约定 JSON，可空（空则按缺省四字段）
     * @param projectAuthJson 项目多端配置 JSON，可空（用于 header 提示）
     */
    static JSONObject build(TestProjectApi api, String conventionJson, String projectAuthJson) {
        TestProjectApiEffectiveConfigResolver.EffectiveApiConfig effective =
                TestProjectApiEffectiveConfigResolver.resolve(api);
        JSONObject result = new JSONObject();
        result.put("testProjectApiId", String.valueOf(api.getTestProjectApiId()));
        String method = FlowDesignApiSummarizer.resolveMethod(effective.toApiView(api));
        result.put("method", method);
        result.put("path", api.getApiPath());
        result.put("name", api.getApiName());
        result.put("description", api.getApiDescription() != null ? api.getApiDescription() : "");
        if (api.getApiGroupId() != null) {
            result.put("apiGroupId", String.valueOf(api.getApiGroupId()));
        }
        if (api.getApiGroup() != null && !api.getApiGroup().isBlank()) {
            result.put("apiGroup", api.getApiGroup());
        }
        JSONObject requestSummary = FlowDesignApiSummarizer.summarizeRequest(
                effective.getRequestConfig());
        result.put("queryParams", requestSummary.getJSONArray("queryParams"));
        result.put("pathParams", requestSummary.getJSONArray("pathParams"));
        result.put("headerParams", requestSummary.getJSONArray("headerParams"));
        result.put("cookieParams", requestSummary.getJSONArray("cookieParams"));
        result.put("bodyParams", requestSummary.getJSONArray("bodyParams"));
        result.put("bodyExample", requestSummary.getString("bodyExample"));
        result.put("bodySchemaLeaves", requestSummary.getJSONArray("bodySchemaLeaves"));
        JSONObject responseSchemaSummary = FlowDesignApiSummarizer.summarizeResponse(effective.getResponseConfig());
        result.put("responseSchemaSummary", responseSchemaSummary);
        result.put("responseSchemaLeaves",
                FlowDesignApiSummarizer.summarizeResponseLeaves(effective.getResponseConfig()));
        result.put("expectedResponseKind",
                ExpectedResponseKindSupport.fromResponseConfigJson(effective.getResponseConfig()));

        JSONObject convention = ResponseConventionSupport.toJsonObject(conventionJson);
        result.put("responseConvention", convention);
        JSONObject auth = com.qualitest.flow.http.RequestValueSupport
                .fromApiRequestValue(api)
                .getJSONObject(com.qualitest.flow.http.RequestValueSupport.KEY_AUTH);
        AuthHeaderHintSupport.putAuthFields(
                result, auth != null ? auth.toJSONString() : null, projectAuthJson, api.getApiPath());
        return result;
    }
}