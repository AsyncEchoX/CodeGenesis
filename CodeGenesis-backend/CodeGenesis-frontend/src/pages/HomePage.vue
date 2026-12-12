<template>
  <div class="home-page">
    <section class="hero">
      <div class="hero-inner">
        <div class="hero-badge">
          <span class="badge-dot"></span>
          AI 应用生成平台
        </div>
        <h1 class="hero-title">
          一句话，生成
          <span class="gradient-text">可用的网页应用</span>
        </h1>
        <p class="hero-subtitle">
          描述你的想法，AI 会生成完整代码。你可以实时预览、部署或下载应用。
        </p>

        <div class="prompt-card">
          <a-textarea
            v-model:value="userPrompt"
            class="prompt-input"
            :rows="4"
            :maxlength="1000"
            placeholder="例如：帮我创建一个简洁的个人博客网站，包含首页、文章列表和文章详情页"
            @keydown.enter.exact.prevent="createApp"
          />
          <div class="prompt-footer">
            <span class="prompt-hint">Enter 直接生成 · Shift + Enter 换行</span>
            <a-button type="primary" size="large" :loading="creating" @click="createApp">
              <template #icon>
                <RocketOutlined />
              </template>
              生成应用
            </a-button>
          </div>
        </div>

        <div class="suggestions">
          <button
            v-for="item in suggestions"
            :key="item.title"
            type="button"
            class="suggestion-chip"
            @click="userPrompt = item.prompt"
          >
            {{ item.title }}
          </button>
        </div>
      </div>
    </section>

    <div class="cg-page home-content">
      <section v-if="isLoggedIn" class="app-section">
        <div class="section-heading">
          <div>
            <h2>我的应用</h2>
            <p>你创建的全部应用，点击卡片即可继续对话或访问作品</p>
          </div>
          <a-button type="text" :loading="loadingMine" @click="loadMyApps">
            <ReloadOutlined />
            刷新
          </a-button>
        </div>

        <a-spin :spinning="loadingMine">
          <div v-if="myApps.length" class="app-grid">
            <AppCard
              v-for="app in myApps"
              :key="app.id"
              :app="app"
              @view-chat="viewChat"
              @view-work="viewWork"
            />
          </div>
          <a-empty v-else class="empty-block" description="还没有应用，从上方输入框开始创建吧" />
        </a-spin>

        <div v-if="myPage.total > myPage.pageSize" class="pagination-row">
          <a-pagination
            v-model:current="myPage.current"
            :page-size="myPage.pageSize"
            :total="myPage.total"
            :show-size-changer="false"
            @change="loadMyApps"
          />
        </div>
      </section>

      <section v-else class="login-callout">
        <div class="callout-icon">
          <UserOutlined />
        </div>
        <div class="callout-text">
          <h3>登录后管理你的应用</h3>
          <p>创建、预览、部署和下载你的作品，全部集中在这里。</p>
        </div>
        <div class="callout-actions">
          <a-button type="primary" @click="router.push('/user/login')">登录</a-button>
          <a-button @click="router.push('/user/register')">注册</a-button>
        </div>
      </section>

      <section class="app-section">
        <div class="section-heading">
          <div>
            <h2>精选案例</h2>
            <p>来自 CodeGenesis 社区的高质量应用，欢迎体验与参考</p>
          </div>
        </div>

        <a-spin :spinning="loadingFeatured">
          <div v-if="featuredApps.length" class="app-grid">
            <AppCard
              v-for="app in featuredApps"
              :key="app.id"
              :app="app"
              featured
              @view-chat="viewChat"
              @view-work="viewWork"
            />
          </div>
          <a-empty v-else class="empty-block" description="暂无精选案例" />
        </a-spin>

        <div v-if="featuredPage.total > featuredPage.pageSize" class="pagination-row">
          <a-pagination
            v-model:current="featuredPage.current"
            :page-size="featuredPage.pageSize"
            :total="featuredPage.total"
            :show-size-changer="false"
            @change="loadFeatured"
          />
        </div>
      </section>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { message } from 'ant-design-vue'
import { ReloadOutlined, RocketOutlined, UserOutlined } from '@ant-design/icons-vue'
import AppCard from '@/components/AppCard.vue'
import { useLoginUserStore } from '@/stores/loginUser'
import { addApp, listGoodAppVoByPage, listMyAppVoByPage } from '@/api/appController'
import { getDeployUrl } from '@/config/env'

