<script setup lang="ts">
/**
 * AI 助教对话抽屉。
 *
 * 挂在批改报告页：学生就这一次判题结果连续追问，至少覆盖「这道题为什么错」。
 * 上下文（题目、代码、判题结果）由后端按提交 id 组装，前端只发送问题、历史对话与可选引用，
 * 因此抽屉里不做任何本地推断，也不缓存回答到浏览器存储。
 *
 * 支持：
 * - 暂停：同步等待中点击中止请求并通知后端取消上游模型调用；
 * - 撤回：仅允许撤回最后一轮问答（成对删除 user + assistant，或单条未回复的尾部 user）并回填输入框；
 * - 引用本对话历史消息：可引用任意气泡并在本次提问里显式送进提示词。
 *
 * AI 不可用（未配置 / 调用失败 / 并发繁忙）时只显示原因，不渲染占位回答。
 */
import { computed, nextTick, onBeforeUnmount, ref, watch } from 'vue'
import {
  ChatDotRound,
  ChatLineSquare,
  Close,
  Promotion,
  RefreshLeft,
  VideoPause,
} from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'

import { askSubmissionTutor, cancelSubmissionTutor } from '@/api/modules/oj'
import { describeError, isCanceledError, toApiError } from '@/api/errors'
import { newIdempotencyKey } from '@/api/idempotency'
import TutorMarkdown from '@/components/tutor/TutorMarkdown.vue'
import type { SubmissionTutorTurn } from '@/api/types'

interface Recommendation {
  rule: string
  targetDifficulty: string
  reason: string
  /** 题库没有匹配难度的题时为 null/undefined，此时不显示推荐卡。 */
  problem?: { id: string; title: string; difficulty: string } | null
}

const props = defineProps<{
  modelValue: boolean
  submissionId: string
  problemTitle?: string
  recommendation?: Recommendation | null
}>()
const emit = defineEmits<{
  'update:modelValue': [value: boolean]
  'open-problem': [problemId: string]
}>()

const visible = computed({
  get: () => props.modelValue,
  set: (value: boolean) => emit('update:modelValue', value),
})

interface QuotedRef {
  id: string
  role: 'user' | 'assistant'
  content: string
}

interface Bubble {
  id: string
  role: 'user' | 'assistant'
  content: string
  quotedMessage?: QuotedRef | null
  paused?: boolean
}

interface Segment {
  type: 'text' | 'code'
  content: string
}

/**
 * 模型偶尔会给一小段示例代码。这里只切出 ``` 围栏包住的片段按等宽渲染，
 * 不做完整 Markdown 解析——答题内容以文字为主，多一层解析只会引入不确定性。
 */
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

let bubbleSeq = 0
function nextBubbleId(): string {
  bubbleSeq += 1
  return `drawer-msg-${bubbleSeq}`
}

const messages = ref<Bubble[]>([])
const draft = ref('')
const quotedTarget = ref<QuotedRef | null>(null)
const highlightedId = ref<string | null>(null)
const sending = ref(false)
const unavailable = ref('')
const model = ref('')
const scroller = ref<HTMLElement | null>(null)
const inputRef = ref<{ focus?: () => void } | null>(null)

let activeAbortController: AbortController | null = null
let activeRequestId: string | null = null
let activePendingBubble: Bubble | null = null
let activeStopped = false
let highlightTimer: ReturnType<typeof setTimeout> | null = null

/** 首次打开给几个快捷问题，省得学生对着空输入框不知道问什么。 */
const presets = [
  '这道题为什么错？',
  '错在哪个测试点，具体是哪一行？',
  '这道题涉及什么知识点？',
  '该练什么，给个方向',
]

const canSend = computed(() => draft.value.trim().length > 0 && !sending.value)

