package com.qualitest.ai.scenario.flow;

import com.qualitest.ai.scenario.flow.model.TestFlowDesignRequest;
import com.qualitest.ai.tools.flow.TestFlowAccessSupport;
import com.qualitest.common.exception.ServiceException;
import com.qualitest.project.enums.TestProjectMemberPerm;
import com.qualitest.project.result.TestFlowResult;
import com.qualitest.project.service.ITestFlowService;
import com.qualitest.project.service.ITestProjectMemberService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 测试流 AI 设计入口：校验项目成员 AI 权限，并确认测试流属于指定项目。
 * 模板设计模式不校验成员与流归属。
 * 带了测试流 id 时，以库中所属项目为准；请求体项目 id 对不上库中值则拒绝。
 * 没有项目 id 时拒绝。普通造流要求造流 AI 权限；开启全自动时再要求造流写库权限。
 */
@Component
@RequiredArgsConstructor
public class TestFlowDesignAccessValidator {

    /** 项目成员权限校验 */
    private final ITestProjectMemberService testProjectMemberService;

    /** 按流 id 读取测试流 */
    private final ITestFlowService testFlowService;

    /**
     * 非模板模式：要求 ai:flow:design；开启全自动时再要求 ai:flow:write；并确认流归属项目。
     *
     * @param request 造流设计请求
     */
    public void validateMemberAndFlow(TestFlowDesignRequest request) {
        if (request == null) {
            throw new ServiceException("请求不能为空");
        }
        if (request.isTemplateDesignMode()) {
            return;
        }
        Long projectId = request.getTestProjectId();
        if (request.getTestFlowId() != null) {
            TestFlowResult flow = testFlowService.selectTestFlowResult(request.getTestFlowId());
            if (flow == null || flow.getTestProjectId() == null) {
                throw new ServiceException("测试流不存在");
            }
            if (projectId != null && !projectId.equals(flow.getTestProjectId())) {
                throw new ServiceException("测试流不属于当前项目");
            }
            projectId = flow.getTestProjectId();
            request.setTestProjectId(projectId);
        }
        if (projectId == null) {
            throw new ServiceException("testProjectId 不能为空");
        }
        testProjectMemberService.requirePerm(projectId, TestProjectMemberPerm.AI_FLOW_DESIGN);
        if (request.isAutopilotEnabledEffective()) {
            testProjectMemberService.requirePerm(projectId, TestProjectMemberPerm.AI_FLOW_WRITE);
        }
        if (request.getTestFlowId() != null) {
            var access = TestFlowAccessSupport.resolveFlowInProject(
                    request.getTestFlowId(), projectId, testFlowService);
            if (!access.isOk()) {
                throw new ServiceException(access.errorMessage());
            }
        }
    }
}
