/**
 * OJ 考核接口。
 *
 * 契约：docs/api/openapi.yaml 的 OJ 考核路径。此模块只访问标准化 DTO，
 * 不读取第三方 OJ 私有字段、完整代码、测试数据、原始 AI 响应或任何凭据。
 * 所有写操作都必须调用方生成并复用 Idempotency-Key。
 */
import { API_PREFIX, get, patch, post, postWithoutIdempotency } from '../client'
import type {
  AiProblemGenerateRequest,
  AiProblemGeneration,
  Assessment,
  AssessmentCommandRequest,
  AssessmentProblem,
  AssessmentProblemPracticeTestCases,
  AssessmentProblemTestCases,
  AssessmentMemberScore,
  AssessmentResult,
  AssessmentReview,
  AssessmentSubmission,
  AssessmentSubmissionCode,
  CreateAssessmentProblemRequest,
  CreateOjPracticeRunRequest,
  OjPracticeRunResult,
  AssessmentProblemImportResponse,
  ImportAssessmentProblemsRequest,
  CreateAssessmentRequest,
  CreateAssessmentReviewRequest,
  CreateAssessmentSubmissionRequest,
  MistakeBook,
  MistakeCause,
  MistakeLastCode,
  PageData,
  PracticeAttemptDetail,
  PublishAssessmentResultsResponse,
  SubmissionReport,
  SubmissionTutorCancelled,
  SubmissionTutorReply,
  SubmissionTutorRequest,
  UpdateAssessmentProblemRequest,
  UpdateAssessmentRequest,
} from '../types'

const ASSESSMENTS = `${API_PREFIX}/assessments`
const PROBLEMS = `${API_PREFIX}/assessment-problems`
const SUBMISSIONS = `${API_PREFIX}/assessment-submissions`
const PRACTICE_ATTEMPTS = `${API_PREFIX}/practice-attempts`
const AI_GENERATE_PROBLEM = `${API_PREFIX}/ai-generate-problem`
const MISTAKE_BOOK = `${API_PREFIX}/mistake-book`

/**
 * AI 出题的独立超时（3 分钟）。
 *
 * 该接口在请求内跑完「模型生成 → 参考解法逐点真跑自测」，实测约 70 秒，
 * 在慢速模型或自测重试时会接近 2 分钟，远超客户端默认的 15 秒，必须单独放宽。
 */
export const AI_GENERATE_TIMEOUT_MS = 180_000

// ---------------------------------------------------------------------------
// 考核
// ---------------------------------------------------------------------------

export async function listAssessments(): Promise<PageData<Assessment>> {
  return get<PageData<Assessment>>(ASSESSMENTS)
}

export async function createAssessment(
  payload: CreateAssessmentRequest,
  idempotencyKey: string,
): Promise<Assessment> {
  return post<Assessment>(ASSESSMENTS, payload, { idempotencyKey })
}

export async function getAssessment(assessmentId: string): Promise<Assessment> {
  return get<Assessment>(`${ASSESSMENTS}/${assessmentId}`)
}

export async function updateAssessment(
  assessmentId: string,
  payload: UpdateAssessmentRequest,
): Promise<Assessment> {
  return patch<Assessment>(`${ASSESSMENTS}/${assessmentId}`, payload)
}

export async function publishAssessment(
  assessmentId: string,
  payload: AssessmentCommandRequest,
  idempotencyKey: string,
): Promise<Assessment> {
  return post<Assessment>(`${ASSESSMENTS}/${assessmentId}/publish`, payload, { idempotencyKey })
}

export async function closeAssessment(
  assessmentId: string,
  payload: AssessmentCommandRequest,
  idempotencyKey: string,
): Promise<Assessment> {
  return post<Assessment>(`${ASSESSMENTS}/${assessmentId}/close`, payload, { idempotencyKey })
}

// ---------------------------------------------------------------------------
// 题目
// ---------------------------------------------------------------------------

