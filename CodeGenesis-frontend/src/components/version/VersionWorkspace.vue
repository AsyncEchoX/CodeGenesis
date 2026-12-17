<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import dayjs from 'dayjs'
import {
  HistoryOutlined,
  ReloadOutlined,
  RollbackOutlined,
  CheckCircleFilled,
  EyeOutlined,
  SwapOutlined,
  CodeOutlined,
  FileSearchOutlined,
} from '@ant-design/icons-vue'
import type { Revision, VersionHistory } from '@/api/appVersionController'
import VersionPreview from './VersionPreview.vue'
import VersionDiff from './VersionDiff.vue'
import VersionReport from './VersionReport.vue'

const props = defineProps<{
  appId: string
  history?: VersionHistory
  focusVersion?: Revision
  startWithReport?: boolean
  appliedVersionId?: string
  error: string
  loading: boolean
  saving: boolean
  busy: boolean
  undo?: { from: Revision; restored: string }
}>()
const emit = defineEmits<{
  refresh: [more: boolean]
  restore: [target: Revision, expected: string, reverting: boolean]
  baseline: []
  close: []
}>()
const damaged = ref(new Set<string>())
function integrity(id: string, ok: boolean) {
  if (ok) damaged.value.delete(id)
  else damaged.value.add(id)
}
const rows = computed(() => {
  const page = props.history?.records || []
  const focus = props.focusVersion
  return focus && !page.some((v) => v.id === focus.id) ? [...page, focus] : page
})
const current = computed(() => props.history?.current ?? undefined)
const selected = ref<Revision>()
const base = ref<Revision>()
const mode = ref<'solo' | 'compare' | 'diff' | 'report'>('compare')
const side = ref<'from' | 'to'>('to')
const confirm = ref<{ target: Revision; head: Revision }>()
const available = computed(() => {
  const items = [...rows.value]
  for (const extra of [selected.value, base.value, props.history?.deployed]) {
    if (extra && !items.some((v) => v.id === extra.id)) items.push(extra)
  }
  return items
})
const previous = computed(() =>
  available.value.find((v) => v.id === selected.value?.previousVersionId),
)
function comparePrevious() {
  if (!previous.value) return
  base.value = previous.value
  mode.value = 'diff'
}
const tag = (v: Revision) =>
  v.id === current.value?.id ? ' · 当前' : v.id === props.history?.deployed?.id ? ' · 线上' : ''
const options = computed(() =>
  available.value.map((v) => ({
    value: v.id,
    label: 'V' + v.versionNo + ' · ' + v.title + tag(v),
  })),
)
const bases = computed(() =>
  available.value
    .filter((v) => v.id !== selected.value?.id)
    .map((v) => ({ value: v.id, label: 'V' + v.versionNo + tag(v) })),
)
const online = computed(() =>
  props.history?.deployed
    ? '线上 V' + props.history.deployed.versionNo
    : props.history?.hasDeployment
      ? '线上版本未知'
      : '尚未发布',
)
function select(id: string) {
  const next = available.value.find((v) => v.id === id)
  if (!next) return
  const prev = selected.value
  if (base.value?.id === id) base.value = prev
  selected.value = next
  side.value = 'to'
}
function compare(id: string) {
  base.value = available.value.find((v) => v.id === id)
  side.value = 'from'
}
function restore() {
  const req = confirm.value
  confirm.value = undefined
  if (req) emit('restore', req.target, req.head.id, false)
}
watch(
  () => current.value?.id,
  (id, old) => {
    if (!id) return
    confirm.value = undefined
    if (!old) {
      if (props.focusVersion) {
        selected.value = props.focusVersion
        base.value = id === selected.value.id ? rows.value.find((v) => v.id !== id) : current.value
        mode.value = props.startWithReport ? 'report' : 'solo'
        return
      }
      base.value = current.value
      selected.value = rows.value.find((v) => v.id !== id) ?? current.value
      if (base.value?.id === selected.value?.id) {
        base.value = undefined
        mode.value = 'solo'
      }
    } else if (id !== props.appliedVersionId && selected.value && selected.value.id !== id) {
      // Keep the comparison target when a second window commits first.
      base.value = current.value
    } else {
      base.value = available.value.find((v) => v.id === old) ?? rows.value.find((v) => v.id !== id)
      selected.value = current.value
      mode.value = 'solo'
    }
    side.value = 'to'
  },
  { immediate: true },
)
</script>

