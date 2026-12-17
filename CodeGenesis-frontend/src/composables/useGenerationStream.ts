import { ref } from 'vue'
import { message } from 'ant-design-vue'
import {
  versionApi,
  versionMessage,
  type GenerationMode,
  type GenerationReport,
} from '@/api/appVersionController'
import { progressReport } from '@/utils/generation'
import request from '@/request'
import { API_BASE_URL } from '@/config/env'

type Input = {
  appId: string
  message: string
  mode: GenerationMode
  requestId: string
  expectedCurrentVersionId: string
}
type Handlers = {
  progress: (report: GenerationReport) => void
  output: (text: string) => void
  saved: (versionNo: number) => void
}
type Outcome =
  | { state: 'saved' | 'closed' | 'disconnected' }
  | { state: 'failed'; code: number; reason: string }

/** Treat version-saved as the commit receipt. A report, a done event or a new head alone is insufficient. */
export function useGenerationStream() {
  const canStop = ref(false)
  const stopping = ref(false)
  let active: { close: () => void; cancel: () => Promise<void> } | undefined

  function start(input: Input, handlers: Handlers) {
    active?.close()
    const base = (request.defaults.baseURL || API_BASE_URL).replace(/\/+$/, '')
    const url = base + '/app/chat/gen/code?' + new URLSearchParams(input)
    const source = new EventSource(url, { withCredentials: true })
    return new Promise<Outcome>((resolve) => {
      let complete = false
      let saved = false
      let output = ''
      let round = 1

      function finish(outcome: Outcome) {
        if (complete) return
        complete = true
        source.close()
        active = undefined
        canStop.value = stopping.value = false
        resolve(outcome)
      }

      function commit(versionNo: number) {
        if (saved || complete || !Number.isInteger(versionNo) || versionNo < 1) return
        saved = true
        canStop.value = false
        handlers.saved(versionNo)
      }

      async function cancel() {
        if (stopping.value || !canStop.value || saved || complete) return
        stopping.value = true
        try {
          const result = await versionApi.cancel(input.appId, input.requestId)
          if (complete) return
          if (result.state === 'CANCELLED') {
            finish({ state: 'failed', code: 40906, reason: '已停止生成，工作版本未改变' })
          } else if (result.state === 'SUCCEEDED' && result.resultVersionNo) {
            commit(result.resultVersionNo)
            finish({ state: 'saved' })
          }
        } catch (e) {
          if (!complete) message.warning(versionMessage(e))
        } finally {
          if (!complete) stopping.value = false
        }
      }

      active = { close: () => finish({ state: 'closed' }), cancel }
      source.addEventListener('generation-progress', (event: MessageEvent) => {
        if (complete || saved) return
        const report = progressReport(event.data)
        if (!report || report.attempt < round) return
        if (report.attempt > round) {
          round = report.attempt
          output = ''
          handlers.output('')
        }
        const step = report.steps[report.steps.length - 1]
        canStop.value = step.phase !== 'SEAL' && step.status === 'RUNNING'
        handlers.progress(report)
      })
      source.onmessage = (event) => {
        if (complete || saved) return
        try {
          const text = JSON.parse(event.data).d
          if (typeof text === 'string') {
            output += text
            handlers.output(output)
          }
        } catch {
          finish({ state: 'disconnected' })
        }
      }
      source.addEventListener('version-saved', (event: MessageEvent) => {
        try {
          commit(JSON.parse(event.data).versionNo)
        } catch {
          // Pending request recovery checks the operation if this receipt cannot be parsed.
        }
      })
      source.addEventListener('business-error', (event: MessageEvent) => {
        if (saved || complete) return
        try {
          const error = JSON.parse(event.data)
          finish({
            state: 'failed',
            code: error.code,
            reason: error.message || '生成未完成，请重试',
          })
        } catch {
          finish({ state: 'disconnected' })
        }
      })
      const end = () => finish({ state: saved ? 'saved' : 'disconnected' })
      source.addEventListener('done', end)
      source.onerror = end
    })
  }

  return { start, canStop, stopping, stop: () => active?.cancel(), close: () => active?.close() }
}
