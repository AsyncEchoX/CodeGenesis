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
            <img class="logo" src="/logo.svg" alt="Logo" />
            <span class="site-title">CodeGenesis</span>
            <span class="brand-badge">AI</span>
          </div>
        </RouterLink>
      </div>

      <!-- 中间：桌面端导航菜单 -->
      <div class="header-nav">
        <a-menu
          v-model:selectedKeys="selectedKeys"
          mode="horizontal"
          :items="menuItems"
          class="desktop-menu"
          @click="handleMenuClick"
        />
      </div>

      <!-- 右侧：用户操作区域 -->
      <div class="user-login-status">
        <div v-if="loginUserStore.loginUser.id">
          <a-dropdown placement="bottomRight" :trigger="['click', 'hover']">
            <button type="button" class="user-trigger">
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
      :width="260"
      :body-style="{ padding: '12px' }"
    >
      <template #title>
        <div class="drawer-brand">
          <img class="logo" src="/logo.svg" alt="Logo" />
          <span>CodeGenesis</span>
        </div>
      </template>
      <a-menu
        v-model:selectedKeys="selectedKeys"
        mode="inline"
        :items="menuItems"
        class="mobile-menu"
        @click="handleMobileMenuClick"
      />
    </a-drawer>
  </a-layout-header>
</template>

<script setup lang="ts">
import { computed, h, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { type MenuProps, message } from 'ant-design-vue'
import { useLoginUserStore } from '@/stores/loginUser.ts'
import { userLogout } from '@/api/userController.ts'
import {
  LogoutOutlined,
  HomeOutlined,
  UserOutlined,
  AppstoreOutlined,
  MessageOutlined,
  MenuOutlined,
  DownOutlined,
} from '@ant-design/icons-vue'

const loginUserStore = useLoginUserStore()
const router = useRouter()
const route = useRoute()

// 移动端抽屉开关
const drawerVisible = ref(false)

// 当前选中菜单
const selectedKeys = ref<string[]>([route.path])

// 监听路由变化，更新当前选中菜单
router.afterEach((to) => {
  selectedKeys.value = [to.path]
})

// 菜单配置项
const originItems = [
  {
    key: '/',
    icon: () => h(HomeOutlined),
    label: '主页',
    title: '主页',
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

// 处理菜单点击
const handleMenuClick: MenuProps['onClick'] = (e) => {
  const key = e.key as string
  if (key.startsWith('/')) {
    selectedKeys.value = [key]
    router.push(key)
  }
}

// 移动端抽屉菜单点击
const handleMobileMenuClick: MenuProps['onClick'] = (e) => {
  handleMenuClick(e)
  drawerVisible.value = false
}

// 跳转登录
const goToLogin = () => {
  router.push('/user/login')
}

// 退出登录
const doLogout = async () => {
  const res = await userLogout()
  if (res.data.code === 0) {
    loginUserStore.setLoginUser({
      userName: '未登录',
    })
    message.success('退出登录成功')
    await router.push('/user/login')
  } else {
    message.error('退出登录失败，' + res.data.message)
  }
}
</script>

<style scoped>
.header {
  position: sticky;
  top: 0;
  z-index: 100;
  height: 60px;
  line-height: 60px;
  background: var(--color-bg-surface);
  border-bottom: 1px solid var(--color-border);
  box-shadow: var(--shadow-xs);
  padding: 0 24px;
}

.header-inner {
  max-width: 1440px;
  margin: 0 auto;
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 24px;
}

.header-left-group {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

.mobile-menu-btn {
  display: none;
  color: var(--color-text-secondary);
  font-size: 16px;
}

.brand-link {
  text-decoration: none;
  display: flex;
  align-items: center;
}

.header-left {
  display: flex;
  align-items: center;
  gap: 10px;
}

.logo {
  height: 32px;
  width: 32px;
  border-radius: var(--radius-md);
  object-fit: cover;
}

.site-title {
  margin: 0;
  font-size: 16px;
  font-weight: 600;
  color: var(--color-text-primary);
  letter-spacing: -0.01em;
  line-height: 1;
}

.brand-badge {
  display: inline-flex;
  align-items: center;
  padding: 2px 7px;
  border-radius: var(--radius-full);
  background: var(--color-primary-soft);
  border: 1px solid var(--color-primary-soft-border);
  color: var(--color-primary);
  font-size: 11px;
  font-weight: 600;
  line-height: 1.4;
}

.header-nav {
  flex: 1;
  min-width: 0;
  display: flex;
  align-items: center;
}

.desktop-menu {
  width: 100%;
  border-bottom: none !important;
  background: transparent;
  line-height: 58px;
}

.desktop-menu :deep(.ant-menu-item) {
  color: var(--color-text-secondary);
  font-weight: 500;
  font-size: 14px;
}

.desktop-menu :deep(.ant-menu-item-selected) {
  color: var(--color-primary);
  font-weight: 600;
}

.user-login-status {
  display: flex;
  align-items: center;
  flex-shrink: 0;
}

.user-trigger {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  padding: 4px 10px 4px 5px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-full);
  background: var(--color-bg-surface);
  cursor: pointer;
  transition: var(--transition-base);
  line-height: 1.2;
}

.user-trigger:hover {
  background: var(--color-bg-canvas);
  border-color: var(--color-border-strong);
}

.user-avatar {
  background: var(--color-primary-soft);
  color: var(--color-primary);
  font-weight: 600;
  font-size: 13px;
}

.user-name {
  font-size: 13px;
  font-weight: 500;
  color: var(--color-text-primary);
  max-width: 110px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.user-caret {
  font-size: 11px;
  color: var(--color-text-muted);
}

.dropdown-user-meta {
  padding: 8px 12px;
  min-width: 140px;
}

.dropdown-user-name {
  font-size: 13px;
  font-weight: 600;
  color: var(--color-text-primary);
}

.dropdown-user-role {
  font-size: 12px;
  color: var(--color-text-muted);
  margin-top: 2px;
}

.auth-actions {
  display: flex;
  align-items: center;
  gap: 14px;
}

.register-link {
  font-size: 14px;
  font-weight: 500;
  color: var(--color-text-secondary);
  text-decoration: none;
  transition: var(--transition-base);
}

.register-link:hover {
  color: var(--color-primary);
}

.drawer-brand {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 15px;
  font-weight: 600;
  color: var(--color-text-primary);
}

.mobile-menu {
  border-inline-end: none !important;
}

@media (max-width: 768px) {
  .header {
    padding: 0 16px;
  }

  .header-inner {
    gap: 12px;
  }

  .mobile-menu-btn {
    display: inline-flex;
    align-items: center;
    justify-content: center;
  }

  .header-nav {
    display: none;
  }

  .brand-badge {
    display: none;
  }

  .register-link {
    display: none;
  }
}
</style>
