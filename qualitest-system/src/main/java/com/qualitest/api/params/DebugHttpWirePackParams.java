package com.qualitest.api.params;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * 调试台装箱入参。value 保持原文，服务端不替换 {{…}}。
 * path、query、Cookie、urlencoded 用参数行；普通请求头是已经选好的名字到值。
 * 同时带上 method、body.mode、JSON 正文和 text/xml 正文，供服务端装箱可序列化正文。
 * testProjectId 供入口按该项目校验接口查看权限，不参与 URL 拼接。
 */
@Data
public class DebugHttpWirePackParams {

    /** 当前项目 id。入口按该项目校验接口查看权限，装箱逻辑本身不使用该字段。 */
    private Long testProjectId;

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

    /** HTTP 方法；空则按 GET，GET/HEAD 不装箱正文 */
    private String method;

    /** 请求体 mode：json / x-www-form-urlencoded / text / xml；form-data 与 binary 仍由浏览器组 */
    private String bodyMode;

    /** JSON 正文：对象或已序列化文本 */
    private Object jsonBody;

    /** urlencoded 参数行 */
    private List<Row> urlencodedRows;

    /** text / xml 正文 */
    private String textBody;

    /** name/value 行；enabled 对应前端 _enabled，false 表示本行不参与装箱 */
    @Data
    public static class Row {
        /** 参数名 */
        private String name;
        /** 参数值，{{…}} 保持原文 */
        private String value;

        /** 是否启用；缺省或 true 参与装箱 */
        @JsonProperty("_enabled")
        private Boolean enabled;
    }
}
