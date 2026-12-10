package com.qualitest.ai.scenario.flow;

import org.springframework.core.io.ClassPathResource;
import org.springframework.util.StreamUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * 测试流 AI 相关 classpath 资源路径（目录 ai/）。
 */
public final class FlowDesignPromptResources {

    private FlowDesignPromptResources() {}

    /**
     * System 角色提示词：助手职责、节点类型、占位符、何时调用 submit_* 与只读工具。
     */
    public static final String SYSTEM_PROMPT = "ai/flow-design-system-prompt.txt";

    /**
     * 全自动追加段：仅当请求 autopilotEnabled 时拼入 system。
     */
    public static final String AUTOPILOT_PROMPT = "ai/flow-design-autopilot-prompt.txt";

    /**
     * Web 造流 Agent 的 function 清单：只读查询 + 分类型 submit_* 单元工具参数 Schema。
     */
    public static final String TOOLS_DEFINITION = "ai/flow-design-tools.json";

    /**
     * MCP 协议工具定义：名称、说明与参数 Schema（只读、写流、导入接口均收录在此文件）。
     * 运行时再按成员 MCP 门控裁剪可见工具列表。
     */
    public static final String MCP_PROTOCOL_TOOLS = "ai/mcp-protocol-tools.json";

    /**
     * 按路径加载 classpath 文本资源
     *
     * @param path 资源路径
     * @return 文本内容
     */
    public static String loadText(String path) throws IOException {
        ClassPathResource resource = new ClassPathResource(path);
        return StreamUtils.copyToString(resource.getInputStream(), StandardCharsets.UTF_8);
    }
}
