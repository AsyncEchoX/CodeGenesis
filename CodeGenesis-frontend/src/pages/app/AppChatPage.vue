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
      <a-button v-if="opened" @click="opened = false">
        <template #icon><ArrowLeftOutlined /></template>返回工作台
      </a-button>
      <div v-else class="header-right">
        <a-button
          v-if="isOwner"
          aria-label="历史版本"
          :disabled="isGenerating || deploying"
          @click="openVersions()"
        >
          <template #icon><HistoryOutlined /></template>
          <span class="btn-label">历史版本{{ head ? ' · V' + head.versionNo : '' }}</span>
        </a-button>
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
          :disabled="!isOwner || isGenerating || versionBusy || deploying"
        >
          <template #icon>
            <DownloadOutlined />
          </template>
          <span class="btn-label">下载代码</span>
        </a-button>
        <a-button
          type="primary"
          @click="deployApp"
          :loading="deploying"
          :disabled="!canWrite || !head"
        >
          <template #icon>
            <CloudUploadOutlined />
          </template>
          部署
        </a-button>
      </div>
    </div>

    <VersionWorkspace
      v-if="opened && isOwner"
      :key="appId"
      :app-id="appId"
      :history="versions"
      :focus-version="focusVersion"
      :start-with-report="startWithReport"
      :applied-version-id="appliedVersionId"
      :busy="versionBusy || deploying || isGenerating"
      :loading="versionsLoading"
      :saving="savingVersion"
      :error="versionError"
      :undo="undo"
      @refresh="refreshVersions($event, true)"
      @restore="restore"
      @baseline="importLegacy"
      @close="opened = false"
    />
    <!-- v-show keeps unsent drafts, loaded pages and the editor alive. -->
    <div v-show="!opened" class="workspace-switch" role="group" aria-label="切换工作区">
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
    <div v-show="!opened" class="main-content" :data-pane="activePane">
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
          <a-alert
            v-if="isOwner && versionError"
            type="warning"
            show-icon
            message="版本记录加载失败，请重试后继续。"
          >
            <template #action
              ><a-button size="small" @click="fetchAppInfo">重试</a-button></template
            >
          </a-alert>
          <a-alert
            v-else-if="isOwner && versions?.legacy"
            type="info"
            show-icon
            message="修改前需先保存当前应用。Vue 工程将重新构建以验证源码。"
          >
            <template #action
              ><a-button
                size="small"
                :loading="savingVersion"
                :disabled="versionBusy"
                @click="importLegacy"
                >建立初始版本</a-button
              ></template
            >
          </a-alert>
          <a-alert
            v-else-if="isOwner && versions?.active && !isGenerating"
            type="info"
            show-icon
            message="应用正在处理中，完成后将自动刷新。"
          >
            <template v-if="versions.active.kind === 'GENERATE'" #action>
              <a-button
                class="stop-active"
                size="small"
                :loading="stoppingActive"
                @click="stopActive"
                >停止生成</a-button
              >
            </template>
          </a-alert>
          <!-- 加载更多历史 -->
          <div v-if="hasMoreHistory" class="load-more-container">
            <a-button
              type="link"
              @click="loadMoreHistory"
              :loading="loadingHistory"
              :disabled="isGenerating"
              size="small"
            >
              加载更多历史消息
            </a-button>
          </div>

          <div v-if="!canViewHistory && historyLoaded" class="chat-empty-hint">
            <p>仅应用作者与管理员可查看该应用的对话记录。</p>
          </div>
          <div v-else-if="messages.length === 0 && historyLoaded" class="chat-empty-hint">
            <p>发送需求描述，AI 将为你生成并实时预览网页应用。</p>
          </div>

          <div v-for="msg in messages" :key="msg.id" class="message-item">
            <div v-if="msg.type === 'user'" class="user-message">
              <div class="message-content">{{ msg.content }}</div>
              <div class="message-avatar">
                <a-avatar
                  :src="appInfo?.user?.userAvatar || loginUserStore.loginUser.userAvatar"
                  :size="32"
                  class="avatar-user"
                >
                  {{
                    (appInfo?.user?.userName || loginUserStore.loginUser.userName)?.charAt(0) || 'U'
                  }}
                </a-avatar>
              </div>
            </div>
            <div v-else class="ai-message">
              <div class="message-avatar">
                <a-avatar :src="logoUrl" :size="32" class="avatar-ai" />
              </div>
              <div class="message-content">
                <VersionReply
                  v-if="isOwner && msg.versionNo"
                  :content="msg.content"
                  :version-no="msg.versionNo"
                  :report="msg.report"
                  :disabled="isGenerating || deploying"
                  @open="openVersions"
                />
                <template v-else-if="isOwner && msg.report">
                  <GenerationActivity :report="msg.report" :failure="msg.failure" />
                  <details
                    v-if="msg.content && !msg.failure"
                    class="candidate-output"
                    @toggle="msg.expanded = ($event.target as HTMLDetailsElement).open"
                  >
                    <summary>查看本轮输出</summary>
                    <MarkdownRenderer v-if="msg.expanded" :content="msg.content" />
                  </details>
                </template>
                <MarkdownRenderer v-else-if="msg.content" :content="msg.content" />
                <div v-if="msg.loading && !msg.report" class="loading-indicator">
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
                <span
                  v-if="
                    typeof selectedElementInfo.className === 'string' &&
                    selectedElementInfo.className.trim()
                  "
                  class="element-class"
                >
                  .{{ selectedElementInfo.className.trim().split(/\s+/).filter(Boolean).join('.') }}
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
              <GenerationModePicker
                v-if="isOwner"
                v-model="generationMode"
                :disabled="isGenerating || versionBusy || deploying"
              />
              <span class="input-hint" :class="{ 'keyboard-hint': isOwner }">{{
                isOwner ? 'Enter 发送，Shift + Enter 换行' : '仅应用作者可对话'
              }}</span>
              <a-button
                v-if="canStop"
                class="stop-generation"
                :loading="stopping"
                @click="stopGeneration"
              >
                <template #icon><PauseCircleOutlined /></template>
                停止生成
              </a-button>
              <a-button
                v-else
                type="primary"
                class="send-message"
                @click="sendMessage"
                :loading="isGenerating"
                :disabled="!canWrite || !userInput.trim()"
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
            <span v-if="isGenerating && previewUrl && head" class="preview-baseline"
              >当前 V{{ head.versionNo }} · 通过后更新</span
            >
            <span v-if="isEditMode" class="edit-mode-badge">编辑模式已开启</span>
          </div>
          <div class="preview-actions">
            <a-button
              v-if="isOwner && previewUrl && previewReady && !isGenerating"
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
            <a-button
              v-if="previewUrl || previewUnavailable"
              size="small"
              aria-label="刷新预览"
              @click="updatePreview(true)"
            >
              <template #icon>
                <ReloadOutlined />
              </template>
              刷新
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
          <div v-if="isGenerating && !previewUrl" class="preview-loading">
            <a-spin size="large" />
            <p>正在生成首个版本，通过检查后将在这里显示。</p>
          </div>
          <div v-else-if="previewUnavailable" class="preview-placeholder">
            <div class="placeholder-icon-box">
              <GlobalOutlined />
            </div>
            <h4>预览尚未就绪</h4>
            <p>应用代码尚未生成完成或构建产物暂不可用，可稍后重新检查</p>
            <a-button size="small" style="margin-top: 12px" @click="updatePreview(true)">
              重新检查
            </a-button>
          </div>
          <div v-else-if="!previewUrl" class="preview-placeholder">
            <div class="placeholder-icon-box">
              <GlobalOutlined />
            </div>
            <h4>等待生成预览</h4>
            <p>网站文件生成完成后将在这里自动展示</p>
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
import { ref, onMounted, nextTick, onUnmounted, computed, watch } from 'vue'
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
  HistoryOutlined,
  DesktopOutlined,
  CloudUploadOutlined,
  SendOutlined,
  PauseCircleOutlined,
  ExportOutlined,
  InfoCircleOutlined,
  DownloadOutlined,
  EditOutlined,
  GlobalOutlined,
  ReloadOutlined,
} from '@ant-design/icons-vue'