export interface AssessmentProblemListQuery {
  page?: number
  size?: number
  /** 只看本人 AI 生成的题目；学生专用。 */
  mine?: boolean
  /** 搜索词，匹配标题、摘要、标签与题面（服务端全库搜索）。 */
  keyword?: string
  /** 状态筛选；仅管理员与负责人可用，学生侧固定只看已发布。 */
  status?: string
  difficulty?: string
  /** 按题目 id 精准取（逗号分隔，最多 100 个）；考核详情按挂题回填标题用。 */
  ids?: string
}

export async function listAssessmentProblems(
  query: AssessmentProblemListQuery = {},
): Promise<PageData<AssessmentProblem>> {
  return get<PageData<AssessmentProblem>>(PROBLEMS, { params: query })
}

/**
 * AI 出题：按知识点与难度生成一道函数传参题，服务端自测通过后才落库并返回。
 *
 * 同步长请求且不做幂等表（避免长事务锁用户行），重复提交只能靠界面禁用按钮兜住；
 * 服务端另有每人 10 分钟 6 道的限流。因此这里不带 Idempotency-Key，并单独放宽超时。
 *
 * 传入 requestId 后可以配合 {@link cancelAiGeneration} 取消：服务端写库前后都会检查标记。
 */
export async function generateAiProblem(
  payload: AiProblemGenerateRequest,
): Promise<AiProblemGeneration> {
  return postWithoutIdempotency<AiProblemGeneration>(AI_GENERATE_PROBLEM, payload, {
    timeout: AI_GENERATE_TIMEOUT_MS,
  })
}

/**
 * 取消一次正在进行的 AI 出题。
 *
 * 服务端只打标记、不中断已经在跑的模型调用；生成线程在重试前、写库前、写库后
 * 检查标记，命中就不落库（已落库则立刻回滚），所以取消不会在题库里留下题目。
 */
export async function cancelAiGeneration(requestId: string): Promise<{ cancelled: boolean }> {
  return postWithoutIdempotency<{ cancelled: boolean }>(`${AI_GENERATE_PROBLEM}/cancel`, {
    requestId,
  })
}

export async function createAssessmentProblem(
  payload: CreateAssessmentProblemRequest,
  idempotencyKey: string,
): Promise<AssessmentProblem> {
  return post<AssessmentProblem>(PROBLEMS, payload, { idempotencyKey })
}

export async function getAssessmentProblem(problemId: string): Promise<AssessmentProblem> {
  return get<AssessmentProblem>(`${PROBLEMS}/${problemId}`)
}

export async function importAssessmentProblems(
  payload: ImportAssessmentProblemsRequest,
  idempotencyKey: string,
): Promise<AssessmentProblemImportResponse> {
  return post<AssessmentProblemImportResponse>(`${PROBLEMS}/import`, payload, { idempotencyKey })
}

export async function getPracticeTestCases(
  problemId: string,
): Promise<AssessmentProblemPracticeTestCases> {
  return get<AssessmentProblemPracticeTestCases>(`${PROBLEMS}/${problemId}/practice-test-cases`)
}

export async function runPractice(
  problemId: string,
  payload: CreateOjPracticeRunRequest,
  idempotencyKey: string,
): Promise<OjPracticeRunResult> {
  return post<OjPracticeRunResult>(`${PROBLEMS}/${problemId}/practice-run`, payload, {
    idempotencyKey,
  })
}

/**
 * 正式考核做题时的试运行：随机抽 1 个正式考核测试点执行当前代码。
 *
 * 每次结果不同、不产生提交记录，属于只读试跑，因此契约没有声明 Idempotency-Key；
 * 后端按成员每分钟限 10 次。
 */
export async function runTrial(
  problemId: string,
  payload: CreateOjPracticeRunRequest,
): Promise<OjPracticeRunResult> {
  return postWithoutIdempotency<OjPracticeRunResult>(`${PROBLEMS}/${problemId}/trial-run`, payload)
}

export async function getAssessmentProblemTestCases(
  problemId: string,
): Promise<AssessmentProblemTestCases> {
  return get<AssessmentProblemTestCases>(`${PROBLEMS}/${problemId}/test-cases`)
}

export async function updateAssessmentProblem(
  problemId: string,
  payload: UpdateAssessmentProblemRequest,
): Promise<AssessmentProblem> {
  return patch<AssessmentProblem>(`${PROBLEMS}/${problemId}`, payload)
}

