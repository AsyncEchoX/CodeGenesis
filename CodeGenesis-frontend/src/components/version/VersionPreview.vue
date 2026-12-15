<script setup lang="ts">
import { onScopeDispose, ref, watch } from 'vue'
import { ReloadOutlined } from '@ant-design/icons-vue'
import { versionApi, versionMessage, VersionError, type Revision } from '@/api/appVersionController'

const props = defineProps<{ appId: string; revision: Revision; label: string }>()
const emit = defineEmits<{ integrity: [id: string, ok: boolean] }>()
const url = ref('')
const error = ref('')
const ready = ref(false)
const loading = ref(false)
let seq = 0
let timer: number | undefined
let expiry: number | undefined

async function load() {
  const request = ++seq
  window.clearTimeout(timer)
  window.clearTimeout(expiry)
  const { appId, revision } = props
  ready.value = false
  url.value = error.value = ''
  loading.value = true
  try {
    const { src, expiresIn } = await versionApi.preview(appId, revision.id)
    if (request !== seq) return
    emit('integrity', revision.id, true)
    url.value = src
    expiry = window.setTimeout(() => {
      if (request === seq) error.value = '只读预览已过期，请重新加载'
    }, expiresIn * 1000)
    timer = window.setTimeout(() => {
      if (!ready.value) error.value = '预览加载超时'
    }, 20000)
  } catch (e) {
    if (request !== seq) return
    if (e instanceof VersionError && e.code === 40904) emit('integrity', revision.id, false)
    error.value = versionMessage(e)
  } finally {
    if (request === seq) loading.value = false
  }
}
watch(() => [props.appId, props.revision.id], load, { immediate: true })
onScopeDispose(() => {
  seq++
  window.clearTimeout(timer)
  window.clearTimeout(expiry)
})
</script>

<template>
  <section class="site">
    <header>
      <strong>{{ label }} · V{{ revision.versionNo }}</strong>
      <a-button
        type="text"
        size="small"
        aria-label="重新加载只读预览"
        :loading="loading"
        @click="load"
      >
        <template #icon><ReloadOutlined /></template>
      </a-button>
    </header>
    <div class="frame">
      <div v-if="error" class="center">
        <span>{{ error }}</span>
        <a-button @click="load">重试</a-button>
      </div>
      <template v-else>
        <div v-if="!ready" class="center"><a-spin />正在加载只读预览</div>
        <iframe
          v-if="url"
          :key="url"
          :src="url"
          :title="label + ' V' + revision.versionNo + ' 只读预览'"
          sandbox="allow-scripts"
          referrerpolicy="no-referrer"
          @load="ready = true"
        />
      </template>
    </div>
  </section>
</template>
<style scoped>
.site {
  min-height: 0;
  min-width: 0;
  border: 1px solid var(--color-border);
  border-radius: 12px;
  overflow: hidden;
  display: flex;
  flex-direction: column;
  background: var(--color-bg-surface);
}
header {
  padding: 8px 12px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  border-bottom: 1px solid var(--color-border-subtle);
  font-size: 13px;
}
.frame {
  flex: 1;
  position: relative;
}
.center,
iframe {
  position: absolute;
  inset: 0;
  height: 100%;
  width: 100%;
  border: 0;
}
.center {
  display: flex;
  align-items: center;
  justify-content: center;
  flex-direction: column;
  gap: 12px;
  color: var(--color-text-secondary);
  padding: 16px;
}
</style>
