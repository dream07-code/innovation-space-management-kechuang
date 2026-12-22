import { flushPromises, mount } from '@vue/test-utils'
import ElementPlus from 'element-plus'
import { beforeEach, describe, expect, it, vi } from 'vitest'

import TutorChatView from '@/views/tutor/TutorChatView.vue'

const mocks = vi.hoisted(() => ({
  listAssessmentProblems: vi.fn<() => Promise<unknown>>(),
  listTutorConversations: vi.fn<(page?: number, size?: number) => Promise<unknown>>(),
  getTutorConversationMessages: vi.fn<(id: string) => Promise<unknown>>(),
  askTutorChat: vi.fn<(payload: unknown, options?: unknown) => Promise<unknown>>(),
  cancelTutorChat: vi.fn<(requestId: string) => Promise<unknown>>(),
  recallLastTutorTurn: vi.fn<(id: string, key: string) => Promise<unknown>>(),
  renameTutorConversation: vi.fn<(id: string, title: string) => Promise<unknown>>(),
  deleteTutorConversation: vi.fn<(id: string, key: string) => Promise<unknown>>(),
}))

vi.mock('@/api/modules/oj', () => ({
  listAssessmentProblems: mocks.listAssessmentProblems,
}))
vi.mock('@/api/modules/tutor', () => ({
  askTutorChat: mocks.askTutorChat,
  cancelTutorChat: mocks.cancelTutorChat,
  recallLastTutorTurn: mocks.recallLastTutorTurn,
  listTutorConversations: mocks.listTutorConversations,
  getTutorConversationMessages: mocks.getTutorConversationMessages,
  renameTutorConversation: mocks.renameTutorConversation,
  deleteTutorConversation: mocks.deleteTutorConversation,
  getTutorLearningProfile: vi.fn<() => Promise<unknown>>(),
}))
vi.mock('@/stores/auth', () => ({
  useAuthStore: () => ({ displayName: '演示同学' }),
}))

function problem(id: string, title: string, difficulty: string) {
  return { id, title, difficulty, allowedLanguages: ['java'], status: 'PUBLISHED' }
}

function conversation(id: string, title: string, overrides: Record<string, unknown> = {}) {
  return {
    id,
    title,
    problemId: null,
    problemTitle: null,
    messageCount: 2,
    createdAt: '2026-11-09T20:00:00+08:00',
    updatedAt: '2026-11-09T21:00:00+08:00',
    ...overrides,
  }
}

function mountView() {
  return mount(TutorChatView, { global: { plugins: [ElementPlus] }, attachTo: document.body })
}

async function sendMessage(wrapper: ReturnType<typeof mountView>, text: string) {
  await wrapper.find('textarea').setValue(text)
  await wrapper.findAll('button').find((item) => item.text().includes('发送'))!.trigger('click')
  await flushPromises()
}

beforeEach(() => {
  Object.values(mocks).forEach((mock) => mock.mockReset())
  localStorage.clear()
  mocks.listAssessmentProblems.mockResolvedValue({
    items: [problem('5', '两数之和', 'EASY'), problem('6', '统计质数个数', 'MEDIUM')],
    total: 2,
  })
  mocks.listTutorConversations.mockResolvedValue({ items: [], page: 1, size: 50, total: 0 })
  mocks.cancelTutorChat.mockResolvedValue({
    cancelled: true,
    conversationId: '12',
    userMessageId: '101',
  })
})

