<template>
  <a-layout-header class="header">
    <div class="header-inner">
      <!-- 左侧：移动端菜单按钮 + Logo 与标题 -->
      <div class="header-left-group">
        <a-button
          type="text"
          class="mobile-menu-btn"
          aria-label="打开导航菜单"
          @click="drawerVisible = true"
        >
          <template #icon>
            <MenuOutlined />
          </template>
        </a-button>

        <RouterLink to="/" class="brand-link">
          <div class="header-left">
            <img class="logo" src="/logo.svg" alt="" />
            <span class="site-title">CodeGenesis</span>
          </div>
        </RouterLink>
      </div>

      <!-- 中间：桌面端导航菜单 -->
      <nav class="header-nav" aria-label="主导航">
        <a-menu
          :selectedKeys="selectedKeys"
          mode="horizontal"
          :items="menuItems"
          class="desktop-menu"
          @click="handleMenuClick"
        />
      </nav>

      <!-- 右侧：用户操作区域 -->
      <div class="user-login-status">
        <div v-if="loginUserStore.loginUser.id">
          <a-dropdown placement="bottomRight" :trigger="['click', 'hover']">
            <button type="button" class="user-trigger" aria-label="账号菜单">
              <a-avatar :src="loginUserStore.loginUser.userAvatar" :size="30" class="user-avatar">
                {{ loginUserStore.loginUser.userName?.charAt(0) || 'U' }}
              </a-avatar>
              <span class="user-name">{{ loginUserStore.loginUser.userName ?? '无名' }}</span>
              <DownOutlined class="user-caret" />
            </button>
            <template #overlay>
              <a-menu class="user-dropdown-menu">
                <div class="dropdown-user-meta">
                  <div class="dropdown-user-name">
                    {{ loginUserStore.loginUser.userName ?? '无名' }}
                  </div>
                  <div class="dropdown-user-role">
                    {{ loginUserStore.loginUser.userRole === 'admin' ? '管理员' : '普通用户' }}
                  </div>
                </div>
                <a-menu-divider />
                <a-menu-item key="model-settings" @click="openModelSettings">
                  <SettingOutlined />
                  <span style="margin-left: 8px">AI 模型设置</span>
                </a-menu-item>
                <a-menu-item key="logout" @click="doLogout">
                  <LogoutOutlined />
                  <span style="margin-left: 8px">退出登录</span>
                </a-menu-item>
              </a-menu>
            </template>
          </a-dropdown>
        </div>
        <div v-else class="auth-actions">
          <RouterLink to="/user/register" class="register-link">注册</RouterLink>
          <a-button type="primary" @click="goToLogin">登录</a-button>
        </div>
      </div>
    </div>

    <!-- 移动端抽屉导航 -->
    <a-drawer
      v-model:open="drawerVisible"
      placement="left"
      :width="280"
      :body-style="{ padding: '12px' }"
    >
      <template #title>
        <div class="drawer-brand">
          <img class="logo" src="/logo.svg" alt="" />
          <span>CodeGenesis</span>
        </div>
      </template>
      <a-menu
        :selectedKeys="selectedKeys"
        mode="inline"
        :items="mobileMenuItems"
        class="mobile-menu"
        @click="handleMobileMenuClick"
      />
    </a-drawer>
    <ModelSettingsModal
      v-if="settingsVisible && loginUserStore.loginUser.id"
      @close="settingsVisible = false"
    />
  </a-layout-header>
</template>

