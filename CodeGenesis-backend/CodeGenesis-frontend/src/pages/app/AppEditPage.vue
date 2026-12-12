<template>
  <div class="cg-page">
    <div class="cg-page-header">
      <div>
        <h1 class="cg-page-title">编辑应用</h1>
        <p class="cg-page-subtitle">修改应用基础信息，查看应用状态</p>
      </div>
      <a-button @click="goToChat">
        <MessageOutlined />
        进入对话
      </a-button>
    </div>

    <a-spin :spinning="loading">
      <div class="edit-grid">
        <section class="cg-card panel">
          <div class="panel-header">
            <h2>基础信息</h2>
            <span class="panel-tip">{{ isAdmin ? '管理员可修改封面与优先级' : '你只能修改应用名称' }}</span>
          </div>

          <a-form ref="formRef" :model="formData" :rules="rules" layout="vertical" @finish="handleSubmit">
            <a-form-item label="应用名称" name="appName">
              <a-input
                v-model:value="formData.appName"
                placeholder="请输入应用名称"
                :maxlength="50"
                show-count
              />
            </a-form-item>

            <template v-if="isAdmin">
              <a-form-item label="应用封面" name="cover" extra="填入图片链接，建议尺寸 400 x 300">
                <a-input v-model:value="formData.cover" placeholder="https://example.com/cover.png" />
                <div v-if="formData.cover" class="cover-preview">
                  <img :src="formData.cover" alt="cover preview" />
                </div>
              </a-form-item>

              <a-form-item label="优先级" name="priority" extra="设置为 99 即为精选应用">
                <a-input-number v-model:value="formData.priority" :min="0" :max="99" />
              </a-form-item>
            </template>

            <a-form-item label="初始提示词">
              <a-textarea :value="formData.initPrompt" :rows="4" disabled />
              <div class="field-tip">初始提示词创建后不可修改</div>
            </a-form-item>

            <a-form-item label="生成类型">
              <a-input :value="formatCodeGenType(formData.codeGenType)" disabled />
            </a-form-item>

            <a-form-item v-if="formData.deployKey" label="部署密钥">
              <a-input v-model:value="formData.deployKey" disabled />
            </a-form-item>

            <div class="form-actions">
              <a-button type="primary" html-type="submit" :loading="submitting">保存修改</a-button>
              <a-button @click="resetForm">重置</a-button>
            </div>
          </a-form>
        </section>

        <aside class="side">
          <section class="cg-card panel">
            <div class="panel-header">
              <h2>应用信息</h2>
            </div>
            <a-descriptions :column="1" size="small" bordered>
              <a-descriptions-item label="应用 ID">{{ appInfo?.id ?? '-' }}</a-descriptions-item>
              <a-descriptions-item label="创建者">
                <UserInfo :user="appInfo?.user" :size="22" />
              </a-descriptions-item>
              <a-descriptions-item label="创建时间">
                {{ formatTime(appInfo?.createTime) || '-' }}
              </a-descriptions-item>
              <a-descriptions-item label="更新时间">
                {{ formatTime(appInfo?.updateTime) || '-' }}
              </a-descriptions-item>
              <a-descriptions-item label="部署时间">
                {{ appInfo?.deployedTime ? formatTime(appInfo.deployedTime) : '未部署' }}
              </a-descriptions-item>
              <a-descriptions-item label="访问链接">
                <a-button v-if="appInfo?.deployKey" type="link" size="small" @click="openPreview">
                  查看已部署应用
                </a-button>
                <span v-else class="cg-text-muted">未部署</span>
              </a-descriptions-item>
            </a-descriptions>
          </section>

          <section class="cg-card panel cover-card">
            <div class="panel-header">
              <h2>应用封面</h2>
            </div>
            <div class="cover-box">
              <img v-if="appInfo?.cover" :src="appInfo.cover" alt="cover" />
              <div v-else class="cover-fallback">{{ (appInfo?.appName || 'C').charAt(0) }}</div>
            </div>
          </section>
        </aside>
      </div>
    </a-spin>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { message } from 'ant-design-vue'
import { MessageOutlined } from '@ant-design/icons-vue'
import type { FormInstance } from 'ant-design-vue'
import UserInfo from '@/components/UserInfo.vue'
import { useLoginUserStore } from '@/stores/loginUser'
import { getAppVoById, updateApp, updateAppByAdmin } from '@/api/appController'
import { formatCodeGenType } from '@/utils/codeGenTypes'
import { formatTime } from '@/utils/time'
import { getDeployUrl, getStaticPreviewUrl } from '@/config/env'

const route = useRoute()
const router = useRouter()
const loginUserStore = useLoginUserStore()

const appInfo = ref<API.AppVO>()
const loading = ref(false)
const submitting = ref(false)
const formRef = ref<FormInstance>()

const formData = reactive({
  appName: '',
  cover: '',
  priority: 0,
  initPrompt: '',
  codeGenType: '',
  deployKey: '',
})

