<script setup lang="ts">
import GenerationModePicker from '@/components/version/GenerationModePicker.vue'
import type { GenerationMode } from '@/api/appVersionController'
import { isMode, selectedMode } from '@/utils/generation'
import TemplatePreview from '@/components/TemplatePreview.vue'
import ApplicationSection from '@/components/ApplicationSection.vue'
import { ref, reactive, onMounted, computed, nextTick } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { message } from 'ant-design-vue'
import {
  ArrowRightOutlined,
  ArrowUpOutlined,
  ReadOutlined,
  BankOutlined,
  ShoppingOutlined,
  PictureOutlined,
  ClearOutlined,
} from '@ant-design/icons-vue'
import { useLoginUserStore } from '@/stores/loginUser'
import { addApp, listMyAppVoByPage, listGoodAppVoByPage } from '@/api/appController'
import { getDeployUrl } from '@/config/env'

const route = useRoute()
const router = useRouter()
const loginUserStore = useLoginUserStore()
const DRAFT_PROMPT_KEY = 'codegenesis_draft_prompt'

const isLoggedIn = computed(() => Boolean(loginUserStore.loginUser?.id))

// 用户提示词
const userPrompt = ref('')
const mode = ref<GenerationMode>('FAST')
const creating = ref(false)

// 我的应用数据
const myApps = ref<API.AppVO[]>([])
const loadingMyApps = ref(false)
const myAppsPage = reactive({
  current: 1,
  pageSize: 6,
  total: 0,
})

// 精选应用数据
const featuredApps = ref<API.AppVO[]>([])
const loadingFeaturedApps = ref(false)
const featuredAppsPage = reactive({
  current: 1,
  pageSize: 6,
  total: 0,
})

// 快捷提示词模板
const quickPrompts = [
  {
    kind: 'blog' as const,
    label: '个人博客网站',
    icon: ReadOutlined,
    prompt:
      '创建一个现代化的个人博客网站，包含文章列表、详情页、分类标签、搜索功能、评论系统和个人简介页面。采用简洁的设计风格，支持响应式布局，文章支持Markdown格式，首页展示最新文章和热门推荐。',
  },
  {
    kind: 'company' as const,
    label: '企业官网',
    icon: BankOutlined,
    prompt:
      '设计一个专业的企业官网，包含公司介绍、产品服务展示、新闻资讯、联系我们等页面。采用商务风格的设计，包含轮播图、产品展示卡片、团队介绍、客户案例展示，支持多语言切换和在线客服功能。',
  },
  {
    kind: 'shop' as const,
    label: '在线商城',
    icon: ShoppingOutlined,
    prompt:
      '构建一个功能完整的在线商城，包含商品展示、购物车、用户注册登录、订单管理、支付结算等功能。设计现代化的商品卡片布局，支持商品搜索筛选、用户评价、优惠券系统和会员积分功能。',
  },
  {
    kind: 'portfolio' as const,
    label: '作品展示网站',
    icon: PictureOutlined,
    prompt:
      '制作一个精美的作品展示网站，适合设计师、摄影师、艺术家等创作者。包含作品画廊、项目详情页、个人简历、联系方式等模块。采用瀑布流或网格布局展示作品，支持图片放大预览和作品分类筛选。',
  },
]

// 设置提示词
const promptField = ref<{ focus: () => void }>()
const mineError = ref(false)
const featuredError = ref(false)
const setPrompt = (prompt: string) => {
  userPrompt.value = prompt
  promptField.value?.focus()
}

// 创建应用
const createApp = async () => {
  if (creating.value) return
  if (!userPrompt.value.trim()) {
    message.warning('请输入应用描述')
    return
  }

  if (!loginUserStore.loginUser.id) {
    try {
      sessionStorage.setItem(DRAFT_PROMPT_KEY, userPrompt.value)
      sessionStorage.setItem(DRAFT_PROMPT_KEY + '_mode', mode.value)
    } catch {
      // ignore storage quota errors
    }
    message.warning('请先登录')
    await router.push({ path: '/user/login', query: { redirect: '/' } })
    return
  }

  creating.value = true
  try {
    const res = await addApp({
      initPrompt: userPrompt.value.trim(),
    })

    if (res.data.code === 0 && res.data.data) {
      message.success('应用创建成功')
      // 跳转到对话页面，确保ID是字符串类型
      const appId = String(res.data.data)
      selectedMode(String(loginUserStore.loginUser.id), appId, mode.value)
      await router.push(`/app/chat/${appId}`)
    } else {
      message.error('创建失败：' + res.data.message)
    }
  } catch (error) {
    console.error('创建应用失败：', error)
    message.error('创建失败，请重试')
  } finally {
    creating.value = false
  }
}

