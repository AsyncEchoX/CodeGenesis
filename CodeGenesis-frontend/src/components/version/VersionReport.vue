<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import {
  ApartmentOutlined,
  ArrowRightOutlined,
  CheckCircleFilled,
  CodeOutlined,
  FileSearchOutlined,
  SafetyCertificateOutlined,
  ToolOutlined,
  ExclamationCircleFilled,
  ThunderboltOutlined,
} from '@ant-design/icons-vue'
import {
  versionApi,
  versionMessage,
  type Revision,
  type GenerationReport,
} from '@/api/appVersionController'
import { duration, modes, phases } from '@/utils/generation'

const props = defineProps<{ appId: string; revision: Revision; previousNo?: number }>()
defineEmits<{ diff: [] }>()
const report = ref<GenerationReport | null>()
const failure = ref('')
const retry = ref(0)
const reviews = computed(() => report.value?.steps.filter((s) => s.phase === 'REVIEW') ?? [])
const changes = computed(() => report.value?.changes)
const changed = computed(() =>
  changes.value ? changes.value.added + changes.value.modified + changes.value.deleted : 0,
)
const icons = { TEAM: ApartmentOutlined, SMART: ToolOutlined, FAST: ThunderboltOutlined }
const blank = computed(() => {
  const item = props.revision
  if (item.kind === 'BASELINE') return '这个版本来自已有项目导入，没有运行生成任务。'
  if (item.kind === 'RESTORE')
    return (
      '这个版本从 V' + item.restoredFromNo + ' 恢复，复用了已验证的快照。可在原版本查看生成记录。'
    )
  return '此版本没有可用的运行报告。你仍可预览、对比和恢复版本。'
})

watch(
  [() => props.appId, () => props.revision.id, retry],
  async ([appId, versionId], _, onCleanup) => {
    let active = true
    onCleanup(() => {
      active = false
    })
    failure.value = ''
    report.value = undefined
    if (props.revision.kind !== 'GENERATE') {
      report.value = null
      return
    }
    try {
      const data = await versionApi.report(appId, versionId)
      if (active) report.value = data ?? null
    } catch (e) {
      if (active) failure.value = versionMessage(e)
    }
  },
  { immediate: true },
)
</script>

