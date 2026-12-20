<script setup lang="ts">
/**
 * 助教消息 Markdown 安全渲染组件。
 *
 * 仅使用 Vue 声明式模板与文本插值渲染结构化 AST（加粗、斜体、行内代码、
 * 标题、无序/有序列表、围栏代码块），完全不依赖 v-html，杜绝 XSS。
 */
import { computed } from 'vue'

import { parseTutorMarkdown } from '@/utils/tutorMarkdown'

const props = defineProps<{
  content: string
}>()

const blocks = computed(() => parseTutorMarkdown(props.content))
</script>

<template>
  <div class="tutor-md">
    <template v-for="(block, bIndex) in blocks" :key="bIndex">
      <pre v-if="block.type === 'code'" class="md__code"><code>{{ block.content }}</code></pre>

      <p v-else-if="block.type === 'heading'" class="md__heading">
        <template v-for="(token, tIndex) in block.tokens" :key="tIndex">
          <strong v-if="token.type === 'strong'">{{ token.text }}</strong>
          <em v-else-if="token.type === 'em'">{{ token.text }}</em>
          <code v-else-if="token.type === 'code'" class="md__inline-code">{{ token.text }}</code>
          <br v-else-if="token.type === 'br'" />
          <template v-else>{{ token.text }}</template>
        </template>
      </p>

      <ul v-else-if="block.type === 'ul'" class="md__list">
        <li v-for="(item, iIndex) in block.items" :key="iIndex">
          <template v-for="(token, tIndex) in item" :key="tIndex">
            <strong v-if="token.type === 'strong'">{{ token.text }}</strong>
            <em v-else-if="token.type === 'em'">{{ token.text }}</em>
            <code v-else-if="token.type === 'code'" class="md__inline-code">{{ token.text }}</code>
            <br v-else-if="token.type === 'br'" />
            <template v-else>{{ token.text }}</template>
          </template>
        </li>
      </ul>

      <ol v-else-if="block.type === 'ol'" class="md__list md__list--ordered">
        <li v-for="(item, iIndex) in block.items" :key="iIndex">
          <template v-for="(token, tIndex) in item" :key="tIndex">
            <strong v-if="token.type === 'strong'">{{ token.text }}</strong>
            <em v-else-if="token.type === 'em'">{{ token.text }}</em>
            <code v-else-if="token.type === 'code'" class="md__inline-code">{{ token.text }}</code>
            <br v-else-if="token.type === 'br'" />
            <template v-else>{{ token.text }}</template>
          </template>
        </li>
      </ol>

      <p v-else class="md__para">
        <template v-for="(token, tIndex) in block.tokens" :key="tIndex">
          <strong v-if="token.type === 'strong'">{{ token.text }}</strong>
          <em v-else-if="token.type === 'em'">{{ token.text }}</em>
          <code v-else-if="token.type === 'code'" class="md__inline-code">{{ token.text }}</code>
          <br v-else-if="token.type === 'br'" />
          <template v-else>{{ token.text }}</template>
        </template>
      </p>
    </template>
  </div>
</template>

<style scoped>
.tutor-md {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.md__heading {
  margin: 2px 0 0;
  color: var(--app-ink, var(--el-text-color-primary));
  font-size: 13.5px;
  font-weight: 600;
  line-height: 1.5;
}

.md__para {
  margin: 0;
  line-height: 1.7;
  word-break: break-word;
}

.md__list {
  margin: 0;
  padding-left: 1.35em;
  line-height: 1.7;
}

.md__list li {
  margin: 2px 0;
  word-break: break-word;
}

.md__inline-code {
  padding: 1px 5px;
  border-radius: 4px;
  background: rgba(15, 23, 42, 0.07);
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12px;
}

.md__code {
  overflow-x: auto;
  margin: 0;
  padding: 8px 10px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 6px;
  background: var(--el-fill-color-lighter);
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12px;
  line-height: 1.55;
  white-space: pre;
}

.md__code code {
  font-family: inherit;
}
</style>
