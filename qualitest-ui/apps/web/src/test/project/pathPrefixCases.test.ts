/**
 * 另存模板预览：按接口路径与各端 pathPrefix 做最长命中，选出归属端。
 * 单跑：pnpm test pathPrefixCases
 */
import { describe, expect, it } from 'vitest'
import { matchProfileIdByPath } from '@/views/project/testProject/utils/saveAsAuthTemplatePreview'
import fixture from '@flow-fixtures/path-prefix-cases.json'

describe('pathPrefix 预览选端', () => {
  it.each(fixture.prefixCases.map((c) => [c.id, c] as const))(
    '用例 %s 按最长前缀选出归属端',
    (_id, c) => {
      // 前提：用例给出 apiPath 与各端 pathPrefixText
      // 期望：预览选出该用例标明的端 id
      const got = matchProfileIdByPath(c.apiPath, c.profiles)
      expect(got).toBe(c.expectProfileId)
    },
  )
})
