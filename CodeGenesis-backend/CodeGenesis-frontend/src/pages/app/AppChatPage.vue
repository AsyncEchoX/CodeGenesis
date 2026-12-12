<template>
  <div class="chat-page">
    <div class="chat-toolbar">
      <div class="toolbar-left">
        <a-button type="text" class="back-btn" @click="goHome">
          <ArrowLeftOutlined />
        </a-button>
        <div class="app-heading">
          <h1>{{ appInfo?.appName || '应用对话' }}</h1>
          <div class="app-sub">
            <a-tag v-if="appInfo?.codeGenType" class="type-tag" :bordered="false">
              {{ formatCodeGenType(appInfo.codeGenType) }}
            </a-tag>
            <span class="deploy-state" :class="{ online: !!appInfo?.deployKey }">
              <span class="dot"></span>
              {{ appInfo?.deployKey ? '已部署' : '未部署' }}
            </span>
          </div>
        </div>
      </div>

      <div class="toolbar-actions">
        <a-button @click="appDetailVisible = true">
          <InfoCircleOutlined />
          应用详情
        </a-button>
        <a-button :disabled="!isOwner" :loading="downloading" @click="downloadCode">
          <DownloadOutlined />
          下载代码
        </a-button>
        <a-button type="primary" :disabled="!isOwner" :loading="deploying" @click="deployApp">
          <CloudUploadOutlined />
          部署
        </a-button>
      </div>
    </div>

    <div class="chat-main">
      <section class="chat-panel">
        <div ref="messagesContainer" class="messages">
          <div v-if="hasMoreHistory" class="load-more">
            <a-button type="link" size="small" :loading="loadingHistory" @click="loadMoreHistory">
              加载更多历史消息
            </a-button>
          </div>

          <a-empty
            v-if="!messages.length && !isGenerating"
            class="chat-empty"
            description="描述你的需求，CodeGenesis 会为你生成应用"
          />

          <div v-for="(item, index) in messages" :key="index" class="message-row" :class="item.type">
            <div v-if="item.type === 'ai'" class="avatar ai-avatar">C</div>
            <div class="bubble">
              <MarkdownRenderer v-if="item.type === 'ai' && item.content" :content="item.content" />
              <p v-else-if="item.type === 'user'" class="user-text">{{ item.content }}</p>
              <div v-if="item.loading" class="thinking">
                <a-spin size="small" />
                <span>CodeGenesis 正在生成应用...</span>
              </div>
            </div>
            <div v-if="item.type === 'user'" class="avatar user-avatar">
              <img
                v-if="loginUserStore.loginUser.userAvatar"
                :src="loginUserStore.loginUser.userAvatar"
                alt="avatar"
              />
              <span v-else>{{ userInitial }}</span>
            </div>
          </div>
        </div>

        <div v-if="selectedElementInfo" class="selected-element">
          <div class="selected-head">
            <span class="selected-title">
              已选中 {{ selectedElementInfo.tagName.toLowerCase() }}
              <code v-if="selectedElementInfo.id">#{{ selectedElementInfo.id }}</code>
            </span>
            <a-button type="text" size="small" @click="clearSelectedElement">
              <CloseOutlined />
            </a-button>
          </div>
          <div class="selected-body">
            <p v-if="selectedElementInfo.textContent" class="selected-line">
              内容：{{ selectedElementInfo.textContent.slice(0, 60) }}
            </p>
            <p v-if="selectedElementInfo.pagePath" class="selected-line">
              页面：{{ selectedElementInfo.pagePath }}
            </p>
            <p class="selected-line">
              选择器：<code>{{ selectedElementInfo.selector }}</code>
            </p>
          </div>
        </div>

        <div class="composer">
          <a-textarea
            v-model:value="userInput"
            class="composer-input"
            :rows="3"
            :maxlength="1000"
            :disabled="isGenerating || !isOwner"
            :placeholder="composerPlaceholder"
            @keydown.enter.exact.prevent="sendMessage"
          />
          <div class="composer-actions">
            <span class="composer-hint">
              {{ isOwner ? 'Enter 发送 · Shift + Enter 换行' : '只能在自己的应用下对话' }}
            </span>
            <a-button
              type="primary"
              :loading="isGenerating"
              :disabled="!isOwner || isGenerating"
              @click="sendMessage"
            >
              <SendOutlined />
              发送
            </a-button>
          </div>
        </div>
      </section>

      <section class="preview-panel">
        <div class="preview-header">
          <div class="preview-title">
            <span class="preview-dot"></span>
            实时预览
          </div>
          <div class="preview-actions">
            <a-button
              v-if="isOwner && previewUrl"
              type="text"
              size="small"
              :class="{ 'edit-active': isEditMode }"
              @click="toggleEditMode"
            >
              <EditOutlined />
              {{ isEditMode ? '退出编辑' : '编辑模式' }}
            </a-button>
            <a-button type="text" size="small" :disabled="!previewUrl" @click="refreshPreview">
              <ReloadOutlined />
              刷新
            </a-button>
            <a-button type="text" size="small" :disabled="!previewUrl" @click="openInNewTab">
              <ExportOutlined />
              新窗口
            </a-button>
          </div>
        </div>

        <div class="preview-body">
          <div v-if="isGenerating" class="preview-state">
            <a-spin size="large" />
            <p>正在生成应用，请稍候...</p>
          </div>
          <div v-else-if="!previewUrl" class="preview-state">
            <GlobalOutlined class="preview-icon" />
            <p v-if="previewError">{{ previewError }}</p>
            <p v-else>应用生成完成后，将在这里实时预览</p>
            <a-button v-if="previewError" size="small" @click="refreshPreview">重新检查</a-button>
          </div>
          <iframe
            v-else
            :src="previewUrl"
            class="preview-frame"
            frameborder="0"
            @load="onIframeLoad"
          ></iframe>
        </div>
      </section>
    </div>

    <AppDetailModal
      v-model:open="appDetailVisible"
      :app="appInfo"
      :show-actions="isOwner || isAdmin"
      @edit="editApp"
      @delete="deleteApp"
    />

    <DeploySuccessModal
      v-model:open="deployModalVisible"
      :deploy-url="deployUrl"
      @open-site="openDeployedSite"
    />
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, onMounted, onUnmounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { message } from 'ant-design-vue'
import {
  ArrowLeftOutlined,
  CloudUploadOutlined,
  CloseOutlined,
  DownloadOutlined,
  EditOutlined,
  ExportOutlined,
  GlobalOutlined,
  InfoCircleOutlined,
  ReloadOutlined,
  SendOutlined,
} from '@ant-design/icons-vue'
import MarkdownRenderer from '@/components/MarkdownRenderer.vue'
import AppDetailModal from '@/components/AppDetailModal.vue'
import DeploySuccessModal from '@/components/DeploySuccessModal.vue'
import { useLoginUserStore } from '@/stores/loginUser'
import {
  deleteApp as deleteAppApi,
  deployApp as deployAppApi,
  getAppVoById,
} from '@/api/appController'
import { listAppChatHistory } from '@/api/chatHistoryController'
import { CodeGenTypeEnum, formatCodeGenType } from '@/utils/codeGenTypes'
import { API_BASE_URL, getStaticPreviewUrl } from '@/config/env'
import { VisualEditor, type ElementInfo } from '@/utils/visualEditor'
import request from '@/request'

