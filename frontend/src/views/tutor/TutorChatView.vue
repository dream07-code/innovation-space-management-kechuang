<script setup lang="ts">
/**
 * 独立 AI 助教页：对话 + 学习画像两个标签页。
 *
 * 会话与消息都由后端保存（tutor_conversation / tutor_message），前端只记住当前
 * conversationId：不传 id 时后端自动新建会话并回传 id，所以「直接发第一句」和
 * 「点新建再发」走同一条路径。换会话就重新拉消息，不在本地拼历史。
 *
 * 支持：
 * - 暂停：同步等待期间点击中止请求并通知后端取消上游模型调用，绝不落库助教回复；
 * - 撤回：仅允许撤回当前会话最后一轮问答（成对删除 user + assistant，或单条未回复的尾部 user），
 *         并自动把被撤回的提问（及引用）回填到输入框方便修改重发；
 * - 引用本对话历史消息：可引用任意历史气泡，后端按 id 校验同会话并显式注入提示词。
 *
 * 学习画像由后端按本人提交/判题/已发布成绩实时聚合，没有数据时显示空状态。
 */
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import {
  ChatDotRound,
  ChatLineSquare,
  Close,
  Delete,
  MagicStick,
  MoreFilled,
  Plus,
  Promotion,
  RefreshLeft,
  TrendCharts,
  VideoPause,
} from '@element-plus/icons-vue'
import { ElMessage, ElMessageBox } from 'element-plus'

import { listAssessmentProblems } from '@/api/modules/oj'
import {
  askTutorChat,
  cancelTutorChat,
  deleteTutorConversation,
  getTutorConversationMessages,
  listTutorConversations,
  recallLastTutorTurn,
  renameTutorConversation,
} from '@/api/modules/tutor'
import { describeError, isCanceledError, toApiError } from '@/api/errors'
import { newIdempotencyKey } from '@/api/idempotency'
import TutorMarkdown from '@/components/tutor/TutorMarkdown.vue'
import TutorProfilePanel from '@/components/tutor/TutorProfilePanel.vue'
import { useAuthStore } from '@/stores/auth'
import { formatDateTime } from '@/utils/datetime'
import type { AssessmentProblem, TutorConversation, TutorQuotedMessage } from '@/api/types'

interface Bubble {
  /** 后端消息 id；发送中或取消早于落库时为空。 */
  id?: string | null
  /** true 表示在后端落库前就已暂停，撤回时只需移除本地气泡。 */
  localOnly?: boolean
  role: 'user' | 'assistant'
  content: string
  quotedMessage?: TutorQuotedMessage | null
  /** true 表示本条提问的生成被学生主动暂停，未生成助教回复。 */
  paused?: boolean
}

interface QuotedDraft {
  id: string
  role: 'user' | 'assistant'
  content: string
}

interface Segment {
  type: 'text' | 'code'
  content: string
}

const auth = useAuthStore()

const tab = ref<'chat' | 'profile'>('chat')

const conversations = ref<TutorConversation[]>([])
const conversationsLoading = ref(true)
const conversationsError = ref('')
const activeId = ref<string | null>(null)
const boundProblemId = ref<string | null>(null)

const messages = ref<Bubble[]>([])
const messagesLoading = ref(false)
const truncated = ref(false)

const problems = ref<AssessmentProblem[]>([])
const problemsLoading = ref(true)
const problemsError = ref('')
const selectedProblemId = ref<string>('')

const draft = ref('')
const quotedTarget = ref<QuotedDraft | null>(null)
const highlightedId = ref<string | null>(null)
const sending = ref(false)
const recalling = ref(false)
const unavailable = ref('')
const model = ref('')
const scroller = ref<HTMLElement | null>(null)
const inputRef = ref<{ focus?: () => void } | null>(null)

let activeAbortController: AbortController | null = null
let activeRequestId: string | null = null
let activePendingBubble: Bubble | null = null
let activeStopped = false
let highlightTimer: ReturnType<typeof setTimeout> | null = null

const presets = [
  '帮我看看这段代码有什么问题',
  '这个知识点怎么理解',
  '推荐一道练习题',
]

const canSend = computed(() => draft.value.trim().length > 0 && !sending.value && !recalling.value)

const activeConversation = computed(
  () => conversations.value.find((item) => item.id === activeId.value) ?? null,
)