// Ctrl+Enter / Cmd+Enter 快捷创建
const handlePromptKeydown = (e: KeyboardEvent) => {
  if (!e.isComposing && (e.ctrlKey || e.metaKey) && e.key === 'Enter') {
    e.preventDefault()
    createApp()
  }
}

// 加载我的应用
const loadMyApps = async (current = myAppsPage.current) => {
  myAppsPage.current = current
  if (!loginUserStore.loginUser.id) {
    return
  }

  loadingMyApps.value = true
  mineError.value = false
  try {
    const res = await listMyAppVoByPage({
      pageNum: myAppsPage.current,
      pageSize: myAppsPage.pageSize,
      sortField: 'createTime',
      sortOrder: 'desc',
    })

    if (res.data.code === 0 && res.data.data) {
      myApps.value = res.data.data.records || []
      myAppsPage.total = res.data.data.totalRow || 0
    } else {
      mineError.value = true
    }
  } catch (error) {
    mineError.value = true
    console.error('加载我的应用失败：', error)
  } finally {
    loadingMyApps.value = false
  }
}

// 加载精选应用
const loadFeaturedApps = async (current = featuredAppsPage.current) => {
  featuredAppsPage.current = current
  loadingFeaturedApps.value = true
  featuredError.value = false
  try {
    const res = await listGoodAppVoByPage({
      pageNum: featuredAppsPage.current,
      pageSize: featuredAppsPage.pageSize,
      sortField: 'createTime',
      sortOrder: 'desc',
    })

    if (res.data.code === 0 && res.data.data) {
      featuredApps.value = res.data.data.records || []
      featuredAppsPage.total = res.data.data.totalRow || 0
    } else {
      featuredError.value = true
    }
  } catch (error) {
    featuredError.value = true
    console.error('加载精选应用失败：', error)
  } finally {
    loadingFeaturedApps.value = false
  }
}

// 查看对话
const viewChat = (appId: string | number | undefined) => {
  if (appId) {
    router.push(`/app/chat/${appId}?view=1`)
  }
}

// 查看作品
const viewWork = (app: API.AppVO) => {
  if (app.deployKey) {
    const url = getDeployUrl(app.deployKey)
    window.open(url, '_blank')
  }
}

// 页面加载时获取数据并恢复未登录前暂存的输入草稿
onMounted(async () => {
  try {
    const savedPrompt = sessionStorage.getItem(DRAFT_PROMPT_KEY)
    if (savedPrompt && !userPrompt.value) {
      userPrompt.value = savedPrompt
      const savedMode = sessionStorage.getItem(DRAFT_PROMPT_KEY + '_mode')
      if (isMode(savedMode)) mode.value = savedMode
      if (loginUserStore.loginUser.id) {
        sessionStorage.removeItem(DRAFT_PROMPT_KEY)
        sessionStorage.removeItem(DRAFT_PROMPT_KEY + '_mode')
      }
    }
  } catch {
    // ignore storage errors
  }
  await Promise.all([loadMyApps(), loadFeaturedApps()])
  if (route.hash === '#mine' || route.hash === '#featured') {
    await nextTick()
    document.querySelector(route.hash)?.scrollIntoView({ behavior: 'auto' })
  }
})
</script>

