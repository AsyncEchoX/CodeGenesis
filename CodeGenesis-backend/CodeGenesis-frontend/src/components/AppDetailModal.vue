<template>
  <a-modal v-model:open="visible" title="应用详情" :footer="null" width="520px" centered>
    <div class="app-detail">
      <div class="detail-hero">
        <div class="detail-avatar">{{ initial }}</div>
        <div class="detail-heading">
          <h3>{{ app?.appName || '未命名应用' }}</h3>
          <span class="detail-sub">{{ formatCodeGenType(app?.codeGenType) }}</span>
        </div>
        <a-tag class="detail-tag" :bordered="false" :color="app?.deployKey ? 'green' : 'default'">
          {{ app?.deployKey ? '已部署' : '未部署' }}
        </a-tag>
      </div>

      <a-descriptions :column="1" size="small" class="detail-desc" bordered>
        <a-descriptions-item label="应用 ID">{{ app?.id ?? '-' }}</a-descriptions-item>
        <a-descriptions-item label="创建者">
          <UserInfo :user="app?.user" :size="22" />
        </a-descriptions-item>
        <a-descriptions-item label="创建时间">{{ formatTime(app?.createTime) || '-' }}</a-descriptions-item>
        <a-descriptions-item label="部署时间">
          {{ app?.deployedTime ? formatTime(app.deployedTime) : '未部署' }}
        </a-descriptions-item>
        <a-descriptions-item label="部署密钥">{{ app?.deployKey || '-' }}</a-descriptions-item>
      </a-descriptions>

      <div v-if="showActions" class="detail-actions">
        <a-button type="primary" @click="emit('edit')">
          <EditOutlined />
          编辑应用
        </a-button>
        <a-popconfirm
          title="确定要删除这个应用吗？删除后不可恢复。"
          ok-text="确定删除"
          cancel-text="取消"
          @confirm="emit('delete')"
        >
          <a-button danger>
            <DeleteOutlined />
            删除应用
          </a-button>
        </a-popconfirm>
      </div>
    </div>
  </a-modal>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { DeleteOutlined, EditOutlined } from '@ant-design/icons-vue'
import UserInfo from '@/components/UserInfo.vue'
import { formatCodeGenType } from '@/utils/codeGenTypes'
import { formatTime } from '@/utils/time'

interface Props {
  open: boolean
  app?: API.AppVO
  showActions?: boolean
}

interface Emits {
  (e: 'update:open', value: boolean): void
  (e: 'edit'): void
  (e: 'delete'): void
}

const props = withDefaults(defineProps<Props>(), {
  showActions: false,
})

const emit = defineEmits<Emits>()

const visible = computed({
  get: () => props.open,
  set: (value: boolean) => emit('update:open', value),
})

const initial = computed(() => {
  return (props.app?.appName || 'C').charAt(0).toUpperCase()
})
</script>

<style scoped>
.app-detail {
  display: flex;
  flex-direction: column;
  gap: 18px;
}

.detail-hero {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 14px;
  border-radius: 14px;
  background: var(--cg-primary-soft);
}

.detail-avatar {
  width: 44px;
  height: 44px;
  border-radius: 12px;
  background: var(--cg-gradient);
  color: #fff;
  font-size: 20px;
  font-weight: 800;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.detail-heading {
  flex: 1;
  min-width: 0;
}

.detail-heading h3 {
  margin: 0 0 2px;
  font-size: 16px;
  font-weight: 700;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.detail-sub {
  font-size: 12px;
  color: var(--cg-text-secondary);
}

.detail-tag {
  margin: 0;
}

.detail-desc :deep(.ant-descriptions-item-label) {
  width: 96px;
  color: var(--cg-text-secondary);
}

.detail-actions {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
  padding-top: 16px;
  border-top: 1px solid var(--cg-border);
}
</style>
