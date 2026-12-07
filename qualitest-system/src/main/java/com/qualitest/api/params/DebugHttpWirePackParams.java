package com.qualitest.api.params;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * 调试台拼 URL 的入参。value 保持原文，服务端不替换 {{…}}。
 * path、query、Cookie 用参数行；普通请求头是已经选好的名字到值。
 */
@Data
public class DebugHttpWirePackParams {

    /** 环境 baseUrl */
    private String baseUrl;

    /** 接口 path */
    private String apiPath;

    /** path 参数行 */
    private List<Row> pathParams;

    /** query 参数行 */
    private List<Row> queryParams;

    /** 已选好的普通请求头 */
    private Map<String, String> headers;

    /** cookie 行 */
    private List<Row> cookieRows;

    /** name/value 行 */
    @Data
    public static class Row {
        private String name;
        private String value;

        @JsonProperty("_enabled")
        private Boolean enabled;
    }
}
