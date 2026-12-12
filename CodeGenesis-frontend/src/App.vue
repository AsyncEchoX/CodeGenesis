<script setup lang="ts">
import zhCN from 'ant-design-vue/es/locale/zh_CN'
import type { ThemeConfig } from 'ant-design-vue/es/config-provider/context'
import BasicLayout from '@/layouts/BasicLayout.vue'

const themeConfig: ThemeConfig = {
  token: {
    colorPrimary: '#d34221',
    colorInfo: '#d34221',
    colorSuccess: '#13805a',
    colorWarning: '#ab6408',
    colorError: '#c7343b',
    colorTextBase: '#1b1f25',
    colorBgLayout: '#f8f8f6',
    colorBgContainer: '#FFFFFF',
    colorBorder: '#e3e4e0',
    colorBorderSecondary: '#f2f3f1',
    borderRadius: 9,
    controlHeight: 38,
    colorTextPlaceholder: '#818791',
    fontFamily:
      "'Inter', 'Segoe UI', -apple-system, BlinkMacSystemFont, 'PingFang SC', 'Hiragino Sans GB', 'Microsoft YaHei', 'Segoe UI', Roboto, sans-serif",
  },
  components: {
    Button: {
      borderRadius: 8,
      controlHeight: 36,
      controlHeightLG: 42,
      controlHeightSM: 28,
    },
    Input: {
      borderRadius: 8,
      controlHeight: 38,
      controlHeightLG: 44,
    },
    Select: {
      borderRadius: 8,
      controlHeight: 38,
    },
    Card: {
      borderRadiusLG: 12,
    },
    Table: {
      borderRadius: 12,
    },
    Modal: {
      borderRadiusLG: 16,
    },
    Menu: {
      borderRadius: 8,
    },
  },
}
</script>

<template>
  <a-config-provider :locale="zhCN" :theme="themeConfig">
    <BasicLayout />
  </a-config-provider>
</template>
