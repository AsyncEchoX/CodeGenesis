<template>
  <a-layout class="basic-layout">
    <a href="#main" class="skip-link">跳至主要内容</a>
    <!-- 顶部导航栏 -->
    <GlobalHeader />
    <!-- 主要内容区域 -->
    <a-layout-content
      class="main-content"
      id="main"
      :class="{ 'main-content--workspace': isWorkspacePage }"
    >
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
  flex: none;
  height: calc(100dvh - var(--header-height));
  min-height: 560px;
}

@media (max-width: 940px) {
  .main-content--workspace {
    min-height: 0;
  }
}
.skip-link {
  position: fixed;
  top: -80px;
  left: 16px;
  z-index: 101;
  background: white;
  padding: 10px 18px;
}
.skip-link:focus {
  top: 12px;
}
</style>
