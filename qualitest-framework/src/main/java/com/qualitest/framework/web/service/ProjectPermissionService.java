package com.qualitest.framework.web.service;

import com.qualitest.common.constant.ProjectConstants;
import com.qualitest.common.exception.ServiceException;
import com.qualitest.common.utils.SecurityUtils;
import com.qualitest.common.utils.ServletUtils;
import com.qualitest.project.domain.TestFlow;
import com.qualitest.project.domain.TestFlowGroup;
import com.qualitest.project.domain.TestFlowRun;
import com.qualitest.project.domain.TestProjectApi;
import com.qualitest.project.domain.TestProjectApiGroup;
import com.qualitest.project.domain.TestProjectEnv;
import com.qualitest.project.domain.TestProjectMember;
import com.qualitest.project.domain.TestProjectUserSetting;
import com.qualitest.project.domain.TestSuite;
import com.qualitest.project.enums.TestProjectMemberPerm;
import com.qualitest.project.result.TestSuiteRunResult;
import com.qualitest.project.service.ITestFlowGroupService;
import com.qualitest.project.service.ITestFlowRunService;
import com.qualitest.project.service.ITestFlowService;
import com.qualitest.project.service.ITestProjectApiGroupService;
import com.qualitest.project.service.ITestProjectApiService;
import com.qualitest.project.service.ITestProjectEnvService;
import com.qualitest.project.service.ITestProjectMemberService;
import com.qualitest.project.service.ITestSuiteRunService;
import com.qualitest.project.service.ITestSuiteService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import jakarta.servlet.http.HttpServletRequest;

/**
 * 项目权限判定，Bean 名 {@code ps}，供方法上的 {@code @PreAuthorize} 表达式调用。
 * <p>
 * 操作者：优先当前登录用户；没有登录用户时，取项目 Token 校验后写入请求属性的用户。
 * 按项目 id 判定时，项目 id、用户、权限码任一为空都返回 false。
 * 按流、接口、环境、跑流、套件、分组、成员行判定时，先按资源 id 查库，再用库中所属项目做权限判定，不使用请求体里的项目 id。
 * 资源不存在、已逻辑删除、非成员、缺少权限时返回 false，由安全框架拒绝访问。
 */
@Service("ps")
public class ProjectPermissionService {

    @Autowired
    private ITestProjectMemberService testProjectMemberService;

    @Autowired
    private ITestFlowService testFlowService;

    @Autowired
    private ITestProjectApiService testProjectApiService;

    @Autowired
    private ITestProjectEnvService testProjectEnvService;

    @Autowired
    private ITestFlowRunService testFlowRunService;

    @Autowired
    private ITestSuiteService testSuiteService;

    @Autowired
    private ITestSuiteRunService testSuiteRunService;

    @Autowired
    private ITestProjectApiGroupService testProjectApiGroupService;

    @Autowired
    private ITestFlowGroupService testFlowGroupService;

    /**
     * 当前操作者是否为该项目成员（平台超管视为成员）。
     * 项目 id 或操作者为空时返回 false。
     * 非成员时成员校验会抛业务异常，这里吞掉并返回 false。
     *
     * @param testProjectId 项目 id
     * @return 是成员时 true
     */
    public boolean isMember(Long testProjectId) {
        Long userId = resolveUserId();
        if (testProjectId == null || userId == null) {
            return false;
        }
        try {
            testProjectMemberService.getCheckProjectMemberRole(testProjectId, userId);
            return true;
        } catch (ServiceException ex) {
            return false;
        }
    }

    /**
     * 当前操作者在指定项目下是否具备权限码。
     * 项目 id、操作者为空，或权限码无法识别时返回 false。
     * 非成员时成员校验会抛业务异常，这里吞掉并返回 false。
     *
     * @param testProjectId 项目 id
     * @param permCode      权限编码，如 {@code flow:view}
     * @return 具备时 true
     */
    public boolean hasPermi(Long testProjectId, String permCode) {
        TestProjectMemberPerm perm = TestProjectMemberPerm.getByCode(permCode);
        Long userId = resolveUserId();
        if (testProjectId == null || userId == null || perm == null) {
            return false;
        }
        try {
            return testProjectMemberService.hasPerm(testProjectId, userId, perm);
        } catch (ServiceException ex) {
            return false;
        }
    }

    /**
     * 项目 Token 入口：用 Token 绑定的项目判定权限。
     * 请求上没有 Token 绑定信息时返回 false。
     *
     * @param permCode 权限编码
     * @return 具备时 true
     */
    public boolean hasTokenPermi(String permCode) {
        TestProjectUserSetting setting = tokenSetting();
        if (setting == null) {
            return false;
        }
        return hasPermi(setting.getTestProjectId(), permCode);
    }

    /**
     * 按测试流 id 查库，再验所属项目权限。
     * 流不存在或已删除时返回 false。
     */
    public boolean hasFlowPermi(Long testFlowId, String permCode) {
        if (testFlowId == null) {
            return false;
        }
        TestFlow flow = testFlowService.selectTestFlowById(testFlowId);
        if (flow == null || (flow.getDelStatus() != null && flow.getDelStatus() != 0)) {
            return false;
        }
        return hasPermi(flow.getTestProjectId(), permCode);
    }

