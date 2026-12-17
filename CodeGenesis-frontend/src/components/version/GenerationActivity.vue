<script setup lang="ts">
import { computed } from 'vue'
import { CheckCircleFilled, ExclamationCircleFilled, LoadingOutlined } from '@ant-design/icons-vue'
import type { GenerationReport } from '@/api/appVersionController'
import { modes, phases } from '@/utils/generation'

const props = defineProps<{ report: GenerationReport; failure?: string }>()
const current = computed(() => props.report.steps[props.report.steps.length - 1])
const problem = computed(() =>
  [...props.report.steps].reverse().find((s) => s.status === 'REJECTED'),
)
const stopped = computed(() => !!props.failure || current.value?.status === 'FAILED')
</script>

<template>
  <div class="activity" :class="{ stopped }">
    <div class="activity-head">
      <span>{{ modes[report.mode].name }}</span>
      <span v-if="report.maxAttempts > 1"
        >第 {{ report.attempt }} 轮 · 最多 {{ report.maxAttempts }} 轮</span
      >
    </div>
    <strong role="status">
      <ExclamationCircleFilled v-if="stopped" />
      <LoadingOutlined v-else />
      {{ stopped ? '本轮已停止' : current && phases[current.phase] }}
    </strong>
    <p v-if="stopped" class="problem">{{ failure || current?.detail }}</p>
    <p v-if="problem && problem.detail !== failure" class="feedback">
      <b>{{ problem.phase === 'REVIEW' ? '审查反馈' : '检查反馈' }}</b> {{ problem.detail }}
    </p>
    <ol>
      <li
        v-for="(step, index) in report.steps"
        :key="index"
        v-show="step.attempt === report.attempt && step.status === 'PASSED'"
      >
        <CheckCircleFilled /> {{ phases[step.phase] }}
      </li>
    </ol>
  </div>
</template>

<style scoped>
.activity {
  display: grid;
  gap: 8px;
  color: var(--color-text-primary);
  font-size: 13px;
}
.activity-head {
  display: flex;
  align-items: center;
  gap: 6px 12px;
  justify-content: space-between;
  flex-wrap: wrap;
  font-size: 12px;
  color: var(--color-text-muted);
}
.activity-head span:first-child {
  color: var(--color-primary-hover);
  font-weight: 600;
}
strong {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 14px;
}
strong .anticon {
  color: var(--color-primary);
}
.stopped strong,
.stopped strong .anticon {
  color: var(--color-danger);
}
p,
ol {
  margin: 0;
}
.feedback {
  background: var(--color-warning-soft);
  padding: 8px 10px;
  border-radius: 8px;
  max-height: 120px;
  overflow: auto;
}
.feedback b {
  color: var(--color-warning);
  margin-right: 4px;
}
ol {
  display: flex;
  flex-wrap: wrap;
  gap: 4px 12px;
  list-style: none;
  padding: 0;
  font-size: 12px;
  color: var(--color-text-secondary);
}
ol .anticon {
  color: var(--color-success);
}
</style>
