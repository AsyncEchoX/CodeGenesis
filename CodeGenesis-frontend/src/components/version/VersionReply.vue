<script setup lang="ts">
import { computed, ref } from 'vue'
import { CodeOutlined, HistoryOutlined, UpOutlined } from '@ant-design/icons-vue'
import MarkdownRenderer from '@/components/MarkdownRenderer.vue'

const props = defineProps<{ content: string; versionNo: number; disabled: boolean }>()
const emit = defineEmits<{ open: [versionNo: number] }>()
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
  gap: 4px 12px;
  margin-top: 7px;
}
.reply-actions .ant-btn {
  font-size: 12px;
  padding-inline: 0;
}
.reply-actions .code-toggle {
  color: var(--color-text-secondary);
  padding-inline: 5px;
}
.reply-code {
  max-height: min(48vh, 420px);
  overflow: auto;
  margin-top: 8px;
  border-top: 1px solid var(--color-border);
  padding-top: 8px;
}
</style>