    /**
     * 按接口 id 查库，再验所属项目权限。
     * 接口不存在或已删除时返回 false。
     */
    public boolean hasApiPermi(Long testProjectApiId, String permCode) {
        if (testProjectApiId == null) {
            return false;
        }
        TestProjectApi api = testProjectApiService.selectTestProjectApiById(testProjectApiId);
        if (api == null || (api.getDelStatus() != null && api.getDelStatus() != 0)) {
            return false;
        }
        return hasPermi(api.getTestProjectId(), permCode);
    }

    /**
     * 按环境 id 查库，再验所属项目权限。
     * 环境不存在或已删除时返回 false。
     */
    public boolean hasEnvPermi(Long testProjectEnvId, String permCode) {
        if (testProjectEnvId == null) {
            return false;
        }
        TestProjectEnv env = testProjectEnvService.selectTestProjectEnvById(testProjectEnvId);
        if (env == null || (env.getDelStatus() != null && env.getDelStatus() != 0)) {
            return false;
        }
        return hasPermi(env.getTestProjectId(), permCode);
    }

    /**
     * 按跑流记录 id 查库，再经测试流取所属项目并验权限。
     * 记录不存在、已删除或未关联测试流时返回 false。
     */
    public boolean hasRunPermi(Long testFlowRunId, String permCode) {
        if (testFlowRunId == null) {
            return false;
        }
        TestFlowRun run = testFlowRunService.selectTestFlowRunById(testFlowRunId);
        if (run == null || run.getTestFlowId() == null
                || (run.getDelStatus() != null && run.getDelStatus() != 0)) {
            return false;
        }
        return hasFlowPermi(run.getTestFlowId(), permCode);
    }

    /**
     * 按套件 id 查库，再验所属项目权限。
     * 套件不存在或已删除时返回 false。
     */
    public boolean hasSuitePermi(Long testSuiteId, String permCode) {
        if (testSuiteId == null) {
            return false;
        }
        TestSuite suite = testSuiteService.selectTestSuiteById(testSuiteId);
        if (suite == null || (suite.getDelStatus() != null && suite.getDelStatus() != 0)) {
            return false;
        }
        return hasPermi(suite.getTestProjectId(), permCode);
    }

    /**
     * 按套件运行 id 查库，再验所属项目权限。
     * 运行记录不存在或未带项目 id 时返回 false。
     */
    public boolean hasSuiteRunPermi(Long testSuiteRunId, String permCode) {
        if (testSuiteRunId == null) {
            return false;
        }
        TestSuiteRunResult run = testSuiteRunService.selectTestSuiteRunResult(testSuiteRunId);
        if (run == null || run.getTestProjectId() == null) {
            return false;
        }
        return hasPermi(run.getTestProjectId(), permCode);
    }

    /**
     * 按接口分组 id 查库，再验所属项目权限。
     * 分组不存在或已删除时返回 false。
     */
    public boolean hasApiGroupPermi(Long apiGroupId, String permCode) {
        if (apiGroupId == null) {
            return false;
        }
        TestProjectApiGroup group = testProjectApiGroupService.selectTestProjectApiGroupById(apiGroupId);
        if (group == null || (group.getDelStatus() != null && group.getDelStatus() != 0)) {
            return false;
        }
        return hasPermi(group.getTestProjectId(), permCode);
    }

    /**
     * 按流分组 id 查库，再验所属项目权限。
     * 分组不存在或已删除时返回 false。
     */
    public boolean hasFlowGroupPermi(Long flowGroupId, String permCode) {
        if (flowGroupId == null) {
            return false;
        }
        TestFlowGroup group = testFlowGroupService.selectTestFlowGroupById(flowGroupId);
        if (group == null || (group.getDelStatus() != null && group.getDelStatus() != 0)) {
            return false;
        }
        return hasPermi(group.getTestProjectId(), permCode);
    }

    /**
     * 按成员行 id 查库，再验所属项目权限。
     * 成员行不存在或已删除时返回 false。
     */
    public boolean hasMemberPermi(Long testProjectMemberId, String permCode) {
        if (testProjectMemberId == null) {
            return false;
        }
        TestProjectMember member = testProjectMemberService.selectTestProjectMemberById(testProjectMemberId);
        if (member == null || (member.getDelStatus() != null && member.getDelStatus() != 0)) {
            return false;
        }
        return hasPermi(member.getTestProjectId(), permCode);
    }

    /**
     * 解析当前操作者：登录用户优先，否则取项目 Token 绑定用户。
     * 两种都取不到时返回 null，调用方按无权限处理。
     */
    Long resolveUserId() {
        try {
            return SecurityUtils.getUserId();
        } catch (Exception ignored) {
            TestProjectUserSetting setting = tokenSetting();
            return setting != null ? setting.getUserId() : null;
        }
    }

    /**
     * 从当前请求属性读取项目 Token 校验后写入的用户设置。
     * 没有请求、属性为空或类型不对时返回 null。
     */
    private TestProjectUserSetting tokenSetting() {
        try {
            HttpServletRequest request = ServletUtils.getRequest();
            if (request == null) {
                return null;
            }
            Object attr = request.getAttribute(ProjectConstants.PROJECT_SETTING_ATTR);
            return attr instanceof TestProjectUserSetting setting ? setting : null;
        } catch (Exception ignored) {
            return null;
        }
    }
}
