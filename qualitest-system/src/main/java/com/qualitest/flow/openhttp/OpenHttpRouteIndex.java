package com.qualitest.flow.openhttp;

import com.qualitest.flow.cache.ParsedGraphCache;
import com.qualitest.flow.model.GraphJson;
import com.qualitest.flow.model.GraphNode;
import com.qualitest.flow.sync.FlowExternalChangeEvent;
import com.qualitest.flow.sync.FlowExternalChangeHub;
import com.qualitest.flow.validate.OpenHttpRouteCollisionGate;
import com.qualitest.project.domain.TestFlow;
import com.qualitest.project.mapper.TestFlowMapper;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 单个项目的开放 HTTP 路由索引。
 * 按 method + path 记住入口落在哪条流、哪个节点。
 * 索引里只存不含整图的引用，整图另放图缓存。
 * 流图提交、新建、删除、改名或项目删除后丢掉该项目缓存；下次查找时再扫未删除流重建。
 * 同一个 method + path 被多个入口占用时，查找不命中；占用列表仍保留全部入口，供冲突检查使用。
 * 平台保留 path 不会进入本索引。
 */
@Component
public class OpenHttpRouteIndex {

    private static final Logger log = LoggerFactory.getLogger(OpenHttpRouteIndex.class);

    private final TestFlowMapper testFlowMapper;
    private final ParsedGraphCache parsedGraphCache;
    private final FlowExternalChangeHub hub;

    /** 项目 id 到该项目最新路由快照 */
    private final ConcurrentHashMap<Long, ProjectRoutes> byProject = new ConcurrentHashMap<>();

    /** 项目索引重建次数，供测试断言是否重复扫库 */
    private final AtomicInteger rebuildCount = new AtomicInteger();

    /** 取消流变更订阅的回调 */
    private Runnable unsubscribe;

    /**
     * 单项目路由快照。
     *
     * @param byKey          无冲突的 method + path 到入口引用，供入站查找
     * @param refs           全部占用引用，含冲突双方
     * @param ambiguousKeys  同项目内被多方占用的 method + path
     */
    record ProjectRoutes(Map<String, RouteRef> byKey,
                         List<RouteRef> refs,
                         Set<String> ambiguousKeys) {}

    /**
     * 一次查找的中间结果。
     *
     * @param method  规范化后的 HTTP 方法
     * @param path    规范化后的路径
     * @param key     method 与 path 拼成的查找键
     * @param project 该项目当前快照
     */
    private record Lookup(String method, String path, String key, ProjectRoutes project) {}

    public OpenHttpRouteIndex(TestFlowMapper testFlowMapper,
                              ParsedGraphCache parsedGraphCache,
                              FlowExternalChangeHub hub) {
        this.testFlowMapper = testFlowMapper;
        this.parsedGraphCache = parsedGraphCache;
        this.hub = hub;
    }

    /** 启动后订阅流图变更，变更时丢掉对应项目的路由缓存 */
    @PostConstruct
    public void subscribe() {
        unsubscribe = hub.subscribeAll(this::onExternalChange);
    }

    /** 停止时取消订阅 */
    @PreDestroy
    void teardown() {
        if (unsubscribe != null) {
            unsubscribe.run();
            unsubscribe = null;
        }
    }

    /**
     * 在指定项目内按 method + path 查找开放路由。
     * 无匹配、参数非法、或该键存在冲突时返回 null。
     * 命中后从图缓存取出整图；图已不可用则丢掉该项目缓存并返回 null。
     */
    public OpenHttpRoute find(Long testProjectId, String method, String path) {
        Lookup lookup = lookup(testProjectId, method, path);
        if (lookup == null) {
            return null;
        }
        RouteRef ref = lookup.project().byKey().get(lookup.key());
        if (ref == null) {
            return null;
        }
        GraphJson graph = parsedGraphCache.get(ref.testFlowId());
        if (graph == null) {
            // 流已删或图不可用：索引陈旧，失效后返回未命中
            invalidateProject(testProjectId);
            return null;
        }
        return new OpenHttpRoute(
                testProjectId,
                ref.testFlowId(),
                ref.entryNodeId(),
                lookup.method(),
                lookup.path(),
                ref.envId(),
                graph);
    }