<template>
  <section class="report" aria-label="运行报告" tabindex="0">
    <a-alert v-if="failure" type="error" show-icon :message="failure">
      <template #action><a-button size="small" @click="retry++">重新加载</a-button></template>
    </a-alert>
    <a-skeleton
      v-else-if="report === undefined"
      class="sheet placeholder"
      active
      :paragraph="{ rows: 5 }"
    />
    <div v-else-if="!report" class="sheet blank">
      <FileSearchOutlined />
      <h3>V{{ revision.versionNo }} · 无生成记录</h3>
      <p>{{ blank }}</p>
    </div>
    <template v-else>
      <div class="sheet overview">
        <div class="intro">
          <div class="mode-icon"><component :is="icons[report.mode]" /></div>
          <div class="heading">
            <h2>
              V{{ revision.versionNo }} <span>/</span> {{ modes[report.mode].name
              }}{{ report.mode === 'TEAM' ? ' 协作' : '' }}
            </h2>
            <p :title="revision.title">{{ revision.title }}</p>
          </div>
          <span class="outcome"
            ><CheckCircleFilled /> {{ report.mode === 'TEAM' ? '审查通过' : '检查通过' }}</span
          >
        </div>
        <dl class="metrics">
          <div>
            <dt>执行耗时</dt>
            <dd>{{ duration(report.durationMs) }}</dd>
          </div>
          <div>
            <dt>自动修复</dt>
            <dd>{{ report.attempt - 1 }}<small> 次</small></dd>
          </div>
          <div>
            <dt>独立审查</dt>
            <dd>{{ reviews.length }}<small> 轮</small></dd>
          </div>
          <div>
            <dt>变更文件</dt>
            <dd>{{ changed }}<small> 个</small></dd>
          </div>
        </dl>
      </div>

      <div class="report-grid">
        <div class="sheet process">
          <div class="section-title">
            <h3>执行过程</h3>
            <span>共 {{ report.steps.length }} 个步骤</span>
          </div>
          <ol>
            <li
              v-for="(step, index) in report.steps"
              :key="index"
              :class="{ rejected: step.status === 'REJECTED' }"
            >
              <i
                ><ExclamationCircleFilled v-if="step.status === 'REJECTED'" /><CheckCircleFilled
                  v-else
              /></i>
              <div class="step-content">
                <div class="step-line">
                  <b>{{ phases[step.phase] }}</b>
                  <span v-if="step.status === 'REJECTED'" class="flag">需修复</span>
                  <span v-else-if="step.phase === 'REPAIR'" class="flag round"
                    >第 {{ step.attempt }} 轮</span
                  >
                  <time>{{ duration(step.durationMs) }}</time>
                </div>
                <p v-if="step.phase !== 'REVIEW'">
                  {{ step.detail }}
                  <span v-if="step.modelCalls"> · {{ step.modelCalls }} 次模型请求</span>
                  <span v-if="step.tokens != null">
                    · {{ step.tokens.toLocaleString() }} tokens</span
                  >
                </p>
              </div>
            </li>
          </ol>
        </div>

        <div class="insights">
          <div v-if="reviews.length" class="sheet reviews">
            <h3><SafetyCertificateOutlined />审查记录</h3>
            <article
              v-for="(step, index) in reviews"
              :key="step.attempt"
              :class="{ rejected: step.status === 'REJECTED' }"
            >
              <div class="review-head">
                <b>{{ index ? '复审' : '初审' }} · 第 {{ step.attempt }} 轮</b>
                <span>{{ step.status === 'REJECTED' ? '退回修复' : '通过' }}</span>
              </div>
              <p>{{ step.detail }}</p>
              <small
                >读取 {{ step.reviewedFiles }} 个文件<span v-if="step.truncatedFiles">
                  · 截取 {{ step.truncatedFiles }} 个片段</span
                ><span v-if="step.omittedFiles"> · 跳过 {{ step.omittedFiles }} 个</span
                ><span v-if="step.tokens != null">
                  · {{ step.tokens.toLocaleString() }} tokens</span
                ></small
              >
            </article>
            <p class="scope">审查基于源码片段，发布前请预览并验证关键交互。</p>
          </div>
          <div v-if="changes" class="sheet changes">
            <div class="section-title">
              <h3><CodeOutlined />源码变更</h3>
              <button v-if="previousNo" type="button" @click="$emit('diff')">
                对比 V{{ previousNo }} <ArrowRightOutlined />
              </button>
            </div>
            <div v-if="changed" class="bar" aria-hidden="true">
              <span class="added" :style="{ flexGrow: changes.added }" />
              <span class="modified" :style="{ flexGrow: changes.modified }" />
              <span class="removed" :style="{ flexGrow: changes.deleted }" />
            </div>
            <div class="counts">
              <span><i class="added" />新增 {{ changes.added }}</span>
              <span><i class="modified" />修改 {{ changes.modified }}</span>
              <span><i class="removed" />删除 {{ changes.deleted }}</span>
            </div>
          </div>
          <div v-if="!reviews.length" class="sheet scope-note">
            <h3><SafetyCertificateOutlined />检查范围</h3>
            <p>
              {{
                report.steps.some((step) => step.phase === 'BUILD')
                  ? '已构建 Vue 项目并检查产物入口。'
                  : '已检查 HTML 入口及其引用的本地脚本和样式。'
              }}本次未启用独立审查，发布前请预览并验证关键交互。
            </p>
          </div>
        </div>
      </div>
    </template>
  </section>
</template>

