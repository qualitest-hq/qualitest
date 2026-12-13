package com.qualitest.project.service.impl;

import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import com.qualitest.common.exception.ServiceException;
import com.qualitest.common.utils.DateUtils;
import com.qualitest.project.auth.ProjectAuthConfigSupport;
import com.qualitest.flow.sync.FlowExternalChangePublisher;
import com.qualitest.flow.sync.FlowExternalChangeSourceHolder;
import com.qualitest.project.constant.TestProjectConstants;
import com.qualitest.project.domain.TestProject;
import com.qualitest.project.mapper.TestProjectMapper;
import com.qualitest.project.params.TestProjectParams;
import com.qualitest.project.result.TestProjectResult;
import com.qualitest.project.service.ITestProjectService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;

/**
 * 测试项目Service业务层处理
 *
 * @author qualitest
 * @date 2026-02-05
 */
@Service
public class TestProjectServiceImpl implements ITestProjectService {
    @Autowired
    private TestProjectMapper testProjectMapper;

    @Autowired
    private FlowExternalChangePublisher flowExternalChangePublisher;

    /**
     * 查询测试项目列表
     *
     * @param testProject 测试项目
     * @return 测试项目
     */
    @Override
    public List<TestProject> selectTestProjectList(TestProject testProject) {
        return testProjectMapper.selectTestProjectList(testProject);
    }

    /**
     * 查询测试项目
     *
     * @param testProjectId 测试项目主键
     * @return 测试项目
     */
    @Override
    public TestProject selectTestProjectById(Long testProjectId) {
        return testProjectMapper.selectTestProjectById(testProjectId);
    }

    /**
     * 查询测试项目Result列表
     *
     * @param params 测试项目Params
     * @return 测试项目Result集合
     */
    @Override
    public List<TestProjectResult> selectTestProjectResultList(TestProjectParams params) {
        return testProjectMapper.selectTestProjectResultList(params);
    }

    /**
     * 获取测试项目详细信息
     *
     * @param testProjectId 测试项目主键
     * @return 测试项目Result
     */
    @Override
    public TestProjectResult selectTestProjectResult(Long testProjectId) {
        TestProjectResult result = testProjectMapper.selectTestProjectResult(testProjectId);
        if (result != null) {
            // 有 Profile 但项目还没有接口时，提示去勾选模板
            result.setNeedsAuthTemplateHint(ProjectAuthConfigSupport.needsAuthTemplateHint(
                    ProjectAuthConfigSupport.parse(result.getAuthProfiles()), result.getApiCount()));
        }
        return result;
    }

    /**
     * 新增测试项目
     *
     * @param testProject 测试项目
     * @return 结果
     */
    @Transactional(rollbackFor = Exception.class)
    @Override
    public int insertTestProject(TestProject testProject) {
        if (Objects.isNull(testProject.getTestProjectId())) {
            testProject.setTestProjectId(IdUtil.getSnowflakeNextId());
        }
        if (StrUtil.isBlank(testProject.getAssetVariables())) {
            testProject.setAssetVariables(TestProjectConstants.EMPTY_ASSET_VARIABLES_JSON);
        }
        // 勾了模板：先插入空 auth_profiles；默认环境建好后再由调用方执行 Apply 写入端与种子数据
        // 没勾模板：可带非空 Profile，也可建空项目（之后在设置里从模板追加）
        List<Long> templateIds = testProject.getTemplateIds();
        boolean hasTemplates = templateIds != null && templateIds.stream().anyMatch(Objects::nonNull);
        if (hasTemplates) {
            testProject.setAuthProfiles(null);
        } else if (testProject.getAuthProfiles() != null) {
            String normalized = ProjectAuthConfigSupport.normalizeToJson(testProject.getAuthProfiles());
            testProject.setAuthProfiles(ProjectAuthConfigSupport.isEmpty(ProjectAuthConfigSupport.parse(normalized))
                    ? null
                    : normalized);
        }
        testProject.setCreateTime(DateUtils.getNowDate());
        return testProjectMapper.insertTestProject(testProject);
    }

