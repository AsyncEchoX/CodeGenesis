<template>
  <header class="cg-header">
    <div class="header-inner">
      <RouterLink to="/" class="brand">
        <span class="brand-mark">C</span>
        <span class="brand-text">
          <strong>CodeGenesis</strong>
          <small>AI 应用生成平台</small>
        </span>
      </RouterLink>

      <nav class="nav-links">
        <RouterLink
          v-for="item in visibleLinks"
          :key="item.path"
          :to="item.path"
          class="nav-link"
          :class="{ active: isActive(item.path) }"
        >
          {{ item.label }}
        </RouterLink>
      </nav>

      <div class="header-actions">
        <template v-if="loginUserStore.loginUser.id">
          <a-dropdown placement="bottomRight">
            <button class="user-trigger" type="button">
              <span class="user-avatar">
                <img
                  v-if="loginUserStore.loginUser.userAvatar"
                  :src="loginUserStore.loginUser.userAvatar"
                  alt="avatar"
                />
                <span v-else>{{ avatarText }}</span>
              </span>
              <span class="user-name">{{ loginUserStore.loginUser.userName || '未命名用户' }}</span>
            </button>
            <template #overlay>
              <a-menu class="user-menu">
                <a-menu-item v-if="isAdmin" @click="router.push('/admin/appManage')">
                  应用管理
                </a-menu-item>
                <a-menu-item @click="doLogout">
                  <LogoutOutlined />
                  退出登录
                </a-menu-item>
              </a-menu>
            </template>
          </a-dropdown>
        </template>
        <template v-else>
          <a-button type="text" class="ghost-btn" @click="router.push('/user/login')">
            登录
          </a-button>
          <a-button type="primary" @click="router.push('/user/register')">免费注册</a-button>
        </template>
      </div>
    </div>
  </header>
</template>

<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { message } from 'ant-design-vue'
import { LogoutOutlined } from '@ant-design/icons-vue'
import { useLoginUserStore } from '@/stores/loginUser'
import { userLogout } from '@/api/userController'

const route = useRoute()
const router = useRouter()
const loginUserStore = useLoginUserStore()

const isAdmin = computed(() => loginUserStore.loginUser.userRole === 'admin')

const avatarText = computed(() => {
  const name = loginUserStore.loginUser.userName || loginUserStore.loginUser.userAccount || 'C'
  return name.charAt(0).toUpperCase()
})

const links = [
  { path: '/', label: '首页' },
  { path: '/admin/userManage', label: '用户管理', adminOnly: true },
  { path: '/admin/appManage', label: '应用管理', adminOnly: true },
  { path: '/admin/chatManage', label: '对话管理', adminOnly: true },
]

const visibleLinks = computed(() => links.filter((item) => !item.adminOnly || isAdmin.value))

const isActive = (path: string) => {
  if (path === '/') {
    return route.path === '/' || route.path.startsWith('/app/')
  }
  return route.path.startsWith(path)
}

const doLogout = async () => {
  const res = await userLogout()
  if (res.data.code === 0) {
    loginUserStore.setLoginUser({ userName: '未登录' })
    message.success('已退出登录')
    await router.push('/user/login')
  } else {
    message.error(res.data.message || '退出登录失败')
  }
}
</script>

<style scoped>
.cg-header {
  position: sticky;
  top: 0;
  z-index: 100;
  background: rgba(255, 255, 255, 0.82);
  backdrop-filter: blur(16px);
  border-bottom: 1px solid var(--cg-border);
}

.header-inner {
  max-width: 1200px;
  margin: 0 auto;
  padding: 0 20px;
  height: 64px;
  display: flex;
  align-items: center;
  gap: 32px;
}

.brand {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-shrink: 0;
}

.brand-mark {
  width: 38px;
  height: 38px;
  border-radius: 12px;
  background: var(--cg-gradient);
  color: #fff;
  font-size: 22px;
  font-weight: 800;
  line-height: 38px;
  text-align: center;
  box-shadow: 0 8px 18px rgba(79, 70, 229, 0.32);
}

.brand-text {
  display: flex;
  flex-direction: column;
  line-height: 1.1;
}

.brand-text strong {
  font-size: 20px;
  font-weight: 800;
  letter-spacing: -0.03em;
  color: var(--cg-text);
}

.brand-text small {
  font-size: 11px;
  color: var(--cg-text-secondary);
}

.nav-links {
  display: flex;
  align-items: center;
  gap: 4px;
  flex: 1;
  min-width: 0;
}

.nav-link {
  padding: 8px 14px;
  border-radius: 999px;
  font-size: 14px;
  color: var(--cg-text-secondary);
  transition: all 0.2s ease;
  white-space: nowrap;
}

.nav-link:hover {
  color: var(--cg-primary);
  background: var(--cg-primary-soft);
}

.nav-link.active {
  color: var(--cg-primary);
  background: var(--cg-primary-soft);
  font-weight: 600;
}

.header-actions {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-shrink: 0;
}

.ghost-btn {
  color: var(--cg-text-secondary);
}

.user-trigger {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 10px;
  border: 1px solid var(--cg-border);
  border-radius: 999px;
  background: #fff;
  cursor: pointer;
  transition: all 0.2s ease;
}

.user-trigger:hover {
  border-color: #c7d2fe;
  box-shadow: 0 4px 12px rgba(79, 70, 229, 0.12);
}

.user-avatar {
  width: 28px;
  height: 28px;
  border-radius: 50%;
  overflow: hidden;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  background: var(--cg-gradient);
  color: #fff;
  font-size: 13px;
  font-weight: 700;
}

.user-avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.user-name {
  max-width: 120px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 14px;
  color: var(--cg-text);
}

@media (max-width: 860px) {
  .header-inner {
    gap: 12px;
    padding: 0 14px;
  }

  .brand-text small {
    display: none;
  }

  .nav-links {
    overflow-x: auto;
    scrollbar-width: none;
  }

  .nav-links::-webkit-scrollbar {
    display: none;
  }

  .nav-link {
    padding: 6px 10px;
    font-size: 13px;
  }

  .user-name {
    display: none;
  }
}
</style>
