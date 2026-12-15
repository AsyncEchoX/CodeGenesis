<script setup lang="ts">
import { computed, onScopeDispose, ref, watch } from 'vue'
import { FileTextOutlined } from '@ant-design/icons-vue'
import { versionApi, versionMessage, type Details, type Diff } from '@/api/appVersionController'
const props = defineProps<{ appId: string; fromVersionId: string; toVersionId: string }>()
const diff = ref<Diff>()
const detail = ref<Details>()
const selection = ref('')
const current = computed(() => diff.value?.files.find((f) => f.fileKey === selection.value))
const error = ref('')
const label = { ADD: '新增', DELETE: '删除', MODIFY: '修改' }
const sign = { ADD: '+', DELETE: '−', KEEP: ' ' }
const size = (s?: string) =>
  s == null ? '—' : Number(s) < 1024 ? s + ' B' : (Number(s) / 1024).toFixed(1) + ' KB'
let epoch = 0
async function show(key: string) {
  const seq = ++epoch
  error.value = ''
  selection.value = key
  detail.value = undefined
  try {
    const d = await versionApi.file({ ...props }, key)
    if (seq === epoch) detail.value = d
  } catch (e) {
    if (seq === epoch) error.value = versionMessage(e)
  }
}
async function load() {
  const seq = ++epoch
  error.value = selection.value = ''
  diff.value = detail.value = undefined
  try {
    const summary = await versionApi.diff({ ...props })
    if (seq !== epoch) return
    diff.value = summary
    if (summary.files[0]) await show(summary.files[0].fileKey)
  } catch (e) {
    if (seq === epoch) error.value = versionMessage(e)
  }
}
watch(() => [props.appId, props.fromVersionId, props.toVersionId], load, { immediate: true })
onScopeDispose(() => {
  epoch++
})
</script>
<template>
  <section class="diff">
    <a-alert v-if="error" type="error" :message="error" show-icon>
      <template #action
        ><a-button size="small" @click="selection ? show(selection) : load()"
          >重试</a-button
        ></template
      >
    </a-alert>
    <a-spin v-else-if="!diff" class="empty" />
    <a-empty
      v-else-if="!diff.files.length"
      class="empty"
      :description="diff.previewChanged ? '源文件一致，构建产物不同' : '两个版本的文件完全相同'"
    />
    <template v-else>
      <div class="files" aria-label="变更文件">
        <button
          v-for="file in diff.files"
          :key="file.fileKey"
          type="button"
          :aria-pressed="file.fileKey === selection"
          @click="show(file.fileKey)"
        >
          <span :class="file.kind">{{ label[file.kind] }}</span
          >{{ file.path }}
        </button>
      </div>
      <header v-if="current">
        <strong><FileTextOutlined /> {{ current.path }}</strong>
        <span>{{ size(current.fromSize) }} → {{ size(current.toSize) }}</span>
      </header>
      <a-spin v-if="!detail" class="empty" />
      <a-empty v-else-if="detail.note" class="empty" :description="detail.note" />
      <div v-else class="source" role="region" aria-label="代码差异" tabindex="0">
        <div v-for="(line, i) in detail.lines" :key="i" class="line" :class="line.kind">
          <span>{{ line.before }}</span
          ><span>{{ line.after }}</span
          ><b>{{ sign[line.kind] }}</b
          ><code>{{ line.text }}</code>
        </div>
      </div>
    </template>
  </section>
</template>
<style scoped>
.diff {
  background: var(--color-bg-surface);
  display: flex;
  flex-direction: column;
  min-height: 0;
  flex: 1;
  min-width: 0;
  border-radius: 12px;
  border: 1px solid var(--color-border);
  overflow: hidden;
}
.empty {
  margin: auto;
  padding: 18px;
}
.files {
  display: flex;
  flex-wrap: wrap;
  max-height: 26%;
  overflow: auto;
  gap: 8px;
  padding: 14px;
}
.files button {
  display: flex;
  align-items: center;
  text-align: left;
  gap: 6px;
  background: var(--color-bg-canvas);
  padding: 6px 10px;
  border: 1px solid transparent;
  border-radius: 7px;
  cursor: pointer;
  max-width: 100%;
  overflow-wrap: anywhere;
  color: var(--color-text-secondary);
}
.files button[aria-pressed='true'],
.files button:hover {
  border-color: var(--color-primary-soft-border);
  color: var(--color-text-primary);
  background: var(--color-primary-soft);
}
.files span {
  flex: none;
  font-size: 12px;
  padding: 1px 4px;
  border-radius: 4px;
}
.MODIFY {
  color: var(--color-warning);
  background: var(--color-warning-soft);
}
.ADD {
  color: #106544;
  background: #e6f8ef;
}
.DELETE {
  color: #992e32;
  background: #ffedeb;
}
header {
  border-block: 1px solid var(--color-border);
  padding: 10px 16px;
  font-size: 13px;
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  gap: 4px;
  overflow-wrap: anywhere;
}
header span,
.line span {
  color: var(--color-text-secondary);
}
.source {
  overflow: auto;
  flex: 1;
  padding-block: 10px;
}
.line {
  display: grid;
  grid-template-columns: 40px 40px 26px minmax(0, 1fr);
  font:
    13px/1.7 Consolas,
    monospace;
  min-height: 24px;
  padding-right: 12px;
}
.line span,
.line b {
  text-align: center;
  user-select: none;
}
code {
  white-space: pre-wrap;
  overflow-wrap: anywhere;
  font: inherit;
  tab-size: 2;
}
@media (max-width: 640px) {
  .line {
    grid-template-columns: 29px 29px 18px minmax(0, 1fr);
    font-size: 12px;
  }
  .files {
    padding: 8px;
    gap: 5px;
  }
}
</style>
