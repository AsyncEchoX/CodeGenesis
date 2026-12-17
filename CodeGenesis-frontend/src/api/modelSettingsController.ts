import request from '@/request'

export type ModelProvider = 'dashscope' | 'openai' | 'deepseek'

export type ModelSettings = {
  configured: boolean
  provider: ModelProvider | null
  model: string | null
  keyHint: string | null
  defaultModel: string
  defaultConfigured: boolean
}

type ModelInput = { provider: ModelProvider; model: string; apiKey: string }
type Response<T> = { code: number; data: T; message?: string }
const path = '/ai/model-settings'

export const modelSettingsApi = {
  get: (signal: AbortSignal) => request.get<Response<ModelSettings>>(path, { signal }),
  save: (data: ModelInput, signal: AbortSignal) =>
    request.put<Response<ModelSettings>>(path, data, { signal }),
  clear: (signal: AbortSignal) => request.delete<Response<ModelSettings>>(path, { signal }),
  test: (data: ModelInput, signal: AbortSignal) =>
    request.post<Response<string>>(path + '/test', data, { signal }),
}
