<template>
  <div id="appChatPage">
    <!-- 顶部工作台工具栏 -->
    <div class="header-bar" aria-label="应用操作">
      <div class="header-left">
        <a-tooltip title="返回首页">
          <a-button type="text" class="back-btn" aria-label="返回首页" @click="goHome">
            <template #icon>
              <ArrowLeftOutlined />
            </template>
          </a-button>
        </a-tooltip>
        <div class="header-divider" />
        <h1 class="app-name" :title="appInfo?.appName || '网站生成器'">
          {{ appInfo?.appName || '网站生成器' }}
        </h1>
        <a-tag v-if="appInfo?.codeGenType" class="code-gen-type-tag">
          {{ formatCodeGenType(appInfo.codeGenType) }}
        </a-tag>
      </div>
      <div class="header-right">
        <a-button type="default" aria-label="应用详情" @click="showAppDetail">
          <template #icon>
            <InfoCircleOutlined />
          </template>
          <span class="btn-label">应用详情</span>
        </a-button>
        <a-button
          type="default"
          aria-label="下载代码"
          @click="downloadCode"
          :loading="downloading"
          :disabled="!isOwner"
        >
          <template #icon>
            <DownloadOutlined />
          </template>
          <span class="btn-label">下载代码</span>
        </a-button>
        <a-button type="primary" @click="deployApp" :loading="deploying">
          <template #icon>
            <CloudUploadOutlined />
          </template>
          部署
        </a-button>
      </div>
    </div>

    <!-- 双栏工作台主体 -->
    <div class="workspace-switch" role="group" aria-label="切换工作区">
      <button type="button" :aria-pressed="activePane === 'chat'" @click="activePane = 'chat'">
        <MessageOutlined /> 对话
      </button>
      <button
        type="button"
        :aria-pressed="activePane === 'preview'"
        @click="activePane = 'preview'"
      >
        <DesktopOutlined /> 预览
      </button>
    </div>
    <div class="main-content" :data-pane="activePane">
      <!-- 左侧对话区域 -->
      <section class="chat-section">
        <div class="panel-header">
          <span class="panel-title"><MessageOutlined /> AI 对话</span>
          <span
            role="status"
            class="status-indicator"
            :class="{ 'status-indicator--busy': isGenerating }"
          >
            <span class="status-dot" />
            {{ isGenerating ? '生成中' : '就绪' }}
          </span>
        </div>

        <!-- 消息列表 -->
        <div class="messages-container" ref="messagesContainer" role="log" aria-label="对话内容">
          <a-skeleton v-if="!messages.length && loadingHistory" active :paragraph="{ rows: 3 }" />
          <a-alert v-if="historyFailed" type="error" show-icon message="对话记录加载失败">
            <template #action
              ><a-button
                size="small"
                @click="messages.length ? loadMoreHistory() : fetchAppInfo()"
                :loading="loadingHistory"
                >重试</a-button
              ></template
            >
          </a-alert>
          <!-- 加载更多历史 -->
          <div v-if="hasMoreHistory" class="load-more-container">
            <a-button type="link" @click="loadMoreHistory" :loading="loadingHistory" size="small">
              加载更多历史消息
            </a-button>
          </div>

          <div v-if="messages.length === 0 && historyLoaded" class="chat-empty-hint">
            <p>发送需求描述，AI 将为你生成并实时预览网页应用。</p>
          </div>

          <div v-for="(msg, index) in messages" :key="index" class="message-item">
            <div v-if="msg.type === 'user'" class="user-message">
              <div class="message-content">{{ msg.content }}</div>
              <div class="message-avatar">
                <a-avatar :src="loginUserStore.loginUser.userAvatar" :size="32" class="avatar-user">
                  {{ loginUserStore.loginUser.userName?.charAt(0) || 'U' }}
                </a-avatar>
              </div>
            </div>
            <div v-else class="ai-message">
              <div class="message-avatar">
                <a-avatar src="/logo.svg" :size="32" class="avatar-ai" />
              </div>
              <div class="message-content">
                <MarkdownRenderer v-if="msg.content" :content="msg.content" />
                <div v-if="msg.loading" class="loading-indicator">
                  <a-spin size="small" />
                  <span>AI 正在思考并生成代码...</span>
                </div>
              </div>
            </div>
          </div>
        </div>

        <!-- 选中元素信息展示 -->
        <a-alert
          v-if="selectedElementInfo"
          class="selected-element-alert"
          type="info"
          closable
          @close="clearSelectedElement"
        >
          <template #message>
            <div class="selected-element-info">
              <div class="element-header">
                <span class="element-tag">
                  选中元素：&lt;{{ selectedElementInfo.tagName.toLowerCase() }}&gt;
                </span>
                <span v-if="selectedElementInfo.id" class="element-id">
                  #{{ selectedElementInfo.id }}
                </span>
                <span v-if="selectedElementInfo.className" class="element-class">
                  .{{ selectedElementInfo.className.split(' ').filter(Boolean).join('.') }}
                </span>
              </div>
              <div class="element-details">
                <div v-if="selectedElementInfo.textContent" class="element-item">
                  内容：{{ selectedElementInfo.textContent.substring(0, 50) }}
                  {{ selectedElementInfo.textContent.length > 50 ? '...' : '' }}
                </div>
                <div v-if="selectedElementInfo.pagePath" class="element-item">
                  页面路径：{{ selectedElementInfo.pagePath }}
                </div>
                <div class="element-item">
                  选择器：
                  <code class="element-selector-code">{{ selectedElementInfo.selector }}</code>
                </div>
              </div>
            </div>
          </template>
        </a-alert>

        <!-- 底部输入区 -->
        <div class="input-container">
          <div class="input-wrapper">
            <a-tooltip v-if="!isOwner" title="无法在别人的作品下对话哦~" placement="top">
              <a-textarea
                v-model:value="userInput"
                :placeholder="getInputPlaceholder()"
                :auto-size="{ minRows: 3, maxRows: 5 }"
                :maxlength="1000"
                :bordered="false"
                @keydown.enter.exact="handleSendKey"
                :disabled="isGenerating || !isOwner"
                aria-label="对话输入"
                class="chat-textarea"
              />
            </a-tooltip>
            <a-textarea
              v-else
              v-model:value="userInput"
              :placeholder="getInputPlaceholder()"
              :auto-size="{ minRows: 3, maxRows: 5 }"
              :maxlength="1000"
              :bordered="false"
              @keydown.enter.exact="handleSendKey"
              :disabled="isGenerating"
              aria-label="对话输入"
              class="chat-textarea"
            />
            <div class="input-actions">
              <span class="input-hint">{{
                isOwner ? 'Enter 发送，Shift + Enter 换行' : '仅应用作者可对话'
              }}</span>
              <a-button
                type="primary"
                @click="sendMessage"
                :loading="isGenerating"
                :disabled="!isOwner || !userInput.trim()"
              >
                <template #icon>
                  <SendOutlined />
                </template>
                发送
              </a-button>
            </div>
          </div>
        </div>
      </section>

      <!-- 右侧实时预览区 -->
      <section class="preview-section">
        <div class="preview-header">
          <div class="preview-title-group">
            <DesktopOutlined />
            <h3>实时预览</h3>
            <span v-if="isEditMode" class="edit-mode-badge">编辑模式已开启</span>
          </div>
          <div class="preview-actions">
            <a-button
              v-if="isOwner && previewUrl"
              size="small"
              :type="isEditMode ? 'primary' : 'default'"
              @click="toggleEditMode"
              :class="{ 'edit-mode-active': isEditMode }"
            >
              <template #icon>
                <EditOutlined />
              </template>
              {{ isEditMode ? '退出编辑' : '编辑模式' }}
            </a-button>
            <a-button v-if="previewUrl" size="small" @click="openInNewTab">
              <template #icon>
                <ExportOutlined />
              </template>
              新窗口
            </a-button>
          </div>
        </div>

        <div class="preview-content">
          <div v-if="!previewUrl && !isGenerating" class="preview-placeholder">
            <div class="placeholder-icon-box">
              <GlobalOutlined />
            </div>
            <h4>等待生成预览</h4>
            <p>网站文件生成完成后将在这里自动展示</p>
          </div>
          <div v-else-if="isGenerating" class="preview-loading">
            <a-spin size="large" />
            <p>正在生成网站并构建预览...</p>
          </div>
          <iframe
            v-else
            :src="previewUrl"
            class="preview-iframe"
            title="应用实时预览"
            frameborder="0"
            @load="onIframeLoad"
          />
        </div>
      </section>
    </div>

    <!-- 应用详情弹窗 -->
    <AppDetailModal
      v-model:open="appDetailVisible"
      :app="appInfo"
      :show-actions="isOwner || isAdmin"
      @edit="editApp"
      @delete="deleteApp"
    />

    <!-- 部署成功弹窗 -->
    <DeploySuccessModal
      v-model:open="deployModalVisible"
      :deploy-url="deployUrl"
      @open-site="openDeployedSite"
    />
  </div>