const router = useRouter()
const loginUserStore = useLoginUserStore()

const isLoggedIn = computed(() => !!loginUserStore.loginUser.id)

const userPrompt = ref('')
const creating = ref(false)

const myApps = ref<API.AppVO[]>([])
const loadingMine = ref(false)
const myPage = reactive({ current: 1, pageSize: 6, total: 0 })

const featuredApps = ref<API.AppVO[]>([])
const loadingFeatured = ref(false)
const featuredPage = reactive({ current: 1, pageSize: 6, total: 0 })

const suggestions = [
  {
    title: '个人博客',
    prompt:
      '创建一个简洁优雅的个人博客网站，包含首页、文章列表、文章详情、分类标签和关于我页面，支持响应式布局。',
  },
  {
    title: '企业官网',
    prompt:
      '设计一个专业的企业官网，包含公司介绍、产品服务、新闻动态和联系我们页面，整体风格简洁商务。',
  },
  {
    title: '在线商城',
    prompt:
      '构建一个在线商城页面，包含商品展示、搜索筛选、购物车和结算流程，商品卡片布局现代美观。',
  },
  {
    title: '作品集',
    prompt:
      '制作一个作品集网站，使用网格布局展示设计作品，包含作品详情、个人简介和联系方式，支持图片预览。',
  },
]

const createApp = async () => {
  if (!userPrompt.value.trim()) {
    message.warning('请先描述你想创建的应用')
    return
  }
  if (!isLoggedIn.value) {
    message.warning('请先登录')
    await router.push('/user/login?redirect=/')
    return
  }

  creating.value = true
  try {
    const res = await addApp({ initPrompt: userPrompt.value.trim() })
    if (res.data.code === 0 && res.data.data) {
      message.success('应用创建成功，正在进入生成页面')
      await router.push(`/app/chat/${res.data.data}`)
    } else {
      message.error(res.data.message || '创建失败')
    }
  } catch (error) {
    console.error('创建应用失败：', error)
    message.error('创建失败，请稍后重试')
  } finally {
    creating.value = false
  }
}

const loadMyApps = async () => {
  if (!isLoggedIn.value) return
  loadingMine.value = true
  try {
    const res = await listMyAppVoByPage({
      pageNum: myPage.current,
      pageSize: myPage.pageSize,
      sortField: 'createTime',
      sortOrder: 'desc',
    })
    if (res.data.code === 0 && res.data.data) {
      myApps.value = res.data.data.records ?? []
      myPage.total = res.data.data.totalRow ?? 0
    }
  } catch (error) {
    console.error('加载我的应用失败：', error)
    message.error('加载我的应用失败')
  } finally {
    loadingMine.value = false
  }
}

const loadFeatured = async () => {
  loadingFeatured.value = true
  try {
    const res = await listGoodAppVoByPage({
      pageNum: featuredPage.current,
      pageSize: featuredPage.pageSize,
      sortField: 'createTime',
      sortOrder: 'desc',
    })
    if (res.data.code === 0 && res.data.data) {
      featuredApps.value = res.data.data.records ?? []
      featuredPage.total = res.data.data.totalRow ?? 0
    }
  } catch (error) {
    console.error('加载精选应用失败：', error)
  } finally {
    loadingFeatured.value = false
  }
}

const viewChat = (appId?: string) => {
  if (appId) {
    router.push(`/app/chat/${appId}`)
  }
}

const viewWork = (app: API.AppVO) => {
  if (app.deployKey) {
    window.open(getDeployUrl(app.deployKey), '_blank')
  }
}

onMounted(() => {
  if (isLoggedIn.value) {
    loadMyApps()
  }
  loadFeatured()
})
</script>

<style scoped>
.home-page {
  width: 100%;
}