<template>
  <section class="versions" aria-label="历史版本">
    <aside>
      <div class="list-head">
        <h2><HistoryOutlined /> 历史版本</h2>
        <a-button
          type="text"
          aria-label="刷新版本"
          :loading="loading"
          @click="emit('refresh', false)"
          ><template #icon><ReloadOutlined /></template
        ></a-button>
      </div>
      <div class="timeline">
        <button
          v-for="v in rows"
          type="button"
          :key="v.id"
          :aria-pressed="selected?.id === v.id"
          @click="select(v.id)"
        >
          <span class="line"
            ><b>V{{ v.versionNo }}</b>
            <span v-if="v.id === current?.id" class="flag work">当前</span>
            <span v-if="v.id === history?.deployed?.id" class="flag online">线上</span>
          </span>
          <span class="summary" :title="v.title">{{ v.title }}</span>
          <span v-if="v.unchanged" class="meta">文件无变化</span>
          <span class="meta"
            >{{ dayjs(v.createTime).format('MM-DD HH:mm') }} ·
            {{
              v.kind === 'RESTORE' ? '版本恢复' : v.kind === 'BASELINE' ? '原始导入' : 'AI 生成'
            }}</span
          >
        </button>
      </div>
      <a-select
        v-if="rows.length"
        class="compact"
        aria-label="选择历史版本"
        :value="selected?.id"
        :options="options"
        @change="select"
      />
      <a-button
        v-if="history?.hasMore"
        class="load"
        type="link"
        :loading="loading"
        @click="emit('refresh', true)"
        >加载更早版本</a-button
      >
    </aside>
    <section class="right">
      <a-alert v-if="error" type="error" :message="error" show-icon>
        <template #action
          ><a-button size="small" @click="emit('refresh', false)">重试</a-button></template
        >
      </a-alert>
      <a-alert
        v-if="history?.active"
        type="info"
        show-icon
        message="应用正在处理中，现在可以浏览历史版本。"
      />
      <div v-if="undo && current?.id === undo.restored" class="restored" role="status">
        <span><CheckCircleFilled /> 已从 V{{ current.restoredFromNo }} 恢复，线上未变</span>
        <a-button
          type="link"
          :disabled="busy"
          @click="emit('restore', undo.from, undo.restored, true)"
          >撤销恢复</a-button
        >
      </div>
      <template v-if="current && selected">
        <header>
          <div class="tabs">
            <button type="button" :aria-pressed="mode === 'solo'" @click="mode = 'solo'">
              <EyeOutlined /> 预览
            </button>
            <button
              type="button"
              :disabled="!base"
              :aria-pressed="mode === 'compare'"
              @click="mode = 'compare'"
            >
              <SwapOutlined /> 页面对比
            </button>
            <button
              type="button"
              :disabled="!base"
              aria-label="代码差异"
              :aria-pressed="mode === 'diff'"
              @click="mode = 'diff'"
            >
              <CodeOutlined /> 代码差异
            </button>
            <button
              type="button"
              class="report-tab"
              :aria-pressed="mode === 'report'"
              @click="mode = 'report'"
            >
              <FileSearchOutlined /> 运行报告
            </button>
          </div>
          <div v-if="mode === 'compare' || mode === 'diff'" class="base">
            基准
            <a-select
              aria-label="比较基准版本"
              :value="base?.id"
              :options="bases"
              @change="compare"
            />
            <span>→ V{{ selected.versionNo }}</span>
          </div>
        </header>
        <VersionReport
          v-if="mode === 'report'"
          :key="selected.id"
          :app-id="appId"
          :revision="selected"
          :previous-no="previous?.versionNo"
          @diff="comparePrevious"
        />
        <VersionDiff
          v-else-if="mode === 'diff' && base"
          :app-id="appId"
          :from-version-id="base.id"
          :to-version-id="selected.id"
        />
        <template v-else>
          <div v-if="mode === 'compare' && base" class="switch tabs">
            <button type="button" :aria-pressed="side === 'from'" @click="side = 'from'">
              基准 V{{ base.versionNo }}
            </button>
            <button type="button" :aria-pressed="side === 'to'" @click="side = 'to'">
              选中 V{{ selected.versionNo }}
            </button>
          </div>
          <div class="frames" :data-side="mode === 'compare' ? side : 'to'">
            <VersionPreview
              v-if="mode === 'compare' && base"
              class="from"
              :app-id="appId"
              :revision="base"
              label="基准"
            />
            <VersionPreview
              class="to"
              :app-id="appId"
              :revision="selected"
              @integrity="integrity"
              :label="mode === 'solo' ? '只读预览' : '选中'"
            />
          </div>
        </template>
        <footer>
          <div class="line">
            <span class="flag work">工作 V{{ current.versionNo }}</span
            ><span class="flag online">{{ online }}</span>
          </div>
          <a-button v-if="current.id === selected.id" @click="emit('close')">继续编辑</a-button>
          <a-button
            v-else
            type="primary"
            :loading="saving"
            :disabled="busy || !!error || loading || damaged.has(selected.id)"
            @click="confirm = { target: selected, head: current }"
          >
            <template #icon><RollbackOutlined /></template
            >{{ damaged.has(selected.id) ? '版本文件不完整' : '恢复到 V' + selected.versionNo }}
          </a-button>
        </footer>
      </template>
      <div v-else class="empty">
        <a-spin v-if="loading && !history" size="large" />
        <a-empty
          v-else-if="history?.legacy"
          description="此应用尚未建立版本记录，导入当前源码以保留基线。"
        >
          <a-button type="primary" :loading="saving" :disabled="busy" @click="emit('baseline')"
            >导入当前应用</a-button
          >
        </a-empty>
        <a-empty v-else-if="!error" description="首次生成成功后，版本会自动保存在这里。">
          <a-button @click="emit('close')">返回工作台</a-button>
        </a-empty>
      </div>
    </section>
    <a-modal
      :open="!!confirm"
      title="恢复工作版本"
      ok-text="确认恢复"
      cancel-text="取消"
      :ok-button-props="{ disabled: busy }"
      @cancel="confirm = undefined"
      @ok="restore"
    >
      <p v-if="confirm">
        将从 <b>V{{ confirm.target.versionNo }}</b> 创建工作版本
        <b>V{{ confirm.head.versionNo + 1 }}</b
        >。当前 V{{ confirm.head.versionNo }} 和所有历史记录都会保留，后续 AI
        修改将从恢复后的内容继续。
      </p>
      <p>
        {{
          history?.deployed
            ? '线上仍为 V' + history.deployed.versionNo + '。'
            : history?.hasDeployment
              ? '现有线上应用不会改变。'
              : '此次操作不会自动发布。'
        }}
      </p>
    </a-modal>
  </section>
