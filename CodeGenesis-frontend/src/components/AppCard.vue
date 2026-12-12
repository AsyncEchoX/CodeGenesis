<template>
  <div class="app-card" :class="{ 'app-card--featured': featured }">
    <div class="app-preview" @click="handleViewChat">
      <img
        v-if="app.cover"
        :src="app.cover"
        :alt="app.appName"
        class="app-cover-img"
        loading="lazy"
      />
      <div v-else class="app-placeholder">
        <div class="placeholder-badge">
          <CodeOutlined />
        </div>
        <span class="placeholder-label">应用预览</span>
      </div>

      <!-- 状态角标 -->
      <div class="app-badges">
        <span v-if="featured || app.priority === 99" class="status-pill status-pill--featured">
          精选
        </span>
        <span v-if="app.deployKey" class="status-pill status-pill--deployed">已部署</span>
      </div>

      <!-- 桌面端悬停操作遮罩 -->
      <div class="app-overlay" @click.stop>
        <a-space :size="10">
          <a-button type="primary" @click="handleViewChat">查看对话</a-button>
          <a-button v-if="app.deployKey" class="overlay-secondary-btn" @click="handleViewWork">
            查看作品
          </a-button>
        </a-space>
      </div>
    </div>

    <div class="app-info" @click="handleViewChat">
      <div class="app-info-left">
        <a-avatar :src="app.user?.userAvatar" :size="36" class="creator-avatar">
          {{ app.user?.userName?.charAt(0) || 'U' }}
        </a-avatar>
      </div>
      <div class="app-info-right">
        <h3 class="app-title" :title="app.appName || '未命名应用'">
          {{ app.appName || '未命名应用' }}
        </h3>
        <div class="app-meta">
          <span class="app-author">
            {{ app.user?.userName || (featured ? '官方' : '未知用户') }}
          </span>
          <span v-if="app.codeGenType" class="app-type-tag">
            {{ formatCodeGenType(app.codeGenType) }}
          </span>
        </div>
      </div>
    </div>

    <!-- 移动端快捷操作栏 -->
    <div class="app-mobile-actions">
      <a-button type="primary" size="small" block @click="handleViewChat">查看对话</a-button>
      <a-button v-if="app.deployKey" size="small" block @click="handleViewWork">查看作品</a-button>
    </div>
  </div>
</template>

<script setup lang="ts">
import { CodeOutlined } from '@ant-design/icons-vue'
import { formatCodeGenType } from '@/utils/codeGenTypes'

interface Props {
  app: API.AppVO
  featured?: boolean
}

interface Emits {
  (e: 'view-chat', appId: string | number | undefined): void
  (e: 'view-work', app: API.AppVO): void
}

const props = withDefaults(defineProps<Props>(), {
  featured: false,
})

const emit = defineEmits<Emits>()

const handleViewChat = () => {
  emit('view-chat', props.app.id)
}

const handleViewWork = () => {
  emit('view-work', props.app)
}
</script>

<style scoped>
.app-card {
  background: var(--color-bg-surface);
  border-radius: var(--radius-lg);
  overflow: hidden;
  border: 1px solid var(--color-border);
  box-shadow: var(--shadow-xs);
  transition: var(--transition-base);
  display: flex;
  flex-direction: column;
}

.app-card:hover {
  transform: translateY(-2px);
  border-color: var(--color-border-strong);
  box-shadow: var(--shadow-md);
}

.app-preview {
  aspect-ratio: 2 / 1;
  background: var(--color-bg-canvas);
  border-bottom: 1px solid var(--color-border-subtle);
  display: flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
  position: relative;
  cursor: pointer;
}

.app-cover-img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  transition: transform 0.25s cubic-bezier(0.4, 0, 0.2, 1);
}

.app-card:hover .app-cover-img {
  transform: scale(1.02);
}

.app-placeholder {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
}

.placeholder-badge {
  width: 44px;
  height: 44px;
  border-radius: var(--radius-lg);
  background: var(--color-bg-subtle);
  border: 1px solid var(--color-border);
  color: var(--color-text-muted);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 20px;
}

.placeholder-label {
  font-size: 12px;
  color: var(--color-text-placeholder);
  font-weight: 500;
}

.app-badges {
  position: absolute;
  top: 10px;
  right: 10px;
  display: flex;
  align-items: center;
  gap: 6px;
  z-index: 2;
}

.status-pill {
  display: inline-flex;
  align-items: center;
  padding: 2px 8px;
  border-radius: var(--radius-full);
  font-size: 12px;
  font-weight: 600;
  line-height: 1.5;
  box-shadow: var(--shadow-xs);
}

.status-pill--featured {
  background: var(--color-warning-soft);
  color: var(--color-warning);
  border: 1px solid var(--color-warning-border);
}

.status-pill--deployed {
  background: var(--color-success-soft);
  color: var(--color-success);
  border: 1px solid var(--color-success-border);
}

.app-overlay {
  position: absolute;
  inset: 0;
  background: rgba(15, 23, 42, 0.56);
  display: flex;
  align-items: center;
  justify-content: center;
  opacity: 0;
  transition: opacity 0.2s ease;
  z-index: 3;
  pointer-events: none;
}

.app-overlay:focus-within,
.app-card:hover .app-overlay {
  opacity: 1;
}

.app-overlay .ant-btn {
  pointer-events: auto;
}
.overlay-secondary-btn {
  background: var(--color-bg-surface);
  border-color: var(--color-bg-surface);
  color: var(--color-text-primary);
}

.overlay-secondary-btn:hover {
  background: var(--color-bg-canvas);
  border-color: var(--color-bg-canvas);
  color: var(--color-primary);
}

.app-info {
  padding: 14px 16px;
  display: flex;
  align-items: center;
  gap: 12px;
  cursor: pointer;
}

.app-info-left {
  flex-shrink: 0;
}

.creator-avatar {
  background: var(--color-primary-soft);
  color: var(--color-primary);
  font-weight: 600;
  font-size: 14px;
}

.app-info-right {
  flex: 1;
  min-width: 0;
}

.app-title {
  font-size: 15px;
  font-weight: 600;
  margin: 0 0 4px;
  color: var(--color-text-primary);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
  line-height: 1.4;
}

.app-meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.app-author {
  font-size: 13px;
  color: var(--color-text-muted);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.app-type-tag {
  flex-shrink: 0;
  font-size: 12px;
  color: var(--color-text-secondary);
  background: var(--color-bg-subtle);
  padding: 1px 7px;
  border-radius: var(--radius-sm);
  font-weight: 500;
}

.app-mobile-actions {
  display: none;
}

@media (max-width: 768px), (hover: none) {
  .app-overlay {
    display: none;
  }

  .app-mobile-actions {
    display: flex;
    gap: 8px;
    padding: 0 16px 14px;
  }
}
</style>
