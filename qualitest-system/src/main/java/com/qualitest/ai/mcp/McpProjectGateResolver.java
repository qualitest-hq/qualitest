package com.qualitest.ai.mcp;

import com.qualitest.common.exception.ServiceException;
import com.qualitest.project.enums.TestProjectMemberPerm;
import com.qualitest.project.service.ITestProjectMemberService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 按项目成员权限解析 MCP 门控。
 * 分别判定读、写流、跑流、导入接口四项权限；四项都没有时返回全关。
 * 项目或操作者为空，或判定过程抛出业务异常时，也返回全关。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class McpProjectGateResolver {

    /** 项目权限判定 */
    private final ITestProjectMemberService testProjectMemberService;

    /**
     * 按项目与操作者权限推导 MCP 门控。
     * 分别读取 mcp:read、mcp:flow:write、mcp:run、mcp:api:import。
     * 非成员会抛业务异常，这里捕获后返回全关。
     *
     * @param testProjectId  项目 id
     * @param operatorUserId 操作者用户 id；空则无权限
     * @return 门控快照
     */
    public McpProjectGates resolve(Long testProjectId, Long operatorUserId) {
        if (testProjectId == null || operatorUserId == null) {
            return McpProjectGates.NONE;
        }
        try {
            boolean read = testProjectMemberService.hasPerm(
                    testProjectId, operatorUserId, TestProjectMemberPerm.MCP_READ);
            boolean write = testProjectMemberService.hasPerm(
                    testProjectId, operatorUserId, TestProjectMemberPerm.MCP_FLOW_WRITE);
            boolean run = testProjectMemberService.hasPerm(
                    testProjectId, operatorUserId, TestProjectMemberPerm.MCP_RUN);
            boolean importApis = testProjectMemberService.hasPerm(
                    testProjectId, operatorUserId, TestProjectMemberPerm.MCP_API_IMPORT);
            if (!read && !write && !run && !importApis) {
                return McpProjectGates.NONE;
            }
            return new McpProjectGates(read || write || run || importApis, write, run, importApis);
        } catch (ServiceException ex) {
            log.warn("MCP 解析项目权限失败 projectId={} userId={}: {}", testProjectId, operatorUserId, ex.getMessage());
            return McpProjectGates.NONE;
        }
    }
}
