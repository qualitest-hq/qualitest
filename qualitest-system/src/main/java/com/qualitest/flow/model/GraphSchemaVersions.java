package com.qualitest.flow.model;

/**
 * 测试流 graph_json schema 版本常量。
 */
public final class GraphSchemaVersions {

    /** 当前结构版本：入口/返回节点、out 交付、隐式扇出、pluginAction；保存与开跑校验恒为此值。 */
    public static final int CURRENT = 2;

    /** 工具类，禁止实例化 */
    private GraphSchemaVersions() {
    }
}
