<template>
  <div class="auth-page">
    <div class="auth-card">
      <aside class="auth-brand">
        <div class="brand-logo">C</div>
        <h2>CodeGenesis</h2>
        <p class="brand-slogan">AI 应用生成平台</p>
        <ul class="brand-points">
          <li>注册即可获得免费体验</li>
          <li>保存并管理你的全部应用</li>
          <li>随时下载生成的应用代码</li>
        </ul>
      </aside>

      <section class="auth-form-panel">
        <header class="form-header">
          <h1>创建账号</h1>
          <p>加入 CodeGenesis，开始你的 AI 应用之旅</p>
        </header>

        <a-form
          :model="formState"
          layout="vertical"
          autocomplete="off"
          :disabled="submitting"
          @finish="handleSubmit"
        >
          <a-form-item
            label="账号"
            name="userAccount"
            :rules="[
              { required: true, message: '请输入账号' },
              { min: 4, message: '账号长度不能少于 4 位' },
            ]"
          >
            <a-input
              v-model:value="formState.userAccount"
              size="large"
              placeholder="请输入账号"
              allow-clear
            >
              <template #prefix><UserOutlined /></template>
            </a-input>
          </a-form-item>

          <a-form-item
            label="密码"
            name="userPassword"
            :rules="[
              { required: true, message: '请输入密码' },
              { min: 8, message: '密码长度不能少于 8 位' },
            ]"
          >
            <a-input-password
              v-model:value="formState.userPassword"
              size="large"
              placeholder="请输入密码"
            >
              <template #prefix><LockOutlined /></template>
            </a-input-password>
          </a-form-item>

          <a-form-item
            label="确认密码"
            name="checkPassword"
            :rules="[
              { required: true, message: '请再次输入密码' },
              { validator: validateCheckPassword },
            ]"
          >
            <a-input-password
              v-model:value="formState.checkPassword"
              size="large"
              placeholder="请再次输入密码"
            >
              <template #prefix><SafetyCertificateOutlined /></template>
            </a-input-password>
          </a-form-item>

          <a-button type="primary" html-type="submit" size="large" block :loading="submitting">
            注册
          </a-button>
        </a-form>

        <p class="switch-tip">
          已有账号？
          <RouterLink :to="{ path: '/user/login', query: { redirect } }">去登录</RouterLink>
        </p>
      </section>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { message } from 'ant-design-vue'
import { LockOutlined, SafetyCertificateOutlined, UserOutlined } from '@ant-design/icons-vue'
import { userRegister } from '@/api/userController'

const route = useRoute()
const router = useRouter()
const submitting = ref(false)

const redirect = computed(() => {
  const target = route.query.redirect
  return typeof target === 'string' && target.startsWith('/') ? target : '/'
})

const formState = reactive<API.UserRegisterRequest>({
  userAccount: '',
  userPassword: '',
  checkPassword: '',
})

const validateCheckPassword = (_rule: unknown, value: string, callback: (error?: Error) => void) => {
  if (!value) {
    callback(new Error('请再次输入密码'))
  } else if (value !== formState.userPassword) {
    callback(new Error('两次输入的密码不一致'))
  } else {
    callback()
  }
}

const handleSubmit = async () => {
  submitting.value = true
  try {
    const res = await userRegister({
      userAccount: formState.userAccount,
      userPassword: formState.userPassword,
      checkPassword: formState.checkPassword,
    })
    if (res.data.code === 0) {
      message.success('注册成功，请登录')
      await router.replace({ path: '/user/login', query: { redirect: redirect.value } })
    } else {
      message.error(res.data.message || '注册失败')
    }
  } catch (error) {
    console.error('注册失败：', error)
    message.error('注册失败，请稍后重试')
  } finally {
    submitting.value = false
  }
}
</script>

<style scoped>
.auth-page {
  min-height: calc(100vh - 64px);
  display: flex;
  align-items: center;
  justify-content: center;
  padding: 40px 16px;
  background:
    radial-gradient(circle at 15% 20%, rgba(79, 70, 229, 0.12), transparent 40%),
    radial-gradient(circle at 85% 80%, rgba(168, 85, 247, 0.12), transparent 40%),
    var(--cg-bg);
}

.auth-card {
  width: 100%;
  max-width: 920px;
  display: grid;
  grid-template-columns: 1fr 1.15fr;
  background: #fff;
  border-radius: 24px;
  overflow: hidden;
  box-shadow: 0 30px 80px rgba(15, 23, 42, 0.14);
}

.auth-brand {
  padding: 48px 36px;
  color: #fff;
  background:
    radial-gradient(circle at 20% 15%, rgba(255, 255, 255, 0.22), transparent 45%),
    var(--cg-gradient);
}

.brand-logo {
  width: 52px;
  height: 52px;
  border-radius: 16px;
  background: rgba(255, 255, 255, 0.18);
  border: 1px solid rgba(255, 255, 255, 0.35);
  font-size: 30px;
  font-weight: 800;
  line-height: 52px;
  text-align: center;
}

.auth-brand h2 {
  margin: 22px 0 4px;
  font-size: 32px;
  font-weight: 800;
  letter-spacing: -0.03em;
}

.brand-slogan {
  margin: 0 0 32px;
  font-size: 14px;
  opacity: 0.85;
}

.brand-points {
  margin: 0;
  padding: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.brand-points li {
  position: relative;
  padding-left: 22px;
  font-size: 14px;
  opacity: 0.95;
}

.brand-points li::before {
  content: '';
  position: absolute;
  left: 0;
  top: 6px;
  width: 10px;
  height: 10px;
  border-radius: 50%;
  background: rgba(255, 255, 255, 0.85);
}

.auth-form-panel {
  padding: 44px 40px;
}

.form-header h1 {
  margin: 0 0 6px;
  font-size: 26px;
  font-weight: 800;
  letter-spacing: -0.02em;
}

.form-header p {
  margin: 0 0 24px;
  color: var(--cg-text-secondary);
  font-size: 14px;
}

.switch-tip {
  margin: 18px 0 0;
  text-align: center;
  font-size: 13px;
  color: var(--cg-text-secondary);
}

.switch-tip a {
  color: var(--cg-primary);
  font-weight: 600;
}

@media (max-width: 760px) {
  .auth-card {
    grid-template-columns: 1fr;
  }

  .auth-brand {
    padding: 28px 26px;
  }

  .brand-points {
    display: none;
  }

  .auth-form-panel {
    padding: 28px 24px 32px;
  }
}
</style>