</template>

<script setup lang="ts">
import { ref, onMounted, nextTick, onUnmounted, computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { message } from 'ant-design-vue'
import { useLoginUserStore } from '@/stores/loginUser'
import {
  getAppVoById,
  deployApp as deployAppApi,
  deleteApp as deleteAppApi,
} from '@/api/appController'
import { listAppChatHistory } from '@/api/chatHistoryController'
import { CodeGenTypeEnum, formatCodeGenType } from '@/utils/codeGenTypes'
import request from '@/request'

import MarkdownRenderer from '@/components/MarkdownRenderer.vue'
import AppDetailModal from '@/components/AppDetailModal.vue'
import DeploySuccessModal from '@/components/DeploySuccessModal.vue'
import { API_BASE_URL, getStaticPreviewUrl } from '@/config/env'
import { VisualEditor, type ElementInfo } from '@/utils/visualEditor'

import {
  ArrowLeftOutlined,
  MessageOutlined,
  DesktopOutlined,
  CloudUploadOutlined,
  SendOutlined,
  ExportOutlined,
  InfoCircleOutlined,
  DownloadOutlined,
  EditOutlined,
  GlobalOutlined,
} from '@ant-design/icons-vue'

const route = useRoute()
const router = useRouter()
const loginUserStore = useLoginUserStore()

// 应用信息
const appInfo = ref<API.AppVO>()
const appId = ref<string>('')

// 对话相关
interface Message {
  type: 'user' | 'ai'
  content: string
  loading?: boolean
  createTime?: string
}

const activePane = ref<'chat' | 'preview'>('chat')
const historyFailed = ref(false)
const messages = ref<Message[]>([])
const userInput = ref('')
const isGenerating = ref(false)
const messagesContainer = ref<HTMLElement>()

// 对话历史相关
const loadingHistory = ref(false)
const hasMoreHistory = ref(false)
const lastCreateTime = ref<string>()
const historyLoaded = ref(false)

// 预览相关
const previewUrl = ref('')
const previewReady = ref(false)

// 部署相关
const deploying = ref(false)
const deployModalVisible = ref(false)
const deployUrl = ref('')

// 下载相关
const downloading = ref(false)

// 可视化编辑相关
const isEditMode = ref(false)
const selectedElementInfo = ref<ElementInfo | null>(null)
const visualEditor = new VisualEditor({
  onElementSelected: (elementInfo: ElementInfo) => {
    selectedElementInfo.value = elementInfo
    if (elementInfo) activePane.value = 'chat'
  },
})

// 权限相关
const isOwner = computed(() => {
  return appInfo.value?.userId === loginUserStore.loginUser.id
})

const isAdmin = computed(() => {
  return loginUserStore.loginUser.userRole === 'admin'
})

// 应用详情相关
const appDetailVisible = ref(false)

const goHome = () => {
  router.push('/')
}

// 显示应用详情
const showAppDetail = () => {
  appDetailVisible.value = true
}

// 加载对话历史
const loadChatHistory = async (isLoadMore = false) => {
  if (!appId.value || loadingHistory.value) return
  loadingHistory.value = true
  historyFailed.value = false
  try {
    const params: API.listAppChatHistoryParams = {
      appId: appId.value as unknown as number,
      pageSize: 10,
    }
    // 如果是加载更多，传递最后一条消息的创建时间作为游标
    if (isLoadMore && lastCreateTime.value) {
      params.lastCreateTime = lastCreateTime.value
    }
    const res = await listAppChatHistory(params)
    if (res.data.code === 0 && res.data.data) {
      const chatHistories = res.data.data.records || []
      if (chatHistories.length > 0) {
        // 将对话历史转换为消息格式，并按时间正序排列（老消息在前）
        const historyMessages: Message[] = chatHistories
          .map((chat) => ({
            type: (chat.messageType === 'user' ? 'user' : 'ai') as 'user' | 'ai',
            content: chat.message || '',
            createTime: chat.createTime,
          }))
          .reverse() // 反转数组，让老消息在前
        if (isLoadMore) {
          // 加载更多时，将历史消息添加到开头
          messages.value.unshift(...historyMessages)
        } else {
          // 初始加载，直接设置消息列表
          messages.value = historyMessages
        }
        // 更新游标
        lastCreateTime.value = chatHistories[chatHistories.length - 1]?.createTime
        // 检查是否还有更多历史
        hasMoreHistory.value = chatHistories.length === 10
      } else {
        hasMoreHistory.value = false
      }
      historyLoaded.value = true
    } else {
      historyFailed.value = true
    }
  } catch (error) {
    historyFailed.value = true
    console.error('加载对话历史失败：', error)
    message.error('加载对话历史失败')
  } finally {
    loadingHistory.value = false
  }
}

// 加载更多历史消息
const loadMoreHistory = async () => {
  await loadChatHistory(true)
}

// 获取应用信息
const fetchAppInfo = async () => {
  const id = route.params.id as string
  if (!id) {
    message.error('应用ID不存在')
    router.push('/')
    return
  }

  appId.value = id

  try {
    const res = await getAppVoById({ id: id as unknown as number })
    if (res.data.code === 0 && res.data.data) {
      appInfo.value = res.data.data

      // 先加载对话历史
      await loadChatHistory()
      // 如果有至少2条对话记录，展示对应的网站
      if (messages.value.length >= 2) {
        updatePreview()
      }
      // 检查是否需要自动发送初始提示词
      // 只有在是自己的应用且没有对话历史时才自动发送
      if (
        appInfo.value.initPrompt &&
        isOwner.value &&
        messages.value.length === 0 &&
        historyLoaded.value
      ) {
        await sendInitialMessage(appInfo.value.initPrompt)
      }
    } else {
      message.error('获取应用信息失败')
      router.push('/')
    }
  } catch (error) {
    console.error('获取应用信息失败：', error)
    message.error('获取应用信息失败')
    router.push('/')
  }
}

// 发送初始消息
const sendInitialMessage = async (prompt: string) => {
  // 添加用户消息
  messages.value.push({
    type: 'user',
    content: prompt,
  })

  // 添加AI消息占位符
  const aiMessageIndex = messages.value.length
  messages.value.push({
    type: 'ai',
    content: '',
    loading: true,
  })

  await nextTick()
  scrollToBottom()

  // 开始生成
  isGenerating.value = true
  await generateCode(prompt, aiMessageIndex)
}

const handleSendKey = (event: KeyboardEvent) => {
  if (event.isComposing) return
  event.preventDefault()
  sendMessage()
}

// 发送消息
const sendMessage = async () => {
  if (!userInput.value.trim() || isGenerating.value) {
    return
  }

  let msgContent = userInput.value.trim()
  // 如果有选中的元素，将元素信息添加到提示词中
  if (selectedElementInfo.value) {
    let elementContext = `\n\n选中元素信息：`
    if (selectedElementInfo.value.pagePath) {
      elementContext += `\n- 页面路径: ${selectedElementInfo.value.pagePath}`
    }
    elementContext += `\n- 标签: ${selectedElementInfo.value.tagName.toLowerCase()}\n- 选择器: ${selectedElementInfo.value.selector}`
    if (selectedElementInfo.value.textContent) {
      elementContext += `\n- 当前内容: ${selectedElementInfo.value.textContent.substring(0, 100)}`
    }
    msgContent += elementContext
  }
  userInput.value = ''
  // 添加用户消息（包含元素信息）
  messages.value.push({
    type: 'user',
    content: msgContent,
  })

  // 发送消息后，清除选中元素并退出编辑模式
  if (selectedElementInfo.value) {
    clearSelectedElement()
    if (isEditMode.value) {
      toggleEditMode()
    }
  }

  // 添加AI消息占位符
  const aiMessageIndex = messages.value.length
  messages.value.push({
    type: 'ai',
    content: '',
    loading: true,
  })

  await nextTick()
  scrollToBottom()

  // 开始生成
  isGenerating.value = true
  await generateCode(msgContent, aiMessageIndex)
}

// 生成代码 - 使用 EventSource 处理流式响应
const generateCode = async (userMessage: string, aiMessageIndex: number) => {
  let eventSource: EventSource | null = null
  let streamCompleted = false

  try {
    // 获取 axios 配置的 baseURL
    const baseURL = request.defaults.baseURL || API_BASE_URL

    // 构建URL参数
    const params = new URLSearchParams({
      appId: appId.value || '',
      message: userMessage,
    })

    const url = `${baseURL}/app/chat/gen/code?${params}`

    // 创建 EventSource 连接
    eventSource = new EventSource(url, {
      withCredentials: true,
    })

    let fullContent = ''

    // 处理接收到的消息
    eventSource.onmessage = function (event) {
      if (streamCompleted) return

      try {
        // 解析JSON包装的数据
        const parsed = JSON.parse(event.data)
        const content = parsed.d

        // 拼接内容
        if (content !== undefined && content !== null) {
          fullContent += content
          messages.value[aiMessageIndex].content = fullContent
          messages.value[aiMessageIndex].loading = false
          scrollToBottom()
        }
      } catch (error) {
        console.error('解析消息失败:', error)
        handleError(error, aiMessageIndex)
      }
    }

    // 处理done事件
    eventSource.addEventListener('done', function () {
      if (streamCompleted) return

      streamCompleted = true
      isGenerating.value = false
      eventSource?.close()

      // 延迟更新预览，确保后端已完成处理
      setTimeout(async () => {
        await fetchAppInfo()
        updatePreview()
      }, 1000)
    })

    // 处理business-error事件（后端限流等错误）
    eventSource.addEventListener('business-error', function (event: MessageEvent) {
      if (streamCompleted) return

      try {
        const errorData = JSON.parse(event.data)
        console.error('SSE业务错误事件:', errorData)

        // 显示具体的错误信息
        const errorMessage = errorData.message || '生成过程中出现错误'
        messages.value[aiMessageIndex].content = `❌ ${errorMessage}`
        messages.value[aiMessageIndex].loading = false
        message.error(errorMessage)

        streamCompleted = true
        isGenerating.value = false
        eventSource?.close()
      } catch (parseError) {
        console.error('解析错误事件失败:', parseError, '原始数据:', event.data)
        handleError(new Error('服务器返回错误'), aiMessageIndex)
      }
    })

    // 处理错误
    eventSource.onerror = function () {
      if (streamCompleted || !isGenerating.value) return
      // 检查是否是正常的连接关闭
      if (eventSource?.readyState === EventSource.CONNECTING) {
        streamCompleted = true
        isGenerating.value = false
        eventSource?.close()

        setTimeout(async () => {
          await fetchAppInfo()
          updatePreview()
        }, 1000)
      } else {
        handleError(new Error('SSE连接错误'), aiMessageIndex)
      }
    }
  } catch (error) {
    console.error('创建 EventSource 失败：', error)
    handleError(error, aiMessageIndex)
  }
}

// 错误处理函数
const handleError = (error: unknown, aiMessageIndex: number) => {
  console.error('生成代码失败：', error)
  messages.value[aiMessageIndex].content = '抱歉，生成过程中出现了错误，请重试。'
  messages.value[aiMessageIndex].loading = false
  message.error('生成失败，请重试')
  isGenerating.value = false
}

// 更新预览
const updatePreview = () => {
  if (appId.value) {
    const codeGenType = appInfo.value?.codeGenType || CodeGenTypeEnum.HTML
    const newPreviewUrl = getStaticPreviewUrl(codeGenType, appId.value)
    previewUrl.value = newPreviewUrl
    previewReady.value = true
  }
}

// 滚动到底部
const scrollToBottom = () => {
  if (messagesContainer.value) {
    messagesContainer.value.scrollTop = messagesContainer.value.scrollHeight
  }
}

// 下载代码
const downloadCode = async () => {
  if (!appId.value) {
    message.error('应用ID不存在')
    return
  }
  downloading.value = true
  try {
    const baseURL = request.defaults.baseURL || ''
    const url = `${baseURL}/app/download/${appId.value}`
    const response = await fetch(url, {
      method: 'GET',
      credentials: 'include',
    })
    if (!response.ok) {
      throw new Error(`下载失败: ${response.status}`)
    }
    // 获取文件名
    const contentDisposition = response.headers.get('Content-Disposition')
    const fileName = contentDisposition?.match(/filename="(.+)"/)?.[1] || `app-${appId.value}.zip`
    // 下载文件
    const blob = await response.blob()
    const downloadUrl = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = downloadUrl
    link.download = fileName
    link.click()
    // 清理
    URL.revokeObjectURL(downloadUrl)
    message.success('代码下载成功')
  } catch (error) {
    console.error('下载失败：', error)
    message.error('下载失败，请重试')
  } finally {
    downloading.value = false
  }
}

// 部署应用
const deployApp = async () => {
  if (!appId.value) {
    message.error('应用ID不存在')
    return
  }

  deploying.value = true
  try {
    const res = await deployAppApi({
      appId: appId.value as unknown as number,
    })

    if (res.data.code === 0 && res.data.data) {
      deployUrl.value = res.data.data
      deployModalVisible.value = true
      message.success('部署成功')
    } else {
      message.error('部署失败：' + res.data.message)
    }
  } catch (error) {
    console.error('部署失败：', error)
    message.error('部署失败，请重试')
  } finally {
    deploying.value = false
  }
}

// 在新窗口预览
const openInNewTab = () => {
  if (previewUrl.value) {
    window.open(previewUrl.value, '_blank')
  }
}

// 打开部署的网站
const openDeployedSite = () => {
  if (deployUrl.value) {
    window.open(deployUrl.value, '_blank')
  }
}

// iframe加载完成
const onIframeLoad = () => {
  previewReady.value = true
  const iframe = document.querySelector('.preview-iframe') as HTMLIFrameElement
  if (iframe) {
    visualEditor.init(iframe)
    visualEditor.onIframeLoad()
  }
}

// 编辑应用
const editApp = () => {
  if (appInfo.value?.id) {
    router.push(`/app/edit/${appInfo.value.id}`)
  }
}

// 删除应用
const deleteApp = async () => {
  if (!appInfo.value?.id) return

  try {
    const res = await deleteAppApi({ id: appInfo.value.id })
    if (res.data.code === 0) {
      message.success('删除成功')
      appDetailVisible.value = false
      router.push('/')
    } else {
      message.error('删除失败：' + res.data.message)
    }
  } catch (error) {
    console.error('删除失败：', error)
    message.error('删除失败')
  }
}

// 可视化编辑相关函数
const toggleEditMode = () => {
  // 检查 iframe 是否已经加载
  const iframe = document.querySelector('.preview-iframe') as HTMLIFrameElement
  if (!iframe) {
    message.warning('请等待页面加载完成')
    return
  }
  // 确保 visualEditor 已初始化
  if (!previewReady.value) {
    message.warning('请等待页面加载完成')
    return
  }
  const newEditMode = visualEditor.toggleEditMode()
  isEditMode.value = newEditMode
}

const clearSelectedElement = () => {
  selectedElementInfo.value = null
  visualEditor.clearSelection()
}

const getInputPlaceholder = () => {
  if (selectedElementInfo.value) {
    return `正在编辑 ${selectedElementInfo.value.tagName.toLowerCase()} 元素，描述您想要的修改...`
  }
  return '请描述你想生成的网站或修改需求，越详细效果越好...'
}

const handleIframeMessage = (event: MessageEvent) => {
  visualEditor.handleIframeMessage(event)
}

// 页面加载时获取应用信息
onMounted(() => {
  fetchAppInfo()
  window.addEventListener('message', handleIframeMessage)
})

// 清理资源
onUnmounted(() => {
  window.removeEventListener('message', handleIframeMessage)
})
</script>

<style scoped>
#appChatPage {
  height: 100%;
  display: flex;
  flex-direction: column;
  background: var(--color-bg-canvas);
  overflow: hidden;
}