/** 新会话用下拉框里选的题；已有会话固定用会话自己绑定的题（换题请新建对话）。 */
const contextProblemId = computed(() =>
  activeId.value ? boundProblemId.value : selectedProblemId.value || null,
)

const contextProblem = computed(
  () => problems.value.find((item) => item.id === contextProblemId.value) ?? null,
)

/**
 * 仅允许撤回最后一轮问答：
 * - 尾部为 user + assistant 一对时，撤回按钮挂在这轮的 user 气泡上（成对删除）；
 * - 尾部为暂停或 AI 不可用留下的单条 user 时，也允许撤回这条未回复的提问。
 */
const recallableIndex = computed<number | null>(() => {
  if (sending.value || recalling.value || messages.value.length === 0) return null
  const len = messages.value.length
  const last = messages.value[len - 1]
  if (!last) return null
  if (last.role === 'assistant' && len >= 2 && messages.value[len - 2]?.role === 'user') {
    return len - 2
  }
  if (last.role === 'user') {
    return len - 1
  }
  return null
})

const greeting = computed(() => {
  const name = auth.displayName || '同学'
  if (contextProblem.value) {
    return `你好，${name}。我是 AI 助教，现在在聊《${contextProblem.value.title}》，可以讲知识点、看代码、也可以让我推荐练习。`
  }
  return `你好，${name}。我是 AI 助教，可以讲知识点、看代码片段、推荐练习。先选一道题，或者直接提问。`
})

function quoteSnippet(text: string, max = 90): string {
  const compact = text.replace(/\s+/g, ' ').trim()
  return compact.length <= max ? compact : `${compact.slice(0, max)}…`
}

function roleLabel(role: 'user' | 'assistant'): string {
  return role === 'assistant' ? '助教' : '我'
}

/** 模型偶尔给一小段示例代码，只把 ``` 围栏包住的部分按等宽渲染。 */
function segments(text: string): Segment[] {
  const out: Segment[] = []
  const fence = /```[A-Za-z]*\n?([\s\S]*?)```/g
  let cursor = 0
  let match: RegExpExecArray | null
  while ((match = fence.exec(text)) !== null) {
    if (match.index > cursor) out.push({ type: 'text', content: text.slice(cursor, match.index) })
    out.push({ type: 'code', content: (match[1] ?? '').replace(/\s+$/, '') })
    cursor = fence.lastIndex
  }
  if (cursor < text.length) out.push({ type: 'text', content: text.slice(cursor) })
  return out.length > 0 ? out : [{ type: 'text', content: text }]
}

async function scrollToBottom(): Promise<void> {
  await nextTick()
  const node = scroller.value
  if (node) node.scrollTop = node.scrollHeight
}

function jumpToMessage(messageId?: string | null): void {
  if (!messageId || !scroller.value) return
  const target = scroller.value.querySelector<HTMLElement>(`[data-message-id="${messageId}"]`)
  if (!target) {
    ElMessage.info('被引用的原消息不在当前已加载范围内')
    return
  }
  if (typeof target.scrollIntoView === 'function') {
    target.scrollIntoView({ behavior: 'smooth', block: 'center' })
  }
  highlightedId.value = messageId
  if (highlightTimer) clearTimeout(highlightTimer)
  highlightTimer = setTimeout(() => {
    highlightedId.value = null
    highlightTimer = null
  }, 1600)
}

function selectQuote(bubble: Bubble): void {
  if (!bubble.id || sending.value) return
  quotedTarget.value = {
    id: bubble.id,
    role: bubble.role,
    content: bubble.content,
  }
  inputRef.value?.focus?.()
}

function clearQuote(): void {
  quotedTarget.value = null
}

async function loadProblems(): Promise<void> {
  problemsLoading.value = true
  problemsError.value = ''
  try {
    const page = await listAssessmentProblems()
    problems.value = page.items
  } catch (error) {
    problemsError.value = describeError(toApiError(error))
  } finally {
    problemsLoading.value = false
  }
}

/** silent 用于发消息后刷新排序，不打断当前对话（不清空消息、不弹骨架屏）。 */
async function loadConversations(silent = false): Promise<void> {
  if (!silent) conversationsLoading.value = true
  conversationsError.value = ''
  try {
    const page = await listTutorConversations(1, 50)
    conversations.value = page.items
    // 只有显式刷新列表时才因为「会话不在列表里」重置：发消息后的静默刷新可能还没包含
    // 刚新建的会话，这里清空会把刚出现的对话和错误提示一起抹掉。
    if (!silent && activeId.value && !page.items.some((item) => item.id === activeId.value)) {
      resetChat()
    }
  } catch (error) {
    if (!silent) conversationsError.value = describeError(toApiError(error))
  } finally {
    if (!silent) conversationsLoading.value = false
  }
}

