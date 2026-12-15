import { beforeEach, describe, expect, it, vi } from 'vitest'

import { get } from '@/api/client'

vi.mock('@/api/client', () => ({
  API_PREFIX: '/api/v1',
  get: vi.fn<(url: string, config?: unknown) => Promise<unknown>>(),
  patch: vi.fn<(...args: unknown[]) => Promise<unknown>>(),
  post: vi.fn<(...args: unknown[]) => Promise<unknown>>(),
  postWithoutIdempotency: vi.fn<(...args: unknown[]) => Promise<unknown>>(),
}))

const mockedGet = vi.mocked(get)

beforeEach(() => {
  mockedGet.mockReset()
  mockedGet.mockResolvedValue({} as never)
})

describe('OJ 题目测试点 API', () => {
  it('使用幂等键提交批量导入', async () => {
    const api = await import('@/api/modules/oj')
    await api.importAssessmentProblems({ problems: [] }, 'import-key')

    expect(vi.mocked((await import('@/api/client')).post)).toHaveBeenCalledWith(
      '/api/v1/assessment-problems/import',
      { problems: [] },
      { idempotencyKey: 'import-key' },
    )
  })

  it('学生读取练习测试点并执行练习判题', async () => {
    const api = await import('@/api/modules/oj')
    await api.getPracticeTestCases('9101')
    await api.runPractice(
      '9101',
      { language: 'python', code: 'print(1)' },
      'practice-key',
    )

    const client = await import('@/api/client')
    expect(vi.mocked(client.get)).toHaveBeenCalledWith(
      '/api/v1/assessment-problems/9101/practice-test-cases',
    )
    expect(vi.mocked(client.post)).toHaveBeenCalledWith(
      '/api/v1/assessment-problems/9101/practice-run',
      { language: 'python', code: 'print(1)' },
      { idempotencyKey: 'practice-key' },
    )
  })

  it('以 staff 专用路径读取两套测试点', async () => {
    const api = await import('@/api/modules/oj')

    expect(api.getAssessmentProblemTestCases).toBeTypeOf('function')
    await api.getAssessmentProblemTestCases('9101')

    expect(mockedGet).toHaveBeenCalledWith('/api/v1/assessment-problems/9101/test-cases')
  })
})

describe('AI 出题 API', () => {
  it('超时单独放宽到 3 分钟，且不带幂等键（服务端不落幂等表）', async () => {
    const api = await import('@/api/modules/oj')
    const client = await import('@/api/client')

    await api.generateAiProblem({ topic: '动态规划', difficulty: 'MEDIUM', category: null })

    expect(vi.mocked(client.postWithoutIdempotency)).toHaveBeenCalledWith(
      '/api/v1/ai-generate-problem',
      { topic: '动态规划', difficulty: 'MEDIUM', category: null },
      { timeout: 180_000 },
    )
  })

  it('mine 过滤通过查询参数传给服务端', async () => {
    const api = await import('@/api/modules/oj')

    await api.listAssessmentProblems({ mine: true })
    expect(mockedGet).toHaveBeenLastCalledWith('/api/v1/assessment-problems', {
      params: { mine: true },
    })

    await api.listAssessmentProblems()
    expect(mockedGet).toHaveBeenLastCalledWith('/api/v1/assessment-problems', { params: {} })
  })
})

describe('练习批改报告 API', () => {
  it('练习报告与练习详情走 practice-attempts 路径，报告单独放宽超时', async () => {
    const api = await import('@/api/modules/oj')

    await api.getPracticeReport('7101')
    expect(mockedGet).toHaveBeenLastCalledWith('/api/v1/practice-attempts/7101/report', {
      timeout: 60_000,
    })

    await api.getPracticeAttempt('7101')
    expect(mockedGet).toHaveBeenLastCalledWith('/api/v1/practice-attempts/7101')
  })
})