/* 顶部工作台工具栏 */
.header-bar {
  height: 66px;
  flex-shrink: 0;
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 16px;
  padding: 0 20px;
  background: var(--color-bg-surface);
  border-bottom: 1px solid var(--color-border);
}

.header-left {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}

.back-btn {
  color: var(--color-text-secondary);
}

.back-btn:hover {
  color: var(--color-text-primary);
  background: var(--color-bg-subtle);
}

.header-divider {
  width: 1px;
  height: 18px;
  background: var(--color-border);
  flex-shrink: 0;
}

.app-name {
  margin: 0;
  font-size: 16px;
  font-weight: 600;
  color: var(--color-text-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.code-gen-type-tag {
  font-size: 12px;
  flex-shrink: 0;
}

.header-right {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-shrink: 0;
}

/* 主要内容双栏区域 */
.main-content {
  flex: 1;
  min-height: 0;
  display: flex;
  gap: 16px;
  padding: 16px;
  overflow: hidden;
}

/* 左侧对话面板 */
.chat-section {
  flex: 0 1 39%;
  min-width: 360px;
  max-width: 560px;
  display: flex;
  flex-direction: column;
  background: var(--color-bg-surface);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-xs);
  overflow: hidden;
}

.panel-header {
  min-height: 52px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 12px 16px;
  border-bottom: 1px solid var(--color-border-subtle);
  background: var(--color-bg-surface);
  flex-shrink: 0;
}

.panel-title {
  font-size: 14px;
  font-weight: 600;
  color: var(--color-text-primary);
}

.status-indicator {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 2px 10px;
  border-radius: var(--radius-full);
  background: var(--color-success-soft);
  color: var(--color-success);
  font-size: 12px;
  font-weight: 500;
}

.status-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: currentColor;
}