import { useVersionHistory } from '@/composables/useVersionHistory'
import VersionWorkspace from '@/components/version/VersionWorkspace.vue'
import VersionReply from '@/components/version/VersionReply.vue'
import GenerationActivity from '@/components/version/GenerationActivity.vue'
import GenerationModePicker from '@/components/version/GenerationModePicker.vue'
import {
  versionApi,
  versionMessage,
  type GenerationMode,
  type GenerationReport,
} from '@/api/appVersionController'
import { selectedMode } from '@/utils/generation'
import { useGenerationStream } from '@/composables/useGenerationStream'

const route = useRoute()
const router = useRouter()
const loginUserStore = useLoginUserStore()

// 应用信息
const appInfo = ref<API.AppVO>()
const appId = ref<string>('')

// 对话相关
interface Message {
  id: string
  type: 'user' | 'ai'
  content: string
  loading?: boolean
  createTime?: string
  versionNo?: number
  report?: GenerationReport
  failure?: string
  expanded?: boolean
}

let localMsgSeq = 0
const nextLocalMsgId = () => `local-${Date.now()}-${++localMsgSeq}`

const logoUrl = import.meta.env.BASE_URL + 'logo.svg'
const activePane = ref<'chat' | 'preview'>('chat')
const historyFailed = ref(false)
const messages = ref<Message[]>([])
const userInput = ref('')
const isGenerating = ref(false)
const messagesContainer = ref<HTMLElement>()
const hasAutoSentInitialPrompt = ref(false)