describe('TutorChatView', () => {
  it('首句不带 conversationId，拿到后端新建的会话后继续用同一个 id', async () => {
    mocks.askTutorChat.mockResolvedValue({
      conversationId: '12',
      conversationTitle: '什么是时间复杂度',
      userMessageId: '101',
      assistantMessageId: '102',
      available: true,
      reply: '时间复杂度衡量输入规模增长时的增长趋势。',
      model: 'mimo-v2.6-flash',
      promptVersion: 'v3',
      generatedAt: '2026-11-09T20:00:00+08:00',
    })
    mocks.listTutorConversations.mockResolvedValue({
      items: [conversation('12', '什么是时间复杂度')],
      page: 1,
      size: 50,
      total: 1,
    })

    const wrapper = mountView()
    await flushPromises()

    await sendMessage(wrapper, '什么是时间复杂度')

    expect(mocks.askTutorChat).toHaveBeenCalledWith(
      expect.objectContaining({
        message: '什么是时间复杂度',
        requestId: expect.any(String),
      }),
      expect.objectContaining({ signal: expect.any(AbortSignal) }),
    )
    expect(wrapper.text()).toContain('时间复杂度衡量输入规模增长时的增长趋势。')
    expect(wrapper.text()).toContain('mimo-v2.6-flash')
    // 会话出现在列表里，标题来自后端
    expect(wrapper.findAll('.conversation-list li')).toHaveLength(1)
    expect(wrapper.text()).toContain('什么是时间复杂度')

    await sendMessage(wrapper, '那空间复杂度呢')

    const second = mocks.askTutorChat.mock.calls[1]![0] as Record<string, unknown>
    expect(second).toMatchObject({
      message: '那空间复杂度呢',
      conversationId: '12',
      requestId: expect.any(String),
    })
    expect(second).not.toHaveProperty('history')
  })

  it('打开历史会话时从后端读消息，并显示会话绑定的题目', async () => {
    mocks.listTutorConversations.mockResolvedValue({
      items: [conversation('9', '滑动窗口边界', { problemId: '6', problemTitle: '统计质数个数' })],
      page: 1,
      size: 50,
      total: 1,
    })
    mocks.getTutorConversationMessages.mockResolvedValue({
      conversation: conversation('9', '滑动窗口边界', { problemId: '6', problemTitle: '统计质数个数' }),
      items: [
        { id: '1', role: 'user', content: '上一问', createdAt: '2026-11-09T20:00:00+08:00' },
        { id: '2', role: 'assistant', content: '上一答', createdAt: '2026-11-09T20:00:10+08:00' },
      ],
      total: 2,
      truncated: false,
    })

    const wrapper = mountView()
    await flushPromises()
    await wrapper.find('.conversation-list li').trigger('click')
    await flushPromises()

    expect(mocks.getTutorConversationMessages).toHaveBeenCalledWith('9')
    expect(wrapper.text()).toContain('上一问')
    expect(wrapper.text()).toContain('上一答')
    expect(wrapper.text()).toContain('当前题目：统计质数个数')
  })

  it('AI 不可用时只显示原因，不渲染占位回答', async () => {
    mocks.askTutorChat.mockResolvedValue({
      conversationId: '12',
      conversationTitle: '什么是栈',
      userMessageId: '101',
      available: false,
      reply: null,
      model: null,
      promptVersion: 'v3',
      generatedAt: '2026-11-09T20:00:00+08:00',
      error: 'AI 助教未启用：需要 AI_SCORING_ENABLED=true 与 AI_PROVIDER=openai-compatible。',
    })

    const wrapper = mountView()
    await flushPromises()
    await sendMessage(wrapper, '什么是栈')

    expect(wrapper.text()).toContain('AI 助教未启用')
    expect(wrapper.findAll('.bubble--assistant')).toHaveLength(0)
  })

  it('不再往 localStorage 写对话历史', async () => {
    mocks.askTutorChat.mockResolvedValue({
      conversationId: '12',
      conversationTitle: '什么是栈',
      userMessageId: '101',
      assistantMessageId: '102',
      available: true,
      reply: '栈是后进先出。',
      model: 'mimo-v2.6-flash',
    })

    const wrapper = mountView()
    await flushPromises()
    await sendMessage(wrapper, '什么是栈')

    expect(localStorage.getItem('ai-tutor:v1')).toBeNull()
  })

  it('新建对话会清空当前消息并允许重新选题', async () => {
    mocks.listTutorConversations.mockResolvedValue({
      items: [conversation('9', '旧话题')],
      page: 1,
      size: 50,
      total: 1,
    })
    mocks.getTutorConversationMessages.mockResolvedValue({
      conversation: conversation('9', '旧话题'),
      items: [
        { id: '1', role: 'user', content: '旧问题', createdAt: '2026-11-09T20:00:00+08:00' },
      ],
      total: 1,
      truncated: false,
    })

    const wrapper = mountView()
    await flushPromises()
    await wrapper.find('.conversation-list li').trigger('click')
    await flushPromises()
    expect(wrapper.text()).toContain('旧问题')

    await wrapper.findAll('button').find((item) => item.text().includes('新建'))!.trigger('click')
    await flushPromises()

    expect(wrapper.text()).not.toContain('旧问题')
    expect(wrapper.text()).toContain('可以这样问')
  })

  it('助教回复按 Markdown 渲染加粗、列表与代码块，并转义 HTML 防 XSS', async () => {
    mocks.askTutorChat.mockResolvedValue({
      conversationId: '15',
      conversationTitle: '二分查找',
      userMessageId: '201',
      assistantMessageId: '202',
      available: true,
      reply: [
        '核心思路：**缩小搜索区间**，配合 `mid` 判断。',
        '',
        '- 左边界 `left = 0`',
        '- 右边界 **right = n - 1**',
        '',
        '```java',
        'int mid = left + (right - left) / 2;',
        '```',
        '',
        '<img src=x onerror=alert(1)><script>alert(1)</script>',
      ].join('\n'),
      model: 'mimo-v2.6-flash',
    })

    const wrapper = mountView()
    await flushPromises()
    await sendMessage(wrapper, '怎么写二分查找？')

    const assistant = wrapper.get('.bubble--assistant')
    expect(assistant.findAll('strong').map((el) => el.text())).toEqual([
      '缩小搜索区间',
      'right = n - 1',
    ])
    expect(assistant.text()).not.toContain('**')
    expect(assistant.findAll('ul li')).toHaveLength(2)
    expect(assistant.find('pre code').text()).toContain('int mid = left + (right - left) / 2;')
    expect(assistant.find('img').exists()).toBe(false)
    expect(assistant.find('script').exists()).toBe(false)
    expect(assistant.text()).toContain('<script>alert(1)</script>')
  })

  it('等待回复期间点击暂停会中止请求、调用取消接口且不渲染助教回复', async () => {
    let capturedSignal: AbortSignal | undefined
    const pending: { resolve: ((value: unknown) => void) | null } = { resolve: null }
    mocks.askTutorChat.mockImplementation((_payload, options) => {
      capturedSignal = (options as { signal?: AbortSignal } | undefined)?.signal
      return new Promise((resolve) => {
        pending.resolve = resolve
      })
    })

    const wrapper = mountView()
    await flushPromises()

    await wrapper.find('textarea').setValue('什么是动态规划？')
    await wrapper.findAll('button').find((item) => item.text().includes('发送'))!.trigger('click')
    await flushPromises()

    const pauseBtn = wrapper.findAll('button').find((item) => item.text().includes('暂停'))
    expect(pauseBtn).toBeTruthy()
    await pauseBtn!.trigger('click')
    await flushPromises()

    expect(capturedSignal?.aborted).toBe(true)
    expect(mocks.cancelTutorChat).toHaveBeenCalledTimes(1)
    expect(wrapper.text()).toContain('已暂停生成')
    expect(wrapper.findAll('.bubble--assistant')).toHaveLength(0)

    // 即便延迟回来响应，也不会补插助教气泡
    pending.resolve?.({
      conversationId: '12',
      available: true,
      reply: '迟到的回答',
    })
    await flushPromises()
    expect(wrapper.text()).not.toContain('迟到的回答')
  })

  it('撤回只出现在最后一轮，点击后成对删除并把提问回填到输入框', async () => {
    mocks.listTutorConversations.mockResolvedValue({
      items: [conversation('9', '算法讨论', { messageCount: 4 })],
      page: 1,
      size: 50,
      total: 1,
    })
    mocks.getTutorConversationMessages.mockResolvedValue({
      conversation: conversation('9', '算法讨论', { messageCount: 4 }),
      items: [
        { id: '1', role: 'user', content: '第一问', createdAt: '2026-11-09T20:00:00+08:00' },
        { id: '2', role: 'assistant', content: '第一答', createdAt: '2026-11-09T20:00:10+08:00' },
        { id: '3', role: 'user', content: '第二问', createdAt: '2026-11-09T20:01:00+08:00' },
        { id: '4', role: 'assistant', content: '第二答', createdAt: '2026-11-09T20:01:10+08:00' },
      ],
      total: 4,
      truncated: false,
    })
    mocks.recallLastTutorTurn.mockResolvedValue({
      conversationId: '9',
      recalledMessageIds: ['3', '4'],
      recalledUserContent: '第二问',
      recalledQuotedMessage: null,
    })

    const wrapper = mountView()
    await flushPromises()
    await wrapper.find('.conversation-list li').trigger('click')
    await flushPromises()

    // 只有最后一轮有撤回按钮
    const recallButtons = wrapper
      .findAll('.bubble__tool')
      .filter((btn) => btn.text().includes('撤回'))
    expect(recallButtons).toHaveLength(1)

    await recallButtons[0]!.trigger('click')
    await flushPromises()

    expect(mocks.recallLastTutorTurn).toHaveBeenCalledWith('9', expect.any(String))
    expect(wrapper.text()).toContain('第一问')
    expect(wrapper.text()).toContain('第一答')
    expect(wrapper.text()).not.toContain('第二答')
    expect((wrapper.find('textarea').element as HTMLTextAreaElement).value).toBe('第二问')
  })

  it('引用本对话历史消息会在发送时传 quotedMessageId 并在气泡内渲染引用块', async () => {
    mocks.listTutorConversations.mockResolvedValue({
      items: [conversation('9', '滑动窗口')],
      page: 1,
      size: 50,
      total: 1,
    })
    mocks.getTutorConversationMessages.mockResolvedValue({
      conversation: conversation('9', '滑动窗口'),
      items: [
        { id: '1', role: 'user', content: '滑动窗口怎么收缩左边界？', createdAt: '2026-11-09T20:00:00+08:00' },
        { id: '2', role: 'assistant', content: '当窗口条件不满足时向右移动 left。', createdAt: '2026-11-09T20:00:10+08:00' },
      ],
      total: 2,
      truncated: false,
    })
    mocks.askTutorChat.mockResolvedValue({
      conversationId: '9',
      conversationTitle: '滑动窗口',
      userMessageId: '3',
      assistantMessageId: '4',
      quotedMessage: { id: '2', role: 'assistant', content: '当窗口条件不满足时向右移动 left。' },
      available: true,
      reply: '用 while 循环持续收缩，直到窗口再次合法。',
      model: 'mimo-v2.6-flash',
    })

    const wrapper = mountView()
    await flushPromises()
    await wrapper.find('.conversation-list li').trigger('click')
    await flushPromises()

    const quoteButtons = wrapper
      .findAll('.bubble__tool')
      .filter((btn) => btn.text().includes('引用'))
    expect(quoteButtons).toHaveLength(2)
    await quoteButtons[1]!.trigger('click')

    expect(wrapper.find('.quote-banner').text()).toContain('引用 助教')
    expect(wrapper.find('.quote-banner').text()).toContain('当窗口条件不满足时向右移动 left。')

    await sendMessage(wrapper, '这里要用 if 还是 while？')

    expect(mocks.askTutorChat).toHaveBeenCalledWith(
      expect.objectContaining({
        conversationId: '9',
        message: '这里要用 if 还是 while？',
        quotedMessageId: '2',
      }),
      expect.any(Object),
    )
    expect(wrapper.find('.quote-banner').exists()).toBe(false)
    expect(wrapper.find('.bubble__quote').text()).toContain('当窗口条件不满足时向右移动 left。')
  })
})