function abortInFlight(silent = false): void {
  if (!sending.value) return
  const controller = activeAbortController
  const reqId = activeRequestId
  const pendingBubble = activePendingBubble

  activeStopped = true
  activeAbortController = null
  activeRequestId = null
  activePendingBubble = null
  sending.value = false
  unavailable.value = ''

  if (pendingBubble && !silent) {
    pendingBubble.paused = true
  }
  controller?.abort()

  if (reqId) {
    void cancelTutorChat(reqId)
      .then((res) => {
        if (silent) return
        if (res.conversationId && !activeId.value) {
          activeId.value = res.conversationId
          boundProblemId.value = selectedProblemId.value || null
        }
        if (pendingBubble) {
          if (res.userMessageId) {
            pendingBubble.id = res.userMessageId
            pendingBubble.localOnly = false
          } else if (!pendingBubble.id) {
            pendingBubble.localOnly = true
          }
        }
        if (res.conversationId) {
          void loadConversations(true)
        }
      })
      .catch(() => undefined)
  }
}

function stopGeneration(): void {
  abortInFlight(false)
}

function resetChat(): void {
  if (sending.value) abortInFlight(true)
  activeId.value = null
  boundProblemId.value = null
  messages.value = []
  quotedTarget.value = null
  highlightedId.value = null
  truncated.value = false
  unavailable.value = ''
  model.value = ''
}

function newConversation(): void {
  resetChat()
  selectedProblemId.value = ''
}

async function openConversation(item: TutorConversation): Promise<void> {
  if (activeId.value === item.id) return
  if (sending.value) abortInFlight(true)
  activeId.value = item.id
  boundProblemId.value = item.problemId ?? null
  quotedTarget.value = null
  highlightedId.value = null
  unavailable.value = ''
  model.value = ''
  messagesLoading.value = true
  try {
    const data = await getTutorConversationMessages(item.id)
    messages.value = (data.items ?? []).map((message) => ({
      id: message.id,
      role: message.role,
      content: message.content,
      quotedMessage: message.quotedMessage ?? null,
    }))
    truncated.value = data.truncated
    boundProblemId.value = data.conversation.problemId ?? null
  } catch (error) {
    const apiError = toApiError(error)
    // 会话可能刚被删除：回到新对话，不留下一个打不开的空白页。
    if (apiError.httpStatus === 404) {
      resetChat()
      ElMessage.info('这个会话已不存在，已为你切换到新对话')
    } else {
      ElMessage.error(describeError(apiError))
    }
  } finally {
    messagesLoading.value = false
    await scrollToBottom()
  }
}

async function onCommand(command: string, item: TutorConversation): Promise<void> {
  if (command === 'rename') await rename(item)
  if (command === 'delete') await remove(item)
}

async function rename(item: TutorConversation): Promise<void> {
  try {
    const result = await ElMessageBox.prompt('给这个会话起个名字，方便以后找回。', '重命名会话', {
      inputValue: item.title,
      inputValidator: (value) => (value && value.trim().length > 0 ? true : '标题不能为空'),
      confirmButtonText: '保存',
      cancelButtonText: '取消',
    })
    const title = String(result.value ?? '').trim()
    if (!title || title === item.title) return
    await renameTutorConversation(item.id, title)
    await loadConversations(true)
  } catch (error) {
    if (error === 'cancel' || error === 'close') return
    ElMessage.error(describeError(toApiError(error)))
  }
}

async function remove(item: TutorConversation): Promise<void> {
  try {
    await ElMessageBox.confirm(
      `删除「${item.title}」后，这段对话的消息会一起删除，无法恢复。`,
      '删除会话',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '取消' },
    )
    await deleteTutorConversation(item.id, newIdempotencyKey())
    if (activeId.value === item.id) resetChat()
    await loadConversations(true)
    ElMessage.success('会话已删除')
  } catch (error) {
    if (error === 'cancel' || error === 'close') return
    ElMessage.error(describeError(toApiError(error)))
  }
}

