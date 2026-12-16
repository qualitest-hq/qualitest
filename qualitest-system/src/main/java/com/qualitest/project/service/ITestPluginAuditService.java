package com.qualitest.project.service;

import com.qualitest.project.domain.TestPluginAudit;
import com.qualitest.project.params.TestPluginAuditParams;
import com.qualitest.project.result.TestPluginAuditResult;

import java.util.List;

/**
 * 平台插件审计服务。
 * 对外提供列表和详情查询；写入只允许追加。审计行不允许业务改删。
 */
public interface ITestPluginAuditService {

    /**
     * 按筛选条件查询审计列表，供分页接口使用。
     *
     * @param params 种类、范围、插件、环境、能力、成败、时间窗等条件
     * @return 审计结果集合，按主键倒序
     */
    List<TestPluginAuditResult> selectTestPluginAuditResultList(TestPluginAuditParams params);

    /**
     * 按主键取一条审计详情，含主句和底稿字段。
     *
     * @param testPluginAuditId 审计主键
     * @return 审计详情；不存在时为空
     */
    TestPluginAuditResult selectTestPluginAuditResult(Long testPluginAuditId);

    /**
     * 追加一条审计。由调用落库入口使用，不给页面人工新增。
     *
     * @param testPluginAudit 待插入的审计行
     * @return 插入行数
     */
    int insertTestPluginAudit(TestPluginAudit testPluginAudit);
}
