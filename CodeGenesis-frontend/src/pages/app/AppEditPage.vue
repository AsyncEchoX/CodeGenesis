<template>
  <div id="appEditPage" class="saas-page edit-page-shell">
    <div class="saas-page-header">
      <div class="saas-page-header-left">
        <div class="saas-page-title-row">
          <a-button type="text" class="back-btn" aria-label="返回对话" @click="goToChat">
            <template #icon>
              <ArrowLeftOutlined />
            </template>
          </a-button>
          <h1 class="saas-page-title">编辑应用</h1>
        </div>
        <p class="saas-page-subtitle">修改应用基础配置并查看实时生成与部署信息</p>
      </div>
      <a-button @click="goToChat">进入对话</a-button>
    </div>

    <div class="edit-container">
      <a-card title="基本信息" :loading="loading" class="saas-card edit-card">
        <a-form
          :model="formData"
          :rules="rules"
          layout="vertical"
          @finish="handleSubmit"
          ref="formRef"
        >
          <a-form-item label="应用名称" name="appName">
            <a-input
              v-model:value="formData.appName"
              placeholder="请输入应用名称"
              :maxlength="50"
              show-count
            />
          </a-form-item>

          <a-form-item
            v-if="isAdmin"
            label="应用封面"
            name="cover"
            extra="支持图片链接，建议尺寸：400x300"
          >
            <a-input v-model:value="formData.cover" placeholder="请输入封面图片链接" />
            <div v-if="formData.cover" class="cover-preview">
              <a-image
                :src="formData.cover"
                :width="200"
                :height="150"
                style="object-fit: cover; border-radius: 6px"
                fallback="data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg=="
              />
            </div>
          </a-form-item>

          <a-form-item v-if="isAdmin" label="优先级" name="priority" extra="设置为99表示精选应用">
            <a-input-number
              v-model:value="formData.priority"
              :min="0"
              :max="99"
              style="width: 200px"
            />
          </a-form-item>

          <a-form-item label="初始提示词" name="initPrompt">
            <a-textarea
              v-model:value="formData.initPrompt"
              placeholder="请输入初始提示词"
              :rows="4"
              :maxlength="1000"
              show-count
              disabled
            />
            <div class="form-tip">初始提示词不可修改</div>
          </a-form-item>

          <div class="readonly-grid">
            <a-form-item label="生成类型" name="codeGenType">
              <a-input
                :value="formatCodeGenType(formData.codeGenType)"
                placeholder="生成类型"
                disabled
              />
              <div class="form-tip">生成类型不可修改</div>
            </a-form-item>

            <a-form-item v-if="formData.deployKey" label="部署密钥" name="deployKey">
              <a-input v-model:value="formData.deployKey" placeholder="部署密钥" disabled />
              <div class="form-tip">部署密钥不可修改</div>
            </a-form-item>
          </div>

          <a-form-item class="form-actions-item">
            <a-space wrap :size="12">
              <a-button type="primary" html-type="submit" :loading="submitting">
                保存修改
              </a-button>
              <a-button @click="resetForm">重置</a-button>
              <a-button type="link" @click="goToChat">进入对话</a-button>
            </a-space>
          </a-form-item>
        </a-form>
      </a-card>

      <!-- 应用信息展示 -->
      <a-card title="应用信息" class="saas-card edit-card">
        <a-descriptions :column="1" bordered size="middle">
          <a-descriptions-item label="应用ID">
            <span class="saas-mono">{{ appInfo?.id }}</span>
          </a-descriptions-item>
          <a-descriptions-item label="创建者">
            <UserInfo :user="appInfo?.user" size="small" />
          </a-descriptions-item>
          <a-descriptions-item label="创建时间">
            {{ formatTime(appInfo?.createTime) || '-' }}
          </a-descriptions-item>
          <a-descriptions-item label="更新时间">
            {{ formatTime(appInfo?.updateTime) || '-' }}
          </a-descriptions-item>
          <a-descriptions-item label="部署时间">
            <span v-if="appInfo?.deployedTime">{{ formatTime(appInfo.deployedTime) }}</span>
            <a-tag v-else>未部署</a-tag>
          </a-descriptions-item>
          <a-descriptions-item label="访问链接">
            <a-space v-if="appInfo?.deployKey" :size="12">
              <a-button
                type="link"
                @click="openDeployed"
                size="small"
                style="padding: 0"
              >
                访问部署站点
              </a-button>
              <a-button
                type="link"
                @click="openPreview"
                size="small"
                style="padding: 0"
              >
                查看静态预览
              </a-button>
            </a-space>
            <span v-else class="text-muted">未部署</span>
          </a-descriptions-item>
        </a-descriptions>
      </a-card>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, onMounted, computed, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { message } from 'ant-design-vue'
