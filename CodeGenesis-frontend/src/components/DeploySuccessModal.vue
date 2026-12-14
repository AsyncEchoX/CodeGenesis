<template>
  <a-modal v-model:open="visible" centered title="部署成功" :footer="null" width="520px">
    <div class="deploy-success">
      <div class="success-icon-badge">
        <CheckCircleFilled class="success-icon" />
      </div>
      <h3 class="deploy-title">网站部署成功</h3>
      <p class="deploy-desc">你的网站已经成功部署，可以通过以下链接访问：</p>
      <div class="deploy-url">
        <a-input :value="deployUrl" readonly size="large" class="deploy-url-input">
          <template #suffix>
            <a-tooltip :title="copied ? '已复制' : '复制链接'">
              <a-button type="text" size="small" aria-label="复制链接" @click="handleCopyUrl">
                <CheckOutlined v-if="copied" style="color: var(--color-success)" />
                <CopyOutlined v-else />
              </a-button>
            </a-tooltip>
          </template>
        </a-input>
      </div>
      <div class="deploy-actions">
        <a-button type="primary" size="large" @click="handleOpenSite">
          <template #icon>
            <ExportOutlined />
          </template>
          访问网站
        </a-button>
        <a-button size="large" @click="handleClose">关闭</a-button>
      </div>
    </div>
  </a-modal>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue'
import { message } from 'ant-design-vue'
import {
  CheckCircleFilled,
  CopyOutlined,
  CheckOutlined,
  ExportOutlined,
} from '@ant-design/icons-vue'

interface Props {
  open: boolean
  deployUrl: string
}

interface Emits {
  (e: 'update:open', value: boolean): void
  (e: 'open-site'): void
}

const props = defineProps<Props>()
const emit = defineEmits<Emits>()

const copied = ref(false)

const visible = computed({
  get: () => props.open,
  set: (value) => emit('update:open', value),
})

const handleCopyUrl = async () => {
  try {
    if (navigator.clipboard && window.isSecureContext) {
      await navigator.clipboard.writeText(props.deployUrl)
    } else {
      const textarea = document.createElement('textarea')
      textarea.value = props.deployUrl
      textarea.style.position = 'fixed'
      textarea.style.opacity = '0'
      document.body.appendChild(textarea)
      textarea.select()
      const ok = document.execCommand('copy')
      document.body.removeChild(textarea)
      if (!ok) throw new Error('execCommand copy failed')
    }
    copied.value = true
    message.success('链接已复制到剪贴板')
    setTimeout(() => {
      copied.value = false
    }, 2000)
  } catch (error) {
    console.error('复制失败：', error)
    message.error('复制失败，请手动复制输入框中的链接')
  }
}

const handleOpenSite = () => {
  emit('open-site')
}

const handleClose = () => {
  visible.value = false
}
</script>

<style scoped>
.deploy-success {
  text-align: center;
  padding: 12px 8px 8px;
}

.success-icon-badge {
  width: 56px;
  height: 56px;
  margin: 0 auto 16px;
  border-radius: var(--radius-full);
  background: var(--color-success-soft);
  border: 1px solid var(--color-success-border);
  display: flex;
  align-items: center;
  justify-content: center;
}

.success-icon {
  color: var(--color-success);
  font-size: 28px;
}

.deploy-title {
  margin: 0 0 8px;
  font-size: 18px;
  font-weight: 600;
  color: var(--color-text-primary);
}

.deploy-desc {
  margin: 0 0 20px;
  font-size: 14px;
  color: var(--color-text-muted);
}

.deploy-url {
  margin-bottom: 24px;
}

.deploy-url-input :deep(.ant-input) {
  font-family: var(--font-mono);
  font-size: 13px;
  color: var(--color-text-secondary);
}

.deploy-actions {
  display: flex;
  gap: 12px;
  justify-content: center;
  flex-wrap: wrap;
}
</style>
