<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { message } from 'ant-design-vue'
import { getLoginUser } from '@/api/userController'
import { useLoginUserStore } from '@/stores/loginUser'
import {
  ApiOutlined,
  EyeInvisibleOutlined,
  EyeOutlined,
  SafetyCertificateOutlined,
} from '@ant-design/icons-vue'
import {
  modelSettingsApi,
  type ModelProvider,
  type ModelSettings,
} from '@/api/modelSettingsController'

const emit = defineEmits<{ close: [] }>()
const loginUserStore = useLoginUserStore()
const accountId = loginUserStore.loginUser.id
const providers = {
  dashscope: { label: '阿里云百炼 · 北京', models: ['qwen-plus', 'qwen-max', 'qwen3-coder-plus'] },
  openai: { label: 'OpenAI', models: ['gpt-4.1', 'gpt-4.1-mini', 'gpt-4o'] },
  deepseek: { label: 'DeepSeek', models: ['deepseek-chat', 'deepseek-reasoner'] },
}
const providerOptions = Object.entries(providers).map(([value, { label }]) => ({ value, label }))
const saved = ref<ModelSettings>()
const unreadable = ref(false)
const provider = ref<ModelProvider>('dashscope')
const model = ref('')
const suggestions = computed(() => {
  const models = providers[provider.value].models
  const defaultModel = saved.value?.defaultModel
  const ids = provider.value === 'dashscope' && defaultModel ? [defaultModel, ...models] : models
  return Array.from(new Set(ids), (value) => ({ value }))
})
const canReuse = computed(() => saved.value?.configured && saved.value.provider === provider.value)
const keyField = ref<HTMLInputElement>()
const revealed = ref(false)
const pending = ref<'load' | 'test' | 'save' | 'clear' | undefined>('load')
const writing = computed(() => pending.value === 'save' || pending.value === 'clear')
const error = ref('')
const tested = ref('')
const controller = new AbortController()
const { signal } = controller

function clearKey() {
  if (keyField.value) keyField.value.value = ''
  revealed.value = false
}

function clearFeedback() {
  error.value = ''
  tested.value = ''
}

// 其他标签页可能切换账号。核对当前会话后再读写个人设置。
async function checkAccount() {
  try {
    const { data } = await getLoginUser({ signal })
    if (signal.aborted) return false
    if (data.code === 0 && data.data?.id === accountId) return true
    if (data.code === 40100 || data.code === 0) {
      clearKey()
      loginUserStore.setLoginUser(data.data || { userName: '未登录' })
      message.warning('登录账号已变更，请重新打开模型设置')
      emit('close')
      return false
    }
  } catch {
    if (signal.aborted) return false
  }
  error.value = '无法验证当前账号，请检查网络后重试'
  return false
}

function onVisibilityChange() {
  revealed.value = false
  if (document.visibilityState === 'visible') checkAccount()
}

watch(provider, () => {
  // 服务商之间不沿用密钥。
  clearKey()
  model.value = (canReuse.value && saved.value?.model) || suggestions.value[0].value
  clearFeedback()
})
watch(model, clearFeedback)

onBeforeUnmount(() => {
  document.removeEventListener('visibilitychange', onVisibilityChange)
  controller.abort()
  clearKey()
})

onMounted(() => {
  document.addEventListener('visibilitychange', onVisibilityChange)
  load()
})
async function load() {
  pending.value = 'load'
  clearFeedback()
  try {
    if (!(await checkAccount())) return
    const { data } = await modelSettingsApi.get(signal)
    // 50001 也用于其他操作错误，仅在明确的解密失败时允许覆盖或删除。
    if (
      data.code === 50001 &&
      data.message === '无法解密个人模型设置，请检查服务端加密配置或重新填写密钥'
    ) {
      unreadable.value = true
      model.value = suggestions.value[0].value
      return
    }
    if (data.code !== 0 || !data.data) {
      error.value = data.message || '无法读取模型设置，请重试'
      return
    }
    saved.value = data.data
    provider.value = data.data.provider ?? 'dashscope'
    model.value = data.data.model || data.data.defaultModel || suggestions.value[0].value
  } catch {
    error.value = '无法读取模型设置，请检查网络后重试'
  } finally {
    pending.value = undefined
  }
}

