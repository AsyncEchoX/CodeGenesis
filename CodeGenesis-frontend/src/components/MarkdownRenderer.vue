<template>
  <div class="markdown-content" v-html="renderedMarkdown"></div>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import MarkdownIt from 'markdown-it'
import hljs from 'highlight.js'

// 引入代码高亮样式
import 'highlight.js/styles/github.css'

interface Props {
  content: string
}

const props = defineProps<Props>()

// 配置 markdown-it 实例（禁用原始 HTML 直出，防止 XSS 与宿主样式污染）
const md: MarkdownIt = new MarkdownIt({
  html: false,
  linkify: true,
  typographer: true,
  highlight: function (str: string, lang: string): string {
    if (lang && hljs.getLanguage(lang)) {
      try {
        return (
          '<pre class="hljs"><code>' +
          hljs.highlight(str, { language: lang, ignoreIllegals: true }).value +
          '</code></pre>'
        )
      } catch {
        // 忽略错误，使用默认处理
      }
    }

    return '<pre class="hljs"><code>' + md.utils.escapeHtml(str) + '</code></pre>'
  },
})

md.validateLink = (url: string) => {
  const normalized = url.trim().toLowerCase()
  return (
    !normalized.startsWith('javascript:') &&
    !normalized.startsWith('vbscript:') &&
    !normalized.startsWith('data:text/html')
  )
}

const defaultLinkOpen =
  md.renderer.rules.link_open ||
  function (tokens, idx, options, _env, self) {
    return self.renderToken(tokens, idx, options)
  }

md.renderer.rules.link_open = function (tokens, idx, options, env, self) {
  tokens[idx].attrSet('target', '_blank')
  tokens[idx].attrSet('rel', 'noopener noreferrer')
  return defaultLinkOpen(tokens, idx, options, env, self)
}

// 计算渲染后的 Markdown
const renderedMarkdown = computed(() => {
  return md.render(props.content || '')
})
</script>

<style scoped>
.markdown-content {
  overflow-x: auto;
  max-width: 100%;
  font-size: 14px;
  line-height: 1.65;
  color: var(--color-text-primary);
  word-wrap: break-word;
}

.markdown-content :deep(> *:first-child) {
  margin-top: 0;
}

.markdown-content :deep(> *:last-child) {
  margin-bottom: 0;
}

/* 全局样式，影响 v-html 内容 */
.markdown-content :deep(h1),
.markdown-content :deep(h2),
.markdown-content :deep(h3),
.markdown-content :deep(h4),
.markdown-content :deep(h5),
.markdown-content :deep(h6) {
  margin: 1.25em 0 0.5em 0;
  font-weight: 600;
  line-height: 1.3;
  color: var(--color-text-primary);
}

.markdown-content :deep(h1) {
  font-size: 1.35em;
  border-bottom: 1px solid var(--color-border);
  padding-bottom: 0.3em;
}

.markdown-content :deep(h2) {
  font-size: 1.2em;
  border-bottom: 1px solid var(--color-border-subtle);
  padding-bottom: 0.25em;
}

.markdown-content :deep(h3) {
  font-size: 1.05em;
}

.markdown-content :deep(p) {
  margin: 0.65em 0;
}

.markdown-content :deep(ul),
.markdown-content :deep(ol) {
  margin: 0.65em 0;
  padding-left: 1.4em;
}

.markdown-content :deep(li) {
  margin: 0.25em 0;
}

.markdown-content :deep(blockquote) {
  margin: 0.9em 0;
  padding: 0.5em 1em;
  border-left: 3px solid var(--color-primary);
  background-color: var(--color-bg-canvas);
  color: var(--color-text-secondary);
  border-radius: 0 var(--radius-sm) var(--radius-sm) 0;
}

.markdown-content :deep(code) {
  background-color: var(--color-bg-subtle);
  border: 1px solid var(--color-border);
  color: var(--color-text-primary);
  padding: 0.12em 0.4em;
  border-radius: 4px;
  font-family: var(--font-mono);
  font-size: 0.875em;
}

.markdown-content :deep(pre) {
  background-color: var(--color-bg-canvas);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  padding: 12px 14px;
  overflow-x: auto;
  margin: 0.9em 0;
}

.markdown-content :deep(pre code) {
  background-color: transparent;
  border: none;
  padding: 0;
  border-radius: 0;
  font-size: 13px;
  line-height: 1.5;
}

.markdown-content :deep(table) {
  border-collapse: collapse;
  margin: 0.9em 0;
  width: 100%;
  font-size: 13px;
}

.markdown-content :deep(table th),
.markdown-content :deep(table td) {
  border: 1px solid var(--color-border);
  padding: 0.45em 0.75em;
  text-align: left;
}

.markdown-content :deep(table th) {
  background-color: var(--color-bg-canvas);
  font-weight: 600;
}

.markdown-content :deep(table tr:nth-child(even)) {
  background-color: var(--color-bg-canvas);
}

.markdown-content :deep(a) {
  color: var(--color-primary);
  text-decoration: none;
}

.markdown-content :deep(a:hover) {
  text-decoration: underline;
}

.markdown-content :deep(img) {
  max-width: 100%;
  height: auto;
  border-radius: var(--radius-sm);
  margin: 0.5em 0;
}

.markdown-content :deep(hr) {
  border: none;
  border-top: 1px solid var(--color-border);
  margin: 1.25em 0;
}

.markdown-content :deep(.hljs) {
  background-color: var(--color-bg-canvas) !important;
  border-radius: var(--radius-md);
  font-family: var(--font-mono);
  font-size: 13px;
  line-height: 1.5;
}
</style>
