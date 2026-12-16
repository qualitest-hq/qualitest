package com.qualitest.project.service.impl;

import cn.hutool.core.util.IdUtil;
import com.qualitest.common.utils.DateUtils;
import com.qualitest.project.domain.TestPluginAudit;
import com.qualitest.project.mapper.TestPluginAuditMapper;
import com.qualitest.project.params.TestPluginAuditParams;
import com.qualitest.project.result.TestPluginAuditResult;
import com.qualitest.project.service.ITestPluginAuditService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;

/**
 * 平台插件审计服务实现。
 * 列表和详情走查询；插入时若没有主键则生成雪花 ID，并写入创建时间。
 */
@Service
public class TestPluginAuditServiceImpl implements ITestPluginAuditService {
    @Autowired
    private TestPluginAuditMapper testPluginAuditMapper;

    /**
     * 按筛选条件查询审计列表。
     *
     * @param params 种类、范围、插件、环境、能力、成败、时间窗等条件
     * @return 审计结果集合
     */
    @Override
    public List<TestPluginAuditResult> selectTestPluginAuditResultList(TestPluginAuditParams params) {
        return testPluginAuditMapper.selectTestPluginAuditResultList(params);
    }

    /**
     * 按主键取一条审计详情。
     *
     * @param testPluginAuditId 审计主键
     * @return 审计详情
     */
    @Override
    public TestPluginAuditResult selectTestPluginAuditResult(Long testPluginAuditId) {
        return testPluginAuditMapper.selectTestPluginAuditResult(testPluginAuditId);
    }

    /**
     * 追加一条审计。没有主键时生成雪花 ID，并写入当前时间。
     *
     * @param testPluginAudit 待插入的审计行
     * @return 插入行数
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
}
