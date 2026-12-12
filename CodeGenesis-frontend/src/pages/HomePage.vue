<script setup lang="ts">
import { ref, reactive, onMounted, computed } from 'vue'
import { useRouter } from 'vue-router'
import { message } from 'ant-design-vue'
import {
  ArrowUpOutlined,
  ThunderboltOutlined,
  ReadOutlined,
  BankOutlined,
  ShoppingOutlined,
  PictureOutlined,
  PlusOutlined,
} from '@ant-design/icons-vue'
import { useLoginUserStore } from '@/stores/loginUser'
import { addApp, listMyAppVoByPage, listGoodAppVoByPage } from '@/api/appController'
import { getDeployUrl } from '@/config/env'
import AppCard from '@/components/AppCard.vue'

const router = useRouter()
const loginUserStore = useLoginUserStore()

const isLoggedIn = computed(() => Boolean(loginUserStore.loginUser?.id))

// 用户提示词
const userPrompt = ref('')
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
    label: '个人博客网站',
    icon: ReadOutlined,
    prompt:
      '创建一个现代化的个人博客网站，包含文章列表、详情页、分类标签、搜索功能、评论系统和个人简介页面。采用简洁的设计风格，支持响应式布局，文章支持Markdown格式，首页展示最新文章和热门推荐。',
  },
  {
    label: '企业官网',
    icon: BankOutlined,
    prompt:
      '设计一个专业的企业官网，包含公司介绍、产品服务展示、新闻资讯、联系我们等页面。采用商务风格的设计，包含轮播图、产品展示卡片、团队介绍、客户案例展示，支持多语言切换和在线客服功能。',
  },
  {
    label: '在线商城',
    icon: ShoppingOutlined,
    prompt:
      '构建一个功能完整的在线商城，包含商品展示、购物车、用户注册登录、订单管理、支付结算等功能。设计现代化的商品卡片布局，支持商品搜索筛选、用户评价、优惠券系统和会员积分功能。',
  },
  {
    label: '作品展示网站',
    icon: PictureOutlined,
    prompt:
      '制作一个精美的作品展示网站，适合设计师、摄影师、艺术家等创作者。包含作品画廊、项目详情页、个人简历、联系方式等模块。采用瀑布流或网格布局展示作品，支持图片放大预览和作品分类筛选。',
  },
]

// 设置提示词
const setPrompt = (prompt: string) => {
  userPrompt.value = prompt
}

// 创建应用
const createApp = async () => {
  if (!userPrompt.value.trim()) {
    message.warning('请输入应用描述')
    return
  }

  if (!loginUserStore.loginUser.id) {
    message.warning('请先登录')
    await router.push('/user/login')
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
  if ((e.ctrlKey || e.metaKey) && e.key === 'Enter') {
    e.preventDefault()
    createApp()
  }
}

// 加载我的应用
const loadMyApps = async () => {
  if (!loginUserStore.loginUser.id) {
    return
  }

  loadingMyApps.value = true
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
    }
  } catch (error) {
    console.error('加载我的应用失败：', error)
  } finally {
    loadingMyApps.value = false
  }
}