export async function retireAssessmentProblem(
  problemId: string,
  payload: AssessmentCommandRequest,
  idempotencyKey: string,
): Promise<AssessmentProblem> {
  return post<AssessmentProblem>(`${PROBLEMS}/${problemId}/retire`, payload, { idempotencyKey })
}

/**
 * 物理删除未被引用的题目；被考核条目引用或已有提交记录时后端返回
 * 409 PROBLEM_IN_USE，此时应改用退役接口。
 */
export async function deleteAssessmentProblem(
  problemId: string,
  payload: AssessmentCommandRequest,
  idempotencyKey: string,
): Promise<null> {
  return post<null>(`${PROBLEMS}/${problemId}/delete`, payload, { idempotencyKey })
}

// ---------------------------------------------------------------------------
// 提交、按测试点计分和人工批阅
// ---------------------------------------------------------------------------

export async function createAssessmentSubmission(
  assessmentId: string,
  payload: CreateAssessmentSubmissionRequest,
  idempotencyKey: string,
): Promise<AssessmentSubmission> {
  return post<AssessmentSubmission>(`${ASSESSMENTS}/${assessmentId}/submissions`, payload, {
    idempotencyKey,
  })
}

export interface AssessmentSubmissionListQuery {
  page?: number
  size?: number
  assessmentId?: string
  problemId?: string
  memberId?: string
  status?: AssessmentSubmission['status']
  language?: string
}

/** 学生调用时服务端强制只返回本人提交。 */
export async function listAssessmentSubmissions(
  query: AssessmentSubmissionListQuery = {},
): Promise<PageData<AssessmentSubmission>> {
  return get<PageData<AssessmentSubmission>>(SUBMISSIONS, { params: query })
}

/** 读取提交代码；学生读本人代码不写审计，读他人代码会留 SUBMISSION_CODE_VIEWED 审计。 */
export async function getAssessmentSubmissionCode(
  submissionId: string,
): Promise<{ submissionId: string; language: string; code: string }> {
  return get<{ submissionId: string; language: string; code: string }>(
    `${SUBMISSIONS}/${submissionId}/code`,
  )
}

export async function getAssessmentSubmission(
  submissionId: string,
): Promise<AssessmentSubmission> {
  return get<AssessmentSubmission>(`${SUBMISSIONS}/${submissionId}`)
}

export async function listAssessmentReviews(
  submissionId: string,
): Promise<PageData<AssessmentReview>> {
  return get<PageData<AssessmentReview>>(`${SUBMISSIONS}/${submissionId}/reviews`)
}

export async function createAssessmentReview(
  submissionId: string,
  payload: CreateAssessmentReviewRequest,
  idempotencyKey: string,
): Promise<AssessmentReview> {
  return post<AssessmentReview>(`${SUBMISSIONS}/${submissionId}/reviews`, payload, {
    idempotencyKey,
  })
}

export interface AssessmentResultQuery {
  page?: number
  size?: number
  /** 只看某个成员；仅管理员与方向负责人可用，学生始终只有自己的数据。 */
  memberId?: string
}

/** 按提交平铺的成绩，一次提交一行。 */
export async function listAssessmentResults(
  assessmentId: string,
  query: AssessmentResultQuery = {},
): Promise<PageData<AssessmentResult>> {
  return get<PageData<AssessmentResult>>(`${ASSESSMENTS}/${assessmentId}/results`, {
    params: query,
  })
}

/** 按成员汇总的成绩，每人一行，带总分与平均分。 */
export async function listAssessmentMemberScores(
  assessmentId: string,
  query: { page?: number; size?: number } = {},
): Promise<PageData<AssessmentMemberScore>> {
  return get<PageData<AssessmentMemberScore>>(
    `${ASSESSMENTS}/${assessmentId}/member-scores`,
    { params: query },
  )
}

/** 读取提交的源代码：管理员、方向负责人或提交者本人可见。 */
export async function getSubmissionCode(
  submissionId: string,
): Promise<AssessmentSubmissionCode> {
  return get<AssessmentSubmissionCode>(`${SUBMISSIONS}/${submissionId}/code`)
}

