<template>
  <article class="app-card" :class="{ featured }">
    <div class="app-cover">
      <img v-if="app.cover" :src="app.cover" :alt="app.appName || '应用封面'" />
      <div v-else class="cover-placeholder">
        <span class="cover-letter">{{ coverLetter }}</span>
        <span class="cover-glow"></span>
      </div>
      <span v-if="featured" class="featured-badge">精选</span>
      <div class="cover-overlay">
        <a-button type="primary" size="small" @click.stop="emit('view-chat', app.id)">
          查看对话
        </a-button>
        <a-button
          v-if="app.deployKey"
          size="small"
          class="overlay-ghost"
          @click.stop="emit('view-work', app)"
        >
          访问作品
        </a-button>
      </div>
    </div>

    <div class="app-body">
      <h3 class="app-title" :title="app.appName">{{ app.appName || '未命名应用' }}</h3>
      <div class="app-meta">
        <UserInfo :user="app.user" :size="22" />
        <a-tag v-if="app.codeGenType" class="type-tag" :bordered="false">
          {{ formatCodeGenType(app.codeGenType) }}
        </a-tag>
      </div>
      <div class="app-footer">
        <span class="status" :class="{ online: !!app.deployKey }">
          <span class="status-dot"></span>
          {{ app.deployKey ? '已部署' : '开发中' }}
        </span>
        <span class="time">{{ formatDate(app.createTime) }}</span>
      </div>
    </div>
  </article>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import UserInfo from '@/components/UserInfo.vue'
import { formatCodeGenType } from '@/utils/codeGenTypes'
import { formatDate } from '@/utils/time'

interface Props {
  app: API.AppVO
  featured?: boolean
}

interface Emits {
  (e: 'view-chat', appId?: string): void
  (e: 'view-work', app: API.AppVO): void
}

const props = withDefaults(defineProps<Props>(), {
  featured: false,
})

const emit = defineEmits<Emits>()

const coverLetter = computed(() => {
  const name = props.app.appName || 'CodeGenesis'
  return name.charAt(0).toUpperCase()
})
</script>

<style scoped>
.app-card {
  display: flex;
  flex-direction: column;
  background: #fff;
  border: 1px solid var(--cg-border);
  border-radius: var(--cg-radius);
  overflow: hidden;
  transition:
    transform 0.25s ease,
    box-shadow 0.25s ease,
    border-color 0.25s ease;
}

.app-card:hover {
  transform: translateY(-4px);
  border-color: #c7d2fe;
  box-shadow: 0 18px 40px rgba(79, 70, 229, 0.16);
}

.app-cover {
  position: relative;
  height: 168px;
  background: #eef2ff;
  overflow: hidden;
}

.app-cover img {
  width: 100%;
  height: 100%;
  object-fit: cover;
  display: block;
}

.cover-placeholder {
  position: relative;
  width: 100%;
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  background:
    radial-gradient(circle at 20% 20%, rgba(255, 255, 255, 0.35), transparent 45%),
    linear-gradient(135deg, #4f46e5 0%, #7c3aed 55%, #a855f7 100%);
}

.cover-letter {
  font-size: 56px;
  font-weight: 800;
  color: rgba(255, 255, 255, 0.92);
  letter-spacing: -0.05em;
  z-index: 1;
}

.cover-glow {
  position: absolute;
  width: 150px;
  height: 150px;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.18);
  filter: blur(12px);
  top: -30px;
  right: -30px;
}

.featured-badge {
  position: absolute;
  top: 12px;
  left: 12px;
  z-index: 2;
  padding: 2px 10px;
  border-radius: 999px;
  background: rgba(255, 255, 255, 0.92);
  color: #7c3aed;
  font-size: 12px;
  font-weight: 700;
}

.cover-overlay {
  position: absolute;
  inset: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 8px;
  background: rgba(15, 23, 42, 0.48);
  opacity: 0;
  transition: opacity 0.25s ease;
}

.app-card:hover .cover-overlay {
  opacity: 1;
}

.overlay-ghost {
  background: rgba(255, 255, 255, 0.16);
  border-color: rgba(255, 255, 255, 0.45);
  color: #fff;
}

.overlay-ghost:hover {
  background: rgba(255, 255, 255, 0.28);
  border-color: #fff;
  color: #fff;
}

.app-body {
  padding: 14px 16px 16px;
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.app-title {
  margin: 0;
  font-size: 16px;
  font-weight: 700;
  color: var(--cg-text);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.app-meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.type-tag {
  margin: 0;
  background: var(--cg-primary-soft);
  color: var(--cg-primary);
  font-size: 12px;
}

.app-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding-top: 10px;
  border-top: 1px dashed var(--cg-border);
  font-size: 12px;
  color: var(--cg-text-secondary);
}

.status {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.status-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #cbd5e1;
}

.status.online .status-dot {
  background: #10b981;
  box-shadow: 0 0 0 3px rgba(16, 185, 129, 0.15);
}
</style>