// 加载精选应用
const loadFeaturedApps = async () => {
  loadingFeaturedApps.value = true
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
    }
  } catch (error) {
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

// 页面加载时获取数据
onMounted(() => {
  loadMyApps()
  loadFeaturedApps()
})
</script>

<template>
  <div id="homePage">
    <!-- 顶部创作 Hero 区域 -->
    <section class="hero-band">
      <div class="hero-container">
        <div class="hero-badge">
          <ThunderboltOutlined />
          <span>AI 零代码应用生成</span>
        </div>
        <h1 class="hero-title">AI 应用生成平台</h1>
        <p class="hero-description">一句话轻松创建网站应用，实时预览并一键部署上线</p>

        <!-- 提示词输入框卡片 -->
        <div class="prompt-composer">
          <a-textarea
            v-model:value="userPrompt"
            placeholder="描述你想创建的网站或应用，例如：帮我创建一个现代化的个人博客网站..."
            :auto-size="{ minRows: 3, maxRows: 6 }"
            :maxlength="1000"
            :bordered="false"
            class="prompt-input"
            @keydown="handlePromptKeydown"
          />
          <div class="composer-footer">
            <div class="composer-meta">
              <span class="char-counter">{{ userPrompt.length }} / 1000</span>
              <span class="shortcut-hint">Ctrl + Enter 快速创建</span>
            </div>
            <a-button
              type="primary"
              size="large"
              class="create-btn"
              :loading="creating"
              @click="createApp"
            >
              <template #icon>
                <ArrowUpOutlined />
              </template>
              创建应用
            </a-button>
          </div>
        </div>

        <!-- 快捷模板按钮 -->
        <div class="quick-actions">
          <button
            v-for="item in quickPrompts"
            :key="item.label"
            type="button"
            class="quick-chip"
            @click="setPrompt(item.prompt)"
          >
            <component :is="item.icon" class="quick-chip-icon" />
            <span>{{ item.label }}</span>
          </button>
        </div>
      </div>
    </section>

    <!-- 主内容列表区域 -->
    <div class="content-container">
      <!-- 我的作品 -->
      <section class="section">
        <div class="section-header">
          <div class="section-title-group">
            <h2 class="section-title">我的作品</h2>
            <span v-if="isLoggedIn" class="saas-count-pill">{{ myAppsPage.total }}</span>
          </div>
          <p class="section-subtitle">查看、继续对话编辑或访问你已生成的应用</p>
        </div>

        <!-- 未登录状态 -->
        <div v-if="!isLoggedIn" class="empty-state-card">
          <a-empty description="登录后即可管理并查看你创建的所有应用">
            <RouterLink to="/user/login">
              <a-button type="primary">
                <template #icon>
                  <PlusOutlined />
                </template>
                立即登录
              </a-button>
            </RouterLink>
          </a-empty>
        </div>

        <!-- 加载骨架屏 -->
        <div v-else-if="loadingMyApps" class="app-grid">
          <div v-for="n in 3" :key="n" class="skeleton-card">
            <div class="skeleton-preview" />
            <div class="skeleton-body">
              <a-skeleton active :paragraph="{ rows: 1 }" :title="{ width: '60%' }" />
            </div>
          </div>
        </div>

        <!-- 空数据状态 -->
        <div v-else-if="myApps.length === 0" class="empty-state-card">
          <a-empty description="还没有创建应用，在上方输入一句话开始生成吧" />
        </div>

        <!-- 应用网格 -->
        <template v-else>
          <div class="app-grid">
            <AppCard
              v-for="app in myApps"
              :key="app.id"
              :app="app"
              @view-chat="viewChat"
              @view-work="viewWork"
            />
          </div>
          <div v-if="myAppsPage.total > 0" class="pagination-wrapper">
            <a-pagination
              v-model:current="myAppsPage.current"
              v-model:page-size="myAppsPage.pageSize"
              :total="myAppsPage.total"
              :show-size-changer="false"
              :show-total="(total: number) => `共 ${total} 个应用`"
              @change="loadMyApps"
            />
          </div>
        </template>
      </section>

      <!-- 精选案例 -->
      <section class="section">
        <div class="section-header">
          <div class="section-title-group">
            <h2 class="section-title">精选案例</h2>
            <span class="saas-count-pill">{{ featuredAppsPage.total }}</span>
          </div>
          <p class="section-subtitle">探索优质应用示例，点击即可查看对话过程或在线预览</p>
        </div>

        <!-- 加载骨架屏 -->
        <div v-if="loadingFeaturedApps" class="app-grid">
          <div v-for="n in 3" :key="n" class="skeleton-card">
            <div class="skeleton-preview" />
            <div class="skeleton-body">
              <a-skeleton active :paragraph="{ rows: 1 }" :title="{ width: '60%' }" />
            </div>
          </div>
        </div>

        <!-- 空数据状态 -->
        <div v-else-if="featuredApps.length === 0" class="empty-state-card">
          <a-empty description="暂无精选案例" />
        </div>

        <!-- 精选网格 -->
        <template v-else>
          <div class="app-grid">
            <AppCard
              v-for="app in featuredApps"
              :key="app.id"
              :app="app"
              :featured="true"
              @view-chat="viewChat"
              @view-work="viewWork"
            />
          </div>
          <div v-if="featuredAppsPage.total > 0" class="pagination-wrapper">
            <a-pagination
              v-model:current="featuredAppsPage.current"
              v-model:page-size="featuredAppsPage.pageSize"
              :total="featuredAppsPage.total"
              :show-size-changer="false"
              :show-total="(total: number) => `共 ${total} 个案例`"
              @change="loadFeaturedApps"
            />
          </div>
        </template>
      </section>
    </div>
  </div>
</template>

<style scoped>
#homePage {
  width: 100%;
  background: var(--color-bg-canvas);
}