async function recallLast(): Promise<void> {
  const idx = recallableIndex.value
  if (idx === null || sending.value || recalling.value) return
  const targetUser = messages.value[idx]
  if (!targetUser) return

  // 暂停早于落库时仅移除本地气泡
  if (targetUser.localOnly || !activeId.value) {
    const removed = messages.value.splice(idx)
    if (
      quotedTarget.value &&
      removed.some((item) => item.id && item.id === quotedTarget.value?.id)
    ) {
      quotedTarget.value = null
    }
    draft.value = targetUser.content
    if (targetUser.quotedMessage?.id) {
      quotedTarget.value = {
        id: targetUser.quotedMessage.id,
        role: targetUser.quotedMessage.role,
        content: targetUser.quotedMessage.content,
      }
    }
    unavailable.value = ''
    inputRef.value?.focus?.()
    return
  }

  recalling.value = true
  try {
    const result = await recallLastTutorTurn(activeId.value, newIdempotencyKey())
    const removedIds = new Set(result.recalledMessageIds)
    const removed = messages.value.splice(idx)
    if (
      quotedTarget.value &&
      (removedIds.has(quotedTarget.value.id) ||
        removed.some((item) => item.id && item.id === quotedTarget.value?.id))
    ) {
      quotedTarget.value = null
    }
    if (result.recalledUserContent) {
      draft.value = result.recalledUserContent
    }
    const recalledQuote = result.recalledQuotedMessage
    if (recalledQuote?.id && messages.value.some((item) => item.id === recalledQuote.id)) {
      quotedTarget.value = {
        id: recalledQuote.id,
        role: recalledQuote.role,
        content: recalledQuote.content,
      }
    }
    unavailable.value = ''
    await loadConversations(true)
    inputRef.value?.focus?.()
  } catch (error) {
    ElMessage.error(describeError(toApiError(error)))
  } finally {
    recalling.value = false
  }
}

async function send(text?: string): Promise<void> {
  const question = (text ?? draft.value).trim()
  if (!question || sending.value || recalling.value) return
  const currentQuote = quotedTarget.value
  unavailable.value = ''
  draft.value = ''
  quotedTarget.value = null

  const userBubble: Bubble = {
    role: 'user',
    content: question,
    quotedMessage: currentQuote
      ? { id: currentQuote.id, role: currentQuote.role, content: currentQuote.content }
      : null,
  }
  messages.value.push(userBubble)

  const reqId = newIdempotencyKey()
  const controller = new AbortController()
  activeAbortController = controller
  activeRequestId = reqId
  activePendingBubble = userBubble
  activeStopped = false
  sending.value = true
  await scrollToBottom()

  try {
    const reply = await askTutorChat(
      {
        message: question,
        requestId: reqId,
        ...(activeId.value ? { conversationId: activeId.value } : {}),
        ...(!activeId.value && selectedProblemId.value
          ? { problemId: selectedProblemId.value }
          : {}),
        ...(activeId.value && currentQuote ? { quotedMessageId: currentQuote.id } : {}),
      },
      { signal: controller.signal },
    )
    if (activeStopped || reply.cancelled) {
      userBubble.paused = true
      if (reply.conversationId && !activeId.value) {
        activeId.value = reply.conversationId
        boundProblemId.value = selectedProblemId.value || null
      }
      if (reply.userMessageId) {
        userBubble.id = reply.userMessageId
      }
      return
    }
    if (reply.conversationId && !activeId.value) {
      // 首句由后端建会话：拿到 id 后后续提问都带回去，历史由服务端接管。
      activeId.value = reply.conversationId
      boundProblemId.value = selectedProblemId.value || null
    }
    if (reply.userMessageId) {
      userBubble.id = reply.userMessageId
    }
    if (reply.quotedMessage) {
      userBubble.quotedMessage = reply.quotedMessage
    }
    if (reply.available && reply.reply) {
      messages.value.push({
        id: reply.assistantMessageId ?? null,
        role: 'assistant',
        content: reply.reply,
      })
      model.value = reply.model ?? ''
    } else {
      unavailable.value = reply.error || 'AI 助教暂不可用，请稍后重试。'
    }
    await loadConversations(true)
  } catch (error) {
    if (activeStopped || isCanceledError(error)) {
      userBubble.paused = true
      return
    }
    const apiError = toApiError(error)
    unavailable.value = describeError(apiError)
    ElMessage.error(unavailable.value)
  } finally {
    if (activeRequestId === reqId) {
      activeAbortController = null
      activeRequestId = null
      activePendingBubble = null
      sending.value = false
    }
    await scrollToBottom()
  }
}

