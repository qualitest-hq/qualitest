package com.qualitest.flow.openhttp;

import com.qualitest.flow.model.GraphJson;
import com.qualitest.flow.validate.FlowIssue;
import com.qualitest.flow.validate.FlowIssueCodes;
import com.qualitest.flow.validate.OpenHttpRouteCollisionGate;
import com.qualitest.project.mapper.TestProjectMapper;
import com.qualitest.project.result.TestFlowResult;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 开放 HTTP 路由对外入口。
 * 提供按项目解析路由、判断全站是否占用、按 method+path 定位项目、
 * 列出全站已占用路由、给出当前图的冲突诊断，以及给流列表打冲突标记。
 * 保存图时只落盘，不在这里拒绝保存。
 * 开跑、入站、画布和列表都通过本类询问占用与冲突。
 */
@Component
@RequiredArgsConstructor
public class OpenHttpRouteRegistry {

    /** 请求属性名：缓存本次请求的全站占用扫描结果，避免同一次请求重复扫库 */
    private static final String OCCUPANT_CACHE_ATTR = OpenHttpRouteRegistry.class.getName() + ".occupants";

    private final OpenHttpRouteIndex routeIndex;
    private final TestProjectMapper testProjectMapper;

    /**
     * 一次占用扫描的缓存。
     *
     * @param key 规范化后的 method 与 path
     * @param ids 占用该键的项目 id 列表
     */
    private record OccupantCache(String key, List<Long> ids) {}

    /**
     * 在指定项目内按 method + path 解析入站路由。
     * 无匹配，或该键因多方占用已从查找索引剔除时，返回 null。
     */
    public OpenHttpRoute resolve(Long testProjectId, String method, String path) {
        return routeIndex.find(testProjectId, method, path);
    }

    /**
     * 全站是否有项目占用该 method + path，冲突键也算占用。
     * 保留 path 视为未登记。
     */
    public boolean occupied(String method, String path) {
        return occupied(currentRequest(), method, path);
    }

    /**
     * 从请求中抽出 method 与业务 path，再判断是否已被开放入口占用。
     * 请求为空时视为未占用。
     */
    public boolean occupied(HttpServletRequest request) {
        if (request == null) {
            return false;
        }
        return occupied(
                request,
                request.getMethod(),
                OpenHttpRouteCatalog.businessPath(request.getRequestURI(), request.getContextPath()));
    }

    /** 结合当前请求缓存，判断该 method + path 是否已被占用 */
    private boolean occupied(HttpServletRequest request, String method, String path) {
        return !occupantIds(request, method, path).isEmpty();
    }

    /**
     * 按全站 method + path 定位项目。
     * 只有恰好一个项目占用时返回该项目 id；无人占用或多项目同键都返回 null。
     */
    public Long locateProjectId(String method, String path) {
        List<Long> occupants = occupantIds(currentRequest(), method, path);
        if (occupants.size() != 1) {
            return null;
        }
        return occupants.get(0);
    }

    /**
     * 扫描全部未删除项目，收集占用该 method + path 的项目 id。
     * 同一请求内会复用扫描结果：先看请求上下文中的 request，再看调用方传入的 request。
     */
    private List<Long> occupantIds(HttpServletRequest request, String method, String path) {
        String m = OpenHttpRouteCatalog.normalizeMethod(method);
        String p = OpenHttpRouteCatalog.normalizePath(path);
        // 空 path 和平台保留 path 都不算开放占用
        if (p.isEmpty() || OpenHttpRouteCatalog.reserved(p)) {
            return List.of();
        }
        String cacheKey = OpenHttpRouteIndex.routeKey(m, p);
        HttpServletRequest holderRequest = currentRequest();
        OccupantCache cached = readCache(holderRequest, cacheKey);
        if (cached == null) {
            cached = readCache(request, cacheKey);
        }
        if (cached != null) {
            return cached.ids();
        }
        List<Long> occupants = new ArrayList<>();
        for (Long projectId : activeProjectIds()) {
            if (routeIndex.occupies(projectId, m, p)) {
                occupants.add(projectId);
            }
        }
        OccupantCache stored = new OccupantCache(cacheKey, List.copyOf(occupants));
        writeCache(holderRequest, stored);
        if (request != holderRequest) {
            writeCache(request, stored);
        }
        return stored.ids();
    }

    /** 从请求属性读取占用缓存；键不一致或类型不对时视为未命中 */
    private static OccupantCache readCache(HttpServletRequest request, String cacheKey) {
        if (request == null) {
            return null;
        }
        Object cached = request.getAttribute(OCCUPANT_CACHE_ATTR);
        if (cached instanceof OccupantCache hit && cacheKey.equals(hit.key())) {
            return hit;
        }
        return null;
    }

    /** 把占用扫描结果写到请求属性，供同一次请求后续步骤复用 */
    private static void writeCache(HttpServletRequest request, OccupantCache cache) {
        if (request != null) {
            request.setAttribute(OCCUPANT_CACHE_ATTR, cache);
        }
    }