/* 顶部 Hero 区域 */
.hero-band {
  background: linear-gradient(180deg, #ffffff 0%, #f8fafc 100%);
  border-bottom: 1px solid var(--color-border);
  padding: 56px 24px 48px;
}

.hero-container {
  max-width: 820px;
  margin: 0 auto;
  text-align: center;
}

.hero-badge {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 4px 12px;
  border-radius: var(--radius-full);
  background: var(--color-primary-soft);
  border: 1px solid var(--color-primary-soft-border);
  color: var(--color-primary);
  font-size: 12px;
  font-weight: 600;
  margin-bottom: 18px;
}

.hero-title {
  margin: 0 0 12px;
  font-size: 40px;
  font-weight: 700;
  line-height: 1.2;
  letter-spacing: -0.025em;
  color: var(--color-text-primary);
}

.hero-description {
  margin: 0 0 32px;
  font-size: 16px;
  color: var(--color-text-muted);
  line-height: 1.6;
}

/* 提示词卡片 */
.prompt-composer {
  max-width: 760px;
  margin: 0 auto 20px;
  background: var(--color-bg-surface);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-xl);
  box-shadow: var(--shadow-md);
  padding: 14px 16px 12px;
  text-align: left;
  transition: var(--transition-base);
}

.prompt-composer:focus-within {
  border-color: var(--color-primary);
  box-shadow: var(--focus-ring), var(--shadow-md);
}

.prompt-input {
  font-size: 15px;
  line-height: 1.6;
  color: var(--color-text-primary);
  padding: 4px 4px 8px;
  resize: none;
}

.prompt-input:focus {
  box-shadow: none !important;
}

.composer-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding-top: 10px;
  border-top: 1px solid var(--color-border-subtle);
}

.composer-meta {
  display: flex;
  align-items: center;
  gap: 12px;
  font-size: 12px;
  color: var(--color-text-placeholder);
}

.shortcut-hint {
  padding: 2px 8px;
  border-radius: var(--radius-sm);
  background: var(--color-bg-canvas);
  border: 1px solid var(--color-border);
  color: var(--color-text-muted);
}

.create-btn {
  border-radius: var(--radius-md);
  padding-inline: 18px;
  height: 38px;
  font-size: 14px;
}

/* 快捷模板 Chips */
.quick-actions {
  display: flex;
  align-items: center;
  justify-content: center;
  flex-wrap: wrap;
  gap: 10px;
}

.quick-chip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 7px 14px;
  border-radius: var(--radius-full);
  background: var(--color-bg-surface);
  border: 1px solid var(--color-border);
  color: var(--color-text-secondary);
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
  transition: var(--transition-base);
  box-shadow: var(--shadow-xs);
}

.quick-chip:hover {
  border-color: var(--color-primary);
  color: var(--color-primary);
  background: var(--color-primary-soft);
}

.quick-chip-icon {
  font-size: 14px;
}

/* 内容区 */
.content-container {
  max-width: 1240px;
  margin: 0 auto;
  padding: 40px 24px 64px;
}

.section {
  margin-bottom: 52px;
}

.section:last-child {
  margin-bottom: 0;
}

.section-header {
  margin-bottom: 20px;
}

.section-title-group {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 4px;
}

.section-title {
  margin: 0;
  font-size: 20px;
  font-weight: 600;
  color: var(--color-text-primary);
  letter-spacing: -0.01em;
}

.section-subtitle {
  margin: 0;
  font-size: 14px;
  color: var(--color-text-muted);
}

.app-grid {
  display: grid;
  grid-template-columns: repeat(3, minmax(0, 1fr));
  gap: 24px;
}

.empty-state-card {
  background: var(--color-bg-surface);
  border: 1px dashed var(--color-border-strong);
  border-radius: var(--radius-lg);
  padding: 40px 20px;
}

.skeleton-card {
  background: var(--color-bg-surface);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-lg);
  overflow: hidden;
}

.skeleton-preview {
  height: 184px;
  background: var(--color-bg-subtle);
}

.skeleton-body {
  padding: 16px;
}

.pagination-wrapper {
  display: flex;
  justify-content: center;
  margin-top: 28px;
}

@media (max-width: 1023px) {
  .app-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 640px) {
  .hero-band {
    padding: 36px 16px 32px;
  }

  .hero-title {
    font-size: 28px;
  }

  .hero-description {
    font-size: 14px;
    margin-bottom: 24px;
  }

  .shortcut-hint {
    display: none;
  }

  .content-container {
    padding: 28px 16px 40px;
  }

  .app-grid {
    grid-template-columns: 1fr;
    gap: 16px;
  }
}
</style>