interface ChatMessage {
  type: 'user' | 'ai'
  content: string
  loading?: boolean
  createTime?: string
}

const route = useRoute()
const router = useRouter()
const loginUserStore = useLoginUserStore()

const appId = ref<string>()
const appInfo = ref<API.AppVO>()

const messages = ref<ChatMessage[]>([])
const userInput = ref('')
const isGenerating = ref(false)
const messagesContainer = ref<HTMLElement>()

const loadingHistory = ref(false)
const hasMoreHistory = ref(false)
const lastCreateTime = ref<string>()
const historyLoaded = ref(false)

const previewUrl = ref('')
const previewError = ref('')
const deploying = ref(false)
const downloading = ref(false)
const deployModalVisible = ref(false)
const deployUrl = ref('')
const appDetailVisible = ref(false)

const isEditMode = ref(false)
const selectedElementInfo = ref<ElementInfo | null>(null)
const visualEditor = new VisualEditor({
  onElementSelected: (info: ElementInfo) => {
    selectedElementInfo.value = info
  },
})

const isOwner = computed(() => {
  return !!appInfo.value?.userId && appInfo.value.userId === loginUserStore.loginUser.id
})

const isAdmin = computed(() => loginUserStore.loginUser.userRole === 'admin')

const userInitial = computed(() => {
  const name = loginUserStore.loginUser.userName || loginUserStore.loginUser.userAccount || 'U'
  return name.charAt(0).toUpperCase()
})