<style scoped>
.report {
  container: report / inline-size;
  flex: 1;
  min-height: 0;
  overflow: auto;
  padding: 1px 3px 3px 1px;
  font-variant-numeric: tabular-nums;
  color: var(--color-text-primary);
  outline-offset: -2px;
}
.sheet {
  border: 1px solid var(--color-border);
  border-radius: var(--radius-lg);
  background: var(--color-bg-surface);
  padding: 22px 24px;
  box-shadow: var(--shadow-xs);
  min-width: 0;
}
.blank {
  display: grid;
  justify-items: center;
  align-content: center;
  gap: 10px;
  min-height: 100%;
  text-align: center;
}
.blank > .anticon {
  font-size: 28px;
  color: var(--color-text-muted);
}
.blank p {
  max-width: 370px;
}
h2,
h3,
p,
ol,
dl,
dd {
  margin: 0;
}
h2 {
  font-size: 20px;
  letter-spacing: -0.025em;
  font-weight: 650;
  line-height: 1.45;
}
h2 span {
  color: var(--color-border-strong);
  font-weight: 400;
  padding: 0 4px;
}
h3 {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 16px;
  font-weight: 650;
}
h3 .anticon {
  color: var(--color-text-muted);
}
p {
  font-size: 13px;
  color: var(--color-text-secondary);
  overflow-wrap: anywhere;
  line-height: 1.65;
}
.intro,
.section-title,
.step-line,
.review-head,
.counts,
.counts > span {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.intro {
  gap: 14px;
}
.mode-icon {
  color: var(--color-primary);
  background: var(--color-primary-soft);
  font-size: 24px;
  display: grid;
  place-items: center;
  width: 48px;
  height: 48px;
  border-radius: 14px;
}
.heading {
  flex: 1;
  min-width: 0;
}
.heading p {
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
  margin-top: 3px;
}
.outcome {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  color: var(--color-success);
  background: var(--color-success-soft);
  border-radius: 18px;
  padding: 5px 11px;
  font-size: 13px;
  font-weight: 550;
}
.metrics {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  border-top: 1px solid var(--color-border-subtle);
  margin-top: 20px;
  padding-top: 18px;
}
.metrics > div + div {
  border-left: 1px solid var(--color-border);
  padding-left: clamp(18px, 3.4cqi, 52px);
}
dt {
  color: var(--color-text-muted);
  font-size: 13px;
}
dd {
  font-size: 22px;
  font-weight: 620;
  margin-top: 3px;
  letter-spacing: -0.02em;
  line-height: 1.45;
}
dd small {
  font-size: 13px;
  font-weight: 400;
  color: var(--color-text-muted);
}
.report-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.45fr) minmax(300px, 1fr);
  gap: 16px;
  align-items: start;
  margin-top: 16px;
}
.insights {
  display: grid;
  gap: 16px;
  min-width: 0;
}
.section-title,
.review-head {
  justify-content: space-between;
}
.section-title > span,
time,
.reviews small,
.scope {
  font-size: 12px;
  color: var(--color-text-muted);
}
ol {
  padding: 0;
  margin-top: 22px;
  list-style: none;
}
li {
  display: flex;
  align-items: flex-start;
  position: relative;
  gap: 12px;
}
li:not(:last-child) {
  padding-bottom: 17px;
}
li:not(:last-child)::before {
  content: '';
  position: absolute;
  top: 22px;
  bottom: 0;
  left: 8px;
  border-left: 1px solid var(--color-border);
}
li > i {
  display: grid;
  place-items: center;
  width: 17px;
  height: 22px;
  color: var(--color-success);
  font-size: 15px;
}
.step-content {
  flex: 1;
  min-width: 0;
}
.step-line {
  min-height: 22px;
}
.step-line b,
.review-head b {
  font-size: 14px;
  font-weight: 580;
}
.step-content p {
  font-size: 12px;
  color: var(--color-text-muted);
  margin-top: 2px;
}
time {
  margin-left: auto;
}
.flag {
  color: var(--color-warning);
  background: var(--color-warning-soft);
  padding: 1px 6px;
  font-size: 11px;
  border-radius: 5px;
}
.round {
  color: var(--color-primary-hover);
  background: var(--color-primary-soft);
}
article {
  margin-top: 16px;
}
article + article {
  padding-top: 16px;
  border-top: 1px solid var(--color-border);
}
.review-head span {
  color: var(--color-success);
  font-size: 12px;
  font-weight: 600;
}
.rejected > i,
.rejected .review-head span {
  color: var(--color-warning);
}
article p {
  margin: 6px 0;
}
.scope,
.scope-note p {
  margin-top: 14px;
}
.changes button {
  border: none;
  background: none;
  padding: 4px 0;
  color: var(--color-primary);
  cursor: pointer;
  font-size: 13px;
}
.changes button:hover {
  color: var(--color-primary-hover);
  text-decoration: underline;
}
.bar {
  display: flex;
  height: 6px;
  margin-top: 18px;
  overflow: hidden;
  border-radius: 4px;
}
.added {
  background: var(--color-success);
}
.modified {
  background: #687db1;
}
.removed {
  background: var(--color-danger);
}
.counts {
  margin-top: 14px;
  gap: 8px 16px;
  font-size: 13px;
  color: var(--color-text-secondary);
}
.counts i {
  display: inline-block;
  width: 8px;
  height: 8px;
  border-radius: 2px;
}
@container report (max-width: 720px) {
  .report-grid {
    grid-template-columns: minmax(0, 1fr);
  }
  .insights {
    order: -1;
  }
  .sheet {
    padding: 18px;
  }
  .report-grid,
  .insights {
    gap: 12px;
  }
  .report-grid {
    margin-top: 12px;
  }
}
@container report (max-width: 520px) {
  .intro {
    gap: 8px;
  }
  .mode-icon {
    display: none;
  }
  h2 {
    font-size: 16px;
  }
  h3 {
    font-size: 15px;
  }
  .outcome {
    font-size: 11px;
    padding: 4px 7px;
  }
  .sheet {
    padding: 14px;
    border-radius: 12px;
  }
  .metrics {
    grid-template-columns: 1fr 1fr;
    row-gap: 14px;
    padding-top: 14px;
    margin-top: 14px;
  }
  .metrics > div:nth-child(odd) {
    border-left: 0;
    padding-left: 0;
  }
  dt {
    font-size: 12px;
  }
  dd {
    font-size: 18px;
  }
  li {
    gap: 8px;
  }
  .step-line {
    gap: 4px;
  }
  .step-line b {
    font-size: 13px;
  }
  .counts {
    gap: 8px 11px;
  }
}
</style>