const isAdmin = computed(() => loginUserStore.loginUser.userRole === 'admin')

const rules = {
  appName: [
    { required: true, message: '请输入应用名称', trigger: 'blur' },
    { min: 1, max: 50, message: '应用名称长度为 1-50 个字符', trigger: 'blur' },
  ],
  cover: [{ type: 'url', message: '请输入有效的图片链接', trigger: 'blur' }],
  priority: [{ type: 'number', min: 0, max: 99, message: '优先级范围为 0-99', trigger: 'blur' }],
}

const syncForm = (app: API.AppVO) => {
  formData.appName = app.appName || ''
  formData.cover = app.cover || ''
  formData.priority = app.priority ?? 0
  formData.initPrompt = app.initPrompt || ''
  formData.codeGenType = app.codeGenType || ''
  formData.deployKey = app.deployKey || ''
}

const fetchAppInfo = async () => {
  // 应用 ID 为 Long 雪花 ID，必须以字符串透传，避免 Number 精度丢失
  const id = String(route.params.id ?? '')
  if (!/^\d+$/.test(id)) {
    message.error('应用不存在')
    await router.replace('/')
    return
  }

  loading.value = true
  try {
    const res = await getAppVoById({ id })
    if (res.data.code !== 0 || !res.data.data) {
      message.error(res.data.message || '获取应用信息失败')
      await router.replace('/')
      return
    }

    appInfo.value = res.data.data
    if (!isAdmin.value && appInfo.value.userId !== loginUserStore.loginUser.id) {
      message.error('你没有权限编辑该应用')
      await router.replace('/')
      return
    }
    syncForm(appInfo.value)
  } catch (error) {
    console.error('获取应用信息失败：', error)
    message.error('获取应用信息失败')
    await router.replace('/')
  } finally {
    loading.value = false
  }
}

const handleSubmit = async () => {
  if (!appInfo.value?.id) return
  submitting.value = true
  try {
    const res = isAdmin.value
      ? await updateAppByAdmin({
          id: appInfo.value.id,
          appName: formData.appName,
          cover: formData.cover,
          priority: formData.priority,
        })
      : await updateApp({ id: appInfo.value.id, appName: formData.appName })

    if (res.data.code === 0) {
      message.success('修改成功')
      await fetchAppInfo()
    } else {
      message.error(res.data.message || '修改失败')
    }
  } catch (error) {
    console.error('修改应用失败：', error)
    message.error('修改失败，请稍后重试')
  } finally {
    submitting.value = false
  }
}

const resetForm = () => {
  if (appInfo.value) syncForm(appInfo.value)
  formRef.value?.clearValidate()
}

const goToChat = () => {
  if (appInfo.value?.id) router.push(`/app/chat/${appInfo.value.id}`)
}

const openPreview = () => {
  if (!appInfo.value) return
  if (appInfo.value.deployKey) {
    window.open(getDeployUrl(appInfo.value.deployKey), '_blank')
    return
  }
  if (appInfo.value.id && appInfo.value.codeGenType) {
    window.open(getStaticPreviewUrl(appInfo.value.codeGenType, String(appInfo.value.id)), '_blank')
  }
}

onMounted(fetchAppInfo)
</script>

<style scoped>
.edit-grid {
  display: grid;
  grid-template-columns: minmax(0, 1.35fr) minmax(280px, 0.8fr);
  gap: 20px;
  align-items: start;
}

.panel {
  padding: 22px;
}

.panel-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 18px;
}

.panel-header h2 {
  margin: 0;
  font-size: 16px;
  font-weight: 700;
}

.panel-tip {
  font-size: 12px;
  color: var(--cg-text-secondary);
}

.cover-preview {
  margin-top: 10px;
  padding: 10px;
  border: 1px dashed var(--cg-border);
  border-radius: 10px;
  background: #fafbff;
}

.cover-preview img {
  display: block;
  width: 100%;
  max-height: 160px;
  object-fit: cover;
  border-radius: 8px;
}

.field-tip {
  margin-top: 4px;
  font-size: 12px;
  color: #94a3b8;
}

.form-actions {
  display: flex;
  gap: 10px;
  margin-top: 8px;
}

.side {
  display: flex;
  flex-direction: column;
  gap: 20px;
}

.side :deep(.ant-descriptions-item-label) {
  width: 88px;
  color: var(--cg-text-secondary);
}

.cover-box {
  width: 100%;
  aspect-ratio: 4 / 3;
  border-radius: 12px;
  overflow: hidden;
  background: var(--cg-primary-soft);
}

.cover-box img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.cover-fallback {
  width: 100%;
  height: 100%;
  display: flex;
  align-items: center;
  justify-content: center;
  background: var(--cg-gradient);
  color: #fff;
  font-size: 56px;
  font-weight: 800;
}

@media (max-width: 900px) {
  .edit-grid {
    grid-template-columns: 1fr;
  }
}
</style>
