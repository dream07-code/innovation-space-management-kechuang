/**
 * 助教回复的轻量安全 Markdown 解析器。
 *
 * 输出结构化 AST 供 Vue 模板以纯文本插值渲染，全程不使用 v-html、不解析原始 HTML，
 * 从根源杜绝模型输出带来的 XSS 风险。
 */

export type InlineToken =
  | { type: 'text'; text: string }
  | { type: 'strong'; text: string }
  | { type: 'em'; text: string }
  | { type: 'code'; text: string }
  | { type: 'br' }

export type MarkdownBlock =
  | { type: 'code'; language: string; content: string }
  | { type: 'heading'; level: number; tokens: InlineToken[] }
  | { type: 'ul'; items: InlineToken[][] }
  | { type: 'ol'; items: InlineToken[][] }
  | { type: 'paragraph'; tokens: InlineToken[] }

const FENCE_OPEN = /^```([A-Za-z0-9_+-]*)\s*$/
const FENCE_CLOSE = /^```\s*$/
const HEADING_LINE = /^(#{1,4})\s+(.+)$/
const UL_LINE = /^\s*[-*+]\s+(.+)$/
const OL_LINE = /^\s*\d+[.)]\s+(.+)$/

/**
 * 解析行内语法：`code`、**bold**、*italic*。
 *
 * 代码片段优先级最高，内部的星号按原样保留；斜体要求星号紧贴非空白字符，
 * 避免数学表达式 `a * b * c` 被误判为斜体。
 */
export function parseInline(text: string): InlineToken[] {
  const tokens: InlineToken[] = []
  const pattern = /`([^`\n]+)`|\*\*([^*\n]+?)\*\*|\*([^\s*\n](?:[^*\n]*?[^\s*\n])?)\*/g
  let cursor = 0
  let match: RegExpExecArray | null

  while ((match = pattern.exec(text)) !== null) {
    if (match.index > cursor) {
      tokens.push({ type: 'text', text: text.slice(cursor, match.index) })
    }
    if (match[1] !== undefined) {
      tokens.push({ type: 'code', text: match[1] })
    } else if (match[2] !== undefined) {
      tokens.push({ type: 'strong', text: match[2] })
    } else if (match[3] !== undefined) {
      tokens.push({ type: 'em', text: match[3] })
    }
    cursor = pattern.lastIndex
  }

  if (cursor < text.length) {
    tokens.push({ type: 'text', text: text.slice(cursor) })
  }
  return tokens.length > 0 ? tokens : [{ type: 'text', text }]
}

function parseParagraphLines(lines: string[]): InlineToken[] {
  const tokens: InlineToken[] = []
  lines.forEach((line, index) => {
    if (index > 0) tokens.push({ type: 'br' })
    tokens.push(...parseInline(line))
  })
  return tokens
}

export function parseTutorMarkdown(source: string): MarkdownBlock[] {
  const normalized = source.replace(/\r\n?/g, '\n')
  const lines = normalized.split('\n')
  const blocks: MarkdownBlock[] = []

  let i = 0
  while (i < lines.length) {
    const line = lines[i] ?? ''

    if (line.trim() === '') {
      i++
      continue
    }

    const fenceMatch = FENCE_OPEN.exec(line.trim())
    if (fenceMatch) {
      const language = fenceMatch[1] ?? ''
      const codeLines: string[] = []
      i++
      while (i < lines.length && !FENCE_CLOSE.test((lines[i] ?? '').trim())) {
        codeLines.push(lines[i] ?? '')
        i++
      }
      if (i < lines.length && FENCE_CLOSE.test((lines[i] ?? '').trim())) {
        i++
      }
      blocks.push({
        type: 'code',
        language,
        content: codeLines.join('\n').replace(/\s+$/, ''),
      })
      continue
    }

    const headingMatch = HEADING_LINE.exec(line.trim())
    if (headingMatch) {
      blocks.push({
        type: 'heading',
        level: headingMatch[1]!.length,
        tokens: parseInline(headingMatch[2]!.trim()),
      })
      i++
      continue
    }

    if (UL_LINE.test(line)) {
      const items: InlineToken[][] = []
      while (i < lines.length) {
        const m = UL_LINE.exec(lines[i] ?? '')
        if (!m) break
        items.push(parseInline(m[1]!.trim()))
        i++
      }
      blocks.push({ type: 'ul', items })
      continue
    }

    if (OL_LINE.test(line)) {
      const items: InlineToken[][] = []
      while (i < lines.length) {
        const m = OL_LINE.exec(lines[i] ?? '')
        if (!m) break
        items.push(parseInline(m[1]!.trim()))
        i++
      }
      blocks.push({ type: 'ol', items })
      continue
    }

    const paraLines: string[] = []
    while (i < lines.length) {
      const cur = lines[i] ?? ''
      const trimmed = cur.trim()
      if (
        trimmed === '' ||
        FENCE_OPEN.test(trimmed) ||
        HEADING_LINE.test(trimmed) ||
        UL_LINE.test(cur) ||
        OL_LINE.test(cur)
      ) {
        break
      }
      paraLines.push(cur)
      i++
    }
    if (paraLines.length > 0) {
      blocks.push({ type: 'paragraph', tokens: parseParagraphLines(paraLines) })
    }
  }

  return blocks
}