const composerPlaceholder = computed(() => {
  if (selectedElementInfo.value) {
    return `正在编辑 ${selectedElementInfo.value.tagName.toLowerCase()} 元素，描述你想要的修改`
  }
  return '描述你想要的应用，越详细生成效果越好'
})

const scrollToBottom = () => {
  if (messagesContainer.value) {
    messagesContainer.value.scrollTop = messagesContainer.value.scrollHeight
  }
}

const toMessageType = (messageType?: string): 'user' | 'ai' => {
  return messageType === 'user' ? 'user' : 'ai'
}

const loadChatHistory = async (loadMore = false) => {
  if (!appId.value || loadingHistory.value) return
  loadingHistory.value = true
  try {
    const res = await listAppChatHistory({
      appId: appId.value,
      pageSize: 10,
      lastCreateTime: loadMore ? lastCreateTime.value : undefined,
    })
    if (res.data.code === 0 && res.data.data) {
      const records = res.data.data.records ?? []
      const history: ChatMessage[] = records
        .map((item) => ({
          type: toMessageType(item.messageType),
          content: item.message || '',
          createTime: item.createTime,
        }))
        .reverse()

      if (loadMore) {
        messages.value.unshift(...history)
      } else {
        messages.value = history
      }

      lastCreateTime.value = records[records.length - 1]?.createTime
      hasMoreHistory.value = records.length === 10
      historyLoaded.value = true
    }
  } catch (error) {
    console.error('加载对话历史失败：', error)
    message.error('加载对话历史失败')
  } finally {
    loadingHistory.value = false
  }
}

const loadMoreHistory = () => loadChatHistory(true)

const updatePreview = async () => {
  if (!appId.value) return
  const type = appInfo.value?.codeGenType || CodeGenTypeEnum.HTML
  const base = getStaticPreviewUrl(type, String(appId.value))
  const url = `${base}${base.includes('?') ? '&' : '?'}t=${Date.now()}`
  // Vue 工程项目需要 dist 构建产物，先探测资源是否可用，避免 iframe 展示空白页
  if (type === CodeGenTypeEnum.VUE_PROJECT) {
    try {
      const res = await fetch(url, { credentials: 'include' })
      if (!res.ok) {
        previewUrl.value = ''
        previewError.value = '预览尚未就绪：Vue 项目构建失败或仍在构建中，请检查后端 npm 环境后重试'
        return
      }
    } catch (error) {
      console.error('检查预览资源失败：', error)
      previewUrl.value = ''
      previewError.value = '预览加载失败，请稍后重试'
      return
    }
  }
  previewError.value = ''
  previewUrl.value = url
}

const fetchAppInfo = async () => {
  // 应用 ID 为 Long 雪花 ID，必须以字符串透传，避免 Number 精度丢失
  const id = String(route.params.id ?? '')
  if (!/^\d+$/.test(id)) {
    message.error('应用不存在')
    await router.replace('/')
    return
  }
  appId.value = id

  try {
    const res = await getAppVoById({ id })
    if (res.data.code !== 0 || !res.data.data) {
      message.error(res.data.message || '获取应用信息失败')
      await router.replace('/')
      return
    }
    appInfo.value = res.data.data

    await loadChatHistory()

    if (messages.value.length >= 2 || appInfo.value.deployKey) {
      updatePreview()
    }

    if (appInfo.value.initPrompt && isOwner.value && messages.value.length === 0 && historyLoaded.value) {
      await sendInitialMessage(appInfo.value.initPrompt)
    }
  } catch (error) {
    console.error('获取应用信息失败：', error)
    message.error('获取应用信息失败')
    await router.replace('/')
  }
}

