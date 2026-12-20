/**
 * 测环境页 CLI 版本对照的状态文案与升级引导。
 * 边界：不一致时按 PUSH / LOCAL_INSTALL / MANUAL 给引导；推送按钮不可见时提示先启用；
 * 一致或不可达时不给升级引导。
 * 单跑：pnpm test pluginCliVersion（在 qualitest-ui 或 apps/web 下）
 */
import { describe, expect, it } from 'vitest'
import {
  cliVersionAlertType,
  cliVersionSummary,
  cliVersionUpgradeGuide,
} from '@/utils/plugin/pluginCliVersion'

describe('pluginCliVersion', () => {
  it('一致时显示两个版本并使用成功样式', () => {
    // 前提：包版本与 CLI 版本都是 0.1.0；期望：摘要列出两个版本，样式为 success，无升级引导
    const result = { status: 'MATCH', packageVersion: '0.1.0', cliVersion: '0.1.0', message: 'CLI 版本与包版本一致' }
    expect(cliVersionSummary(result)).toBe('CLI 版本与包版本一致：包版本 0.1.0，CLI 版本 0.1.0')
    expect(cliVersionAlertType(result.status)).toBe('success')
    expect(cliVersionUpgradeGuide(result)).toBe('')
  })

  it('不一致且可推送时引导点击推送安装', () => {
    // 前提：版本不一致，upgradeMode 为 PUSH，推送按钮可见；期望：引导点击推送安装
    const result = {
      status: 'MISMATCH',
      packageVersion: '0.1.0',
      cliVersion: '0.0.9',
      upgradeMode: 'PUSH',
      pushProductIds: ['sdap'],
    }
    expect(cliVersionSummary(result)).toContain('CLI 版本与包版本不一致')
    expect(cliVersionAlertType('MISMATCH')).toBe('warning')
    expect(cliVersionUpgradeGuide(result, { pushVisible: true })).toBe(
      '请点击本卡片的「推送安装 sdap」，将经执行代理升级到登记版本 0.1.0。',
    )
  })

  it('可推送但推送按钮不可见时提示先启用', () => {
    // 前提：upgradeMode 为 PUSH，插件未启用导致推送按钮不显示；期望：提示先启用再推送
    const result = {
      status: 'MISMATCH',
      packageVersion: '0.1.0',
      cliVersion: '0.0.9',
      upgradeMode: 'PUSH',
      pushProductIds: ['sdap'],
    }
    expect(cliVersionUpgradeGuide(result, { pushVisible: false })).toContain('请先启用该插件')
  })

  it('同机通道引导执行安装脚本', () => {
    // 前提：upgradeMode 为 LOCAL_INSTALL；期望：引导执行 install.sh 或 install.ps1
    const guide = cliVersionUpgradeGuide({
      status: 'MISMATCH',
      packageVersion: '0.1.0',
      cliVersion: '0.0.8',
      upgradeMode: 'LOCAL_INSTALL',
    })
    expect(guide).toContain('local-exec')
    expect(guide).toContain('install.sh')
    expect(guide).toContain('install.ps1')
  })

  it('执行代理自身引导通过 Compose 边车或人工安装', () => {
    // 前提：upgradeMode 为 MANUAL，且插件是执行代理；期望：引导 Compose 边车或人工安装
    const guide = cliVersionUpgradeGuide(
      { status: 'MISMATCH', packageVersion: '0.1.0', cliVersion: '0.2.0', upgradeMode: 'MANUAL' },
      { providesExecChannel: true },
    )
    expect(guide).toContain('Compose 边车')
  })

  it('不可达时附带失败原因，未回报版本时说明无法比对', () => {
    // 前提：一次 ping 失败，一次 ping 成功但没有 version；期望：摘要包含原因或无法比对说明
    expect(cliVersionSummary({
      status: 'UNREACHABLE',
      packageVersion: '0.1.0',
      message: 'CLI ping 失败: not found',
    })).toContain('CLI ping 失败: not found')
    expect(cliVersionAlertType('UNREACHABLE')).toBe('error')
    expect(cliVersionSummary({
      status: 'VERSION_UNKNOWN',
      packageVersion: '0.1.0',
      cliVersion: null,
    })).toContain('没有可供比对的 version')
    expect(cliVersionUpgradeGuide({ status: 'UNREACHABLE', upgradeMode: 'PUSH' })).toBe('')
  })

  it('配置或挂载提示单独展示在摘要末尾', () => {
    // 前提：版本一致，但检查时项目挂载不合格；期望：摘要末尾附带 configWarning
    expect(cliVersionSummary({
      status: 'MATCH',
      packageVersion: '0.1.0',
      cliVersion: '0.1.0',
      configWarning: '请先在项目设置挂载插件',
    })).toBe('CLI 版本与包版本一致：包版本 0.1.0，CLI 版本 0.1.0（请先在项目设置挂载插件）')
  })
})
