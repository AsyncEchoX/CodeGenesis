/**
 * 环境变量配置
 */
import { CodeGenTypeEnum } from '@/utils/codeGenTypes.ts'

// 应用部署域名
export const DEPLOY_DOMAIN = import.meta.env.VITE_DEPLOY_DOMAIN || 'http://localhost'

// API 基础地址
export const API_BASE_URL = import.meta.env.VITE_API_BASE_URL || 'http://localhost:8123/api'

// 静态资源地址
export const STATIC_BASE_URL = `${API_BASE_URL}/static`

// 获取部署应用的完整URL（统一补齐末尾斜杠，兼容相对路径配置）
export const getDeployUrl = (deployKey: string) => {
  const rawDomain = DEPLOY_DOMAIN.replace(/\/+$/, '')
  const domain =
    rawDomain.startsWith('/') && typeof window !== 'undefined'
      ? `${window.location.origin}${rawDomain}`
      : rawDomain
  return `${domain}/${deployKey}/`
}

// 获取静态资源预览URL
export const getStaticPreviewUrl = (codeGenType: string, appId: string, versionId?: string) => {
  const stamp = versionId ? `__version/${versionId}/` : ''
  const baseUrl = `${STATIC_BASE_URL}/${codeGenType}_${appId}/${stamp}`
  // 如果是 Vue 项目，浏览地址需要添加 dist 后缀
  if (codeGenType === CodeGenTypeEnum.VUE_PROJECT) {
    return `${baseUrl}dist/index.html`
  }
  return baseUrl
}