    /**
     * 判断该项目是否占用了这个 method + path。
     * 无冲突命中和冲突键都算占用。
     * 冲突时查找会失败，但仍要识别为已登记，这样请求会进入开放入站并得到未命中结果，而不会掉进管理面登录。
     */
    public boolean occupies(Long testProjectId, String method, String path) {
        Lookup lookup = lookup(testProjectId, method, path);
        if (lookup == null) {
            return false;
        }
        ProjectRoutes project = lookup.project();
        String key = lookup.key();
        return project.byKey().containsKey(key) || project.ambiguousKeys().contains(key);
    }

    /**
     * 列出该项目内全部已占用的开放路由，含冲突双方。
     * 索引尚未建立时先重建。返回结果不含整图。
     */
    public List<OpenHttpRouteCollisionGate.PeerRoute> listPeerRoutes(Long testProjectId) {
        if (testProjectId == null) {
            return List.of();
        }
        List<OpenHttpRouteCollisionGate.PeerRoute> peers = new ArrayList<>();
        for (RouteRef ref : snapshot(testProjectId).refs()) {
            peers.add(toPeer(ref));
        }
        return List.copyOf(peers);
    }

    /** 丢掉某项目的路由缓存，下次查找时重建 */
    public void invalidateProject(Long testProjectId) {
        if (testProjectId != null) {
            byProject.remove(testProjectId);
        }
    }

    /** 清空全部项目的路由缓存 */
    public void clear() {
        byProject.clear();
    }

    /** 返回累计重建次数 */
    public int getRebuildCount() {
        return rebuildCount.get();
    }

    /** 把重建次数清零 */
    public void resetCounters() {
        rebuildCount.set(0);
    }

    /**
     * 扫描该项目全部未删除流，重建路由快照。
     * 空 path 和平台保留 path 直接跳过。
     * 同一 method + path 第二次出现时，从查找表删除该键并记入冲突集合；占用列表仍追加全部入口。
     * 重建时把解析后的图写入图缓存，避免随后查找再解析一次。
     */
    ProjectRoutes rebuild(Long testProjectId) {
        rebuildCount.incrementAndGet();
        Map<String, RouteRef> byKey = new LinkedHashMap<>();
        List<RouteRef> refs = new ArrayList<>();
        Set<String> ambiguousKeys = new HashSet<>();
        TestFlow query = new TestFlow();
        query.setTestProjectId(testProjectId);
        query.setDelStatus(0);
        List<TestFlow> flows = testFlowMapper.selectTestFlowList(query);
        if (flows != null) {
            for (TestFlow flow : flows) {
                if (flow == null || flow.getGraphJson() == null || flow.getGraphJson().isBlank()) {
                    continue;
                }
                GraphJson graph;
                try {
                    graph = GraphJson.parse(flow.getGraphJson());
                } catch (Exception e) {
                    continue;
                }
                if (graph == null) {
                    continue;
                }
                Long rev = flow.getGraphRevision() != null ? flow.getGraphRevision() : 0L;
                for (OpenHttpRoute route : OpenHttpRouteCatalog.parseRoutes(
                        flow.getTestProjectId(), flow.getTestFlowId(), graph)) {
                    // 空 path 和平台保留 path 都不能作为开放入口登记
                    if (route == null || route.path() == null || route.path().isEmpty()
                            || OpenHttpRouteCatalog.reserved(route.path())) {
                        continue;
                    }
                    RouteRef ref = toRef(flow, graph, route);
                    refs.add(ref);
                    String key = routeKey(route.method(), route.path());
                    if (ambiguousKeys.contains(key)) {
                        // 已经判定冲突的键不再写回查找表
                        continue;
                    }
                    RouteRef previous = byKey.putIfAbsent(key, ref);
                    if (previous != null) {
                        // 同流内重复也算冲突，不采用先写入者获胜
                        byKey.remove(key);
                        ambiguousKeys.add(key);
                        log.warn(
                                "开放 HTTP 路由冲突：项目 {} 的 {} 同时被流 {} 节点 {} 与流 {} 节点 {} 占用，入站 404",
                                testProjectId,
                                key,
                                previous.testFlowId(),
                                previous.entryNodeId(),
                                ref.testFlowId(),
                                ref.entryNodeId());
                    }
                }
                // 重建时顺带温热图缓存，避免随后 find 再 parse
                parsedGraphCache.put(flow.getTestFlowId(), flow.getTestProjectId(), rev, graph);
            }
        }
        ProjectRoutes snapshot = new ProjectRoutes(
                Map.copyOf(byKey), List.copyOf(refs), Set.copyOf(ambiguousKeys));
        byProject.put(testProjectId, snapshot);
        return snapshot;
    }

