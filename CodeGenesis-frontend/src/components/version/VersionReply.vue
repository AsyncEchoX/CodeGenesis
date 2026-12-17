<script setup lang="ts">
import { computed, ref } from 'vue'
import {
  CodeOutlined,
  FileSearchOutlined,
  HistoryOutlined,
  UpOutlined,
  CheckCircleFilled,
} from '@ant-design/icons-vue'
import { modes } from '@/utils/generation'
import type { GenerationReport } from '@/api/appVersionController'
import MarkdownRenderer from '@/components/MarkdownRenderer.vue'

const props = defineProps<{
  content: string
  versionNo: number
  disabled: boolean
  report?: GenerationReport
}>()
const emit = defineEmits<{ open: [versionNo: number, report?: boolean] }>()
const expanded = ref(false)

// Keep short replies and explanations intact. Delay highlighting large blocks until requested.
const folded = computed(() => {
  if (props.content.length < 800) return undefined
  const start = props.content
    .slice(0, 480)
    .search(
      /^[ \t]*(?:```(?:html|css|vue|jsx?|javascript|tsx?|typescript)?\s*$|<!doctype\s+html\b|<html\b)/im,
    )
  if (start < 0 || start > 400) return undefined
  return {
    summary: props.content.slice(0, start).trim() || '页面代码已保存，可在预览中查看效果。',
    code: props.content.slice(start).trimStart(),
  }
})
</script>

<template>
  <MarkdownRenderer v-if="folded" :content="folded.summary" />
  <MarkdownRenderer v-else-if="content" :content="content" />
  <div v-if="report" class="receipt">
    <CheckCircleFilled />
    {{ modes[report.mode].name }} · {{ report.mode === 'TEAM' ? '审查通过' : '检查通过' }}
    <span v-if="report.attempt > 1">· 修复 {{ report.attempt - 1 }} 次</span>
  </div>
  <div class="reply-actions">
    <a-button
      class="version-link"
      type="link"
      size="small"
      :disabled="disabled"
      @click="emit('open', versionNo)"
    >
      <template #icon><HistoryOutlined /></template>查看 V{{ versionNo }}
    </a-button>
    <a-button
      class="report-link"
      type="text"
      size="small"
      :disabled="disabled"
      @click="emit('open', versionNo, true)"
    >
      <template #icon><FileSearchOutlined /></template>运行报告
    </a-button>
    <a-button
      v-if="folded"
      class="code-toggle"
      type="text"
      size="small"
      :aria-expanded="expanded"
      @click="expanded = !expanded"
    >
      <template #icon><UpOutlined v-if="expanded" /><CodeOutlined v-else /></template
      >{{ expanded ? '收起代码' : '展开代码' }}
    </a-button>
  </div>
  <div v-if="folded && expanded" class="reply-code">
    <MarkdownRenderer v-if="folded.code.startsWith('```')" :content="folded.code" />
    <pre v-else><code>{{ folded.code }}</code></pre>
  </div>
</template>

<style scoped>
.reply-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 8px;
  margin-top: 7px;
}
.reply-actions .ant-btn {
  font-size: 12px;
  padding-inline: 0;
}
.receipt {
  margin-top: 9px;
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 3px 6px;
  color: var(--color-success);
  font-size: 12px;
}
.reply-actions .report-link,
.reply-actions .code-toggle {
  color: var(--color-text-secondary);
  padding-inline: 2px;
}
.reply-actions .ant-btn:disabled {
  color: var(--color-text-placeholder);
  opacity: 0.64;
}
.reply-code {
  max-height: min(48vh, 420px);
  overflow: auto;
  margin-top: 8px;
  border-top: 1px solid var(--color-border);
  padding-top: 8px;
}
</style>