const generateCode = async (content: string, aiMessageIndex: number) => {
  let source: EventSource | null = null
  let finished = false

  const finish = () => {
    finished = true
    isGenerating.value = false
    source?.close()
  }

  try {
    const baseURL = request.defaults.baseURL || API_BASE_URL
    const params = new URLSearchParams({ appId: String(appId.value ?? ''), message: content })
    source = new EventSource(`${baseURL}/app/chat/gen/code?${params.toString()}`, {
      withCredentials: true,
    })

    let fullContent = ''

    source.onmessage = (event) => {
      if (finished) return
      try {
        const parsed = JSON.parse(event.data)
        if (parsed?.d !== undefined && parsed?.d !== null) {
          fullContent += parsed.d
          messages.value[aiMessageIndex].content = fullContent
          messages.value[aiMessageIndex].loading = false
          scrollToBottom()
        }
      } catch (error) {
        console.error('解析流式消息失败：', error)
      }
    }

    source.addEventListener('done', () => {
      if (finished) return
      finish()
      setTimeout(async () => {
        await fetchAppInfo()
        updatePreview()
      }, 800)
    })

    source.addEventListener('business-error', (event: MessageEvent) => {
      if (finished) return
      let errorText = '生成过程中出现错误'
      try {
        const payload = JSON.parse(event.data)
        errorText = payload?.message || errorText
      } catch {
        // 忽略解析失败
      }
      messages.value[aiMessageIndex].content = `生成失败：${errorText}`
      messages.value[aiMessageIndex].loading = false
      message.error(errorText)
      finish()
    })

    source.onerror = () => {
      if (finished || !isGenerating.value) return
      if (source?.readyState === EventSource.CONNECTING) {
        finish()
        setTimeout(async () => {
          await fetchAppInfo()
          updatePreview()
        }, 800)
      } else {
        messages.value[aiMessageIndex].loading = false
        message.error('连接已断开，请重试')
        finish()
      }
    }
  } catch (error) {
    console.error('创建流式连接失败：', error)
    messages.value[aiMessageIndex].loading = false
    message.error('生成失败，请重试')
    finish()
  }
}

const sendInitialMessage = async (prompt: string) => {
  messages.value.push({ type: 'user', content: prompt })
  const aiMessageIndex = messages.value.length
  messages.value.push({ type: 'ai', content: '', loading: true })
  await nextTick()
  scrollToBottom()
  isGenerating.value = true
  await generateCode(prompt, aiMessageIndex)
}

const sendMessage = async () => {
  if (!isOwner.value || isGenerating.value) return
  const text = userInput.value.trim()
  if (!text) {
    message.warning('请先输入需求描述')
    return
  }

  let finalMessage = text
  if (selectedElementInfo.value) {
    const info = selectedElementInfo.value
    finalMessage += `\n\n选中元素信息：\n- 页面路径: ${info.pagePath || '当前页面'}\n- 标签: ${info.tagName.toLowerCase()}\n- 选择器: ${info.selector}`
    if (info.textContent) {
      finalMessage += `\n- 当前内容: ${info.textContent.slice(0, 100)}`
    }
  }

  userInput.value = ''
  messages.value.push({ type: 'user', content: finalMessage })

  const aiMessageIndex = messages.value.length
  messages.value.push({ type: 'ai', content: '', loading: true })
  await nextTick()
  scrollToBottom()

  if (selectedElementInfo.value) {
    clearSelectedElement()
    if (isEditMode.value) toggleEditMode()
  }

  isGenerating.value = true
  await generateCode(finalMessage, aiMessageIndex)
}

