<script setup lang="ts">
import { ref, watch } from 'vue'
import {
  ApartmentOutlined,
  CheckOutlined,
  DownOutlined,
  ThunderboltOutlined,
  ToolOutlined,
} from '@ant-design/icons-vue'
import type { GenerationMode } from '@/api/appVersionController'
import { modes } from '@/utils/generation'

const mode = defineModel<GenerationMode>({ required: true })
const props = defineProps<{ disabled?: boolean }>()
const icons = { FAST: ThunderboltOutlined, SMART: ToolOutlined, TEAM: ApartmentOutlined }
const open = ref(false)
const trigger = ref<HTMLButtonElement>()
const options = ref<HTMLElement>()
watch(
  () => props.disabled,
  (disabled) => {
    if (disabled) open.value = false
  },
)

function close() {
  open.value = false
  trigger.value?.focus()
}
function choose(value: GenerationMode) {
  if (!props.disabled) mode.value = value
  close()
}
function move(direction: number) {
  const buttons = Array.from(options.value?.querySelectorAll('button') ?? [])
  const index = buttons.findIndex((el) => el === document.activeElement)
  buttons[(index + direction + buttons.length) % buttons.length]?.focus()
}
function focusSelected(shown: boolean) {
  if (shown)
    options.value
      ?.querySelector<HTMLButtonElement>('[aria-checked="true"]')
      ?.focus({ preventScroll: true })
}
</script>

<template>
  <a-popover
    v-model:open="open"
    trigger="click"
    placement="topLeft"
    :arrow="false"
    @open-change="(v: boolean) => v && $nextTick(() => focusSelected(v))"
  >
    <template #content>
      <div
        class="mode-options"
        role="radiogroup"
        aria-label="生成模式"
        ref="options"
        @keydown.esc.prevent="close"
        @keydown.down.prevent="move(1)"
        @keydown.up.prevent="move(-1)"
        @keydown.tab="open = false"
      >
        <div class="mode-title">生成模式</div>
        <button
          v-for="(item, key) in modes"
          :key="key"
          type="button"
          :data-mode="key"
          role="radio"
          :aria-checked="key === mode"
          :disabled="disabled"
          @click="choose(key)"
        >
          <component :is="icons[key]" class="option-icon" />
          <span
            ><b>{{ item.name }}</b
            ><small>{{ item.description }}</small></span
          >
          <CheckOutlined v-if="key === mode" class="check" />
        </button>
        <p>智能修复和双 Agent 最多自动修复 2 次，可能增加模型用量与等待时间。</p>
      </div>
    </template>
    <button
      ref="trigger"
      type="button"
      class="mode-trigger"
      :class="{ active: mode !== 'FAST' }"
      :aria-label="'生成模式，' + modes[mode].name"
      :aria-expanded="open"
      :disabled="disabled"
      @keydown.esc="close"
    >
      <component :is="icons[mode]" />{{ modes[mode].name }}<DownOutlined class="chevron" />
    </button>
  </a-popover>
</template>

<style scoped>
.mode-trigger,
.mode-options button {
  display: flex;
  align-items: center;
  gap: 8px;
  background: transparent;
  color: var(--color-text-secondary);
  border: 0;
  border-radius: 8px;
  cursor: pointer;
  transition:
    background 0.16s,
    color 0.16s;
}
.mode-trigger {
  flex: none;
  height: 34px;
  padding: 0 10px;
  background: var(--color-bg-subtle);
  font: 550 13px var(--font-sans);
  white-space: nowrap;
}
.mode-trigger .chevron {
  font-size: 10px;
  transition: transform 0.16s;
}
.mode-trigger[aria-expanded='true'] .chevron {
  transform: rotate(180deg);
}
.mode-trigger.active,
.mode-trigger[aria-expanded='true'],
.mode-trigger:hover:not(:disabled),
.mode-options button[aria-checked='true'] {
  color: var(--color-primary-hover);
  background: var(--color-primary-soft);
}
.mode-trigger:disabled {
  cursor: not-allowed;
  opacity: 0.6;
}
.mode-trigger:focus-visible,
.mode-options button:focus-visible {
  outline: 2px solid var(--color-primary);
  outline-offset: 2px;
}
.mode-options {
  width: min(306px, calc(100vw - 56px));
  max-height: calc(100dvh - 56px);
  overflow: auto;
  text-align: left;
}
.mode-title {
  font-size: 12px;
  font-weight: 600;
  color: var(--color-text-muted);
  margin: 0 8px 7px;
}
.mode-options button {
  width: 100%;
  text-align: left;
  padding: 10px;
  color: var(--color-text-primary);
  margin-top: 4px;
  align-items: flex-start;
  gap: 10px;
}
.mode-options button:hover {
  background: var(--color-bg-subtle);
}
.mode-options .option-icon {
  font-size: 16px;
  margin-top: 3px;
}
.mode-options b {
  font-size: 14px;
  font-weight: 600;
}
.mode-options .check {
  margin: 4px 0 0 auto;
}
.mode-options small,
.mode-options p {
  display: block;
  font-size: 12px;
  color: var(--color-text-muted);
  line-height: 1.55;
  margin: 3px 0 0;
}
.mode-options p {
  margin: 9px 6px 0;
  border-top: 1px solid var(--color-border);
  padding-top: 9px;
}
@media (max-width: 420px) {
  .mode-trigger {
    padding: 0 8px;
    gap: 6px;
  }
}
</style>
