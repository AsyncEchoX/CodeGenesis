<script setup lang="ts">
import BasicLayout from '@/layouts/BasicLayout.vue'
import zhCN from 'ant-design-vue/es/locale/zh_CN'

const theme = {
  token: {
    colorPrimary: '#4f46e5',
    colorInfo: '#4f46e5',
    colorLink: '#4f46e5',
    borderRadius: 10,
    fontFamily:
      "-apple-system, BlinkMacSystemFont, 'Segoe UI', 'PingFang SC', 'Microsoft YaHei', Roboto, 'Helvetica Neue', Arial, sans-serif",
  },
}
</script>

<template>
  <a-config-provider :locale="zhCN" :theme="theme">
    <BasicLayout />
  </a-config-provider>
</template>

<style>
:root {
  --cg-primary: #4f46e5;
  --cg-primary-soft: #eef2ff;
  --cg-accent: #7c3aed;
  --cg-text: #0f172a;
  --cg-text-secondary: #64748b;
  --cg-border: #e6e9f2;
  --cg-bg: #f5f7fb;
  --cg-gradient: linear-gradient(135deg, #4f46e5 0%, #7c3aed 55%, #a855f7 100%);
  --cg-radius: 16px;
  --cg-shadow: 0 12px 32px rgba(15, 23, 42, 0.08);
}

* {
  box-sizing: border-box;
}

html,
body {
  margin: 0;
  padding: 0;
  min-height: 100%;
  background: var(--cg-bg);
  color: var(--cg-text);
  -webkit-font-smoothing: antialiased;
  -moz-osx-font-smoothing: grayscale;
  overflow-x: hidden;
}

#app {
  min-height: 100vh;
}

a {
  color: inherit;
  text-decoration: none;
}

.cg-page {
  width: 100%;
  max-width: 1200px;
  margin: 0 auto;
  padding: 32px 20px 56px;
}

.cg-page-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 20px;
}

.cg-page-title {
  margin: 0;
  font-size: 22px;
  font-weight: 700;
  letter-spacing: -0.02em;
}

.cg-page-subtitle {
  margin: 6px 0 0;
  color: var(--cg-text-secondary);
  font-size: 13px;
}

.cg-card {
  background: #fff;
  border: 1px solid var(--cg-border);
  border-radius: var(--cg-radius);
  box-shadow: var(--cg-shadow);
}

.cg-table-card {
  background: #fff;
  border: 1px solid var(--cg-border);
  border-radius: var(--cg-radius);
  padding: 20px;
  box-shadow: var(--cg-shadow);
}

.cg-filter-form {
  margin-bottom: 8px;
}

.cg-text-muted {
  color: var(--cg-text-secondary);
}

@media (max-width: 768px) {
  .cg-page {
    padding: 20px 14px 40px;
  }

  .cg-page-title {
    font-size: 19px;
  }

  .cg-table-card {
    padding: 14px;
  }
}
</style>