/** 仅允许撤回最后一轮问答（成对删除 user + assistant，或单条未回复的尾部 user）。 */
const recallableIndex = computed<number | null>(() => {
  if (sending.value || messages.value.length === 0) return null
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

function quoteSnippet(text: string, max = 80): string {
  const compact = text.replace(/\s+/g, ' ').trim()
  return compact.length <= max ? compact : `${compact.slice(0, max)}…`
}

function roleLabel(role: 'user' | 'assistant'): string {
  return role === 'assistant' ? '助教' : '我'
}

async function scrollToBottom(): Promise<void> {
  await nextTick()
  const node = scroller.value
  if (node) node.scrollTop = node.scrollHeight
}

function jumpToMessage(messageId?: string | null): void {
  if (!messageId || !scroller.value) return
  const target = scroller.value.querySelector<HTMLElement>(`[data-message-id="${messageId}"]`)
  if (!target) return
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
  if (sending.value) return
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
    void cancelSubmissionTutor(props.submissionId, reqId).catch(() => undefined)
  }
}

function stopGeneration(): void {
  abortInFlight(false)
}

function recallLast(): void {
  const idx = recallableIndex.value
  if (idx === null || sending.value) return
  const targetUser = messages.value[idx]
  if (!targetUser) return

  const removed = messages.value.splice(idx)
  if (quotedTarget.value && removed.some((item) => item.id === quotedTarget.value?.id)) {
    quotedTarget.value = null
  }
  draft.value = targetUser.content
  if (
    targetUser.quotedMessage &&
    messages.value.some((item) => item.id === targetUser.quotedMessage?.id)
  ) {
    quotedTarget.value = { ...targetUser.quotedMessage }
  }
  unavailable.value = ''
  inputRef.value?.focus?.()
}

async function send(text?: string): Promise<void> {
  const question = (text ?? draft.value).trim()
  if (!question || sending.value) return
  const currentQuote = quotedTarget.value
  unavailable.value = ''
  // 历史只带之前的轮次，本次问题单独放 message，避免模型看到重复消息。
  const history: SubmissionTutorTurn[] = messages.value.map((m) => ({
    role: m.role,
    content: m.content,
  }))
  const userBubble: Bubble = {
    id: nextBubbleId(),
    role: 'user',
    content: question,
    quotedMessage: currentQuote ? { ...currentQuote } : null,
  }
  messages.value.push(userBubble)
  draft.value = ''
  quotedTarget.value = null

  const reqId = newIdempotencyKey()
  const controller = new AbortController()
  activeAbortController = controller
  activeRequestId = reqId
  activePendingBubble = userBubble
  activeStopped = false
  sending.value = true
  await scrollToBottom()

  try {
    const reply = await askSubmissionTutor(
      props.submissionId,
      {
        message: question,
        history,
        requestId: reqId,
        ...(currentQuote
          ? { quotedMessage: { role: currentQuote.role, content: currentQuote.content } }
          : {}),
      },
      { signal: controller.signal },
    )
    if (activeStopped || reply.cancelled) {
      userBubble.paused = true
      return
    }
    if (reply.available && reply.reply) {
      messages.value.push({ id: nextBubbleId(), role: 'assistant', content: reply.reply })
      model.value = reply.model ?? ''
    } else {
      unavailable.value = reply.error || 'AI 助教暂不可用，请稍后重试。'
    }
  } catch (error) {
    if (activeStopped || isCanceledError(error)) {
      userBubble.paused = true
      return
    }
    const apiError = toApiError(error)
    const message = describeError(apiError)
    if (apiError.httpStatus === 409) {
      unavailable.value = '这次提交还没判完，判题结束后再问。'
    } else {
      unavailable.value = message
      ElMessage.error(message)
    }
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

function reset(): void {
  if (sending.value) abortInFlight(true)
  messages.value = []
  draft.value = ''
  quotedTarget.value = null
  highlightedId.value = null
  unavailable.value = ''
  model.value = ''
}

onBeforeUnmount(() => {
  if (sending.value) abortInFlight(true)
  if (highlightTimer) clearTimeout(highlightTimer)
})

watch(
  () => props.modelValue,
  (open) => {
    if (open) void scrollToBottom()
  },
)
</script>

<template>
  <el-drawer
    v-model="visible"
    :size="460"
    :with-header="false"
    class="tutor-drawer"
    @closed="reset"
  >
    <div class="tutor">
      <header class="tutor__header">
        <div class="tutor__title">
          <el-icon><ChatDotRound /></el-icon>
          <div>
            <strong>AI 助教</strong>
            <span>{{ problemTitle ?? '就这道题继续追问' }}</span>
          </div>
        </div>
        <el-button text @click="reset">清空对话</el-button>
      </header>

      <p class="tutor__hint">
        助教已拿到这道题的题面、你这次的代码和判题结果，可以连续追问。它不会直接给你可提交的完整答案。
      </p>

      <div ref="scroller" class="tutor__body">
        <div v-if="messages.length === 0" class="tutor__presets">
          <span class="tutor__presets-label">可以这样问：</span>
          <div class="tutor__chips">
            <button
              v-for="preset in presets"
              :key="preset"
              type="button"
              class="tutor__chip"
              @click="send(preset)"
            >
              {{ preset }}
            </button>
          </div>
        </div>

        <div
          v-for="(bubble, index) in messages"
          :key="bubble.id"
          :data-message-id="bubble.id"
          class="bubble"
          :class="[
            bubble.role === 'user' ? 'bubble--user' : 'bubble--assistant',
            { 'bubble--highlighted': highlightedId === bubble.id },
          ]"
        >
          <span v-if="bubble.role === 'assistant'" class="bubble__avatar">助教</span>
          <div class="bubble__col">
            <div class="bubble__text">
              <button
                v-if="bubble.quotedMessage"
                type="button"
                class="bubble__quote"
                title="点击定位原消息"
                @click="jumpToMessage(bubble.quotedMessage.id)"
              >
                <span class="bubble__quote-role">
                  引用 {{ roleLabel(bubble.quotedMessage.role) }}
                </span>
                <span class="bubble__quote-content">
                  {{ quoteSnippet(bubble.quotedMessage.content, 68) }}
                </span>
              </button>

              <TutorMarkdown v-if="bubble.role === 'assistant'" :content="bubble.content" />
              <template v-else v-for="(segment, segIndex) in segments(bubble.content)" :key="segIndex">
                <pre v-if="segment.type === 'code'" class="bubble__code">{{ segment.content }}</pre>
                <p v-else-if="segment.content.trim()" class="bubble__para">{{ segment.content.trim() }}</p>
              </template>
            </div>

            <div class="bubble__meta">
              <span v-if="bubble.paused" class="bubble__paused">已暂停生成</span>
              <div class="bubble__tools">
                <button
                  v-if="!sending"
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
          <p class="bubble__text bubble__text--pending">正在结合判题结果思考…</p>
        </div>

        <el-alert
          v-if="unavailable"
          :title="unavailable"
          type="warning"
          :closable="false"
          show-icon
          class="tutor__alert"
        />
      </div>

      <div v-if="recommendation?.problem" class="tutor__practice">
        <span class="tutor__practice-label">本次推荐练习</span>
        <div class="tutor__practice-row">
          <span>{{ recommendation.problem.title }}</span>
          <el-button
            link
            type="primary"
            @click="emit('open-problem', recommendation.problem!.id)"
          >
            去做这题
          </el-button>
        </div>
      </div>

      <footer class="tutor__footer">
        <div v-if="quotedTarget" class="quote-banner">
          <div class="quote-banner__body">
            <span class="quote-banner__label">引用 {{ roleLabel(quotedTarget.role) }}</span>
            <span class="quote-banner__text">{{ quoteSnippet(quotedTarget.content, 72) }}</span>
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
          :rows="2"
          resize="none"
          maxlength="1000"
          show-word-limit
          placeholder="继续问，例如：为什么第 2 个测试点过不了？"
          @keydown.enter.exact.prevent="send()"
        />
        <div class="tutor__actions">
          <span v-if="model" class="tutor__model">由 {{ model }} 生成</span>
          <span v-else />
          <el-button
            v-if="sending"
            type="danger"
            plain
            :icon="VideoPause"
            @click="stopGeneration"
          >
            暂停
          </el-button>
          <el-button v-else type="primary" :icon="Promotion" :disabled="!canSend" @click="send()">
            发送
          </el-button>
        </div>
      </footer>
    </div>
  </el-drawer>
</template>

<style scoped>
.tutor {
  display: flex;
  height: 100%;
  flex-direction: column;
  gap: 12px;
}

.tutor__header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
}

.tutor__title {
  display: flex;
  align-items: center;
  gap: 10px;
}

.tutor__title strong {
  display: block;
  font-size: 16px;
  color: var(--el-text-color-primary);
}

.tutor__title span {
  display: block;
  margin-top: 2px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.tutor__hint {
  margin: 0;
  padding: 8px 12px;
  border-radius: 6px;
  background: var(--el-fill-color-light);
  font-size: 12px;
  line-height: 1.6;
  color: var(--el-text-color-secondary);
}

.tutor__body {
  flex: 1;
  overflow-y: auto;
  padding-right: 4px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.tutor__presets-label {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.tutor__chips {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  margin-top: 8px;
}

.tutor__chip {
  padding: 6px 12px;
  border: 1px solid var(--el-border-color);
  border-radius: 999px;
  background: #fff;
  font-size: 12px;
  color: var(--el-text-color-regular);
  cursor: pointer;
}

.tutor__chip:hover {
  border-color: var(--el-color-primary);
  color: var(--el-color-primary);
}

.bubble {
  display: flex;
  gap: 8px;
  align-items: flex-start;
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
  max-width: 360px;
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
  margin: 0;
  padding: 10px 12px;
  border-radius: 8px;
  background: var(--el-fill-color-light);
  font-size: 13px;
  line-height: 1.7;
  word-break: break-word;
  max-width: 360px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.bubble__quote {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 2px;
  width: 100%;
  padding: 5px 8px;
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
  font-size: 11px;
  color: var(--el-text-color-secondary);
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
  color: var(--el-text-color-secondary);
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
  color: var(--el-text-color-primary);
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12px;
  line-height: 1.55;
  white-space: pre;
}

.bubble--user .bubble__text {
  background: var(--el-color-primary);
  color: #fff;
}

.bubble__text--pending {
  color: var(--el-text-color-secondary);
}

.tutor__alert {
  margin-top: 4px;
}

.tutor__practice {
  padding: 10px 12px;
  border: 1px dashed var(--el-border-color);
  border-radius: 6px;
}

.tutor__practice-label {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.tutor__practice-row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 4px;
  font-size: 13px;
}

.tutor__footer {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.quote-banner {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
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
  color: var(--el-text-color-secondary);
  font-size: 12px;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.quote-banner__close {
  flex: none;
}

.tutor__actions {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.tutor__model {
  font-size: 11px;
  color: var(--el-text-color-secondary);
}
</style>
