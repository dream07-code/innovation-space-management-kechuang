<script setup lang="ts">
/**
 * AI 批改报告。
 *
 * 一次判题出一页报告：判题结果 → 错因解析 / AI 点评 → 改进建议 → 推荐下一题。
 * 未通过时才叫「错因解析」，通过时这段 AI 结论是在评这段代码写得好在哪，叫「AI 点评」。
 *
 * 数据全部来自真实链路：判定与失败用例来自 Judge0，题干取自题库，AI 结论来自
 * 与日报/周报评分同一个 openai-compatible 模型（Mimo）。页面不做任何本地推断，
 * 也不展示占位批改：AI 不可用时明确说明原因，其余部分照常展示。
 */
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ArrowLeft, MagicStick, Refresh, RefreshLeft } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'

import { getAssessmentSubmission, getPracticeReport, getSubmissionReport } from '@/api/modules/oj'
import { describeError, toApiError } from '@/api/errors'
import { difficultyMetaLabel, languageLabel, verdictMeta } from '@/components/ojMeta'
import SubmissionTutorDrawer from '@/components/SubmissionTutorDrawer.vue'
import { useAuthStore } from '@/stores/auth'
import { formatDateTime } from '@/utils/datetime'
import type { SubmissionReport } from '@/api/types'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()

/**
 * 练习与考核提交共用这一页：路由名决定来源，报告结构一致（source 字段区分）。
 * 练习报告没有「问 AI 助教」（助教上下文按提交 id 组装），推荐与重做都跳回练习页。
 */
const isPractice = computed(
  () => route.name === 'oj-practice-report' || typeof route.params.attemptId === 'string',
)
const submissionId = computed(() => route.params.submissionId as string)
const attemptId = computed(() => route.params.attemptId as string)
/** 当前报告对应的记录 id：练习取 attemptId，提交取 submissionId。 */
const reportId = computed(() => (isPractice.value ? attemptId.value : submissionId.value))
const report = ref<SubmissionReport | null>(null)
const loading = ref(false)
const errorMessage = ref('')
/** 重做本题：要先把这次提交归属的考核与题目查出来，再跳到做题页。 */
const redoLoading = ref(false)
/** 助教抽屉：打开后学生可围绕这次判题结果连续追问。 */
const tutorOpen = ref(false)

const judge = computed(() => report.value?.judge ?? null)
const ai = computed(() => report.value?.ai ?? null)
const recommendation = computed(() => report.value?.recommendation ?? null)
/** 规则文案与后端 NextProblemPolicy 一一对应：做对升档，做错同档补练。 */
const ruleLabel = computed(() =>
  recommendation.value?.rule === 'NEXT_DIFFICULTY' ? '本次通过 · 升一档' : '本次未通过 · 同难度补练',
)
const failedCases = computed(() => judge.value?.failedCases ?? [])
const paperQuestions = computed(() => report.value?.paperQuestions ?? [])
/**
 * 这段 AI 结论的标题随判定切换：通过了是在点评代码好在哪，没通过才是找错因。
 * 判定缺失（判题未完成）时按未通过处理，与下方「本次未通过 · 同难度补练」口径一致。
 */
const causeTitle = computed(() => (judge.value?.verdict === 'ACCEPTED' ? 'AI 点评' : '错因解析'))

async function load(): Promise<void> {
  loading.value = true
  errorMessage.value = ''
  try {
    report.value = isPractice.value
      ? await getPracticeReport(reportId.value)
      : await getSubmissionReport(reportId.value)
  } catch (error) {
    const apiError = toApiError(error)
    errorMessage.value = describeError(apiError)
    if (apiError.httpStatus !== 409) ElMessage.error(errorMessage.value)
  } finally {
    loading.value = false
  }
}

function goProblem(): void {
  const problem = recommendation.value?.problem
  if (!problem) return
  if (isPractice.value) {
    void router.push({ name: 'oj-practice-code', params: { problemId: problem.id } })
    return
  }
  void router.push({ name: 'oj-problem-detail', params: { problemId: problem.id } })
}