onBeforeUnmount(() => {
  if (sending.value) abortInFlight(true)
  if (highlightTimer) clearTimeout(highlightTimer)
})

onMounted(async () => {
  await Promise.all([loadProblems(), loadConversations()])
  await scrollToBottom()
})
</script>

<template>
  <div class="tutor-page">
    <el-tabs v-model="tab" class="tutor-tabs">
      <el-tab-pane name="chat">
        <template #label>
          <span class="tabs__label"><el-icon><ChatDotRound /></el-icon>对话</span>
        </template>

        <div class="chat-layout">
          <aside class="conversations">
            <header class="conversations__head">
              <div>
                <h2>我的会话</h2>
                <span>{{ conversations.length }} 个话题</span>
              </div>
              <el-button type="primary" size="small" :icon="Plus" @click="newConversation">
                新建
              </el-button>
            </header>

            <div v-if="conversationsLoading" class="conversations__loading">
              <el-skeleton :rows="5" animated />
            </div>
            <el-alert
              v-else-if="conversationsError"
              type="warning"
              :closable="false"
              show-icon
              :title="conversationsError"
            />
            <template v-else>
              <ul v-if="conversations.length > 0" class="conversation-list">
                <li
                  v-for="item in conversations"
                  :key="item.id"
                  :class="{ 'is-active': activeId === item.id }"
                  role="button"
                  tabindex="0"
                  @click="openConversation(item)"
                  @keydown.enter.prevent="openConversation(item)"
                >
                  <div class="conversation__main">
                    <strong :title="item.title">{{ item.title }}</strong>
                    <span>
                      {{ formatDateTime(item.updatedAt) }} · {{ item.messageCount }} 条
                    </span>
                  </div>
                  <el-dropdown
                    trigger="click"
                    @command="(command: string) => onCommand(command, item)"
                    @click.stop
                  >
                    <el-button text :icon="MoreFilled" size="small" class="conversation__more" />
                    <template #dropdown>
                      <el-dropdown-menu>
                        <el-dropdown-item command="rename">重命名</el-dropdown-item>
                        <el-dropdown-item command="delete" divided>删除</el-dropdown-item>
                      </el-dropdown-menu>
                    </template>
                  </el-dropdown>
                </li>
              </ul>
              <div v-else class="conversations__empty">
                <p>还没有会话</p>
                <span>直接在右侧提问，会自动新建一个会话。</span>
              </div>
            </template>
          </aside>

          <section class="chat">
            <header class="chat__head">
              <div class="chat__title">
                <el-icon class="chat__icon"><MagicStick /></el-icon>
                <div>
                  <strong>{{ activeConversation?.title || '新对话' }}</strong>
                  <span>{{
                    contextProblem ? `当前题目：${contextProblem.title}` : '未选择题目，可直接问知识点'
                  }}</span>
                </div>
              </div>
              <div class="chat__actions">
                <el-select
                  v-model="selectedProblemId"
                  class="chat__problem"
                  size="small"
                  filterable
                  clearable
                  :disabled="activeId !== null"
                  :loading="problemsLoading"
                  placeholder="关联题目（可不选）"
                >
                  <el-option
                    v-for="problem in problems"
                    :key="problem.id"
                    :label="problem.title"
                    :value="problem.id"
                  />
                </el-select>
                <el-tag v-if="model" effect="plain" size="small">{{ model }}</el-tag>
                <el-button
                  text
                  :icon="Delete"
                  :disabled="messages.length === 0 && !unavailable"
                  @click="newConversation"
                >
                  清空
                </el-button>
              </div>
            </header>

            <p v-if="problemsError" class="chat__notice">{{ problemsError }}</p>

            <div ref="scroller" class="chat__body">
              <div class="greeting">
                <el-icon><ChatDotRound /></el-icon>
                <p>{{ greeting }}</p>
              </div>

              <p v-if="truncated" class="chat__notice">只显示最近 200 条消息，更早的消息未加载。</p>

              <div v-if="messagesLoading" class="chat__loading">
                <el-skeleton :rows="4" animated />
              </div>

              <template v-else>
                <div v-if="messages.length === 0" class="presets">
                  <span class="presets__label">可以这样问：</span>
                  <div class="presets__chips">
                    <button
                      v-for="preset in presets"
                      :key="preset"
                      type="button"
                      class="presets__chip"
                      @click="send(preset)"
                    >
                      {{ preset }}
                    </button>
                  </div>
                </div>

                <div
                  v-for="(bubble, index) in messages"
                  :key="bubble.id ?? index"
                  :data-message-id="bubble.id || undefined"
                  class="bubble"
                  :class="[
                    bubble.role === 'user' ? 'bubble--user' : 'bubble--assistant',
                    { 'bubble--highlighted': bubble.id && highlightedId === bubble.id },
                  ]"
                >
                  <span v-if="bubble.role === 'assistant'" class="bubble__avatar">助教</span>
                  <div class="bubble__col">
                    <div class="bubble__text">
                      <button
                        v-if="bubble.quotedMessage"
                        type="button"
                        class="bubble__quote"
                        :title="bubble.quotedMessage.id ? '点击定位原消息' : '原消息'"
                        @click="jumpToMessage(bubble.quotedMessage.id)"
                      >
                        <span class="bubble__quote-role">
                          引用 {{ roleLabel(bubble.quotedMessage.role) }}
                        </span>
                        <span class="bubble__quote-content">
                          {{ quoteSnippet(bubble.quotedMessage.content, 80) }}
                        </span>
                      </button>

                      <TutorMarkdown
                        v-if="bubble.role === 'assistant'"
                        :content="bubble.content"
                      />
                      <template
                        v-else
                        v-for="(segment, segIndex) in segments(bubble.content)"
                        :key="segIndex"
                      >
                        <pre v-if="segment.type === 'code'" class="bubble__code">{{ segment.content }}</pre>
                        <p v-else-if="segment.content.trim()" class="bubble__para">
                          {{ segment.content.trim() }}
                        </p>
                      </template>
                    </div>

                    <div class="bubble__meta">
                      <span v-if="bubble.paused" class="bubble__paused">已暂停生成</span>
                      <div class="bubble__tools">
                        <button
                          v-if="bubble.id && !sending"
                          type="button"
                          class="bubble__tool"
                          @click="selectQuote(bubble)"
                        >
                          <el-icon><ChatLineSquare /></el-icon>引用
                        </button>
                        <button
                          v-if="recallableIndex === index"
                          type="button"
                          class="bubble__tool bubble__tool--danger"
                          :disabled="recalling"
                          title="撤回本轮问答"
                          @click="recallLast"
                        >
                          <el-icon><RefreshLeft /></el-icon>撤回
                        </button>
                      </div>
                    </div>
                  </div>
                </div>

                <div v-if="sending" class="bubble bubble--assistant">
                  <span class="bubble__avatar">助教</span>
                  <p class="bubble__text bubble__pending">正在组织回答…</p>
                </div>
              </template>

              <el-alert
                v-if="unavailable"
                :title="unavailable"
                type="warning"
                :closable="false"
                show-icon
                class="chat__alert"
              />
            </div>

            <footer class="chat__footer">
              <div v-if="quotedTarget" class="quote-banner">
                <div class="quote-banner__body">
                  <span class="quote-banner__label">
                    引用 {{ roleLabel(quotedTarget.role) }}
                  </span>
                  <span class="quote-banner__text">{{ quoteSnippet(quotedTarget.content, 100) }}</span>
                </div>
                <el-button
                  text
                  size="small"
                  :icon="Close"
                  aria-label="取消引用"
                  class="quote-banner__close"
                  @click="clearQuote"
                />
              </div>

              <el-input
                ref="inputRef"
                v-model="draft"
                type="textarea"
                :rows="3"
                resize="none"
                maxlength="1000"
                show-word-limit
                :placeholder="
                  contextProblem
                    ? `就《${contextProblem.title}》继续提问，或贴一段代码`
                    : '问一个知识点，或先选一道题'
                "
                @keydown.enter.exact.prevent="send()"
              />
              <div class="chat__send">
                <span class="chat__tip">
                  回答由 AI 生成，只讲思路与方法，不会直接给出可提交的完整代码。对话会保存在你的账号下。
                </span>
                <el-button
                  v-if="sending"
                  type="danger"
                  plain
                  :icon="VideoPause"
                  @click="stopGeneration"
                >
                  暂停
                </el-button>
                <el-button
                  v-else
                  type="primary"
                  :icon="Promotion"
                  :disabled="!canSend"
                  @click="send()"
                >
                  发送
                </el-button>
              </div>
            </footer>
          </section>
        </div>
      </el-tab-pane>

      <el-tab-pane name="profile" lazy>
        <template #label>
          <span class="tabs__label"><el-icon><TrendCharts /></el-icon>学习画像</span>
        </template>
        <TutorProfilePanel />
      </el-tab-pane>
    </el-tabs>
  </div>
