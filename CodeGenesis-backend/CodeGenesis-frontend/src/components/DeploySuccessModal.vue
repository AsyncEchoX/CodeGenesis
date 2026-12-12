<template>
  <a-modal v-model:open="visible" :footer="null" width="560px" centered>
    <div class="deploy-success">
      <div class="success-icon">
        <CheckCircleFilled />
      </div>
      <h3>部署成功</h3>
      <p>应用已上线，可通过下面的链接访问：</p>

      <div class="deploy-url">
        <a-input :value="deployUrl" readonly>
          <template #suffix>
            <a-button type="text" size="small" @click="copyUrl">
              <CopyOutlined />
            </a-button>
          </template>
        </a-input>
      </div>

      <div class="deploy-actions">
        <a-button type="primary" @click="emit('open-site')">访问网站</a-button>
        <a-button @click="visible = false">关闭</a-button>
      </div>
    </div>
  </a-modal>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { message } from 'ant-design-vue'
import { CheckCircleFilled, CopyOutlined } from '@ant-design/icons-vue'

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

const visible = computed({
  get: () => props.open,
  set: (value: boolean) => emit('update:open', value),
})

const copyUrl = async () => {
  try {
    await navigator.clipboard.writeText(props.deployUrl)
    message.success('链接已复制')
  } catch {
    message.error('复制失败，请手动复制')
  }
}
</script>

<style scoped>
.deploy-success {
  padding: 12px 8px 8px;
  text-align: center;
}

.success-icon {
  font-size: 52px;
  color: #10b981;
  line-height: 1;
}

.deploy-success h3 {
  margin: 14px 0 6px;
  font-size: 20px;
  font-weight: 700;
}

.deploy-success p {
  margin: 0 0 20px;
  color: var(--cg-text-secondary);
  font-size: 14px;
}

.deploy-url {
  margin-bottom: 24px;
}

.deploy-actions {
  display: flex;
  justify-content: center;
  gap: 12px;
}
</style>