    /** 取当前线程绑定的 HTTP 请求；没有请求上下文时返回 null */
    private static HttpServletRequest currentRequest() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attrs) {
            return attrs.getRequest();
        }
        return null;
    }

    /**
     * 列出全站已占用的开放路由，供画布检查 method + path 是否冲突。
     * testProjectId 为空时返回空列表；有值时只用来确认调用发生在某个项目里，结果仍是全站占用。
     */
    public List<OpenHttpRouteCollisionGate.PeerRoute> listPeers(Long testProjectId) {
        if (testProjectId == null) {
            return List.of();
        }
        return listAllPeerRoutes();
    }

    /**
     * 检查当前图的开放路由是否与全站其它入口冲突，并转成统一问题列表。
     * 项目 id 为空时不拿 peers，只检查本图内部冲突。
     */
    public List<FlowIssue> conflicts(
            GraphJson graph, Long testProjectId, Long currentFlowId, FlowIssue.Stage stage) {
        List<OpenHttpRouteCollisionGate.PeerRoute> peers =
                testProjectId != null ? listAllPeerRoutes() : List.of();
        List<String> messages = OpenHttpRouteCollisionGate.validate(graph, currentFlowId, peers);
        List<FlowIssue> issues = new ArrayList<>(messages.size());
        FlowIssue.Stage effective = stage != null ? stage : FlowIssue.Stage.RUN;
        for (String message : messages) {
            issues.add(FlowIssue.error(
                    FlowIssueCodes.ENTRY_ROUTE_CONFLICT, effective, null, message));
        }
        return issues;
    }

    /**
     * 给流列表行标注开放路由冲突。
     * 同一 method + path 被两个及以上入口占用时，相关流都会打上冲突标记和说明。
     */
    public void annotateFlows(List<TestFlowResult> rows, Long testProjectId) {
        if (rows == null || rows.isEmpty() || testProjectId == null) {
            return;
        }
        // 先按 method + path 把全站占用分组
        Map<String, List<OpenHttpRouteCollisionGate.PeerRoute>> byKey = new LinkedHashMap<>();
        for (OpenHttpRouteCollisionGate.PeerRoute peer : listAllPeerRoutes()) {
            if (peer == null) {
                continue;
            }
            String key = OpenHttpRouteIndex.routeKey(peer.method(), peer.path());
            byKey.computeIfAbsent(key, k -> new ArrayList<>()).add(peer);
        }
        Map<Long, String> messages = new LinkedHashMap<>();
        for (Map.Entry<String, List<OpenHttpRouteCollisionGate.PeerRoute>> grouped : byKey.entrySet()) {
            List<OpenHttpRouteCollisionGate.PeerRoute> entries = grouped.getValue();
            if (entries.size() < 2) {
                continue;
            }
            for (OpenHttpRouteCollisionGate.PeerRoute entry : entries) {
                Long flowId = entry.testFlowId();
                if (flowId == null) {
                    continue;
                }
                List<String> others = new ArrayList<>();
                for (OpenHttpRouteCollisionGate.PeerRoute peer : entries) {
                    if (!Objects.equals(peer.testFlowId(), flowId)
                            || !Objects.equals(peer.nodeId(), entry.nodeId())) {
                        others.add(peerLabel(peer));
                    }
                }
                String who = others.isEmpty() ? "本流其它入口" : String.join("、", others);
                messages.merge(flowId, grouped.getKey() + " 与 " + who + " 冲突", (a, b) -> a + "；" + b);
            }
        }
        for (TestFlowResult row : rows) {
            if (row == null || row.getTestFlowId() == null) {
                continue;
            }
            String message = messages.get(row.getTestFlowId());
            if (message != null) {
                row.setRouteConflict(Boolean.TRUE);
                row.setRouteConflictMessage("开放 HTTP 入口冲突：" + message);
            }
        }
    }

    /** 丢掉某项目的路由索引缓存，写库后调用，避免继续用旧图 */
    public void invalidateProject(Long testProjectId) {
        routeIndex.invalidateProject(testProjectId);
    }

    /** 汇总全部未删除项目里已登记的开放路由 */
    private List<OpenHttpRouteCollisionGate.PeerRoute> listAllPeerRoutes() {
        List<OpenHttpRouteCollisionGate.PeerRoute> peers = new ArrayList<>();
        for (Long projectId : activeProjectIds()) {
            peers.addAll(routeIndex.listPeerRoutes(projectId));
        }
        return peers;
    }

    /** 查出全部未删除项目 id；没有项目时返回空列表 */
    private List<Long> activeProjectIds() {
        List<Long> ids = testProjectMapper.selectActiveTestProjectIds();
        return ids == null || ids.isEmpty() ? List.of() : ids;
    }

    /** 把占用方写成「流名 + 入口名」，缺名时回退到 id */
    private static String peerLabel(OpenHttpRouteCollisionGate.PeerRoute peer) {
        String flow = peer.flowName() != null && !peer.flowName().isBlank()
                ? peer.flowName()
                : "流#" + peer.testFlowId();
        String node = peer.nodeName() != null && !peer.nodeName().isBlank()
                ? peer.nodeName()
                : peer.nodeId();
        return "「" + flow + "」入口「" + node + "」";
    }
}
