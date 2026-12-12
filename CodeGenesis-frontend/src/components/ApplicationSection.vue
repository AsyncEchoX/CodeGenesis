<script setup lang="ts">
import { FolderOpenOutlined, CompassOutlined, ReloadOutlined } from '@ant-design/icons-vue'
import AppCard from './AppCard.vue'

defineProps<{
  title: string
  guest?: boolean
  featured?: boolean
  apps: API.AppVO[]
  busy: boolean
  failed: boolean
  page: { current: number; pageSize: number; total: number }
}>()
const emit = defineEmits<{
  reload: []
  page: [value: number]
  'view-chat': [id: string | number | undefined]
  'view-work': [app: API.AppVO]
}>()
</script>
<template>
  <section class="collection" :aria-busy="busy">
    <div class="section-header">
      <h2>{{ title }}</h2>
      <span v-if="!guest && !failed && !busy" class="saas-count-pill">{{ page.total }}</span>
      <a-button
        v-if="!guest"
        type="text"
        size="small"
        class="refresh"
        :loading="busy"
        @click="emit('reload')"
        ><template #icon><ReloadOutlined /></template>刷新</a-button
      >
    </div>
    <div v-if="guest" class="empty">
      <FolderOpenOutlined /><span>登录后查看、编辑和部署你的应用</span>
      <RouterLink to="/user/login">立即登录</RouterLink>
    </div>
    <div v-else-if="busy" class="app-grid" role="status" aria-label="加载中">
      <a-skeleton v-for="n in 3" :key="n" active :paragraph="{ rows: 3 }" />
    </div>
    <div v-else-if="failed" class="empty" role="alert">
      <span>{{ title }}加载失败，请稍后重试</span>
      <a-button size="small" @click="emit('reload')">重新加载</a-button>
    </div>
    <div v-else-if="!apps.length" class="empty">
      <CompassOutlined v-if="featured" /><FolderOpenOutlined v-else />
      {{ featured ? '暂无精选案例' : '还没有应用，输入需求或从模板开始创建吧' }}
    </div>
    <template v-else>
      <div class="app-grid">
        <AppCard
          v-for="app in apps"
          :key="app.id"
          :app="app"
          :featured="featured"
          @view-chat="emit('view-chat', $event)"
          @view-work="emit('view-work', $event)"
        />
      </div>
      <a-pagination
        v-if="page.total > page.pageSize"
        :current="page.current"
        :page-size="page.pageSize"
        :total="page.total"
        :show-size-changer="false"
        :show-less-items="true"
        responsive
        @change="emit('page', $event)"
      />
    </template>
  </section>
</template>
<style scoped>
.collection {
  margin-top: 44px;
  scroll-margin-top: 92px;
}
.refresh {
  margin-left: auto;
  color: var(--color-text-muted);
}
.empty {
  background: var(--color-bg-canvas);
  padding: 32px 20px;
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 12px;
  color: var(--color-text-muted);
  border-radius: var(--radius-lg);
  flex-wrap: wrap;
  text-align: center;
}
.empty .anticon {
  font-size: 22px;
}
.app-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 22px;
}
.ant-pagination {
  display: flex;
  justify-content: center;
  margin-top: 24px;
}
@media (max-width: 920px) {
  .app-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 16px;
  }
}
@media (max-width: 600px) {
  .app-grid {
    grid-template-columns: minmax(0, 1fr);
  }
  .collection {
    margin-top: 32px;
  }
  .empty {
    padding: 24px 16px;
    gap: 8px;
  }
  .empty .anticon {
    display: none;
  }
}
</style>
