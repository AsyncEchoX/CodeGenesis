import request from '@/request'
import { API_BASE_URL } from '@/config/env'

export type GenerationMode = 'FAST' | 'SMART' | 'TEAM'
export type GenerationStep = {
  phase: 'PREPARE' | 'DEVELOP' | 'CHECK' | 'BUILD' | 'REVIEW' | 'REPAIR' | 'SEAL'
  attempt: number
  status: 'RUNNING' | 'PASSED' | 'REJECTED' | 'FAILED'
  detail: string
  durationMs: number | string
  reviewedFiles?: number | null
  omittedFiles?: number | null
  truncatedFiles?: number | null
  modelCalls?: number | null
  tokens?: number | null
}
export type GenerationReport = {
  mode: GenerationMode
  attempt: number
  maxAttempts: number
  durationMs: number | string
  changes?: { added: number; modified: number; deleted: number } | null
  steps: GenerationStep[]
}

export type Revision = {
  id: string
  title: string
  kind: 'BASELINE' | 'GENERATE' | 'RESTORE'
  versionNo: number
  unchanged?: boolean
  previousVersionId?: string
  restoredFromVersionId?: string
  restoredFromNo?: number
  createTime: string
}
export type Operation = {
  requestId: string
  state: 'RUNNING' | 'BUILDING' | 'VERIFYING' | 'SUCCEEDED' | 'CANCELLED' | 'FAILED' | 'EXPIRED'
  kind: 'BASELINE' | 'GENERATE' | 'RESTORE' | 'DEPLOY'
  resultVersionId?: string
  resultVersionNo?: number
}
export type VersionHistory = {
  records: Revision[]
  current: Revision | null
  deployed: Revision | null
  active: Operation | null
  hasDeployment: boolean
  hasMore: boolean
  legacy: boolean
}
type Pair = { appId: string; fromVersionId: string; toVersionId: string }
type FileChange = {
  fileKey: string
  path: string
  kind: 'ADD' | 'DELETE' | 'MODIFY'
  fromSize?: string
  toSize?: string
}
export type Diff = { files: FileChange[]; previewChanged: boolean }
export type Details = {
  lines: { before?: number; after?: number; kind: 'ADD' | 'DELETE' | 'KEEP'; text: string }[]
  note?: string
}

export class VersionError extends Error {
  constructor(
    public code: number,
    text: string,
  ) {
    super(text)
  }
}

async function call<T>(path: string, params: object, post = false): Promise<T> {
  const res = await request<{ code: number; data: T; message?: string }>({
    url: '/app/version/' + path,
    ...(post ? { method: 'POST', data: params } : { method: 'GET', params }),
  })
  if (res.data.code !== 0) throw new VersionError(res.data.code, res.data.message || '版本操作失败')
  return res.data.data
}

export const versionApi = {
  cancel: (appId: string, requestId: string) =>
    call<Operation>('cancel', { appId, requestId }, true),
  report: (appId: string, versionId: string) =>
    call<GenerationReport | null>('report', { appId, versionId }),
  history: (appId: string, beforeVersionNo?: number) =>
    call<VersionHistory>('list', { appId, beforeVersionNo }),
  baseline: (appId: string) => call<Revision | null>('baseline', { appId }, true),
  restore: (
    appId: string,
    targetVersionId: string,
    expectedCurrentVersionId: string,
    requestId: string,
  ) =>
    call<Revision>(
      'restore',
      { appId, targetVersionId, expectedCurrentVersionId, requestId },
      true,
    ),
  operation: (appId: string, requestId: string) =>
    call<Operation | null>('operation', { appId, requestId }),
  preview: async (appId: string, versionId: string) => {
    const grant = await call<{ path: string; expiresIn: number }>(
      'preview',
      { appId, versionId },
      true,
    )
    return { src: API_BASE_URL.replace(/\/+$/, '') + grant.path, expiresIn: grant.expiresIn }
  },
  diff: (p: Pair) => call<Diff>('diff', p),
  file: (p: Pair, fileKey: string) => call<Details>('diff/file', { ...p, fileKey }),
}
export const newRequestId = () =>
  Array.from(crypto.getRandomValues(new Uint8Array(16)), (v) =>
    v.toString(16).padStart(2, '0'),
  ).join('')
export const versionMessage = (error: unknown) =>
  error instanceof VersionError ? error.message : '网络异常，请刷新版本记录后重试'