<script setup lang="ts">
import { computed, h, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { type MenuProps, message } from 'ant-design-vue'
import { useLoginUserStore } from '@/stores/loginUser.ts'
import { userLogout } from '@/api/userController.ts'
import ModelSettingsModal from './ModelSettingsModal.vue'
import {
  LogoutOutlined,
  HomeOutlined,
  FolderOpenOutlined,
  CompassOutlined,
  UserOutlined,
  AppstoreOutlined,
  MessageOutlined,
  MenuOutlined,
  DownOutlined,
  SettingOutlined,
} from '@ant-design/icons-vue'

const loginUserStore = useLoginUserStore()
const router = useRouter()
const route = useRoute()

// 移动端抽屉开关
const drawerVisible = ref(false)
const settingsVisible = ref(false)
watch([() => loginUserStore.loginUser.id, () => route.path], () => {
  settingsVisible.value = false
})

function openModelSettings() {
  // 实时预览运行同源脚本，在独立标签页中输入密钥，保留工作台草稿。
  if (route.path.startsWith('/app/chat/')) {
    const { href } = router.resolve({ path: '/', query: { 'model-settings': '1' } })
    window.open(href, '_blank', 'noopener,noreferrer')
    return
  }
  settingsVisible.value = true
}

watch(
  () => route.query['model-settings'],
  (open) => {
    if (open !== '1' || route.path !== '/') return
    if (loginUserStore.loginUser.id) settingsVisible.value = true
    router.replace({ query: { ...route.query, 'model-settings': undefined }, hash: route.hash })
  },
  { immediate: true },
)

const selectedKeys = computed(() => [
  route.path.startsWith('/app/')
    ? '/#mine'
    : route.path + (['#mine', '#featured'].includes(route.hash) ? route.hash : ''),
])

// 菜单配置项
const originItems = [
  {
    key: '/',
    icon: () => h(HomeOutlined),
    label: '创作台',
    title: '创作台',
  },
  {
    key: '/#mine',
    icon: () => h(FolderOpenOutlined),
    label: '我的应用',
  },
  {
    key: '/#featured',
    icon: () => h(CompassOutlined),
    label: '精选案例',
  },
  {
    key: '/admin/userManage',
    icon: () => h(UserOutlined),
    label: '用户管理',
    title: '用户管理',
  },
  {
    key: '/admin/appManage',
    icon: () => h(AppstoreOutlined),
    label: '应用管理',
    title: '应用管理',
  },
  {
    key: '/admin/chatManage',
    icon: () => h(MessageOutlined),
    label: '对话管理',
    title: '对话管理',
  },
]

// 过滤菜单项
const filterMenus = (menus = [] as MenuProps['items']) => {
  return menus?.filter((menu) => {
    const menuKey = menu?.key as string
    if (menuKey?.startsWith('/admin')) {
      const loginUser = loginUserStore.loginUser
      if (!loginUser || loginUser.userRole !== 'admin') {
        return false
      }
    }
    return true
  })
}

// 展示在菜单的路由数组
const menuItems = computed<MenuProps['items']>(() => filterMenus(originItems))
const mobileMenuItems = computed<MenuProps['items']>(() => {
  if (!loginUserStore.loginUser.id) return menuItems.value
  return [
    ...(menuItems.value ?? []),
    { key: 'model-settings', icon: () => h(SettingOutlined), label: 'AI 模型设置' },
  ]
})

// 处理菜单点击
const handleMenuClick: MenuProps['onClick'] = (e) => {
  const key = e.key as string
  if (key.startsWith('/')) {
    if (key.startsWith('/#') && route.path === '/') {
      const hash = key.slice(1)
      if (route.hash === hash) {
        document.querySelector(hash)?.scrollIntoView({ behavior: 'smooth' })
        return
      }
    }
    router.push(key)
  }
}

// 移动端抽屉菜单点击（先关闭抽屉释放 body 滚动锁，再执行路由与锚点定位）
const handleMobileMenuClick: MenuProps['onClick'] = (e) => {
  drawerVisible.value = false
  if (e.key === 'model-settings') {
    openModelSettings()
    return
  }
  window.setTimeout(() => {
    handleMenuClick(e)
  }, 60)
}

// 跳转登录
const goToLogin = () => {
  router.push('/user/login')
}

// 退出登录（兼容后端会话已过期 40100 / 50001 场景，避免前端卡死在已登录态）
const doLogout = async () => {
  try {
    const res = await userLogout()
    if (res.data.code === 0 || res.data.code === 40100 || res.data.code === 50001) {
      loginUserStore.setLoginUser({
        userName: '未登录',
      })
      message.success('退出登录成功')
      await router.push('/user/login')
    } else {
      message.error('退出登录失败，' + res.data.message)
    }
  } catch {
    loginUserStore.setLoginUser({
      userName: '未登录',
    })
    await router.push('/user/login')
  }
}
</script>

<style scoped>
.header {
  position: sticky;
  top: 0;
  z-index: 100;
  background: #fff;
  height: var(--header-height);
  padding: 0 4%;
  line-height: normal;
  border-bottom: 1px solid var(--color-border);
}
.header-inner,
.header-left-group,
.header-left,
.auth-actions,
.user-trigger,
.drawer-brand {
  display: flex;
  align-items: center;
}
.header-inner {
  height: 100%;
  max-width: 1536px;
  margin: auto;
  gap: clamp(18px, 3.6vw, 64px);
}
.header-left,
.drawer-brand {
  gap: 9px;
  font:
    700 21px/1.1 'Segoe UI',
    Arial,
    sans-serif;
  letter-spacing: -0.9px;
  color: var(--color-text-primary);
}
.logo {
  width: 34px;
  height: 34px;
}
.mobile-menu-btn {
  display: none;
}
.header-nav {
  flex: 1;
  min-width: 0;
}
.desktop-menu.ant-menu {
  border: 0;
  line-height: calc(var(--header-height) - 1px);
  color: var(--color-text-secondary);
  font-weight: 500;
}
.desktop-menu :deep(.ant-menu-item-selected) {
  font-weight: 600;
}
.desktop-menu :deep(.ant-menu-item .anticon) {
  font-size: 16px;
}
.user-login-status {
  margin-left: auto;
  flex-shrink: 0;
}
.auth-actions {
  gap: 22px;
  font-weight: 500;
}
.register-link {
  color: var(--color-text-secondary);
}
.register-link:hover {
  color: var(--color-primary);
}
.auth-actions .ant-btn {
  min-width: 82px;
  background: var(--color-text-primary);
  border-color: transparent;
}
.auth-actions .ant-btn:hover {
  background: #393f47;
}
.user-trigger {
  gap: 9px;
  border: 0;
  cursor: pointer;
  padding: 5px 10px;
  border-radius: 10px;
  background: transparent;
  color: var(--color-text-primary);
}
.user-trigger:hover,
.user-trigger[aria-expanded='true'] {
  background: var(--color-bg-subtle);
}
.user-avatar {
  background: var(--color-primary-soft);
  color: var(--color-primary);
  font-weight: 600;
}
.user-name,
.dropdown-user-name {
  max-width: 130px;
  white-space: nowrap;
  text-overflow: ellipsis;
  overflow: hidden;
}
.user-caret {
  font-size: 11px;
  color: var(--color-text-muted);
}
.dropdown-user-meta {
  padding: 10px 12px;
}
.dropdown-user-role {
  font-size: 12px;
  color: var(--color-text-muted);
  margin-top: 4px;
}
@media (max-width: 1130px) {
  .header-nav {
    display: none;
  }
  .mobile-menu-btn {
    display: inline-flex;
    align-items: center;
    justify-content: center;
    margin: 0 6px 0 -8px;
  }
  .header {
    padding: 0 20px;
  }
}
@media (max-width: 560px) {
  .header {
    padding: 0 14px;
  }
  .header-inner {
    gap: 6px;
  }
  .header-left {
    font-size: 18px;
    gap: 5px;
  }
  .logo {
    width: 28px;
    height: 28px;
  }
  .user-name {
    display: none;
  }
  .auth-actions {
    gap: 12px;
    font-size: 13px;
  }
  .auth-actions .ant-btn {
    min-width: 0;
    padding: 0 14px;
    height: 34px;
  }
  .mobile-menu-btn {
    margin-right: 1px;
  }
  .user-trigger {
    gap: 6px;
    padding: 4px;
  }
}
@media (max-width: 365px) {
  .header-left {
    font-size: 16px;
  }
  .auth-actions {
    gap: 8px;
  }
  .auth-actions .ant-btn {
    padding: 0 9px;
  }
}
</style>