.status-indicator--busy {
  background: var(--color-primary-soft);
  color: var(--color-primary);
}

.messages-container {
  flex: 1;
  min-height: 0;
  padding: 16px;
  overflow-y: auto;
  overscroll-behavior: contain;
}

.chat-empty-hint {
  text-align: center;
  padding: 32px 16px;
  color: var(--color-text-muted);
  font-size: 13px;
}

.load-more-container {
  text-align: center;
  padding: 4px 0 12px;
}

.message-item {
  margin-bottom: 22px;
}

.message-item:last-child {
  margin-bottom: 0;
}

.user-message {
  display: flex;
  justify-content: flex-end;
  align-items: flex-start;
  gap: 10px;
}

.ai-message {
  display: flex;
  justify-content: flex-start;
  align-items: flex-start;
  gap: 10px;
}

.message-content {
  min-width: 0;
  overflow-wrap: anywhere;
  padding: 10px 14px;
  line-height: 1.6;
  font-size: 14px;
  word-wrap: break-word;
}

.user-message .message-content {
  max-width: 82%;
  background: var(--color-primary-soft);
  color: #542719;
  border-radius: 12px 12px 2px 12px;
  white-space: pre-wrap;
}

.ai-message .message-content {
  max-width: 88%;
  background: var(--color-bg-canvas);
  border: 1px solid var(--color-border);
  color: var(--color-text-primary);
  border-radius: 12px 12px 12px 2px;
  padding: 12px 16px;
}