</template>

<style scoped>
.tutor-page {
  min-height: 0;
}

.tutor-tabs {
  border-radius: 8px;
  background: transparent;
}

.tabs__label {
  display: inline-flex;
  align-items: center;
  gap: 5px;
}

.chat-layout {
  display: grid;
  height: calc(100vh - 220px);
  min-height: 540px;
  gap: 16px;
  grid-template-columns: 280px minmax(0, 1fr);
}

.conversations {
  display: flex;
  overflow: hidden;
  flex-direction: column;
  padding: 14px;
  border: 1px solid var(--app-border);
  border-radius: 8px;
  background: var(--app-surface);
}

.conversations__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.conversations__head h2 {
  margin: 0;
  color: var(--app-ink);
  font-size: 15px;
}

.conversations__head span {
  display: block;
  margin-top: 2px;
  color: var(--app-muted);
  font-size: 11px;
}

.conversations__loading {
  padding-top: 10px;
}

.conversations__empty {
  padding: 24px 4px;
  color: var(--app-muted);
  font-size: 12px;
  line-height: 1.8;
}

.conversations__empty p {
  margin: 0 0 4px;
  color: var(--app-ink);
  font-size: 13px;
}

.conversation-list {
  overflow-y: auto;
  flex: 1;
  margin: 10px 0 0;
  padding: 0;
  list-style: none;
}