async function submit(action: 'save' | 'test') {
  if (pending.value) return
  clearFeedback()
  const modelId = model.value?.trim()
  if (!/^[A-Za-z0-9][A-Za-z0-9._:/-]{0,127}$/.test(modelId || '')) {
    error.value = '模型 ID 需为 1–128 个字符，以字母或数字开头，可包含 . _ : / -'
    return
  }
  const apiKey = keyField.value?.value.trim() ?? ''
  if (modelId.startsWith('sk-') || modelId === apiKey) {
    error.value = '请检查模型 ID，避免在此处填写密钥'
    return
  }
  if (!apiKey && !canReuse.value) {
    error.value = '请输入所选服务商的 API Key'
    keyField.value?.focus()
    return
  }
  if (apiKey && !/^[!-~]{8,512}$/.test(apiKey)) {
    error.value = 'API Key 需为 8–512 个可见的半角字符，不能包含空格'
    keyField.value?.focus()
    return
  }

  pending.value = action
  revealed.value = false
  try {
    if (!(await checkAccount())) return
    const { data } = await modelSettingsApi[action](
      { provider: provider.value, model: modelId, apiKey },
      signal,
    )
    if (signal.aborted) return
    if (data.code !== 0) {
      const detail = data.message
      error.value =
        detail && !(apiKey && detail.includes(apiKey)) ? detail : '请求失败，请检查模型设置后重试'
    } else if (action === 'test') {
      const detail = data.data
      tested.value =
        typeof detail === 'string' && detail && !(apiKey && detail.includes(apiKey))
          ? detail
          : '连接成功'
    } else {
      message.success('已保存个人模型设置')
      emit('close')
    }
  } catch {
    error.value = '请求失败，请检查网络后重试'
  } finally {
    pending.value = undefined
  }
}

async function restoreDefault() {
  if (pending.value) return
  clearFeedback()
  pending.value = 'clear'
  try {
    if (!(await checkAccount())) return
    const { data } = await modelSettingsApi.clear(signal)
    if (signal.aborted) return
    if (data.code !== 0) {
      error.value = data.message || '清除个人模型设置失败，请重试'
      return
    }
    message.success('已清除个人设置，恢复服务器默认模型')
    emit('close')
  } catch {
    error.value = '无法清除个人设置，请检查网络后重试'
  } finally {
    pending.value = undefined
  }
}
</script>

<template>
  <a-modal
    open
    centered
    title="AI 模型设置"
    :width="540"
    :footer="null"
    :mask-closable="false"
    :closable="!writing"
    :keyboard="!writing"
    @cancel="emit('close')"
  >
    <a-skeleton v-if="pending === 'load'" active :paragraph="{ rows: 6 }" />
    <a-alert v-else-if="!saved && !unreadable" type="error" :message="error" show-icon>
      <template #action><a-button size="small" @click="load">重试</a-button></template>
    </a-alert>
    <form v-else class="settings" autocomplete="off" @submit.prevent="submit('save')">
      <div
        class="current"
        :class="{ unavailable: !saved?.configured && !saved?.defaultConfigured }"
      >
        <span v-if="unreadable">无法解密个人模型设置。请重新填写密钥或恢复默认。</span>
        <div v-else-if="saved?.configured && saved.provider">
          <span class="label">个人模型 · {{ providers[saved.provider].label }}</span>
          <div class="model" :title="saved.model ?? undefined">{{ saved.model }}</div>
        </div>
        <div v-else-if="saved?.defaultConfigured">
          <span class="label">正在使用服务器默认模型</span>
          <div class="model">{{ saved.defaultModel }}</div>
        </div>
        <span v-else>服务器尚未配置默认密钥，请先设置个人模型。</span>
        <a-popconfirm
          v-if="saved?.configured || unreadable"
          placement="bottomRight"
          :disabled="!!pending"
          ok-text="确认清除"
          cancel-text="取消"
          @confirm="restoreDefault"
        >
          <template #title>
            <div class="confirm">
              确认清除个人模型和密钥？
              <div v-if="unreadable">若服务器未配置默认密钥，清除后将无法生成代码。</div>
              <div v-else-if="saved?.defaultConfigured">
                将改用服务器默认模型 {{ saved.defaultModel }}。
              </div>
              <div v-else>服务器尚未配置默认密钥，清除后将无法生成代码。</div>
            </div>
          </template>
          <a-button type="link" size="small" :disabled="!!pending" :loading="pending === 'clear'">
            恢复默认
          </a-button>
        </a-popconfirm>
      </div>

      <div class="field">
        <label for="ai-provider">服务商</label>
        <a-select
          id="ai-provider"
          v-model:value="provider"
          :options="providerOptions"
          :disabled="!!pending"
        />
      </div>
      <div class="field">
        <label for="ai-model">模型 ID <span>可选择或手动输入完整 ID</span></label>
        <a-auto-complete
          id="ai-model"
          v-model:value="model"
          :options="suggestions"
          :default-active-first-option="false"
          :disabled="!!pending"
          placeholder="请输入模型 ID"
          allow-clear
        />
      </div>
      <div class="field">
        <label for="ai-key">
          API Key <span v-if="canReuse">已保存 {{ saved?.keyHint }}</span>
        </label>
        <div class="key-input">
          <input
            id="ai-key"
            ref="keyField"
            :type="revealed ? 'text' : 'password'"
            :disabled="!!pending"
            :placeholder="canReuse ? '留空沿用原密钥，填写可替换' : '请输入所选服务商的 API Key'"
            autocomplete="new-password"
            autocapitalize="off"
            autocorrect="off"
            spellcheck="false"
            @input="clearFeedback"
          />
          <a-button
            type="text"
            :aria-label="revealed ? '隐藏密钥' : '显示密钥'"
            :disabled="!!pending"
            @click="revealed = !revealed"
          >
            <template #icon>
              <EyeOutlined v-if="revealed" />
              <EyeInvisibleOutlined v-else />
            </template>
          </a-button>
        </div>
      </div>

      <div class="notice">
        <SafetyCertificateOutlined />
        <div>
          仅对当前账号生效。应用类型选择和 HTML、多文件、Vue
          代码生成会将提示词和代码发送给所选服务商。图片生成不受影响。
          <div>测试连接会调用模型，可能产生费用。</div>
        </div>
      </div>
      <a-alert v-if="error" role="alert" type="error" :message="error" show-icon />
      <a-alert v-if="tested" role="status" type="success" :message="tested" show-icon />

      <div class="actions">
        <a-button :loading="pending === 'test'" :disabled="writing" @click="submit('test')">
          <template #icon><ApiOutlined /></template>
          测试连接
        </a-button>
        <a-button :disabled="writing" @click="emit('close')">取消</a-button>
        <a-button
          type="primary"
          html-type="submit"
          :loading="pending === 'save'"
          :disabled="!!pending && pending !== 'save'"
          >保存设置</a-button
        >
      </div>
    </form>
  </a-modal>