<template>
  <div id="homePage">
    <section class="hero-band">
      <svg class="threads" aria-hidden="true" viewBox="0 0 1440 408" preserveAspectRatio="none">
        <g v-for="i in 17" :key="i">
          <path
            :d="
              'M-10 ' +
              (90 + i * 7) +
              'C 135 ' +
              (55 + i * 14) +
              ' 162 ' +
              (428 - i * 9) +
              ' 420 ' +
              (362 + i * 2)
            "
          />
          <path
            :d="
              'M1450 ' +
              (84 + i * 10) +
              'C1280 ' +
              (90 + i * 4) +
              ' 1300 ' +
              (427 - i * 11) +
              ' 1045 ' +
              (342 + i * 3)
            "
          />
        </g>
      </svg>
      <div class="hero-container">
        <h1>
          用一句话，<span>创建应用</span
          ><svg aria-hidden="true" viewBox="0 0 40 40">
            <path
              d="M6 22 12 4m5 22L31 12M21 35l15-4"
              stroke="currentColor"
              stroke-width="4.5"
              stroke-linecap="round"
            />
          </svg>
        </h1>
        <p>描述你的想法，让 AI 生成代码、实时预览并一键部署。</p>
        <div class="prompt-composer">
          <a-textarea
            ref="promptField"
            v-model:value="userPrompt"
            placeholder="想做点什么？例如，创建一个带分类筛选和图片预览的摄影作品集…"
            aria-label="应用需求"
            :auto-size="{ minRows: 3, maxRows: 6 }"
            :maxlength="1000"
            :bordered="false"
            class="prompt-input"
            @keydown="handlePromptKeydown"
          />
          <div class="composer-footer">
            <GenerationModePicker v-model="mode" :disabled="creating" />
            <div class="composer-meta">
              <span>{{ userPrompt.length }} / 1000</span>
              <a-button v-if="userPrompt" type="text" size="small" @click="setPrompt('')"
                ><ClearOutlined />清空</a-button
              >
            </div>
            <span class="shortcut-hint"><kbd>Ctrl</kbd> + <kbd>Enter</kbd></span>
            <a-button
              type="primary"
              size="large"
              class="create-btn"
              :loading="creating"
              @click="createApp"
              >创建应用<ArrowRightOutlined v-if="!creating"
            /></a-button>
          </div>
        </div>
      </div>
    </section>

    <div class="content-container">
      <section aria-labelledby="templates">
        <div class="section-header">
          <h2 id="templates">从模板开始</h2>
          <span>选择模板，自动填入提示词</span>
        </div>
        <div class="quick-actions">
          <button
            v-for="item in quickPrompts"
            :key="item.kind"
            type="button"
            class="quick-chip"
            :aria-pressed="userPrompt === item.prompt"
            @click="setPrompt(item.prompt)"
          >
            <TemplatePreview :kind="item.kind" />
            <span class="template-label"
              ><component :is="item.icon" />{{ item.label }}<ArrowUpOutlined class="arrow"
            /></span>
          </button>
        </div>
      </section>
      <ApplicationSection
        id="mine"
        title="我的应用"
        :guest="!isLoggedIn"
        :apps="myApps"
        :page="myAppsPage"
        :busy="loadingMyApps"
        :failed="mineError"
        @reload="loadMyApps"
        @page="loadMyApps"
        @view-chat="viewChat"
        @view-work="viewWork"
      />
      <ApplicationSection
        id="featured"
        title="精选案例"
        featured
        :apps="featuredApps"
        :page="featuredAppsPage"
        :busy="loadingFeaturedApps"
        :failed="featuredError"
        @reload="loadFeaturedApps"
        @page="loadFeaturedApps"
        @view-chat="viewChat"
        @view-work="viewWork"
      />
    </div>
  </div>
</template>

