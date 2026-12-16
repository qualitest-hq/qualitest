package com.qualitest.project.service;

import java.util.List;
import com.qualitest.project.domain.TestPluginAudit;
import com.qualitest.project.params.TestPluginAuditParams;
import com.qualitest.project.result.TestPluginAuditResult;

/**
 * 平台插件审计Service接口
 * 
 * @author qualitest
 * @date 2026-12-16
 */
public interface ITestPluginAuditService {
    /**
     * 查询平台插件审计列表
     *
     * @param testPluginAudit 平台插件审计
     * @return 平台插件审计集合
     */
    List<TestPluginAudit> selectTestPluginAuditList(TestPluginAudit testPluginAudit);

    /**
     * 查询平台插件审计
     *
     * @param testPluginAuditId 平台插件审计主键
     * @return 平台插件审计
     */
    TestPluginAudit selectTestPluginAuditById(Long testPluginAuditId);

    /**
     * 查询平台插件审计Result列表
     *
     * @param params 平台插件审计Params
     * @return 平台插件审计Result集合
     */
    List<TestPluginAuditResult> selectTestPluginAuditResultList(TestPluginAuditParams params);

    /**
     * 获取平台插件审计详细信息
     *
     * @param testPluginAuditId 平台插件审计主键
     * @return 平台插件审计Result
     */
    TestPluginAuditResult selectTestPluginAuditResult(Long testPluginAuditId);

    /**
     * 新增平台插件审计
     * 
     * @param testPluginAudit 平台插件审计
     * @return 结果
     */
    int insertTestPluginAudit(TestPluginAudit testPluginAudit);

    /**
     * 修改平台插件审计
     * 
     * @param testPluginAudit 平台插件审计
     * @return 结果
     */
    int updateTestPluginAudit(TestPluginAudit testPluginAudit);

    /**
     * 批量删除平台插件审计
     * 
     * @param testPluginAuditIdList 需要删除的平台插件审计主键集合
     * @return 结果
     */
    int deleteTestPluginAuditByIdList(List<Long> testPluginAuditIdList);

    /**
     * 删除平台插件审计信息
     * 
     * @param testPluginAuditId 平台插件审计主键
     * @return 结果
     */
    public int deleteTestPluginAuditById(Long testPluginAuditId);

    /**
     * 查询平台插件审计数量
     *
     * @param params 平台插件审计Params
     * @return 数量
     */
    int selectTestPluginAuditCount(TestPluginAuditParams params);

    /**
     * 按条件查询单条平台插件审计
     *
     * @param params 平台插件审计Params
     * @return 平台插件审计
     */
    TestPluginAudit selectTestPluginAuditOne(TestPluginAuditParams params);
}
