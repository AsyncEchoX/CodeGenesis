<template>
  <div class="auth-page">
    <div class="auth-card">
      <aside class="auth-art" aria-hidden="true">
        <img src="/logo.svg" width="46" height="46" alt="" />
        <h2>从一个想法，<br />到一个可用的应用。</h2>
        <div class="examples">
          <TemplatePreview kind="portfolio" />
          <TemplatePreview kind="blog" />
        </div>
      </aside>
      <section class="auth-form">
        <h1>{{ register ? '创建账号' : '欢迎回来' }}</h1>
        <p>
          {{
            register
              ? '注册 CodeGenesis，创建你的第一个应用。'
              : '登录 CodeGenesis，继续编辑你的应用。'
          }}
        </p>
        <slot />
      </section>
    </div>
  </div>
</template>
<script setup lang="ts">
import TemplatePreview from './TemplatePreview.vue'
defineProps<{ register?: boolean }>()
</script>
<style scoped>
.auth-page {
  min-height: calc(100dvh - var(--header-height) - 70px);
  display: grid;
  place-items: center;
  padding: 42px 22px;
}
.auth-card {
  width: min(946px, 100%);
  display: grid;
  grid-template-columns: 45% 1fr;
  background: white;
  border: 1px solid var(--color-border);
  border-radius: 22px;
  overflow: hidden;
  box-shadow: var(--shadow-sm);
}
.auth-art {
  background: #ffebdc;
  padding: 48px;
  overflow: hidden;
  position: relative;
  min-height: 516px;
}
.auth-art h2 {
  font-size: clamp(27px, 2.4vw, 36px);
  font-weight: 700;
  letter-spacing: -0.04em;
  margin: 22px 0;
  line-height: 1.42;
  color: #3c2c26;
}
.examples svg {
  width: 80%;
  box-shadow: 0 8px 18px #42230814;
  border: 5px solid white;
  border-radius: 15px;
  position: absolute;
  right: -3%;
  bottom: 90px;
  transform: rotate(10deg);
}
.examples svg + svg {
  left: -4%;
  bottom: 10px;
  transform: rotate(-9deg);
}
.auth-form {
  padding: clamp(32px, 4vw, 64px);
  align-self: center;
  min-width: 0;
}
h1 {
  font-size: 28px;
  font-weight: 650;
  color: var(--color-text-primary);
  margin: 0 0 8px;
}
p {
  color: var(--color-text-muted);
  margin-bottom: 32px;
  line-height: 1.65;
}
.auth-form :deep(.ant-input-prefix) {
  margin-inline-end: 10px;
  color: var(--color-text-muted);
}
.auth-form :deep(.ant-form-item-label > label::before) {
  display: none;
}
.auth-form :deep(.ant-input-affix-wrapper) {
  height: 46px;
  font-size: 15px;
}
.auth-form :deep(.tips) {
  display: flex;
  justify-content: center;
  gap: 6px;
  color: var(--color-text-muted);
}
.auth-form :deep(.submit-item) {
  margin: 28px 0 18px;
}
.auth-form :deep(.ant-btn) {
  height: 46px;
  font-weight: 600;
}
@media (max-width: 800px) {
  .auth-page {
    padding: 32px 16px;
  }
  .auth-card {
    display: block;
    max-width: 460px;
  }
  .auth-form {
    padding: 32px clamp(20px, 6vw, 36px);
  }
  .auth-art {
    display: none;
  }
  h1 {
    font-size: 24px;
  }
}
</style>