/**
 * AI 批改报告。
 *
 * 只读聚合：判题结果与失败用例来自 Judge0，题干来自题库，AI 结论复用评分模型。
 * 判题未完成时后端返回 409；AI 未配置或调用失败时仍返回 200 且 `ai.available=false`。
 */
export async function getSubmissionReport(submissionId: string): Promise<SubmissionReport> {
  // 报告可能触发一次同步 AI 生成（实测数秒到十几秒），放宽到 60 秒避免假性失败。
  return get<SubmissionReport>(`${SUBMISSIONS}/${submissionId}/report`, { timeout: 60_000 })
}

/**
 * 题库练习的 AI 批改报告。
 *
 * 与提交报告同构（`source=PRACTICE`）：判题结论、失败用例快照与代码来自本人练习记录，
 * 推荐下一题在本人可见的公开题里挑；只读聚合，不写成绩。别人的练习记录后端返回 404。
 */
export async function getPracticeReport(attemptId: string): Promise<SubmissionReport> {
  return get<SubmissionReport>(`${PRACTICE_ATTEMPTS}/${attemptId}/report`, { timeout: 60_000 })
}

/** 单次练习记录详情（仅本人）：批改报告「重做本题」按练习记录 id 回填当时的语言与代码。 */
export async function getPracticeAttempt(attemptId: string): Promise<PracticeAttemptDetail> {
  return get<PracticeAttemptDetail>(`${PRACTICE_ATTEMPTS}/${attemptId}`)
}

/**
 * 就一次判题结果向 AI 助教提问。
 *
 * 上下文（题目、代码、本次判题结果）由服务端按提交 id 组装，前端只能传问题、历史对话与可选引用；
 * 接口不写任何表、无副作用，因此不要求 Idempotency-Key。历史对话由前端保存并逐轮带回。
 */
export async function askSubmissionTutor(
  submissionId: string,
  payload: SubmissionTutorRequest,
  options?: { signal?: AbortSignal },
): Promise<SubmissionTutorReply> {
  return postWithoutIdempotency<SubmissionTutorReply>(
    `${SUBMISSIONS}/${submissionId}/tutor`,
    payload,
    {
      timeout: AI_GENERATE_TIMEOUT_MS,
      signal: options?.signal,
    },
  )
}

/** 中止批改报告 AI 助教正在进行的一次生成。 */
export async function cancelSubmissionTutor(
  submissionId: string,
  requestId: string,
): Promise<SubmissionTutorCancelled> {
  return postWithoutIdempotency<SubmissionTutorCancelled>(
    `${SUBMISSIONS}/${submissionId}/tutor/cancel`,
    { requestId },
  )
}


/** 发布成绩：阅卷完成后由负责人/管理员手动触发，同时结算考核积分。 */
export async function publishAssessmentResults(
  assessmentId: string,
  payload: { version: number },
  idempotencyKey: string,
): Promise<PublishAssessmentResultsResponse> {
  return post<PublishAssessmentResultsResponse>(
    `${ASSESSMENTS}/${assessmentId}/publish-results`,
    payload,
    { idempotencyKey },
  )
}

// ---------------------------------------------------------------------------
// 错题本
// ---------------------------------------------------------------------------

/** 我的错题本：正式提交与题库练习合并，每题只保留最近一次尝试，时间倒序。 */
export async function listMistakeBook(): Promise<MistakeBook> {
  return get<MistakeBook>(MISTAKE_BOOK)
}

/**
 * 该题最近一次做错的 AI 错因。
 *
 * 服务端要调模型（几秒到十几秒），因此由前端按行懒加载；模型不可用时返回
 * available=false，页面展示判题结论，不渲染占位错因。
 */
export async function getMistakeCause(problemId: string): Promise<MistakeCause> {
  return get<MistakeCause>(`${MISTAKE_BOOK}/${problemId}/cause`)
}

/** 该题上次做错时提交的代码，用于「重做」回填。 */
export async function getMistakeLastCode(problemId: string): Promise<MistakeLastCode> {
  return get<MistakeLastCode>(`${MISTAKE_BOOK}/${problemId}/last-code`)
}