.hero {
  position: relative;
  overflow: hidden;
  padding: 72px 20px 56px;
  background:
    radial-gradient(circle at 12% 18%, rgba(79, 70, 229, 0.14), transparent 42%),
    radial-gradient(circle at 88% 8%, rgba(168, 85, 247, 0.14), transparent 42%),
    linear-gradient(180deg, #ffffff 0%, #f5f7fb 100%);
  border-bottom: 1px solid var(--cg-border);
}

.hero-inner {
  max-width: 880px;
  margin: 0 auto;
  text-align: center;
}

.hero-badge {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 6px 14px;
  border-radius: 999px;
  background: #fff;
  border: 1px solid var(--cg-border);
  color: var(--cg-text-secondary);
  font-size: 13px;
  box-shadow: 0 6px 18px rgba(15, 23, 42, 0.05);
}

.badge-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  background: #10b981;
  box-shadow: 0 0 0 3px rgba(16, 185, 129, 0.15);
}

.hero-title {
  margin: 22px 0 14px;
  font-size: 48px;
  line-height: 1.16;
  font-weight: 800;
  letter-spacing: -0.03em;
  color: var(--cg-text);
}

.gradient-text {
  background: var(--cg-gradient);
  -webkit-background-clip: text;
  background-clip: text;
  -webkit-text-fill-color: transparent;
}

.hero-subtitle {
  margin: 0 auto 34px;
  max-width: 620px;
  font-size: 16px;
  line-height: 1.7;
  color: var(--cg-text-secondary);
}

.prompt-card {
  background: #fff;
  border: 1px solid var(--cg-border);
  border-radius: 20px;
  box-shadow: 0 24px 60px rgba(79, 70, 229, 0.12);
  padding: 16px;
  text-align: left;
}

.prompt-input {
  border: none !important;
  box-shadow: none !important;
  resize: none;
  font-size: 15px;
  padding: 8px;
}

.prompt-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 4px 2px;
}

.prompt-hint {
  font-size: 12px;
  color: #94a3b8;
}

.suggestions {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: 10px;
  margin-top: 20px;
}

.suggestion-chip {
  padding: 7px 16px;
  border-radius: 999px;
  border: 1px solid var(--cg-border);
  background: #fff;
  color: var(--cg-text-secondary);
  font-size: 13px;
  cursor: pointer;
  transition: all 0.2s ease;
}

.suggestion-chip:hover {
  color: var(--cg-primary);
  border-color: #c7d2fe;
  background: var(--cg-primary-soft);
  transform: translateY(-1px);
}

.home-content {
  padding-top: 44px;
}

.app-section {
  margin-bottom: 48px;
}

.section-heading {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 20px;
}

.section-heading h2 {
  margin: 0;
  font-size: 22px;
  font-weight: 700;
  letter-spacing: -0.02em;
}

.section-heading p {
  margin: 5px 0 0;
  font-size: 13px;
  color: var(--cg-text-secondary);
}

.app-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(280px, 1fr));
  gap: 20px;
}

.empty-block {
  padding: 40px 0;
  background: #fff;
  border: 1px dashed var(--cg-border);
  border-radius: var(--cg-radius);
}

.pagination-row {
  display: flex;
  justify-content: center;
  margin-top: 26px;
}

.login-callout {
  display: flex;
  align-items: center;
  gap: 18px;
  padding: 24px;
  margin-bottom: 48px;
  background: #fff;
  border: 1px solid var(--cg-border);
  border-radius: var(--cg-radius);
  box-shadow: var(--cg-shadow);
}

.callout-icon {
  width: 48px;
  height: 48px;
  border-radius: 14px;
  background: var(--cg-primary-soft);
  color: var(--cg-primary);
  font-size: 22px;
  display: flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
}

.callout-text {
  flex: 1;
  min-width: 0;
}

.callout-text h3 {
  margin: 0 0 4px;
  font-size: 16px;
  font-weight: 700;
}

.callout-text p {
  margin: 0;
  font-size: 13px;
  color: var(--cg-text-secondary);
}

.callout-actions {
  display: flex;
  gap: 10px;
  flex-shrink: 0;
}

@media (max-width: 768px) {
  .hero {
    padding: 48px 16px 40px;
  }

  .hero-title {
    font-size: 32px;
  }

  .hero-subtitle {
    font-size: 14px;
  }

  .prompt-footer {
    flex-direction: column;
    align-items: stretch;
  }

  .prompt-hint {
    text-align: center;
  }

  .section-heading {
    flex-direction: column;
    align-items: flex-start;
  }

  .login-callout {
    flex-direction: column;
    align-items: flex-start;
  }

  .app-grid {
    grid-template-columns: 1fr;
  }
}
</style>
