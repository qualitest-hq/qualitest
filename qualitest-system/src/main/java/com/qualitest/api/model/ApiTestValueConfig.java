package com.qualitest.api.model;

import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * 接口资产上的测值配置，落库列 test_value_config。
 * <p>
 * 与 request_config / response_config（结构定义）分开存放：
 * 结构只留参数声明与 schema；调试用的具体取值写在本对象。
 * 请求侧为四桶 headers/query/path/body；响应侧按响应条目 id 存示例正文。
 */
@Data
public class ApiTestValueConfig {
    /** 请求侧测值（四桶） */
    private RequestValues request;
    /** 响应侧测值 */
    private ResponseValues response;

    /** 请求测值：按发送部位分桶。 */
    @Data
    public static class RequestValues {
        /** 请求头测值：header 名 → 值 */
        private Map<String, Object> headers;
        /** Query 测值：参数名 → 值 */
        private Map<String, Object> query;
        /** Path 测值：路径变量名 → 值 */
        private Map<String, Object> path;
        /** 正文测值：JSON 对象/字符串，或 form/urlencoded 字段名→值 */
        private Object body;
        /** 结构里已删掉、但仍保留默认值记录的参数名 */
        private List<String> removedParams;
    }

    /** 响应测值字段 */
    @Data
    public static class ResponseValues {
        /** 按响应条目 id 存的示例正文 */
        private Map<String, Object> examplesById;
        /** 上传合并时已删响应条目的示例归档 */
        private Map<String, Object> archivedExamples;
    }
}
