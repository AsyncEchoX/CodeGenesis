<template>
  <AuthPanel id="userRegisterPage" register>
    <a-form
      ref="formRef"
      :model="formState"
      name="registerForm"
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
          { min: 8, message: '密码不能小于 8 位' },
        ]"
      >
        <a-input-password
          v-model:value="formState.userPassword"
          autocomplete="new-password"
          size="large"
          placeholder="请输入密码（至少 8 位）"
          @change="onPasswordChange"
        >
          <template #prefix>
            <LockOutlined class="input-icon" />
          </template>
        </a-input-password>
      </a-form-item>

      <a-form-item
        label="确认密码"
        name="checkPassword"
        :rules="[
          { required: true, message: '请确认密码' },
          { min: 8, message: '密码不能小于 8 位' },
          { validator: validateCheckPassword },
        ]"
      >
        <a-input-password
          v-model:value="formState.checkPassword"
          autocomplete="new-password"
          size="large"
          placeholder="请再次输入密码"
        >
          <template #prefix>
            <LockOutlined class="input-icon" />
          </template>
        </a-input-password>
      </a-form-item>

      <a-form-item class="submit-item">
        <a-button type="primary" html-type="submit" size="large" block :loading="submitting">
          注册
        </a-button>
      </a-form-item>
      <div class="tips">
        <span>已有账号？</span>
        <RouterLink :to="{ path: '/user/login', query: route.query }" class="auth-link"
          >去登录</RouterLink
        >
      </div>
    </a-form>
  </AuthPanel>
</template>

<script setup lang="ts">
import AuthPanel from '@/components/AuthPanel.vue'
import { reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { userRegister } from '@/api/userController.ts'
import { message, type FormInstance } from 'ant-design-vue'
import { UserOutlined, LockOutlined } from '@ant-design/icons-vue'

const route = useRoute()
const router = useRouter()
const submitting = ref(false)
const formRef = ref<FormInstance>()

const formState = reactive<API.UserRegisterRequest>({
  userAccount: '',
  userPassword: '',
  checkPassword: '',
})

const onPasswordChange = () => {
  if (formState.checkPassword) {
    formRef.value?.validateFields(['checkPassword']).catch(() => {})
  }
}

/**
 * 验证确认密码（Promise 风格，适配 Ant Design Vue v4）
 */
const validateCheckPassword = async (_rule: unknown, value: string) => {
  if (value && value !== formState.userPassword) {
    return Promise.reject(new Error('两次输入密码不一致'))
  }
  return Promise.resolve()
}

/**
 * 提交表单
 * @param values
 */
const handleSubmit = async (values: API.UserRegisterRequest) => {
  submitting.value = true
  try {
    const res = await userRegister(values)
    // 注册成功，跳转到登录页面（保留 redirect 查询参数）
    if (res.data.code === 0) {
      message.success('注册成功')
      await router.replace({
        path: '/user/login',
        query: route.query,
      })
    } else {
      message.error('注册失败，' + res.data.message)
    }
  } catch (error) {
    console.error('注册失败：', error)
    message.error('注册失败，请稍后重试')
  } finally {
    submitting.value = false
  }
}
</script>
