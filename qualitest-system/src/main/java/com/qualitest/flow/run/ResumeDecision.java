package com.qualitest.flow.run;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * paused Run 的续跑决策（引擎内部模型，由 API 参数映射而来）。
 * <p>
 * 2.0 只有 {@code await_input} 暂停，合法决策仅「提交填表继续」或「中止」。
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ResumeDecision {

    /** 中止本次 Run */
    public static final String ABORT = "abort";
    /**
     * 提交填表结果后完成 Input 节点并继续。
     * 仅当暂停原因为 await_input 时合法；须同时带 inputs 字段值。
     */
    public static final String CONTINUE_WITH_INPUT = "continueWithInput";

    /** 决策字符串，取上方常量之一 */
    private String decision;

    /**
     * continueWithInput 时客户端提交的字段值：字段 name → 值
     * （string / number / boolean / 数组）。
     */
    private java.util.Map<String, Object> inputs;

    /**
     * continueWithInput 校验写入 flow 后的 assigns 明细。
     * 由执行器在调用续跑规划前填入，不来自 API。
     */
    private Object completionAssigns;

    /** 操作者用户名，写入 resume 决策审计步 */
    private String operator;

    public boolean isAbort() {
        return ABORT.equalsIgnoreCase(decision);
    }

    public boolean isContinueWithInput() {
        return CONTINUE_WITH_INPUT.equalsIgnoreCase(decision);
    }
}
