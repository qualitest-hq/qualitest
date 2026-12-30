package com.qualitest.project.service;

import java.util.List;
import java.util.function.Predicate;

import com.qualitest.ai.scenario.flow.model.FlowDesignPatch;
import com.qualitest.flow.model.GraphJson;
import com.qualitest.flow.validate.FlowGraphValidateResult;
import com.qualitest.flow.validate.FlowIssue;
import com.qualitest.flow.validate.OpenHttpRouteCollisionGate;
import com.qualitest.project.domain.TestFlow;
import com.qualitest.project.params.CreateSubflowFromTemplateParams;
import com.qualitest.project.params.TestFlowParams;
import com.qualitest.project.result.TestFlowResult;

/**
 * 测试流Service接口
 * 
 * @author qualitest
 * @date 2026-06-05
 */
public interface ITestFlowService {
    /**
     * 查询测试流列表
     *
     * @param testFlow 测试流
     * @return 测试流集合
     */
    List<TestFlow> selectTestFlowList(TestFlow testFlow);

    /**
     * 查询测试流
     *
     * @param testFlowId 测试流主键
     * @return 测试流
     */
    TestFlow selectTestFlowById(Long testFlowId);

    /**
     * 查询测试流Result列表
     *
     * @param params 测试流Params
     * @return 测试流Result集合
     */
    List<TestFlowResult> selectTestFlowResultList(TestFlowParams params);

    /**
     * 获取测试流详细信息
     *
     * @param testFlowId 测试流主键
     * @return 测试流Result
     */
    TestFlowResult selectTestFlowResult(Long testFlowId);

    /**
     * 新增测试流
     * 
     * @param testFlow 测试流
     * @return 结果
     */
    int insertTestFlow(TestFlow testFlow);

    /**
     * 修改测试流。
     * 写图时须带基准图版本号；服务端占写锁并做条件更新，版本不匹配抛出版本冲突。
     *
     * @param testFlow 测试流
     * @return 结果
     */
    int updateTestFlow(TestFlow testFlow);

    /**
     * 在端锁与行锁内把规范化 patch 增量应用到最新图并写库。
     * 不使用版本号 CAS；写完后 graph_revision +1。
     *
     * @param testFlowId   测试流 id
     * @param testProjectId 项目 id（可空，用于校验归属）
     * @param patch        已规范化的增量 patch
     * @param endpointId   稳定端标识；空则按短抢锁处理
     * @return 写库后的图、新版本号与警告
     */
    ApplyGraphPatchResult applyGraphPatch(Long testFlowId, Long testProjectId,
                                          FlowDesignPatch patch, String endpointId);

    /**
     * 图增量写库结果。
     *
     * @param graph    写库后的图
     * @param revision 写库后的图版本号
     * @param errors   静态校验等问题（不拦写库，有错仍可能 revision 已递增）
     */
    record ApplyGraphPatchResult(GraphJson graph, long revision, List<String> errors) {
    }

    /**
     * 平台维护批改图：行锁内重读最新图交给 rewriter 就地修改；返回 true 才写库（graph_revision +1）并发布图提交事件。
     * 不占画布编辑写锁、不做校验；流不存在、已删或图无法解析时跳过。
     *
     * @param testFlowId 测试流 id
     * @param rewriter   就地改图，返回是否有改动
     * @return 是否写库
     */
    boolean rewriteGraph(Long testFlowId, Predicate<GraphJson> rewriter);

    /**
     * 清空测试流所属目录（变为未分组）。
     *
     * @param testFlowId 测试流主键
     * @return 影响行数
     */
    int clearFlowGroupId(Long testFlowId);

    /**
     * 批量删除测试流
     * 
     * @param testFlowIdList 需要删除的测试流主键集合
     * @return 结果
     */
    int deleteTestFlowByIdList(List<Long> testFlowIdList);

    /**
     * 删除测试流信息
     * 
     * @param testFlowId 测试流主键
     * @return 结果
     */
    public int deleteTestFlowById(Long testFlowId);

    /**
     * 修改测试流为逻辑删除
     *
     * @param testFlowId 测试流ID
     * @return 结果
     */
    int logicDeleteTestFlowById(Long testFlowId);

    /**
     * 批量修改测试流为逻辑删除
     *
     * @param testFlowIdList 测试流ID集合
     * @return 结果
     */
    int logicDeleteTestFlowByIdList(List<Long> testFlowIdList);

    /**
     * 查询测试流数量
     *
     * @param params 测试流Params
     * @return 数量
     */
    int selectTestFlowCount(TestFlowParams params);

    /**
     * 按条件查询单条测试流
     *
     * @param params 测试流Params
     * @return 测试流
     */
    TestFlow selectTestFlowOne(TestFlowParams params);

    /**
     * 从平台子流模板创建项目内测试流定义。
     *
     * @return 新测试流 id
     */
    Long createFromSubflowTemplate(CreateSubflowFromTemplateParams params);

    /**
     * 列出全站已占用的开放 HTTP 路由，供画布检查 method + path 是否冲突。
     *
     * @param testProjectId 当前项目 id；为空时返回空列表。结果本身覆盖全部未删除项目
     * @return 已占用路由
     */
    List<OpenHttpRouteCollisionGate.PeerRoute> listOpenHttpPeerRoutes(Long testProjectId);

    /**
     * 按 stage 校验图，返回统一 FlowIssue 列表。
     *
     * @param graphJson     图 JSON
     * @param stage         canvas / save / run / ingress / subflow
     * @param testProjectId 项目 id（可空）
     * @param testFlowId    当前流 id（可空）
     * @param deferTopology canvas 延后拓扑
     * @param testProjectEnvId run 期 onFlowInspect 用环境 id（可空）
     */
    FlowGraphValidateResult validateGraph(
            String graphJson,
            FlowIssue.Stage stage,
            Long testProjectId,
            Long testFlowId,
            boolean deferTopology,
            Long testProjectEnvId);
}
