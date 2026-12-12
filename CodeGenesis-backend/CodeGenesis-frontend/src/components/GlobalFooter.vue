<template>
  <footer class="cg-footer">
    <div class="footer-inner">
      <div class="footer-brand">
        <span class="footer-mark">C</span>
        <span class="footer-name">CodeGenesis AI 应用生成平台</span>
      </div>
      <p class="footer-desc">用一句话描述想法，生成、预览并部署你的网页应用。</p>
      <div class="footer-meta">
        <span>© {{ year }} CodeGenesis</span>
        <span class="dot">·</span>
        <span>All rights reserved</span>
      </div>
    </div>
  </footer>
</template>

<script setup lang="ts">
const year = new Date().getFullYear()
</script>

<style scoped>
.cg-footer {
  border-top: 1px solid var(--cg-border);
  background: #fff;
}

.footer-inner {
  max-width: 1200px;
  margin: 0 auto;
  padding: 28px 20px;
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
  text-align: center;
}

.footer-brand {
  display: flex;
  align-items: center;
  gap: 8px;
}

.footer-mark {
  width: 24px;
  height: 24px;
  border-radius: 8px;
  background: var(--cg-gradient);
  color: #fff;
  font-size: 14px;
  font-weight: 800;
  line-height: 24px;
  text-align: center;
}

.footer-name {
  font-size: 14px;
  font-weight: 700;
  color: var(--cg-text);
}

.footer-desc {
  margin: 0;
  font-size: 13px;
  color: var(--cg-text-secondary);
}

.footer-meta {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: #94a3b8;
}

.dot {
  opacity: 0.6;
}
</style>
