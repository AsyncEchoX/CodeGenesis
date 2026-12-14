<template>
  <AuthPanel id="userLoginPage">
    <a-form
      :model="formState"
      name="loginForm"
      layout="vertical"
      :disabled="submitting"
      @finish="handleSubmit"
    >
      <a-form-item
        label="账号"
        name="userAccount"
        :rules="[
          { required: true, message: '请输入账号' },
          { min: 4, message: '账号长度不能小于 4 位' },
        ]"
      >
        <a-input
          v-model:value="formState.userAccount"
          autocomplete="username"
          size="large"
          placeholder="请输入账号"
        >
          <template #prefix>
            <UserOutlined class="input-icon" />
          </template>
        </a-input>
      </a-form-item>

      <a-form-item
        label="密码"
        name="userPassword"
        :rules="[
          { required: true, message: '请输入密码' },
          { min: 8, message: '密码长度不能小于 8 位' },
        ]"
      >
        <a-input-password
          v-model:value="formState.userPassword"
          autocomplete="current-password"
          size="large"
          placeholder="请输入密码"
        >
          <template #prefix>
            <LockOutlined class="input-icon" />
          </template>
        </a-input-password>
      </a-form-item>

      <a-form-item class="submit-item">
        <a-button type="primary" html-type="submit" size="large" block :loading="submitting">
          登录
        </a-button>
      </a-form-item>
      <div class="tips">
        <span>还没有账号？</span>
        <RouterLink :to="{ path: '/user/register', query: route.query }" class="auth-link"
          >立即注册</RouterLink
        >
      </div>
    </a-form>
  </AuthPanel>
</template>

<script lang="ts" setup>
import AuthPanel from '@/components/AuthPanel.vue'
import { reactive, ref } from 'vue'
import { userLogin } from '@/api/userController.ts'
import { useLoginUserStore } from '@/stores/loginUser.ts'
import { useRoute, useRouter } from 'vue-router'
import { message } from 'ant-design-vue'
import { UserOutlined, LockOutlined } from '@ant-design/icons-vue'

const formState = reactive<API.UserLoginRequest>({
  userAccount: '',
  userPassword: '',
})

const route = useRoute()
const router = useRouter()
const loginUserStore = useLoginUserStore()
const submitting = ref(false)

/**
 * 提交表单
 * @param values
 */
const handleSubmit = async (values: API.UserLoginRequest) => {
  submitting.value = true
  try {
    const res = await userLogin(values)
    // 登录成功，把登录态保存到全局状态中
    if (res.data.code === 0 && res.data.data) {
      await loginUserStore.fetchLoginUser()
      message.success('登录成功')
      const rawRedirect = typeof route.query.redirect === 'string' ? route.query.redirect : ''
      const safeRedirect =
        rawRedirect.startsWith('/') && !rawRedirect.startsWith('//') ? rawRedirect : '/'
      await router.replace(safeRedirect)
    } else {
      message.error('登录失败，' + res.data.message)
    }
  } catch (error) {
    console.error('登录失败：', error)
    message.error('登录失败，请稍后重试')
  } finally {
    submitting.value = false
  }
}
</script>
