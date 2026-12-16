package com.qualitest.project.mapper;

import org.apache.ibatis.annotations.Mapper;
import com.qualitest.project.domain.TestPluginAudit;
import com.qualitest.project.params.TestPluginAuditParams;
import com.qualitest.project.result.TestPluginAuditResult;

import java.util.List;

/**
 * 平台插件审计 Mapper。
 * 提供列表查询、按主键取详情、追加插入。没有更新和删除语句。
 */
@Mapper
public interface TestPluginAuditMapper {

    /**
     * 按筛选条件查询审计列表。
     *
     * @param params 种类、范围、插件、环境、能力、成败、时间窗等条件
     * @return 审计结果集合
     */
    List<TestPluginAuditResult> selectTestPluginAuditResultList(TestPluginAuditParams params);

    /**
     * 按主键取一条审计详情。
     *
     * @param testPluginAuditId 审计主键
     * @return 审计详情
     */
    TestPluginAuditResult selectTestPluginAuditResult(Long testPluginAuditId);

    /**
     * 追加一条审计行。
     *
     * @param testPluginAudit 待插入的审计行
     * @return 插入行数
     */
    int insertTestPluginAudit(TestPluginAudit testPluginAudit);
}
