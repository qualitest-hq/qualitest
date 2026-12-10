package com.qualitest.api.model;

import lombok.Data;

import java.util.Map;

/**
 * 接口资产响应测值，落库列 response_value。
 */
@Data
public class ApiResponseValue {
    /** 按响应条目 id 存的示例正文 */
    private Map<String, Object> examples;
}