</template>
<style scoped>
.versions {
  flex: 1;
  display: grid;
  grid-template-columns: clamp(230px, 21vw, 305px) minmax(0, 1fr);
  min-height: 0;
  color: var(--color-text-primary);
}
aside,
.right {
  min-height: 0;
  min-width: 0;
  display: flex;
  flex-direction: column;
}
aside {
  background: var(--color-bg-surface);
  border-right: 1px solid var(--color-border);
  padding: 12px;
}
.list-head,
header,
footer,
.restored {
  display: flex;
  justify-content: space-between;
  align-items: center;
  flex-wrap: wrap;
  gap: 10px;
}
.list-head {
  margin: 0 0 12px 8px;
}
h2 {
  font-size: 16px;
  font-weight: 650;
  margin: 0;
}
.timeline {
  min-height: 0;
  overflow: auto;
}
.timeline button {
  display: flex;
  flex-direction: column;
  gap: 6px;
  margin-bottom: 6px;
  width: 100%;
  background: transparent;
  border: 1px solid transparent;
  border-radius: 10px;
  text-align: left;
  padding: 14px;
  color: inherit;
  cursor: pointer;
}
.timeline button:hover {
  background: var(--color-bg-canvas);
}
.timeline button[aria-pressed='true'] {
  background: var(--color-primary-soft);
  border-color: var(--color-primary-soft-border);
}
.timeline button[aria-pressed='true'] b {
  color: var(--color-primary);
}
.line,
.base {
  display: flex;
  align-items: center;
  gap: 8px;
  font-variant-numeric: tabular-nums;
  flex-wrap: wrap;
}
.summary {
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
  overflow-wrap: anywhere;
  font-size: 14px;
}
.meta,
.base {
  font-size: 12px;
  color: var(--color-text-secondary);
}
.flag {
  font-size: 12px;
  border-radius: 6px;
  line-height: 22px;
  padding: 1px 8px;
  font-weight: 550;
}
.work {
  background: var(--color-primary-soft);
  color: var(--color-primary-hover);
}
.online,
.restored {
  background: var(--color-success-soft);
  color: var(--color-success);
}
.restored {
  padding: 6px 14px;
  border-radius: 8px;
  font-size: 13px;
}
.restored .ant-btn {
  color: inherit;
  font-weight: 600;
}
.right {
  padding: 16px;
  gap: 14px;
}
.base :deep(.ant-select) {
  width: 130px;
}
.tabs {
  display: flex;
  gap: 3px;
  align-items: center;
  padding: 3px;
  border-radius: 10px;
  background: var(--color-bg-muted);
}
.tabs button {
  border: 0;
  border-radius: 8px;
  font-weight: 500;
  background: transparent;
  color: var(--color-text-secondary);
  padding: 7px 14px;
  cursor: pointer;
}
.tabs button:hover:not(:disabled) {
  color: var(--color-text-primary);
}
.tabs button[aria-pressed='true'] {
  background: var(--color-bg-surface);
  color: var(--color-primary);
  box-shadow: 0 1px 3px #12181c11;
}
.tabs button:disabled {
  opacity: 0.52;
  cursor: not-allowed;
}
.frames {
  display: flex;
  gap: 14px;
  flex: 1;
  min-height: 0;
}
.frames > * {
  flex: 1;
}
.switch,
.compact {
  display: none;
}
.empty {
  margin: auto;
}
footer {
  gap: 8px;
}
@media (max-width: 1030px) {
  .versions {
    grid-template-columns: 1fr;
    grid-template-rows: auto minmax(0, 1fr);
  }
  aside {
    padding: 9px 14px;
    border-right: 0;
    border-bottom: 1px solid var(--color-border);
    flex-direction: row;
    align-items: center;
    gap: 12px;
  }
  .timeline {
    display: none;
  }
  .compact {
    display: block;
    flex: 1;
    min-width: 0;
  }
  .list-head {
    gap: 2px;
    margin: 0;
  }
  h2 {
    font-size: 14px;
  }
  .right {
    gap: 10px;
    padding: 12px;
  }
}
@media (max-width: 760px) {
  aside,
  .right {
    gap: 8px;
    padding: 8px 10px;
  }
  .load {
    padding: 0;
    font-size: 12px;
  }
  h2 {
    display: none;
  }
  header {
    gap: 6px;
  }
  .tabs {
    flex: 1 1 100%;
    min-width: 0;
  }
  .tabs button {
    flex: 1;
    white-space: nowrap;
    font-size: 13px;
    padding: 8px 4px;
  }
  .switch {
    display: flex;
    flex: none;
    width: 100%;
  }
  .base {
    gap: 5px;
  }
  .base :deep(.ant-select-selector) {
    height: 32px !important;
  }
  .base :deep(.ant-select-selection-item) {
    line-height: 30px !important;
  }
  .frames[data-side='from'] .to,
  .frames[data-side='to'] .from {
    display: none;
  }
  .restored {
    gap: 2px;
    padding: 2px 6px;
  }
  .restored .ant-btn {
    padding-inline: 4px;
  }
  footer .line {
    gap: 5px;
  }
  .flag {
    font-size: 11px;
    padding: 1px 6px;
  }
}
@media (max-width: 460px) {
  header .tabs button .anticon {
    display: none;
  }
  header .tabs button {
    padding: 9px 2px;
    font-size: 12px;
  }
}
@media (max-height: 530px) {
  .right {
    overflow: auto;
  }
  .frames,
  .right > :deep(.diff),
  .right > :deep(.report) {
    flex: none;
    min-height: 270px;
  }
}
</style>