.conversation-list li {
  display: flex;
  align-items: center;
  gap: 4px;
  padding: 8px 8px 8px 10px;
  border: 1px solid transparent;
  border-radius: 6px;
  cursor: pointer;
  transition: background 0.15s ease, border-color 0.15s ease;
}

.conversation-list li:hover {
  background: var(--app-surface-soft);
}

.conversation-list li.is-active {
  border-color: var(--app-brand);
  background: rgba(76, 125, 255, 0.07);
}

.conversation__main {
  overflow: hidden;
  flex: 1;
  min-width: 0;
}

.conversation__main strong {
  display: block;
  overflow: hidden;
  color: var(--app-ink);
  font-size: 13px;
  font-weight: 500;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.conversation__main span {
  display: block;
  margin-top: 3px;
  color: var(--app-muted);
  font-size: 10px;
}

.conversation__more {
  visibility: hidden;
}

.conversation-list li:hover .conversation__more,
.conversation-list li.is-active .conversation__more {
  visibility: visible;
}

.chat {
  display: flex;
  overflow: hidden;
  min-width: 0;
  flex-direction: column;
  border: 1px solid var(--app-border);
  border-radius: 8px;
  background: var(--app-surface);
}

.chat__head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 12px 16px;
  border-bottom: 1px solid var(--app-border);
}

.chat__title {
  display: flex;
  overflow: hidden;
  align-items: center;
  gap: 10px;
  min-width: 0;
}

.chat__icon {
  flex: none;
  color: #4c7dff;
  font-size: 20px;
}