const {
  start: stream,
  close: closeStream,
  canStop,
  stopping,
  stop: stopGeneration,
} = useGenerationStream()
const cleanupStreamAndTimers = () => {
  closeStream()
  isGenerating.value = false
}

// 对话历史相关
let historySequence = 0
const loadingHistory = ref(false)
const hasMoreHistory = ref(false)
const lastCreateTime = ref<string>()
const historyLoaded = ref(false)

// 预览相关
const previewUrl = ref('')
const previewReady = ref(false)
const previewUnavailable = ref(false)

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

// 权限相关（严格校验非空 ID，避免未登录时 undefined === undefined 误判为作者）
const isOwner = computed(() => {
  return Boolean(
    loginUserStore.loginUser.id &&
      appInfo.value?.userId &&
      String(appInfo.value.userId) === String(loginUserStore.loginUser.id),
  )
})

const ownerId = computed(() => (isOwner.value ? String(loginUserStore.loginUser.id) : ''))
const {
  history: versions,
  head,
  busy: versionBusy,
  loading: versionsLoading,
  saving: savingVersion,
  error: versionError,
  opened,
  undo,
  open: openHistory,
  focusVersion,
  appliedVersionId,
  refresh: refreshVersions,
  restore,
  importLegacy,
  startRequest,
  clearRequest,
} = useVersionHistory(appId, ownerId, async () => {
  await refreshAppMetadata()
  await updatePreview(true)
})
const generationMode = ref<GenerationMode>('FAST')
watch(
  [ownerId, appId],
  ([user, id]) => {
    generationMode.value = selectedMode(user, id)
  },
  { immediate: true, flush: 'sync' },
)
watch(generationMode, (mode) => selectedMode(ownerId.value, appId.value, mode), { flush: 'sync' })

const stoppingActive = ref(false)
async function stopActive() {
  const operation = versions.value?.active
  const app = appId.value
  if (!operation || operation.kind !== 'GENERATE' || stoppingActive.value) return
  stoppingActive.value = true
  try {
    const result = await versionApi.cancel(app, operation.requestId)
    if (app !== appId.value) return
    if (result.state === 'CANCELLED') {
      clearRequest()
      message.info('已停止生成，工作版本未改变')
    }
    await refreshVersions(false, true)
  } catch (error) {
    if (app === appId.value) message.warning(versionMessage(error))
  } finally {
    stoppingActive.value = false
  }
}

