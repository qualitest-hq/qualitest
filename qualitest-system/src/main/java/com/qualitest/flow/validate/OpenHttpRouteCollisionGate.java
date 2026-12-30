package com.qualitest.flow.validate;

import cn.hutool.core.util.StrUtil;
import com.qualitest.flow.model.GraphJson;
import com.qualitest.flow.model.GraphNode;
import com.qualitest.flow.openhttp.OpenHttpRoute;
import com.qualitest.flow.openhttp.OpenHttpRouteCatalog;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 开放 HTTP 路由冲突判定。
 * 先检查当前图内部是否有两个入口占用同一 method + path，
 * 再检查当前图的入口是否已被全站其它流占用。
 * 保存图时不因冲突拒绝落盘；画布提示、开跑和入站会使用这里给出的冲突说明。
 */
public final class OpenHttpRouteCollisionGate {

    private OpenHttpRouteCollisionGate() {}

    /**
     * 一条已占用的开放路由，用于冲突比对和画布预检。
     * method / path 应为已规范化的值。
     *
     * @param testFlowId 所属测试流 id
     * @param flowName   所属测试流名称
     * @param nodeId     入口节点 id
     * @param nodeName   入口节点名称
     * @param method     HTTP 方法
     * @param path       路由路径
     */
    public record PeerRoute(
            Long testFlowId,
            String flowName,
            String nodeId,
            String nodeName,
            String method,
            String path) {}

    /**
     * 检查当前图的开放路由冲突。
     * 先扫本图，同一 method + path 出现两次即记为本流冲突；
     * 再拿本图路由与 peers 比对，跳过属于当前流自己的旧占用。
     *
     * @param graph         当前图
     * @param currentFlowId 当前流 id，用来排除自身旧路由；可空
     * @param peers         全站已占用的路由
     * @return 冲突说明列表；无冲突时为空列表
     */
    public static List<String> validate(GraphJson graph, Long currentFlowId, List<PeerRoute> peers) {
        List<String> errors = new ArrayList<>();
        if (graph == null || graph.getNodes() == null) {
            return errors;
        }

        // 先扫描本图内的路由，记录每个 method+path 的占用节点，重复即报自冲突
        Map<String, String> localOwners = new LinkedHashMap<>();
        for (OpenHttpRoute route : OpenHttpRouteCatalog.parseRoutes(null, currentFlowId, graph)) {
            if (route == null || route.path() == null || route.path().isBlank()) {
                continue;
            }
            String key = route.method() + " " + route.path();
            GraphNode node = OpenHttpRouteCatalog.findNode(graph, route.entryNodeId());
            String nodeLabel = nodeLabel(node, route.entryNodeId());
            String previous = localOwners.putIfAbsent(key, nodeLabel);
            if (previous != null) {
                errors.add("开放 HTTP 入口冲突：" + key + " 在本流被「"
                        + previous + "」与「" + nodeLabel + "」同时占用");
            }
        }

        if (peers == null || peers.isEmpty()) {
            return errors;
        }
        // 再把本图路由与其它流的路由逐一比对
        for (Map.Entry<String, String> local : localOwners.entrySet()) {
            String key = local.getKey();
            for (PeerRoute peer : peers) {
                if (peer == null || peer.path() == null || peer.path().isBlank()) {
                    continue;
                }
                if (currentFlowId != null && currentFlowId.equals(peer.testFlowId())) {
                    continue;
                }
                String peerKey = peer.method() + " " + peer.path();
                if (!key.equals(peerKey)) {
                    continue;
                }
                errors.add("开放 HTTP 入口冲突：" + key + " 已被流「"
                        + StrUtil.blankToDefault(peer.flowName(), "#" + peer.testFlowId())
                        + "」的入口「"
                        + peerNodeLabel(peer)
                        + "」占用（本流节点「" + local.getValue() + "」）");
            }
        }
        return errors;
    }

    /** 取本图节点的展示标签：优先节点名，其次节点 id，最后回退传入 id */
    private static String nodeLabel(GraphNode node, String fallbackId) {
        if (node != null && StrUtil.isNotBlank(node.getName())) {
            return node.getName().trim();
        }
        if (node != null && StrUtil.isNotBlank(node.getId())) {
            return node.getId().trim();
        }
        return StrUtil.blankToDefault(fallbackId, "?");
    }

    /** 取其它流入口节点的展示标签：优先节点名，其次节点 id */
    private static String peerNodeLabel(PeerRoute peer) {
        if (peer == null) {
            return "?";
        }
        if (StrUtil.isNotBlank(peer.nodeName())) {
            return peer.nodeName().trim();
        }
        return StrUtil.blankToDefault(peer.nodeId(), "?");
    }
}