.message-avatar {
  flex-shrink: 0;
}

.avatar-user {
  background: var(--color-primary-soft);
  color: var(--color-primary);
  font-weight: 600;
}

.loading-indicator {
  display: flex;
  align-items: center;
  gap: 8px;
  color: var(--color-text-muted);
  font-size: 13px;
}

/* 选中元素提示框 */
.selected-element-alert {
  max-height: 22%;
  overflow-y: auto;
  margin: 0 16px 12px;
  border-radius: var(--radius-md);
  flex-shrink: 0;
}

.selected-element-info {
  line-height: 1.5;
}

.element-header {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 6px;
  margin-bottom: 6px;
}

.element-tag {
  font-family: var(--font-mono);
  font-size: 13px;
  font-weight: 600;
  color: var(--color-primary);
}

.element-id {
  font-family: var(--font-mono);
  font-size: 12px;
  color: var(--color-success);
}

.element-class {
  font-family: var(--font-mono);
  font-size: 12px;
  color: var(--color-warning);
}

.element-details {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.element-item {
  font-size: 12px;
  color: var(--color-text-secondary);
}

.element-selector-code {
  font-family: var(--font-mono);
  background: var(--color-bg-surface);
  padding: 1px 6px;
  border-radius: 4px;
  font-size: 12px;
  color: var(--color-text-primary);
  border: 1px solid var(--color-border);
}

/* 底部输入区域 */
.input-container {
  padding: 12px 16px 16px;
  border-top: 1px solid var(--color-border-subtle);
  background: var(--color-bg-surface);
  flex-shrink: 0;
}

.input-wrapper {
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  background: var(--color-bg-surface);
  padding: 8px 10px 10px;
  transition: var(--transition-base);
}

.input-wrapper:focus-within {
  border-color: var(--color-primary);
  box-shadow: var(--focus-ring);
}

.chat-textarea {
  font-size: 14px;
  resize: none;
  padding: 2px 4px;
}

.chat-textarea:focus {
  outline: none;
  box-shadow: none !important;
}

.input-actions {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding-top: 8px;
  margin-top: 4px;
  border-top: 1px solid var(--color-border-subtle);
}

.input-hint {
  font-size: 12px;
  color: var(--color-text-placeholder);
}

/* 右侧实时预览区 */
.preview-section {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  background: var(--color-bg-surface);
  border: 1px solid var(--color-border);
  border-radius: var(--radius-lg);
  box-shadow: var(--shadow-xs);
  overflow: hidden;
}

.preview-header {
  min-height: 52px;
  display: flex;
  justify-content: space-between;
  align-items: center;
  gap: 12px;
  padding: 10px 16px;
  background: var(--color-bg-surface);
  border-bottom: 1px solid var(--color-border);
  flex-shrink: 0;
}

.preview-title-group {
  display: flex;
  align-items: center;
  gap: 10px;
}

.preview-header h3 {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
  color: var(--color-text-primary);
}

.edit-mode-badge {
  padding: 2px 8px;
  border-radius: var(--radius-full);
  background: var(--color-primary-soft);
  border: 1px solid var(--color-primary-soft-border);
  color: var(--color-primary);
  font-size: 11px;
  font-weight: 600;
}

.preview-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

.edit-mode-active {
  box-shadow: var(--focus-ring);
}

.preview-content {
  flex: 1;
  min-height: 0;
  position: relative;
  overflow: hidden;
  background: var(--color-bg-surface);
}

.preview-placeholder,
.preview-loading {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  height: 100%;
  padding: 24px;
  text-align: center;
  color: var(--color-text-muted);
}

.placeholder-icon-box {
  width: 52px;
  height: 52px;
  border-radius: var(--radius-lg);
  background: var(--color-bg-subtle);
  border: 1px solid var(--color-border);
  display: flex;
  align-items: center;
  justify-content: center;
  font-size: 24px;
  color: var(--color-text-muted);
  margin-bottom: 14px;
}

.preview-placeholder h4 {
  margin: 0 0 6px;
  font-size: 15px;
  font-weight: 600;
  color: var(--color-text-primary);
}

.preview-placeholder p,
.preview-loading p {
  margin: 10px 0 0;
  font-size: 13px;
  color: var(--color-text-muted);
}

.preview-iframe {
  width: 100%;
  height: 100%;
  border: none;
  display: block;
}

.panel-title .anticon,
.preview-title-group .anticon {
  color: var(--color-text-muted);
  font-size: 16px;
}
.panel-title {
  display: flex;
  align-items: center;
  gap: 9px;
}
.workspace-switch {
  display: none;
}
.avatar-ai {
  background: white;
  border: 1px solid var(--color-border);
  padding: 4px;
  border-radius: 9px;
}
.input-hint {
  color: var(--color-text-muted);
}
.preview-placeholder,
.preview-loading {
  padding: 24px;
  text-align: center;
  background-color: var(--color-bg-canvas);
}
.preview-actions .ant-btn,
.input-actions .ant-btn {
  min-height: 32px;
}
@media (max-width: 940px) {
  .workspace-switch {
    display: flex;
    gap: 5px;
    padding: 4px;
    margin: 10px 12px 0;
    border-radius: 10px;
    background: #e9eae6;
  }
  .workspace-switch button {
    flex: 1;
    border: 0;
    border-radius: 8px;
    min-height: 36px;
    cursor: pointer;
    color: var(--color-text-secondary);
    background: transparent;
  }
  .workspace-switch button[aria-pressed='true'] {
    background: white;
    box-shadow: var(--shadow-xs);
    font-weight: 600;
    color: var(--color-primary);
  }
  .workspace-switch .anticon {
    margin-right: 4px;
  }
  .main-content[data-pane='chat'] .preview-section,
  .main-content[data-pane='preview'] .chat-section {
    display: none;
  }
  .main-content {
    padding: 10px 12px 12px;
  }
  .chat-section,
  .preview-section {
    min-width: 0;
    max-width: none;
    flex: 1;
  }
  .header-bar {
    padding: 0 14px;
    height: 58px;
  }
  .message-content {
    max-width: calc(100% - 42px);
  }
}
@media (max-width: 680px) {
  .header-bar {
    gap: 6px;
    padding: 0 10px;
  }
  .header-left,
  .header-right {
    gap: 5px;
  }
  .header-left {
    flex: 1;
  }
  .app-name {
    font-size: 15px;
  }
  .header-divider,
  .code-gen-type-tag,
  .btn-label,
  .edit-mode-badge {
    display: none;
  }
  .header-right :deep(.ant-btn) {
    padding-inline: 10px;
  }
  .header-right :deep(.anticon + span:not(.btn-label)) {
    margin-left: 5px;
  }
  .messages-container {
    padding: 14px 10px;
  }
  .chat-textarea {
    font-size: 16px;
  }
  .input-container {
    padding: 10px;
  }
  .input-actions {
    gap: 6px;
  }
  .input-actions .ant-btn {
    flex-shrink: 0;
  }
  .preview-header {
    padding: 9px 10px;
    gap: 4px;
    flex-wrap: wrap;
  }
  .preview-actions {
    gap: 5px;
  }
  .preview-title-group {
    gap: 6px;
  }
  .preview-actions :deep(.ant-btn) {
    font-size: 13px;
    padding-inline: 8px;
  }
  .message-content {
    padding: 10px 12px;
    font-size: 14px;
  }
  .selected-element-alert {
    margin: 0 10px 6px;
  }
}
@media (max-width: 360px) {
  .preview-title-group .anticon {
    display: none;
  }
  .preview-actions :deep(.ant-btn) {
    padding-inline: 5px;
  }
}
</style>