const startWithReport = ref(false)
function openVersions(versionNo?: number, report = false) {
  startWithReport.value = report
  return openHistory(versionNo)
}

const canWrite = computed(
  () =>
    isOwner.value &&
    !isGenerating.value &&
    !versionsLoading.value &&
    !deploying.value &&
    !versionBusy.value &&
    !!versions.value &&
    !versions.value.legacy &&
    !versionError.value &&
    !opened.value,
)

const isAdmin = computed(() => {
  return loginUserStore.loginUser.userRole === 'admin'
})

const isFeaturedApp = computed(() => {
  return (appInfo.value?.priority ?? 0) >= 99
})

const canViewHistory = computed(() => {
  return isOwner.value || isAdmin.value || isFeaturedApp.value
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
  if (!canViewHistory.value) {
    historyLoaded.value = true
    hasMoreHistory.value = false
    return
  }
  const sequence = ++historySequence
  loadingHistory.value = true
  historyFailed.value = false
  const container = messagesContainer.value
  const prevScrollHeight = isLoadMore && container ? container.scrollHeight : 0
  const prevScrollTop = isLoadMore && container ? container.scrollTop : 0
  try {
    const params: API.listAppChatHistoryParams = {
      appId: appId.value,
      pageSize: 10,
    }
    // 如果是加载更多，传递最后一条消息的创建时间作为游标
    if (isLoadMore && lastCreateTime.value) {
      params.lastCreateTime = lastCreateTime.value
    }
    const res = await listAppChatHistory(params)
    if (sequence !== historySequence) return
    if (res.data.code === 0 && res.data.data) {
      const chatHistories = res.data.data.records || []
      if (chatHistories.length > 0) {
        // 将对话历史转换为消息格式，并按时间正序排列（老消息在前）
        const historyMessages: Message[] = chatHistories
          .map((chat) => ({
            id: chat.id ? `db-${chat.id}` : nextLocalMsgId(),
            type: (chat.messageType === 'user' ? 'user' : 'ai') as 'user' | 'ai',
            content: chat.message || '',
            createTime: chat.createTime,
            versionNo: chat.versionNo,
          }))
          .reverse()
        if (isLoadMore) {
          messages.value.unshift(...historyMessages)
          await nextTick()
          if (messagesContainer.value) {
            messagesContainer.value.scrollTop =
              messagesContainer.value.scrollHeight - prevScrollHeight + prevScrollTop
          }
        } else {
          messages.value = historyMessages
          await nextTick()
          if (sequence !== historySequence) return
          scrollToBottom()
        }
        // 更新游标
        lastCreateTime.value = chatHistories[chatHistories.length - 1]?.createTime
        // 检查是否还有更多历史
        hasMoreHistory.value = chatHistories.length === 10
      } else {
        if (!isLoadMore) {
          messages.value = []
        }
        hasMoreHistory.value = false
      }
      historyLoaded.value = true
    } else {
      historyFailed.value = true
    }
  } catch (error) {
    if (sequence !== historySequence) return
    historyFailed.value = true
    console.error('加载对话历史失败：', error)
    message.error('加载对话历史失败')
  } finally {
    if (sequence === historySequence) loadingHistory.value = false
  }
}

// 加载更多历史消息
// After reloading a running operation the original stream is gone. Fetch the missing reply once.
watch(
  () => versions.value?.active,
  (operation, before) => {
    if (
      !operation &&
      before?.kind === 'GENERATE' &&
      historyLoaded.value &&
      isOwner.value &&
      !isGenerating.value
    ) {
      void loadChatHistory()
    }
  },
)

const loadMoreHistory = async () => {
  await loadChatHistory(true)
}

// 仅刷新应用元信息（不覆盖当前已分页加载的对话消息列表）
const refreshAppMetadata = async () => {
  if (!appId.value) return
  try {
    const res = await getAppVoById({ id: appId.value })
    if (res.data.code === 0 && res.data.data && String(res.data.data.id) === appId.value) {
      appInfo.value = res.data.data
    }
  } catch (error) {
    console.warn('刷新应用元信息失败：', error)
  }
}

// 获取应用信息
const fetchAppInfo = async () => {
  const id = String(route.params.id ?? '').trim()
  if (!/^\d+$/.test(id)) {
    message.error('应用ID无效')
    await router.replace('/')
    return
  }

  appId.value = id

  try {
    const res = await getAppVoById({ id })
    if (id !== appId.value) return
    if (res.data.code === 0 && res.data.data) {
      appInfo.value = res.data.data

      // 先加载对话历史（针对作者、管理员或公开精选应用）
      await Promise.all([loadChatHistory(), isOwner.value ? refreshVersions() : Promise.resolve()])
      if (id !== appId.value) return
      // 如果已有生成记录、已部署或属于精选案例，探测并展示预览
      if (
        head.value ||
        versions.value?.legacy ||
        messages.value.length >= 2 ||
        Boolean(appInfo.value.deployKey) ||
        isFeaturedApp.value ||
        !canViewHistory.value
      ) {
        await updatePreview(false)
      }
      // 只有在是自己的应用且首次无对话历史时才自动发送初始提示词
      if (
        appInfo.value.initPrompt &&
        canWrite.value &&
        !head.value &&
        messages.value.length === 0 &&
        historyLoaded.value &&
        !historyFailed.value &&
        !hasAutoSentInitialPrompt.value
      ) {
        hasAutoSentInitialPrompt.value = true
        await generateTurn(appInfo.value.initPrompt)
      }
    } else {
      message.error(res.data.message || '获取应用信息失败')
      await router.replace('/')
    }
  } catch (error) {
    console.error('获取应用信息失败：', error)
    message.error('获取应用信息失败')
    await router.replace('/')
  }
}

// 首轮创建、继续编辑与自动修复共享同一条流，仅追加一组对话。
const generateTurn = async (prompt: string, draft = prompt) => {
  isGenerating.value = true
  messages.value.push({ id: nextLocalMsgId(), type: 'user', content: prompt })
  messages.value.push({ id: nextLocalMsgId(), type: 'ai', content: '', loading: true })
  const answer = messages.value[messages.value.length - 1]
  void nextTick(scrollToBottom)
  await generateCode(prompt, answer, draft)
}

const handleSendKey = (event: KeyboardEvent) => {
  if (event.isComposing) return
  event.preventDefault()
  sendMessage()
}

// 发送消息
const sendMessage = async () => {
  if (!userInput.value.trim() || !canWrite.value) {
    return
  }

  const draft = userInput.value.trim()
  let msgContent = draft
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
  if (selectedElementInfo.value) {
    clearSelectedElement()
    if (isEditMode.value) {
      visualEditor.disableEditMode()
      isEditMode.value = false
    }
  }

  await generateTurn(msgContent, draft)
}

const generateCode = async (prompt: string, answer: Message, draft: string) => {
  const app = appId.value
  const id = startRequest()
  const here = () => appId.value === app && messages.value.includes(answer)
  if (isEditMode.value) {
    visualEditor.disableEditMode()
    isEditMode.value = false
  }
  function saved(versionNo: number) {
    answer.versionNo = versionNo
    answer.loading = false
    if (!answer.content) answer.content = '本次生成已保存。'
    clearRequest()
  }
  function failed(reason: string) {
    answer.loading = false
    answer.failure = reason
    answer.content = reason
    if (!userInput.value) userInput.value = draft.slice(0, 1000)
  }
  try {
    const result = await stream(
      {
        appId: app,
        message: prompt,
        requestId: id,
        mode: generationMode.value,
        expectedCurrentVersionId: head.value?.id ?? '0',
      },
      {
        progress(report) {
          answer.report = report
          void nextTick(scrollToBottom)
        },
        output(content) {
          answer.content = content
          answer.loading = false
          if (!answer.report) void nextTick(scrollToBottom)
        },
        saved,
      },
    )
    if (result.state === 'closed' || !here()) return
    if (result.state === 'failed') {
      clearRequest()
      failed(result.reason)
      if (result.code === 40906) message.info(result.reason)
      else message.error(result.reason)
      if (result.code === 40100) {
        await router.push({ path: '/user/login', query: { redirect: route.fullPath } })
      } else await refreshVersions(false, true)
      return
    }
    if (result.state === 'disconnected') {
      const operation = await versionApi.operation(app, id)
      if (!here()) return
      if (operation?.state === 'SUCCEEDED' && operation.resultVersionNo) {
        saved(operation.resultVersionNo)
      } else {
        failed('生成连接已中断，请核对工作版本后再试。')
        await refreshVersions(false, true)
        return
      }
    }
    await refreshVersions()
    if (!here()) return
    await refreshAppMetadata()
    if (here()) await updatePreview(true)
  } catch {
    if (!here()) return
    if (!answer.versionNo) failed('未能确认生成结果，请核对工作版本后重试。')
    message.warning(answer.versionNo ? '版本已保存，请刷新预览' : '连接异常，正在核对工作版本')
    await refreshVersions(false, true)
  } finally {
    if (here()) {
      isGenerating.value = false
      void nextTick(scrollToBottom)
    }
  }
}

// 探测静态产物可用性并更新预览（附带时间戳破坏浏览器缓存，确保二次对话修改后立即刷新）
const updatePreview = async (bustCache = false) => {
  if (!appId.value) return
  const targetAppId = appId.value
  const codeGenType = appInfo.value?.codeGenType || CodeGenTypeEnum.HTML
  const versionId = head.value?.id
  const basePreviewUrl = getStaticPreviewUrl(codeGenType, targetAppId, versionId)

  if (isEditMode.value) {
    visualEditor.disableEditMode()
    isEditMode.value = false
  }
  selectedElementInfo.value = null
  previewReady.value = false

  try {
    const probeResp = await fetch(basePreviewUrl, {
      method: 'GET',
      credentials: 'include',
      cache: 'no-store',
    })
    if (appId.value !== targetAppId || versionId !== head.value?.id) return
    if (probeResp.ok) {
      previewUnavailable.value = false
      previewUrl.value = bustCache ? `${basePreviewUrl}?t=${Date.now()}` : basePreviewUrl
    } else {
      previewUrl.value = ''
      previewUnavailable.value = true
    }
  } catch {
    if (appId.value !== targetAppId || versionId !== head.value?.id) return
    previewUrl.value = ''
    previewUnavailable.value = true
  }
}

// 滚动到底部
const scrollToBottom = () => {
  if (messagesContainer.value) {
    messagesContainer.value.scrollTop = messagesContainer.value.scrollHeight
  }
}

// 下载代码（检测后端 HTTP 200 返回的 JSON 业务错误，防止将错误 JSON 保存为损坏的 .zip）
const downloadCode = async () => {
  if (!appId.value) {
    message.error('应用ID不存在')
    return
  }
  downloading.value = true
  try {
    const baseURL = (request.defaults.baseURL || API_BASE_URL).replace(/\/+$/, '')
    const url = `${baseURL}/app/download/${appId.value}`
    const response = await fetch(url, {
      method: 'GET',
      credentials: 'include',
    })
    const contentType = (response.headers.get('Content-Type') || '').toLowerCase()
    if (!response.ok || contentType.includes('application/json')) {
      const errBody = await response.json().catch(() => null)
      if (errBody?.code === 40100) {
        message.warning('请先登录')
        await router.push({ path: '/user/login', query: { redirect: route.fullPath } })
        return
      }
      throw new Error(errBody?.message || `下载失败（HTTP ${response.status}）`)
    }
    const contentDisposition = response.headers.get('Content-Disposition') || ''
    const fileNameMatch = contentDisposition.match(/filename\*?=(?:UTF-8''|"?)([^";]+)"?/i)
    const fileName = fileNameMatch?.[1]
      ? decodeURIComponent(fileNameMatch[1].trim())
      : `app-${appId.value}.zip`
    const blob = await response.blob()
    const downloadUrl = URL.createObjectURL(blob)
    const link = document.createElement('a')
    link.href = downloadUrl
    link.download = fileName
    link.style.display = 'none'
    document.body.appendChild(link)
    link.click()
    document.body.removeChild(link)
    window.setTimeout(() => {
      URL.revokeObjectURL(downloadUrl)
    }, 1000)
    message.success('代码下载成功')
  } catch (error) {
    console.error('下载失败：', error)
    message.error(error instanceof Error ? error.message : '下载失败，请重试')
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

  const targetId = appId.value
  deploying.value = true
  try {
    const res = await deployAppApi({
      appId: appId.value,
      requestId: startRequest(),
      expectedCurrentVersionId: head.value?.id,
    })

    if (targetId !== appId.value) return
    if (res.data.code === 0 && res.data.data) {
      deployUrl.value = res.data.data
      deployModalVisible.value = true
      message.success('部署成功')
      clearRequest()
      await refreshAppMetadata()
    } else {
      clearRequest()
      message.error('部署失败：' + res.data.message)
    }
  } catch (error) {
    if (targetId !== appId.value) return
    console.error('部署失败：', error)
    message.warning('尚未确认部署结果，正在同步版本状态')
  } finally {
    if (targetId === appId.value) {
      await refreshVersions(false, true)
      if (targetId === appId.value) deploying.value = false
    }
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
  const iframe = document.querySelector('.preview-iframe') as HTMLIFrameElement
  if (!iframe || !previewReady.value) {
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

watch(
  () => route.params.id,
  (newId, oldId) => {
    if (newId && newId !== oldId) {
      cleanupStreamAndTimers()
      deploying.value = false
      deployModalVisible.value = false
      appInfo.value = undefined
      userInput.value = ''
      messages.value = []
      lastCreateTime.value = undefined
      hasMoreHistory.value = false
      historySequence++
      loadingHistory.value = false
      historyLoaded.value = false
      historyFailed.value = false
      hasAutoSentInitialPrompt.value = false
      previewUrl.value = ''
      previewReady.value = false
      previewUnavailable.value = false
      selectedElementInfo.value = null
      if (isEditMode.value) {
        visualEditor.disableEditMode()
        isEditMode.value = false
      }
      fetchAppInfo()
    }
  },
)

// 页面加载时获取应用信息
onMounted(() => {
  fetchAppInfo()
  window.addEventListener('message', handleIframeMessage)
})

// 清理资源
onUnmounted(() => {
  cleanupStreamAndTimers()
  visualEditor.destroy()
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
  container: chat / inline-size;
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

.candidate-output {
  margin-top: 8px;
  font-size: 12px;
  color: var(--color-text-secondary);
}
.candidate-output summary {
  cursor: pointer;
  color: var(--color-primary-hover);
}
.candidate-output[open] {
  max-height: 36vh;
  overflow: auto;
}
.ai-message .message-content:has(.activity) {
  flex: 1;
  max-width: calc(100% - 42px);
}
@container chat (max-width: 455px) {
  .keyboard-hint {
    display: none;
  }
}
.input-hint {
  font-size: 12px;
  color: var(--color-text-placeholder);
}

/* 右侧实时预览区 */
.preview-baseline {
  font-size: 12px;
  background: var(--color-bg-subtle);
  color: var(--color-text-secondary);
  padding: 3px 8px;
  border-radius: var(--radius-sm);
  white-space: nowrap;
}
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
  flex-wrap: wrap;
  gap: 6px;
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
@media (max-width: 870px) {
  .header-right .btn-label {
    display: none;
  }
  .header-right :deep(.ant-btn) {
    padding-inline: 10px;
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