import { ArrowLeftOutlined } from '@ant-design/icons-vue'
import { useLoginUserStore } from '@/stores/loginUser'
import { getAppVoById, updateApp, updateAppByAdmin } from '@/api/appController'
import { formatCodeGenType } from '@/utils/codeGenTypes'
import { formatTime } from '@/utils/time'
import UserInfo from '@/components/UserInfo.vue'
import { getDeployUrl, getStaticPreviewUrl } from '@/config/env'
import type { FormInstance } from 'ant-design-vue'

const route = useRoute()
const router = useRouter()
const loginUserStore = useLoginUserStore()

// 应用信息
const appInfo = ref<API.AppVO>()
const loading = ref(false)
const submitting = ref(false)
const formRef = ref<FormInstance>()

// 表单数据
const formData = reactive({
  appName: '',
  cover: '',
  priority: 0,
  initPrompt: '',
  codeGenType: '',
  deployKey: '',
})

// 是否为管理员
const isAdmin = computed(() => {
  return loginUserStore.loginUser.userRole === 'admin'
})

// 表单验证规则（兼容完整 http(s) 链接及站内相对路径封面）
const validateCoverUrl = async (_rule: unknown, value: string) => {
  if (!value || !value.trim()) return Promise.resolve()
  const trimmed = value.trim()
  if (trimmed.startsWith('/') || /^https?:\/\/\S+$/i.test(trimmed)) {
    return Promise.resolve()
  }
  return Promise.reject(new Error('请输入有效的 http(s) 链接或站内相对路径'))
}

const rules = {
  appName: [
    { required: true, message: '请输入应用名称', trigger: 'blur' },
    { min: 1, max: 50, message: '应用名称长度在1-50个字符', trigger: 'blur' },
  ],
  cover: [{ validator: validateCoverUrl, trigger: 'blur' }],
  priority: [
    { required: true, type: 'number', min: 0, max: 99, message: '优先级范围0-99', trigger: 'blur' },
  ],
}

// 获取应用信息
const fetchAppInfo = async () => {
  const id = String(route.params.id ?? '').trim()
  if (!/^\d+$/.test(id)) {
    message.error('应用ID无效')
    router.push('/')
    return
  }

  loading.value = true
  try {
    const res = await getAppVoById({ id })
    if (res.data.code === 0 && res.data.data) {
      appInfo.value = res.data.data

      // 检查权限
      if (!isAdmin.value && appInfo.value.userId !== loginUserStore.loginUser.id) {
        message.error('您没有权限编辑此应用')
        router.push('/')
        return
      }

      // 填充表单数据
      formData.appName = appInfo.value.appName || ''
      formData.cover = appInfo.value.cover || ''
      formData.priority = appInfo.value.priority || 0
      formData.initPrompt = appInfo.value.initPrompt || ''
      formData.codeGenType = appInfo.value.codeGenType || ''
      formData.deployKey = appInfo.value.deployKey || ''
    } else {
      message.error('获取应用信息失败')
      router.push('/')
    }
  } catch (error) {
    console.error('获取应用信息失败：', error)
    message.error('获取应用信息失败')
    router.push('/')
  } finally {
    loading.value = false
  }
}

