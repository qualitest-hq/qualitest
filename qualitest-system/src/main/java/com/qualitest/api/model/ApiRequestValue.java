package com.qualitest.api.model;

import lombok.Data;

import java.util.Map;

/**
 * 接口资产请求测值，落库列 request_value。
 * 形状与 HTTP 节点 data.requestValue 一致。
 */
@Data
public class ApiRequestValue {
    /** 请求头测值：header 名 → 值 */
    private Map<String, Object> headers;
    /** Cookie 测值：cookie 名 → 值 */
    private Map<String, Object> cookies;
    /** 鉴权测值（运行时读取后续批次实现） */
    private Map<String, Object> auth;
    /** Query 测值：参数名 → 值 */
    private Map<String, Object> query;
    /** Path 测值：路径变量名 → 值 */
    private Map<String, Object> path;
    /** 正文测值：JSON 对象/字符串，或 form/urlencoded 字段名→值 */
    private Object body;
}