    /**
     * 返回该项目内规范化后发生占用冲突的 method + path 键，含同一流内重复。
     * 只读，不改库。
     */
    public List<String> findAmbiguousRouteKeys(Long testProjectId) {
        if (testProjectId == null) {
            return List.of();
        }
        return snapshot(testProjectId).ambiguousKeys().stream().sorted().toList();
    }

    /** 有缓存用缓存，没有则扫描该项目未删除流重建 */
    private ProjectRoutes snapshot(Long testProjectId) {
        ProjectRoutes project = byProject.get(testProjectId);
        return project != null ? project : rebuild(testProjectId);
    }

    /** 参数合法时返回规范化查找键和项目快照，否则返回 null */
    private Lookup lookup(Long testProjectId, String method, String path) {
        String m = OpenHttpRouteCatalog.normalizeMethod(method);
        String p = OpenHttpRouteCatalog.normalizePath(path);
        if (testProjectId == null || m.isEmpty() || p.isEmpty()) {
            return null;
        }
        return new Lookup(m, p, routeKey(m, p), snapshot(testProjectId));
    }

    /** 流图或项目发生会影响路由的变更时，丢掉该项目缓存 */
    private void onExternalChange(FlowExternalChangeEvent event) {
        if (event == null || event.getType() == null) {
            return;
        }
        String type = event.getType();
        if (FlowExternalChangeEvent.TYPE_GRAPH_COMMITTED.equals(type)
                || FlowExternalChangeEvent.TYPE_FLOW_CREATED.equals(type)
                || FlowExternalChangeEvent.TYPE_FLOW_DELETED.equals(type)
                || FlowExternalChangeEvent.TYPE_FLOW_META_CHANGED.equals(type)
                || FlowExternalChangeEvent.TYPE_PROJECT_DELETED.equals(type)) {
            invalidateProject(event.getTestProjectId());
        }
    }

    /** 把已规范化的 method 与 path 拼成查找键 */
    static String routeKey(String method, String path) {
        return method + " " + path;
    }

    /** 把解析出的路由收成不含整图的索引引用，并补上流名和节点名 */
    private static RouteRef toRef(TestFlow flow, GraphJson graph, OpenHttpRoute route) {
        return new RouteRef(
                route.testFlowId(),
                route.entryNodeId(),
                route.method(),
                route.path(),
                route.envId(),
                flow.getFlowName(),
                nodeName(graph, route.entryNodeId()));
    }

    /** 把索引引用转成冲突检查和画布预检使用的占用信息 */
    private static OpenHttpRouteCollisionGate.PeerRoute toPeer(RouteRef ref) {
        return new OpenHttpRouteCollisionGate.PeerRoute(
                ref.testFlowId(),
                ref.flowName(),
                ref.entryNodeId(),
                ref.nodeName(),
                ref.method(),
                ref.path());
    }

    /** 按入口节点 id 取节点显示名，找不到返回 null */
    private static String nodeName(GraphJson graph, String entryNodeId) {
        GraphNode node = OpenHttpRouteCatalog.findNode(graph, entryNodeId);
        return node != null ? node.getName() : null;
    }

    /**
     * 索引中的路由引用，不含整图。
     *
     * @param testFlowId  所属测试流
     * @param entryNodeId HTTP 入口节点 id
     * @param method      已规范化的方法
     * @param path        已规范化的路径
     * @param envId       入口环境 id，可空
     * @param flowName    流名称，供冲突说明展示
     * @param nodeName    入口节点名称，供冲突说明展示
     */
    public record RouteRef(
            Long testFlowId,
            String entryNodeId,
            String method,
            String path,
            Long envId,
            String flowName,
            String nodeName) {}
}
