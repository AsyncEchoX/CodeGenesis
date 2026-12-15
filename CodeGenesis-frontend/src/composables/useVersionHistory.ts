import { computed, onScopeDispose, ref, watch, type Ref } from 'vue'
import { message } from 'ant-design-vue'
import {
  newRequestId,
  versionApi,
  VersionError,
  versionMessage,
  type Revision,
  type VersionHistory,
} from '@/api/appVersionController'

export function useVersionHistory(
  appId: Ref<string>,
  ownerId: Ref<string>,
  onChange: () => Promise<void>,
) {
  const history = ref<VersionHistory>()
  const loading = ref(false)
  const saving = ref(false)
  const error = ref('')
  const opened = ref(false)
  const focusVersion = ref<Revision>()
  const appliedVersionId = ref<string>()
  const undo = ref<{ from: Revision; restored: string }>()
  const busy = computed(() => saving.value || Boolean(history.value?.active))
  const head = computed(() => history.value?.current)
  let epoch = 0
  let poll: number | undefined

  function pending(value?: string) {
    const key = 'cg:operation:' + ownerId.value + ':' + appId.value
    try {
      if (value === undefined) return sessionStorage.getItem(key)
      if (value) sessionStorage.setItem(key, value)
      else sessionStorage.removeItem(key)
    } catch {
      /* storage may be restricted */
    }
    return null
  }
  function startRequest() {
    const id = newRequestId()
    pending(id)
    return id
  }
  const clearRequest = () => pending('')
  function reset() {
    epoch++
    window.clearTimeout(poll)
    history.value = undefined
    opened.value = false
    focusVersion.value = undefined
    appliedVersionId.value = undefined
    saving.value = loading.value = false
    error.value = ''
    undo.value = undefined
  }
  watch(appId, reset, { flush: 'sync' })
  onScopeDispose(reset)

  async function refresh(more = false, notify = false): Promise<boolean> {
    const id = appId.value
    if (!id || !ownerId.value) return false
    const seq = ++epoch
    window.clearTimeout(poll)
    loading.value = true
    error.value = ''
    const before = head.value?.id
    try {
      const after = more ? history.value?.records.slice(-1)[0]?.versionNo : undefined
      const page = await versionApi.history(id, after)
      if (seq !== epoch) return false
      if (more && before !== page.current?.id) return refresh(false, true)
      if (more) page.records = [...(history.value?.records || []), ...page.records]
      history.value = page
      if (undo.value?.restored !== page.current?.id) undo.value = undefined
      const requestId = pending()
      if (page.active) {
        poll = window.setTimeout(() => void refresh(false, true), 2500)
      } else if (requestId) {
        const result = await versionApi.operation(id, requestId)
        if (seq !== epoch) return false
        if (pending() === requestId) {
          clearRequest()
          if (result?.state === 'SUCCEEDED') {
            const label = result.kind === 'DEPLOY' ? '已发布' : '已保存'
            message.success(
              result.resultVersionNo
                ? '上次操作' + label + ' V' + result.resultVersionNo
                : '已同步上次操作的结果',
            )
          } else if (result) message.warning('上次操作未完成，已保留原工作版本')
          else message.warning('未查到上次操作，请核对当前版本后重试')
        }
      }
      if (notify && before !== page.current?.id) await onChange()
      return true
    } catch (e) {
      if (seq === epoch) error.value = versionMessage(e)
      return false
    } finally {
      if (seq === epoch) loading.value = false
    }
  }
  async function importLegacy() {
    if (!history.value?.legacy || busy.value) return
    const id = appId.value
    saving.value = true
    try {
      await versionApi.baseline(id)
      if (id === appId.value) await refresh(false, true)
    } catch (e) {
      if (id === appId.value) {
        message.error(versionMessage(e))
        await refresh(false, true)
      }
    } finally {
      if (id === appId.value) saving.value = false
    }
  }
  async function restore(target: Revision, expected: string, reverting = false) {
    const current = head.value
    if (!current || busy.value || current.id === target.id) return
    if (current.id !== expected) {
      message.warning('工作版本已变化，请重新比较')
      return
    }
    const id = appId.value
    saving.value = true
    try {
      const next = await versionApi.restore(id, target.id, expected, startRequest())
      if (id !== appId.value) return
      clearRequest()
      appliedVersionId.value = next.id
      undo.value = reverting ? undefined : { from: current, restored: next.id }
      const ok = await refresh(false, true)
      if (!ok) message.warning('恢复已提交，请刷新后查看')
      else if (head.value?.id === next.id)
        message.success(
          reverting ? '已撤销恢复，历史记录已保留' : '已恢复为 V' + next.versionNo + '，线上未改变',
        )
    } catch (e) {
      if (id !== appId.value) return
      if (e instanceof VersionError) clearRequest()
      message.warning(versionMessage(e))
      await refresh(false, true)
    } finally {
      if (id === appId.value) saving.value = false
    }
  }
  async function open(versionNo?: number) {
    const id = appId.value
    focusVersion.value = undefined
    if (versionNo) {
      try {
        const found = history.value?.records.find((v) => v.versionNo === versionNo)
        const target = found ?? (await versionApi.history(id, versionNo + 1)).records[0]
        if (appId.value !== id) return
        if (!target || target.versionNo !== versionNo) {
          message.warning('未找到对应版本')
          return
        }
        focusVersion.value = target
      } catch (e) {
        message.warning(versionMessage(e))
        return
      }
    }
    opened.value = true
    void refresh(false, true)
  }
  return {
    history,
    head,
    busy,
    loading,
    saving,
    error,
    opened,
    focusVersion,
    appliedVersionId,
    undo,
    open,
    refresh,
    restore,
    importLegacy,
    startRequest,
    clearRequest,
  }
}