const downloadCode = async () => {
  if (!appId.value) return
  downloading.value = true
  try {
    const baseURL = request.defaults.baseURL || ''
    const response = await fetch(`${baseURL}/app/download/${appId.value}`, {
      method: 'GET',
      credentials: 'include',
    })
    const contentType = response.headers.get('Content-Type') || ''
    // 后端业务异常统一以 HTTP 200 + JSON 返回，需识别 JSON 错误体，避免把错误信息保存成 ZIP
    if (!response.ok || contentType.includes('application/json')) {
      const errorResult = contentType.includes('application/json')
        ? await response.json().catch(() => null)
        : null
      throw new Error(errorResult?.message || `下载失败：${response.status}`)
    }

    const disposition = response.headers.get('Content-Disposition')
    const fileName = disposition?.match(/filename="(.+)"/)?.[1] || `app-${appId.value}.zip`
    const blob = await response.blob()
    const url = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = url
    link.download = fileName
    link.click()
    URL.revokeObjectURL(url)
    message.success('代码下载成功')
  } catch (error) {
    console.error('下载代码失败：', error)
    message.error(error instanceof Error ? error.message : '下载失败，请稍后重试')
  } finally {
    downloading.value = false
  }
}

const deployApp = async () => {
  if (!appId.value) return
  deploying.value = true
  try {
    const res = await deployAppApi({ appId: appId.value })
    if (res.data.code === 0 && res.data.data) {
      deployUrl.value = res.data.data
      deployModalVisible.value = true
      message.success('部署成功')
      await fetchAppInfo()
    } else {
      message.error(res.data.message || '部署失败')
    }
  } catch (error) {
    console.error('部署失败：', error)
    message.error('部署失败，请稍后重试')
  } finally {
    deploying.value = false
  }
}

const openDeployedSite = () => {
  if (deployUrl.value) window.open(deployUrl.value, '_blank')
}

const openInNewTab = () => {
  if (previewUrl.value) window.open(previewUrl.value, '_blank')
}

const refreshPreview = () => updatePreview()

const onIframeLoad = () => {
  const iframe = document.querySelector('.preview-frame') as HTMLIFrameElement | null
  if (iframe) {
    visualEditor.init(iframe)
    visualEditor.onIframeLoad()
  }
}

const toggleEditMode = () => {
  if (!previewUrl.value) {
    message.warning('请等待页面加载完成')
    return
  }
  isEditMode.value = visualEditor.toggleEditMode()
}

const clearSelectedElement = () => {
  selectedElementInfo.value = null
  visualEditor.clearSelection()
}

const editApp = () => {
  if (appInfo.value?.id) router.push(`/app/edit/${appInfo.value.id}`)
}

const deleteApp = async () => {
  if (!appInfo.value?.id) return
  try {
    const res = await deleteAppApi({ id: appInfo.value.id })
    if (res.data.code === 0) {
      message.success('删除成功')
      appDetailVisible.value = false
      await router.push('/')
    } else {
      message.error(res.data.message || '删除失败')
    }
  } catch (error) {
    console.error('删除应用失败：', error)
    message.error('删除失败')
  }
}

const goHome = () => router.push('/')

const handleIframeMessage = (event: MessageEvent) => {
  visualEditor.handleIframeMessage(event)
}

onMounted(() => {
  fetchAppInfo()
  window.addEventListener('message', handleIframeMessage)
})

onUnmounted(() => {
  window.removeEventListener('message', handleIframeMessage)
})
</script>

<style scoped>
.chat-page {
  display: flex;
  flex-direction: column;
  height: calc(100vh - 64px);
  padding: 16px 20px 20px;
  gap: 14px;
  background: var(--cg-bg);
}

.chat-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  padding: 12px 16px;
  background: #fff;
  border: 1px solid var(--cg-border);
  border-radius: 14px;
  flex-shrink: 0;
}

.toolbar-left {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}

.back-btn {
  font-size: 16px;
}

.app-heading {
  min-width: 0;
}

.app-heading h1 {
  margin: 0;
  font-size: 17px;
  font-weight: 700;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.app-sub {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-top: 3px;
}

.type-tag {
  margin: 0;
  background: var(--cg-primary-soft);
  color: var(--cg-primary);
  font-size: 11px;
  line-height: 18px;
}

.deploy-state {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  font-size: 12px;
  color: var(--cg-text-secondary);
}

.deploy-state .dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: #cbd5e1;
}

.deploy-state.online .dot {
  background: #10b981;
}

.toolbar-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

.chat-main {
  flex: 1;
  min-height: 0;
  display: grid;
  grid-template-columns: minmax(320px, 5fr) minmax(0, 7fr);
  gap: 14px;
}

