<template>
  <footer>
    <span>© {{ new Date().getFullYear() }} CodeGenesis</span>
    <a href="#top" @click.prevent="backToTop">返回顶部 <ArrowUpOutlined /></a>
  </footer>
</template>
<script lang="ts" setup>
import { ArrowUpOutlined } from '@ant-design/icons-vue'
const backToTop = () => window.scrollTo({ top: 0, behavior: 'auto' })
</script>
<style scoped>
footer {
  display: flex;
  justify-content: space-between;
  padding: 24px 0;
  width: min(var(--page-width), calc(100% - 40px));
  border-top: 1px solid var(--color-border);
  color: var(--color-text-muted);
  margin: auto auto 0;
  font-size: 13px;
}
a {
  color: inherit;
}
a:hover {
  color: var(--color-primary);
}
</style>