    /**
     * 修改测试项目
     *
     * @param testProject 测试项目
     * @return 结果
     */
    @Transactional(rollbackFor = Exception.class)
    @Override
    public int updateTestProject(TestProject testProject) {
        // 素材库另有接口维护，此处不更新 asset_variables
        testProject.setAssetVariables(null);
        // 本次提交含 authProfiles（含空串清空）时规范化后写入；未提交（null）则不改动该列
        if (testProject.getAuthProfiles() != null) {
            testProject.setAuthProfiles(ProjectAuthConfigSupport.normalizeToJson(testProject.getAuthProfiles()));
        }
        normalizeDebugHttpTransportOrThrow(testProject);
        testProject.setUpdateTime(DateUtils.getNowDate());
        return testProjectMapper.updateTestProject(testProject);
    }

    /**
     * 校验接口调试发送方式：仅 browser / browser-java-forward；空串当未提交。
     */
    private static void normalizeDebugHttpTransportOrThrow(TestProject testProject) {
        String raw = testProject.getDebugHttpTransport();
        if (raw == null) {
            return;
        }
        String mode = raw.trim();
        if (mode.isEmpty()) {
            testProject.setDebugHttpTransport(null);
            return;
        }
        if (!"browser".equals(mode) && !"browser-java-forward".equals(mode)) {
            throw new ServiceException("接口调试发送方式仅支持 browser 或 browser-java-forward");
        }
        testProject.setDebugHttpTransport(mode);
    }

    /**
     * 批量删除测试项目
     *
     * @param testProjectIdList 需要删除的测试项目主键集合
     * @return 结果
     */
    @Override
    public int deleteTestProjectByIdList(List<Long> testProjectIdList) {
        int rows = testProjectMapper.deleteTestProjectByIdList(testProjectIdList);
        publishProjectDeletedEvents(testProjectIdList);
        return rows;
    }

    /**
     * 删除测试项目信息
     *
     * @param testProjectId 测试项目主键
     * @return 结果
     */
    @Override
    public int deleteTestProjectById(Long testProjectId) {
        int rows = testProjectMapper.deleteTestProjectById(testProjectId);
        if (rows > 0) {
            flowExternalChangePublisher.publishProjectDeleted(
                    testProjectId, FlowExternalChangeSourceHolder.getOrDefault());
        }
        return rows;
    }

    /**
     * 逻辑删除测试项目信息
     *
     * @param testProjectId 测试项目主键
     * @return 结果
     */
    @Override
    public int logicDeleteTestProjectById(Long testProjectId) {
        int rows = testProjectMapper.logicDeleteTestProjectById(testProjectId);
        if (rows > 0) {
            flowExternalChangePublisher.publishProjectDeleted(
                    testProjectId, FlowExternalChangeSourceHolder.getOrDefault());
        }
        return rows;
    }

    /**
     * 批量逻辑删除测试项目信息
     *
     * @param testProjectIdList 测试项目主键集合
     * @return 结果
     */
    @Override
    public int logicDeleteTestProjectByIdList(List<Long> testProjectIdList) {
        int rows = testProjectMapper.logicDeleteTestProjectByIdList(testProjectIdList);
        publishProjectDeletedEvents(testProjectIdList);
        return rows;
    }

    private void publishProjectDeletedEvents(List<Long> testProjectIdList) {
        if (testProjectIdList == null || testProjectIdList.isEmpty()) {
            return;
        }
        String source = FlowExternalChangeSourceHolder.getOrDefault();
        for (Long id : testProjectIdList) {
            if (id != null) {
                flowExternalChangePublisher.publishProjectDeleted(id, source);
            }
        }
    }

    /**
     * 查询测试项目数量
     *
     * @param params 测试项目Params
     * @return 数量
     */
    @Override
    public int selectTestProjectCount(TestProjectParams params) {
        return testProjectMapper.selectTestProjectCount(params);
    }

    /**
     * 按条件查询单条测试项目
     *
     * @param params 测试项目Params
     * @return 测试项目
     */
    @Override
    public TestProject selectTestProjectOne(TestProjectParams params) {
        return testProjectMapper.selectTestProjectOne(params);
    }

    /**
     * 统计 test_project_api 中未删除记录数，写入 test_project.api_count。
     */
    @Override
    public int refreshApiCount(Long testProjectId) {
        if (testProjectId == null) {
            return 0;
        }
        return testProjectMapper.refreshApiCount(testProjectId);
    }
}
