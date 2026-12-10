package com.qualitest.api.result;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 一次结构合并完成后的落库内容。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ApiImportMergeResult {

    private String requestConfig;
    private String responseConfig;
    private String requestValue;
    private String responseValue;
    private ApiImportMergeSummary mergeSummary;
}