/** 助教抽屉里的推荐练习也走同一个题目详情页。 */
function goProblemById(problemId: string): void {
  tutorOpen.value = false
  void router.push({ name: 'oj-problem-detail', params: { problemId } })
}

/**
 * 重做本题：回到这道题原本的做题页，并让编辑器载入这次提交的代码。
 *
 * 报告里只带了题目标题、没有考核 id，所以先按提交 id 取一次提交详情拿到
 * assessmentId；做题页收到 restore=<提交 id> 会直接回填这份代码，
 * 而不是「该题最近一次提交」——连着交几次时两者可能不是同一份。
 */
async function redoProblem(): Promise<void> {
  // 练习没有正式提交号：直接回练习页，按练习记录 id 回填当时提交的代码。
  if (isPractice.value) {
    const problem = report.value?.problem
    if (!problem) return
    await router.push({
      name: 'oj-practice-code',
      params: { problemId: problem.id },
      query: { restorePractice: attemptId.value },
    })
    return
  }
  redoLoading.value = true
  try {
    const submission = await getAssessmentSubmission(submissionId.value)
    await router.push({
      name: 'oj-submit-code',
      params: { assessmentId: submission.assessmentId, problemId: submission.problemId },
      query: { restore: submission.id },
    })
  } catch (error) {
    ElMessage.error(describeError(toApiError(error)))
  } finally {
    redoLoading.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="report-page">
    <el-card shadow="never">
      <template #header>
        <div class="page__header">
          <div class="page__title">
            <el-button :icon="ArrowLeft" text @click="router.back()">返回</el-button>
            <span>AI 批改报告 · {{ isPractice ? '练习' : '提交' }} {{ reportId }}</span>
          </div>
          <div class="page__actions">
            <el-button
              v-if="auth.isStudent"
              type="primary"
              plain
              :icon="RefreshLeft"
              :loading="redoLoading"
              :disabled="!report"
              data-test="redo-problem"
              @click="redoProblem"
            >
              重做本题
            </el-button>
            <el-button
              v-if="!isPractice"
              class="ai-cta"
              type="primary"
              :icon="MagicStick"
              :disabled="!report"
              @click="tutorOpen = true"
            >
              问 AI 助教
            </el-button>
            <el-button :icon="Refresh" :loading="loading" @click="load">重新获取</el-button>
          </div>
        </div>
      </template>

      <el-alert
        v-if="errorMessage"
        type="warning"
        :closable="false"
        show-icon
        :title="errorMessage"
        :description="
          isPractice
            ? '练习记录不存在，或不属于当前账号。'
            : '判题尚未完成时报告不可用，请等提交状态变为「已判定」后重试。'
        "
      />

      <template v-else-if="report">
        <div class="report-summary">
          <div class="summary-item">
            <span class="summary-item__label">{{ isPractice ? '来源' : '考核' }}</span>
            <span class="summary-item__value">
              {{ isPractice ? '题库练习' : (report.submission.assessmentTitle ?? '—') }}
            </span>
          </div>
          <div class="summary-item">
            <span class="summary-item__label">题目</span>
            <span class="summary-item__value">{{ report.problem.title }}</span>
          </div>
          <div class="summary-item">
            <span class="summary-item__label">难度</span>
            <el-tag :type="difficultyMetaLabel(report.problem.difficulty).type" effect="plain">
              {{ difficultyMetaLabel(report.problem.difficulty).label }}
            </el-tag>
          </div>
          <div class="summary-item">
            <span class="summary-item__label">语言</span>
            <span class="summary-item__value">{{ languageLabel(report.submission.language) }}</span>
          </div>
          <div class="summary-item">
            <span class="summary-item__label">判定</span>
            <el-tag v-if="judge" :type="verdictMeta(judge.verdict).type" effect="plain">
              {{ verdictMeta(judge.verdict).label }}
            </el-tag>
          </div>
          <div class="summary-item">
            <span class="summary-item__label">通过用例</span>
            <span class="summary-item__value">
              {{ judge?.passedTestCases }} / {{ judge?.totalTestCases }}
            </span>
          </div>
          <div class="summary-item">
            <span class="summary-item__label">资源</span>
            <span class="summary-item__value">
              {{ judge?.timeMs }} ms / {{ Math.round((judge?.memoryKb ?? 0) / 1024) }} MB
            </span>
          </div>
          <div class="summary-item">
            <span class="summary-item__label">{{ isPractice ? '练习时间' : '提交时间' }}</span>
            <span class="summary-item__value">{{ formatDateTime(report.submission.submittedAt) }}</span>
          </div>
        </div>

        <div class="ai-section__head">
          <span class="ai-badge">
            <el-icon><MagicStick /></el-icon>
            AI 批改
          </span>
          <span class="ai-section__title">{{ causeTitle }}</span>
        </div>
        <template v-if="ai?.available && ai.cause">
          <p class="report-cause">{{ ai.cause }}</p>
          <div class="ai-signature">
            <span class="ai-signature__model">
              <el-icon><MagicStick /></el-icon>
              由 {{ ai.model ?? 'AI 模型' }} 生成
            </span>
            <span class="ai-signature__item">提示词 {{ ai.rubricVersion }}</span>
            <span v-if="ai.generatedAt" class="ai-signature__item">
              {{ formatDateTime(ai.generatedAt) }}
            </span>
            <span v-if="ai.cached" class="ai-signature__item ai-signature__item--cached">
              命中缓存
            </span>
          </div>
        </template>
        <el-alert
          v-else
          type="info"
          :closable="false"
          show-icon
          title="AI 批改暂不可用"
          :description="ai?.error ?? '未获取到 AI 结论。'"
        />

        <el-divider content-position="left">改进建议</el-divider>
        <ol v-if="ai?.advice?.length" class="advice-list">
          <li v-for="(item, index) in ai.advice" :key="index">{{ item }}</li>
        </ol>
        <el-empty v-else description="没有可展示的建议" :image-size="64" />

        <el-divider content-position="left">推荐下一题</el-divider>
        <div class="next-card">
          <div class="next-card__head">
            <el-tag :type="recommendation?.rule === 'NEXT_DIFFICULTY' ? 'success' : 'warning'" effect="dark">
              {{ ruleLabel }}
            </el-tag>
            <span class="next-card__reason">{{ recommendation?.reason }}</span>
          </div>
          <div v-if="recommendation?.problem" class="next-card__body">
            <div>
              <div class="next-card__title">{{ recommendation.problem.title }}</div>
              <el-tag :type="difficultyMetaLabel(recommendation.problem.difficulty).type" effect="plain" size="small">
                {{ difficultyMetaLabel(recommendation.problem.difficulty).label }}
              </el-tag>
            </div>
            <el-button type="primary" plain @click="goProblem">去做这道题</el-button>
          </div>
          <el-alert v-else type="info" :closable="false" show-icon title="题库里暂时没有匹配难度的其他题目" />
        </div>

        <template v-if="failedCases.length">
          <el-divider content-position="left">失败用例</el-divider>
          <el-table :data="failedCases" size="small">
            <el-table-column prop="position" label="#" width="60" />
            <el-table-column label="判定" width="130">
              <template #default="{ row }">
                <el-tag :type="verdictMeta(row.verdict).type" effect="plain" size="small">
                  {{ verdictMeta(row.verdict).label }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="input" label="输入" min-width="140" show-overflow-tooltip />
            <el-table-column prop="expectedOutput" label="期望输出" min-width="140" show-overflow-tooltip />
            <el-table-column label="实际输出" min-width="140" show-overflow-tooltip>
              <template #default="{ row }">{{ row.actualOutput || '(空输出)' }}</template>
            </el-table-column>
          </el-table>
        </template>

        <template v-if="paperQuestions.length">
          <el-divider content-position="left">本场客观题题面</el-divider>
          <p class="report-meta">复用阅卷汇总接口的 questions 字段（仅管理角色可见）。</p>
          <el-table :data="paperQuestions" size="small">
            <el-table-column prop="position" label="题号" width="80" />
            <el-table-column prop="stem" label="题干" min-width="320" show-overflow-tooltip />
          </el-table>
        </template>
      </template>

      <el-skeleton v-else :rows="8" animated />
    </el-card>

    <SubmissionTutorDrawer
      v-if="report && !isPractice"
      v-model="tutorOpen"
      :submission-id="submissionId"
      :problem-title="report.problem.title"
      :recommendation="report.recommendation"
      @open-problem="goProblemById"
    />
  </div>
</template>

<style scoped>
.page__header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

/* 「问 AI 助教」是这一页的主操作，用渐变主按钮把它和普通按钮区分开。 */
.ai-cta {
  border-color: transparent;
  background: linear-gradient(135deg, #4c7dff, #8b5cf6);
  box-shadow: 0 4px 12px rgba(76, 125, 255, 0.28);
}

.ai-cta:hover,
.ai-cta:focus {
  border-color: transparent;
  background: linear-gradient(135deg, #3f70f5, #7c4ef0);
}

.ai-cta.is-disabled {
  background: var(--el-button-disabled-bg-color);
  box-shadow: none;
}

.ai-section__head {
  display: flex;
  align-items: center;
  gap: 10px;
  margin: 22px 0 12px;
}

.ai-badge {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 3px 9px;
  border-radius: 999px;
  background: linear-gradient(135deg, #4c7dff, #8b5cf6);
  color: #fff;
  font-size: 11px;
  font-weight: 600;
  letter-spacing: 0.02em;
}

.ai-section__title {
  color: var(--app-ink);
  font-size: 14px;
  font-weight: 600;
}

.ai-signature {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-top: 10px;
  padding: 8px 12px;
  border: 1px solid rgba(76, 125, 255, 0.22);
  border-radius: 8px;
  background: rgba(76, 125, 255, 0.06);
}

.ai-signature__model {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  color: #3f70f5;
  font-size: 12px;
  font-weight: 600;
}

.ai-signature__item {
  padding-left: 8px;
  border-left: 1px solid rgba(76, 125, 255, 0.22);
  color: var(--app-muted);
  font-size: 11px;
}

.ai-signature__item--cached {
  padding: 1px 7px;
  border: 1px solid rgba(76, 125, 255, 0.25);
  border-radius: 999px;
  color: #3f70f5;
}

.page__actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.page__title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-weight: 600;
}

.report-summary {
  display: grid;
  gap: 12px 24px;
  grid-template-columns: repeat(auto-fit, minmax(200px, 1fr));
}

.summary-item {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.summary-item__label {
  flex: 0 0 auto;
  color: var(--el-text-color-secondary);
  font-size: 12px;
}

.summary-item__value {
  overflow: hidden;
  color: var(--app-ink);
  text-overflow: ellipsis;
  white-space: nowrap;
}

.report-cause {
  margin: 0;
  padding: 12px 14px;
  color: var(--app-ink);
  line-height: 1.7;
  background: var(--el-fill-color-lighter);
  border-radius: 8px;
}

.report-meta {
  margin: 8px 0 0;
  color: var(--el-text-color-secondary);
  font-size: 12px;
}

.advice-list {
  margin: 0;
  padding-left: 22px;
  line-height: 1.9;
}

.next-card {
  padding: 14px 16px;
  background: var(--el-fill-color-lighter);
  border-radius: 10px;
}

.next-card__head {
  display: flex;
  align-items: center;
  gap: 10px;
}

.next-card__reason {
  color: var(--el-text-color-regular);
  font-size: 13px;
}

.next-card__body {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  margin-top: 12px;
}

.next-card__title {
  margin-bottom: 6px;
  font-weight: 600;
}
</style>