// 提交表单
const handleSubmit = async () => {
  if (!appInfo.value?.id) return

  submitting.value = true
  try {
    let res
    if (isAdmin.value) {
      // 管理员可以修改更多字段
      res = await updateAppByAdmin({
        id: appInfo.value.id,
        appName: formData.appName.trim(),
        cover: formData.cover.trim(),
        priority: formData.priority ?? 0,
      })
    } else {
      // 普通用户只能修改应用名称
      res = await updateApp({
        id: appInfo.value.id,
        appName: formData.appName.trim(),
      })
    }

    if (res.data.code === 0) {
      message.success('修改成功')
      // 重新获取应用信息
      await fetchAppInfo()
    } else {
      message.error('修改失败：' + res.data.message)
    }
  } catch (error) {
    console.error('修改失败：', error)
    message.error('修改失败')
  } finally {
    submitting.value = false
  }
}

// 重置表单
const resetForm = () => {
  if (appInfo.value) {
    formData.appName = appInfo.value.appName || ''
    formData.cover = appInfo.value.cover || ''
    formData.priority = appInfo.value.priority || 0
  }
  formRef.value?.clearValidate()
}

// 进入对话页面
const goToChat = () => {
  if (appInfo.value?.id) {
    router.push(`/app/chat/${appInfo.value.id}`)
  }
}

// 打开已部署站点
const openDeployed = () => {
  if (appInfo.value?.deployKey) {
    window.open(getDeployUrl(appInfo.value.deployKey), '_blank')
  }
}

// 打开静态预览
const openPreview = () => {
  if (appInfo.value?.codeGenType && appInfo.value?.id) {
    const url = getStaticPreviewUrl(appInfo.value.codeGenType, String(appInfo.value.id))
    window.open(url, '_blank')
  }
}

watch(
  () => route.params.id,
  (newId, oldId) => {
    if (newId && newId !== oldId) {
      fetchAppInfo()
    }
  },
)

// 页面加载时获取应用信息
onMounted(() => {
  fetchAppInfo()
})
</script>

<style scoped>
.edit-page-shell {
  max-width: 1180px;
}
.edit-container {
  display: grid;
  grid-template-columns: minmax(0, 1.65fr) minmax(345px, 1fr);
  gap: 24px;
  align-items: start;
}
.edit-card {
  min-width: 0;
}
.edit-card :deep(.ant-descriptions-item-label) {
  width: 96px;
}
.edit-card :deep(.ant-descriptions-item-content) {
  padding: 14px;
}
@media (max-width: 930px) {
  .edit-container {
    grid-template-columns: 1fr;
    gap: 16px;
  }
}
@media (max-width: 560px) {
  .edit-card :deep(.ant-card-body) {
    padding: 16px;
  }
  .edit-card :deep(.ant-descriptions-item-label),
  .edit-card :deep(.ant-descriptions-item-content) {
    padding: 10px;
    font-size: 13px;
  }
  .edit-card :deep(.ant-descriptions-item-label) {
    width: 82px;
  }
  .saas-page-subtitle {
    display: none;
  }
}

.back-btn {
  color: var(--color-text-secondary);
}

.edit-card :deep(.ant-card-head) {
  font-size: 17px;
  border-bottom: 1px solid var(--color-border);
  font-weight: 600;
}

.cover-preview {
  margin-top: 12px;
  padding: 12px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-canvas);
  display: inline-block;
}

.readonly-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(220px, 1fr));
  gap: 0 16px;
}

.form-tip {
  font-size: 12px;
  color: var(--color-text-muted);
  margin-top: 6px;
}

.form-actions-item {
  margin-top: 8px;
  margin-bottom: 0;
  padding-top: 16px;
  border-top: 1px solid var(--color-border-subtle);
}

.text-muted {
  color: var(--color-text-muted);
}

:deep(.ant-descriptions-item-label) {
  background: var(--color-bg-canvas) !important;
  color: var(--color-text-secondary) !important;
  font-weight: 500;
}
</style>
