<template>
  <a-layout class="basic-layout">
    <!-- 顶部导航栏 -->
    <GlobalHeader />
    <!-- 主要内容区域 -->
    <a-layout-content class="main-content" :class="{ 'main-content--workspace': isWorkspacePage }">
      <router-view />
    </a-layout-content>
    <!-- 底部版权信息（对话工作台页面隐藏，保持全屏沉浸体验） -->
    <GlobalFooter v-if="!isWorkspacePage" />
  </a-layout>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'
import GlobalHeader from '@/components/GlobalHeader.vue'
import GlobalFooter from '@/components/GlobalFooter.vue'

const route = useRoute()
const isWorkspacePage = computed(() => route.path.startsWith('/app/chat'))
</script>

<style scoped>
.basic-layout {
  min-height: 100vh;
  display: flex;
  flex-direction: column;
  background: var(--color-bg-canvas);
}

.main-content {
  flex: 1;
  width: 100%;
  padding: 0;
  margin: 0;
  background: none;
}

.main-content--workspace {
  height: calc(100vh - 60px);
  overflow: hidden;
}

@media (max-width: 1024px) {
  .main-content--workspace {
    height: auto;
    min-height: calc(100vh - 60px);
    overflow: visible;
  }
}
</style>
