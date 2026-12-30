package com.qualitest.flow.openhttp;

import com.qualitest.flow.model.GraphJson;

/**
 * 一条开放 HTTP 入站路由。
 * 用 method + path 在整套后端里定位到某张流图及其 HTTP 入口节点。
 * envId 用于开跑时装载环境变量，可为空；为空时本次运行不装环境变量。
 *
 * @param testProjectId 所属测试项目
 * @param testFlowId    命中的测试流主键
 * @param entryNodeId   图上 HTTP 入口节点 id，作为开跑起点
 * @param method        已规范化的 HTTP 方法（大写）
 * @param path          已规范化的路径（以 / 开头、无尾斜杠，根为 /）
 * @param envId         入口配置的环境 id，可空
 * @param graph         解析后的整图快照，供入站直接跑图
 */
public record OpenHttpRoute(
        Long testProjectId,
        Long testFlowId,
        String entryNodeId,
        String method,
        String path,
        Long envId,
        GraphJson graph
) {
}