.chat__title strong {
  display: block;
  overflow: hidden;
  max-width: 320px;
  color: var(--app-ink);
  font-size: 15px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.chat__title span {
  display: block;
  margin-top: 2px;
  color: var(--app-muted);
  font-size: 11px;
}

.chat__actions {
  display: flex;
  flex: none;
  align-items: center;
  gap: 8px;
}

.chat__problem {
  width: 190px;
}

.chat__notice {
  margin: 8px 16px 0;
  color: var(--app-muted);
  font-size: 11px;
}

.chat__body {
  display: flex;
  overflow-y: auto;
  flex: 1;
  flex-direction: column;
  gap: 12px;
  padding: 16px;
}

.chat__loading {
  padding-top: 4px;
}

.greeting {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  padding: 12px 14px;
  border: 1px solid rgba(76, 125, 255, 0.18);
  border-radius: 8px;
  background: rgba(76, 125, 255, 0.05);
  color: var(--app-ink);
  font-size: 13px;
  line-height: 1.7;
}

.greeting p {
  margin: 0;
}

.presets__label {
  color: var(--app-muted);
  font-size: 12px;
}

.presets__chips {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 8px;
}

.presets__chip {
  padding: 6px 12px;
  border: 1px solid var(--app-border);
  border-radius: 999px;
  background: #fff;
  color: var(--app-ink);
  font-size: 12px;
  cursor: pointer;
}

.presets__chip:hover {
  border-color: var(--app-brand);
  color: var(--app-brand);
}

.bubble {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  border-radius: 8px;
  transition: background 0.3s ease;
}

.bubble--highlighted {
  background: rgba(76, 125, 255, 0.1);
}

.bubble--user {
  justify-content: flex-end;
}

.bubble__col {
  display: flex;
  max-width: 720px;
  flex-direction: column;
  align-items: flex-start;
  gap: 4px;
}

.bubble--user .bubble__col {
  align-items: flex-end;
}

.bubble__avatar {
  flex: none;
  padding: 2px 6px;
  border-radius: 4px;
  background: var(--el-color-primary-light-9);
  color: var(--el-color-primary);
  font-size: 11px;
  line-height: 18px;
}

.bubble__text {
  display: flex;
  max-width: 720px;
  flex-direction: column;
  gap: 8px;
  margin: 0;
  padding: 10px 12px;
  border-radius: 8px;
  background: var(--el-fill-color-light);
  color: var(--app-ink);
  font-size: 13px;
  line-height: 1.7;
  word-break: break-word;
}

.bubble__quote {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 2px;
  width: 100%;
  padding: 6px 8px;
  border: 0;
  border-left: 3px solid rgba(255, 255, 255, 0.7);
  border-radius: 4px;
  background: rgba(255, 255, 255, 0.16);
  color: inherit;
  font: inherit;
  font-size: 12px;
  line-height: 1.45;
  text-align: left;
  cursor: pointer;
}

.bubble--assistant .bubble__quote {
  border-left-color: var(--el-color-primary);
  background: rgba(76, 125, 255, 0.08);
}

.bubble__quote-role {
  font-size: 11px;
  font-weight: 600;
  opacity: 0.9;
}

.bubble__quote-content {
  opacity: 0.92;
  word-break: break-word;
}

.bubble__meta {
  display: flex;
  align-items: center;
  gap: 8px;
  min-height: 20px;
  padding: 0 2px;
}

.bubble__paused {
  color: var(--app-muted);
  font-size: 11px;
}

.bubble__tools {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  opacity: 0.72;
  transition: opacity 0.15s ease;
}

.bubble:hover .bubble__tools,
.bubble:focus-within .bubble__tools {
  opacity: 1;
}

.bubble__tool {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  padding: 2px 6px;
  border: 0;
  border-radius: 4px;
  background: transparent;
  color: var(--app-muted);
  font-size: 11px;
  cursor: pointer;
}

.bubble__tool:hover {
  background: var(--el-fill-color);
  color: var(--el-color-primary);
}

.bubble__tool--danger:hover {
  color: var(--el-color-danger);
}

.bubble__tool:disabled {
  opacity: 0.5;
  cursor: not-allowed;
}

.bubble__para {
  margin: 0;
  white-space: pre-wrap;
}

.bubble__code {
  margin: 0;
  padding: 8px 10px;
  overflow-x: auto;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 6px;
  background: var(--el-fill-color-lighter);
  color: var(--app-ink);
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12px;
  line-height: 1.55;
  white-space: pre;
}

.bubble--user .bubble__text {
  background: var(--el-color-primary);
  color: #fff;
}

.bubble__pending {
  color: var(--app-muted);
}

.chat__alert {
  margin-top: 4px;
}

.chat__footer {
  padding: 12px 16px 14px;
  border-top: 1px solid var(--app-border);
}

.quote-banner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 8px;
  padding: 6px 10px;
  border-left: 3px solid var(--el-color-primary);
  border-radius: 4px;
  background: var(--el-fill-color-light);
}

.quote-banner__body {
  display: flex;
  overflow: hidden;
  min-width: 0;
  flex: 1;
  flex-direction: column;
  gap: 2px;
}

.quote-banner__label {
  color: var(--el-color-primary);
  font-size: 11px;
  font-weight: 600;
}

.quote-banner__text {
  overflow: hidden;
  color: var(--app-muted);
  font-size: 12px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.quote-banner__close {
  flex: none;
}

.chat__send {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-top: 10px;
}

.chat__tip {
  color: var(--app-muted);
  font-size: 11px;
}

@media (max-width: 960px) {
  .chat-layout {
    height: auto;
    grid-template-columns: 1fr;
  }

  .conversations {
    max-height: 240px;
  }

  .chat {
    height: 600px;
  }

  .chat__problem {
    width: 130px;
  }
}
</style>