<style scoped>
#homePage {
  background: #fff;
  min-height: 100%;
}
.hero-band {
  position: relative;
  isolation: isolate;
  background: linear-gradient(180deg, #fff8f0, #fffcf7 70%, white);
  padding: clamp(52px, 5vw, 78px) 22px 50px;
}
.threads {
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  z-index: -1;
  fill: none;
  stroke: #ef8556;
  stroke-width: 1;
  opacity: 0.32;
  mask-image: linear-gradient(90deg, #000, transparent 29%, transparent 71%, #000);
}
.hero-container {
  max-width: 820px;
  margin: auto;
  text-align: center;
}
h1 {
  font-size: clamp(36px, 3.6vw, 56px);
  line-height: 1.24;
  font-weight: 750;
  letter-spacing: -0.04em;
  position: relative;
  width: fit-content;
  margin: 0 auto;
}
h1 span,
h1 svg {
  color: var(--color-primary);
}
h1 svg {
  width: 0.66em;
  position: absolute;
  left: 100%;
  top: -0.24em;
}
.hero-container p {
  font-size: 16px;
  color: var(--color-text-secondary);
  margin: 14px auto 30px;
}
.prompt-composer {
  border: 1px solid #dbd7cf;
  border-radius: 20px;
  background: #fff;
  padding: 20px 18px 16px;
  box-shadow:
    0 3px 7px #35241608,
    0 14px 32px #6842210d;
  transition:
    box-shadow 0.2s,
    border-color 0.2s;
}
.prompt-composer:focus-within {
  border-color: var(--color-primary);
  box-shadow:
    var(--focus-ring),
    0 10px 28px #8d40100d;
}
.prompt-input.ant-input {
  font-size: 16px;
  padding: 0 4px;
  line-height: 1.75;
  resize: none;
  box-shadow: none !important;
  outline: none;
}
.composer-footer,
.composer-meta,
.template-label {
  display: flex;
  align-items: center;
}
.composer-footer {
  margin-top: 12px;
  gap: 16px;
}
.composer-meta,
.shortcut-hint {
  color: var(--color-text-muted);
  font: 13px var(--font-sans);
  font-variant-numeric: tabular-nums;
}
.composer-meta {
  margin-right: auto;
  gap: 10px;
  padding-left: 5px;
}
.composer-meta .ant-btn {
  color: var(--color-text-muted);
  font-size: 12px;
}
kbd {
  font: 12px var(--font-sans);
  background: var(--color-bg-canvas);
  border: 1px solid var(--color-border);
  border-radius: 5px;
  padding: 2px 5px;
}
.create-btn {
  height: 44px;
  padding: 0 21px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: 11px;
  font-weight: 600;
  font-size: 15px;
}
.create-btn :deep(.anticon-arrow-right) {
  margin-left: 14px;
  transition: transform 0.16s;
}
.create-btn:hover :deep(.anticon-arrow-right) {
  transform: translateX(3px);
}
.content-container {
  width: min(var(--page-width), calc(100% - 64px));
  margin: auto;
  padding: 12px 0 64px;
}
.content-container :deep(.section-header) {
  display: flex;
  align-items: center;
  gap: 12px;
  color: var(--color-text-muted);
  font-size: 13px;
  margin-bottom: 18px;
}
.content-container :deep(h2) {
  margin: 0;
  font-size: 21px;
  font-weight: 650;
  color: var(--color-text-primary);
  letter-spacing: -0.03em;
}
.quick-actions {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 20px;
}
.quick-chip {
  display: block;
  text-align: left;
  cursor: pointer;
  border-radius: 15px;
  overflow: hidden;
  padding: 0;
  background: white;
  box-shadow: var(--shadow-xs);
  border: 1px solid var(--color-border);
  transition:
    transform 0.2s,
    box-shadow 0.2s,
    border-color 0.2s;
}
.quick-chip > svg {
  display: block;
  width: 100%;
  height: auto;
}
.quick-chip:hover,
.quick-chip[aria-pressed='true'] {
  box-shadow: var(--shadow-md);
  border-color: var(--color-primary-soft-border);
}
.quick-chip[aria-pressed='true'] {
  border-color: var(--color-primary);
}
.quick-chip:hover {
  transform: translateY(-3px);
}
.quick-chip:active {
  transform: translateY(0);
}
.template-label {
  padding: 15px 17px;
  font-size: 15px;
  font-weight: 600;
  gap: 9px;
  color: var(--color-text-primary);
}
.template-label .anticon {
  font-size: 17px;
  color: var(--color-text-secondary);
}
.template-label .arrow {
  margin-left: auto;
  transform: rotate(45deg);
  color: var(--color-text-muted);
}
.quick-chip:hover .arrow {
  color: var(--color-primary);
}
@media (max-width: 960px) {
  .quick-actions {
    gap: 13px;
  }
  .template-label {
    padding: 13px 10px;
    gap: 7px;
    font-size: 14px;
  }
  .content-container {
    width: calc(100% - 40px);
  }
}
@media (max-width: 760px) {
  .hero-band {
    padding: 48px 16px 32px;
  }
  .hero-container p {
    font-size: 14px;
    margin: 12px auto 22px;
  }
  .content-container {
    padding-top: 5px;
    width: calc(100% - 32px);
  }
  .content-container :deep(h2) {
    font-size: 18px;
  }
  .content-container :deep(.section-header) {
    margin-bottom: 14px;
    gap: 9px;
    font-size: 12px;
  }
  .quick-actions {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
  .shortcut-hint {
    display: none;
  }
  .prompt-composer {
    padding: 14px 12px 12px;
    border-radius: 16px;
  }
  .composer-footer {
    gap: 6px;
  }
  .composer-meta {
    gap: 3px;
    font-size: 12px;
  }
  .create-btn {
    padding: 0 14px;
    height: 40px;
    font-size: 14px;
  }
  .threads {
    display: none;
  }
}
@media (max-width: 540px) {
  .composer-footer {
    flex-wrap: wrap;
    justify-content: space-between;
  }
  .composer-meta {
    order: -1;
    flex: 1 0 100%;
    justify-content: space-between;
    min-height: 24px;
    padding: 0 4px;
  }
}
@media (max-width: 480px) {
  h1 {
    font-size: 7.5vw;
  }
  .hero-container p {
    font-size: clamp(11px, 3.45vw, 14px);
  }
  .template-label {
    font-size: 13px;
  }
  .template-label .anticon {
    font-size: 15px;
  }
  .quick-chip {
    border-radius: 12px;
  }
}
@media (max-width: 385px) {
  .template-label .arrow,
  .composer-meta .anticon {
    display: none;
  }
  .create-btn {
    padding: 0 10px;
  }
  .create-btn :deep(.anticon-arrow-right) {
    margin-left: 6px;
  }
}
</style>
