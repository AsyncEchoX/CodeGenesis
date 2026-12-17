import type { GenerationMode, GenerationReport, GenerationStep } from '@/api/appVersionController'

export const modes = {
  FAST: { name: '快速生成', description: '生成一次，完成基础检查后保存。' },
  SMART: { name: '智能修复', description: '检查未通过时，自动修复并重新验证。' },
  TEAM: { name: '双 Agent', description: '开发后由独立 Agent 只读审查，按反馈修复。' },
} as const

export const phases: Record<GenerationStep['phase'], string> = {
  PREPARE: '准备工作区',
  DEVELOP: '开发 Agent 生成代码',
  REPAIR: '开发 Agent 修复代码',
  CHECK: '检查入口与资源',
  BUILD: '构建并检查 Vue 项目',
  REVIEW: '审查 Agent 核对需求',
  SEAL: '校验版本快照',
}

export function duration(value: number | string) {
  const ms = Number(value)
  if (!Number.isFinite(ms) || ms < 0) return '—'
  if (ms < 1) return '< 1 ms'
  if (ms < 1000) return ms + ' ms'
  if (ms < 60000) return (ms / 1000).toFixed(1) + ' 秒'
  return Math.floor(ms / 60000) + ' 分 ' + Math.floor((ms % 60000) / 1000) + ' 秒'
}

export function isMode(value: unknown): value is GenerationMode {
  return value === 'FAST' || value === 'SMART' || value === 'TEAM'
}

// Retain choices in this tab and application only. A storage restriction must not change the initial run.
const fallback = new Map<string, GenerationMode>()
export function selectedMode(user: string, app: string, mode?: GenerationMode): GenerationMode {
  if (!user || !app) return 'FAST'
  const key = 'cg:mode:' + user + ':' + app
  if (mode) fallback.set(key, mode)
  try {
    if (mode) sessionStorage.setItem(key, mode)
    const saved = fallback.get(key) ?? sessionStorage.getItem(key)
    return isMode(saved) ? saved : 'FAST'
  } catch {
    return fallback.get(key) ?? 'FAST'
  }
}

export function progressReport(data: string): GenerationReport | undefined {
  try {
    const { report } = JSON.parse(data)
    if (!isMode(report?.mode) || !Array.isArray(report.steps) || !report.steps.length) return
    if (!Number.isInteger(report.attempt) || report.attempt < 1 || report.attempt > 3) return
    if (
      report.steps.some(
        (step: GenerationStep) => !Object.prototype.hasOwnProperty.call(phases, step?.phase),
      )
    )
      return
    return report
  } catch {
    // A progress event is advisory. Completion is authoritative only after version-saved.
    return
  }
}