</template>

<style scoped>
.settings,
.field {
  display: flex;
  flex-direction: column;
  gap: 16px;
}
.current,
.actions,
.notice,
.key-input {
  display: flex;
  align-items: center;
  gap: 10px;
}
.current {
  justify-content: space-between;
  background: var(--color-bg-canvas);
  padding: 12px 14px;
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
}
.current .label,
.field label span,
.notice {
  color: var(--color-text-muted);
  font-size: 13px;
  font-weight: 400;
}
.current .model {
  font: 600 14px/1.5 var(--font-mono);
  margin-top: 2px;
  overflow-wrap: anywhere;
}
.current > div {
  min-width: 0;
}
.current .ant-btn {
  flex-shrink: 0;
}
.unavailable {
  background: var(--color-warning-soft);
  border-color: var(--color-warning-border);
  color: var(--color-warning);
}
.confirm {
  max-width: min(280px, 62vw);
}
.field {
  gap: 6px;
}
.field label {
  font-weight: 500;
}
.field label span {
  margin-left: 6px;
}
.key-input {
  border: 1px solid var(--color-border);
  border-radius: var(--radius-md);
  padding: 0 2px 0 11px;
  color: var(--color-text-muted);
}
.key-input:hover,
.key-input:focus-within {
  border-color: var(--color-primary);
}
.key-input:focus-within {
  box-shadow: var(--focus-ring);
}
.key-input input {
  flex: 1;
  min-width: 0;
  border: none;
  outline: none;
  padding: 0;
  height: 36px;
  color: var(--color-text-primary);
  background: transparent;
}
.key-input input::placeholder {
  color: var(--color-text-placeholder);
}
.notice {
  align-items: start;
  line-height: 1.7;
}
.notice .anticon {
  font-size: 16px;
  margin-top: 3px;
  color: var(--color-success);
}
.actions {
  border-top: 1px solid var(--color-border-subtle);
  padding-top: 16px;
}
.actions > :first-child {
  margin-right: auto;
}
@media (max-width: 420px) {
  .current {
    padding: 10px;
    font-size: 13px;
  }
  .current .model {
    display: -webkit-box;
    -webkit-line-clamp: 2;
    -webkit-box-orient: vertical;
    overflow: hidden;
  }
  .settings {
    gap: 12px;
  }
  .notice {
    font-size: 12px;
    line-height: 1.6;
  }
  .actions {
    padding-top: 12px;
    gap: 6px;
  }
  .actions .ant-btn {
    padding-inline: 8px;
  }
}
</style>