.chat-panel,
.preview-panel {
  display: flex;
  flex-direction: column;
  min-height: 0;
  background: #fff;
  border: 1px solid var(--cg-border);
  border-radius: 14px;
  overflow: hidden;
}

.messages {
  flex: 1;
  min-height: 0;
  overflow-y: auto;
  padding: 18px 16px;
  display: flex;
  flex-direction: column;
  gap: 16px;
  scroll-behavior: smooth;
}

.load-more {
  text-align: center;
}

.chat-empty {
  margin-top: 40px;
}

.message-row {
  display: flex;
  gap: 10px;
  align-items: flex-start;
}

.message-row.user {
  justify-content: flex-end;
}

.avatar {
  width: 30px;
  height: 30px;
  border-radius: 50%;
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 13px;
  font-weight: 700;
  color: #fff;
  overflow: hidden;
  background: var(--cg-gradient);
}

.user-avatar {
  background: linear-gradient(135deg, #0ea5e9, #6366f1);
}

.user-avatar img {
  width: 100%;
  height: 100%;
  object-fit: cover;
}

.bubble {
  max-width: 82%;
  padding: 10px 14px;
  border-radius: 12px;
  background: #f6f7fb;
  color: var(--cg-text);
  font-size: 14px;
  line-height: 1.6;
  overflow-wrap: anywhere;
}

.message-row.user .bubble {
  background: var(--cg-primary);
  color: #fff;
  border-bottom-right-radius: 4px;
}

.message-row.ai .bubble {
  border-bottom-left-radius: 4px;
}

.user-text {
  margin: 0;
  white-space: pre-wrap;
}

.thinking {
  display: flex;
  align-items: center;
  gap: 8px;
  color: var(--cg-text-secondary);
  font-size: 13px;
}

.selected-element {
  margin: 0 16px 8px;
  padding: 10px 12px;
  border: 1px solid #c7d2fe;
  border-radius: 10px;
  background: #f5f7ff;
}

.selected-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.selected-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--cg-primary);
}

.selected-title code {
  margin-left: 4px;
  color: #0284c7;
}

.selected-body {
  margin-top: 4px;
}

.selected-line {
  margin: 2px 0;
  font-size: 12px;
  color: var(--cg-text-secondary);
  overflow-wrap: anywhere;
}

.selected-line code {
  background: #fff;
  border: 1px solid var(--cg-border);
  border-radius: 4px;
  padding: 1px 4px;
  color: #4338ca;
}

.composer {
  border-top: 1px solid var(--cg-border);
  padding: 12px 14px 14px;
  background: #fff;
}

.composer-input {
  resize: none;
  border-radius: 10px;
}

.composer-actions {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-top: 10px;
}

.composer-hint {
  font-size: 12px;
  color: #94a3b8;
}

.preview-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 14px;
  border-bottom: 1px solid var(--cg-border);
  flex-shrink: 0;
}

.preview-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 14px;
  font-weight: 600;
}

.preview-dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: #10b981;
  box-shadow: 0 0 0 3px rgba(16, 185, 129, 0.15);
}

.preview-actions {
  display: flex;
  align-items: center;
  gap: 2px;
}

.edit-active {
  color: #10b981;
}

.preview-body {
  flex: 1;
  min-height: 0;
  position: relative;
  background: #f8fafc;
}

.preview-frame {
  width: 100%;
  height: 100%;
  border: none;
  background: #fff;
}

.preview-state {
  height: 100%;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  color: var(--cg-text-secondary);
  font-size: 14px;
}

.preview-icon {
  font-size: 40px;
  color: #c7d2fe;
}

@media (max-width: 1024px) {
  .chat-main {
    grid-template-columns: 1fr;
    grid-template-rows: 1fr 1fr;
  }

  .chat-toolbar {
    flex-wrap: wrap;
  }
}

@media (max-width: 768px) {
  .chat-page {
    padding: 10px;
    height: auto;
    min-height: calc(100vh - 64px);
  }

  .chat-main {
    grid-template-rows: 62vh 70vh;
  }

  .toolbar-actions {
    flex-wrap: wrap;
  }

  .bubble {
    max-width: 88%;
  }
}
</style>
