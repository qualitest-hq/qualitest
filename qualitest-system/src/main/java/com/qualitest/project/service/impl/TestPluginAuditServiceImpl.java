package com.qualitest.project.service.impl;

import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.StrUtil;
import com.qualitest.common.utils.SecurityUtils;
import java.util.List;
import java.util.Objects;
import com.qualitest.common.utils.DateUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import com.qualitest.project.mapper.TestPluginAuditMapper;
import com.qualitest.project.domain.TestPluginAudit;
import com.qualitest.project.params.TestPluginAuditParams;
import com.qualitest.project.result.TestPluginAuditResult;
import com.qualitest.project.service.ITestPluginAuditService;
import org.springframework.transaction.annotation.Transactional;

/**
 * 平台插件审计Service业务层处理
 * 
 * @author qualitest
 * @date 2026-12-16
 */
@Service
public class TestPluginAuditServiceImpl implements ITestPluginAuditService {
    @Autowired
    private TestPluginAuditMapper testPluginAuditMapper;

    /**
     * 查询平台插件审计列表
     *
     * @param testPluginAudit 平台插件审计
     * @return 平台插件审计
     */
    @Override
    public List<TestPluginAudit> selectTestPluginAuditList(TestPluginAudit testPluginAudit) {
        return testPluginAuditMapper.selectTestPluginAuditList(testPluginAudit);
    }

    /**
     * 查询平台插件审计
     *
     * @param testPluginAuditId 平台插件审计主键
     * @return 平台插件审计
     */
    @Override
    public TestPluginAudit selectTestPluginAuditById(Long testPluginAuditId) {
        return testPluginAuditMapper.selectTestPluginAuditById(testPluginAuditId);
    }

    /**
     * 查询平台插件审计Result列表
     *
     * @param params 平台插件审计Params
     * @return 平台插件审计Result集合
     */
    @Override
    public List<TestPluginAuditResult> selectTestPluginAuditResultList(TestPluginAuditParams params) {
        return testPluginAuditMapper.selectTestPluginAuditResultList(params);
    }

    /**
     * 获取平台插件审计详细信息
     *
     * @param testPluginAuditId 平台插件审计主键
     * @return 平台插件审计Result
     */
    @Override
    public TestPluginAuditResult selectTestPluginAuditResult(Long testPluginAuditId) {
        return testPluginAuditMapper.selectTestPluginAuditResult(testPluginAuditId);
    }

    /**
     * 新增平台插件审计
     *
     * @param testPluginAudit 平台插件审计
     * @return 结果
     */
    @Transactional(rollbackFor = Exception.class)
    @Override
    public int insertTestPluginAudit(TestPluginAudit testPluginAudit) {
        if (Objects.isNull(testPluginAudit.getTestPluginAuditId())) {
            testPluginAudit.setTestPluginAuditId(IdUtil.getSnowflakeNextId());
        }
        testPluginAudit.setCreateTime(DateUtils.getNowDate());
        return testPluginAuditMapper.insertTestPluginAudit(testPluginAudit);
    }

    /**
     * 修改平台插件审计
     *
     * @param testPluginAudit 平台插件审计
     * @return 结果
     */
    @Transactional(rollbackFor = Exception.class)
    @Override
    public int updateTestPluginAudit(TestPluginAudit testPluginAudit) {
        return testPluginAuditMapper.updateTestPluginAudit(testPluginAudit);
    }

    /**
     * 批量删除平台插件审计
     * 
     * @param testPluginAuditIdList 需要删除的平台插件审计主键集合
     * @return 结果
     */
    @Override
    public int deleteTestPluginAuditByIdList(List<Long> testPluginAuditIdList) {
        return testPluginAuditMapper.deleteTestPluginAuditByIdList(testPluginAuditIdList);
    }

    /**
     * 删除平台插件审计信息
     * 
     * @param testPluginAuditId 平台插件审计主键
     * @return 结果
     */
    @Override
    public int deleteTestPluginAuditById(Long testPluginAuditId) {
        return testPluginAuditMapper.deleteTestPluginAuditById(testPluginAuditId);
    }

    /**
     * 查询平台插件审计数量
     *
     * @param params 平台插件审计Params
     * @return 数量
     */
    @Override
    public int selectTestPluginAuditCount(TestPluginAuditParams params) {
        return testPluginAuditMapper.selectTestPluginAuditCount(params);
    }

    /**
     * 按条件查询单条平台插件审计
     *
     * @param params 平台插件审计Params
     * @return 平台插件审计
     */
    @Override
    public TestPluginAudit selectTestPluginAuditOne(TestPluginAuditParams params) {
        return testPluginAuditMapper.selectTestPluginAuditOne(params);
    }
}
