import axios, { AxiosError, type AxiosRequestConfig, type AxiosResponse } from 'axios'
import { ElMessage } from 'element-plus'
import type { ApiResponse } from '@/types/api'
import { readStorage, STORAGE_KEYS } from './storage'

export interface RequestConfig extends AxiosRequestConfig {
  /** 为 true 时不弹出全局错误提示 */
  silent?: boolean
}

export class ApiError extends Error {
  code: number
  status?: number
  constructor(message: string, code: number, status?: number) {
    super(message)
    this.name = 'ApiError'
    this.code = code
    this.status = status
  }
}

const PUBLIC_PATHS = ['/auth/login', '/auth/2fa/verify', '/settings/public']

let unauthorizedHandler: (() => void) | null = null
let handlingUnauthorized = false

/** 由 main.ts 注入，避免 request 与 router/store 循环依赖 */
export function setUnauthorizedHandler(handler: () => void) {
  unauthorizedHandler = handler
}

export const http = axios.create({
  baseURL: '/api/v1',
  timeout: 30000,
  headers: { 'Content-Type': 'application/json;charset=utf-8' }
})

http.interceptors.request.use((config) => {
  const token = readStorage<string>(STORAGE_KEYS.token, '')
  if (token && !PUBLIC_PATHS.includes(config.url ?? '')) {
    config.headers.set('Authorization', `Bearer ${token}`)
  }
  return config
})

function notify(config: RequestConfig | undefined, message: string) {
  if (!config?.silent) ElMessage.error({ message, grouping: true })
}

function handleBusinessError(code: number, message: string, status: number | undefined, config?: RequestConfig): ApiError {
  const isPublic = PUBLIC_PATHS.includes(config?.url ?? '')
  // 40102/40103/40104 是凭证或动态码错误，不应踢出登录态
  const credentialError = code === 40102 || code === 40103 || code === 40104
  if (!isPublic && !credentialError && (code === 40101 || status === 401)) {
    if (!handlingUnauthorized) {
      handlingUnauthorized = true
      ElMessage.warning({ message: message || '登录已过期，请重新登录', grouping: true })
      unauthorizedHandler?.()
      setTimeout(() => (handlingUnauthorized = false), 1000)
    }
    return new ApiError(message || '未登录或 Token 过期', code, status)
  }
  if (code === 40301 || code === 40302 || status === 403) {
    const fallback = code === 40302 ? '无权访问目标仓库' : '无功能权限'
    notify(config, message || fallback)
    return new ApiError(message || fallback, code, status)
  }
  notify(config, message || '请求失败')
  return new ApiError(message || '请求失败', code, status)
}

async function parseBlobError(blob: Blob): Promise<ApiResponse | null> {
  try {
    const parsed = JSON.parse(await blob.text())
    return parsed && typeof parsed.code === 'number' ? parsed : null
  } catch {
    return null
  }
}

http.interceptors.response.use(
  async (response: AxiosResponse) => {
    const config = response.config as RequestConfig
    if (response.config.responseType === 'blob') {
      const blob = response.data as Blob
      if (blob.type.includes('application/json')) {
        const body = await parseBlobError(blob)
        if (body && body.code !== 0) return Promise.reject(handleBusinessError(body.code, body.message, response.status, config))
      }
      return response
    }
    const body = response.data as ApiResponse
    if (body && typeof body === 'object' && 'code' in body) {
      if (body.code === 0) return response
      return Promise.reject(handleBusinessError(body.code, body.message, response.status, config))
    }
    notify(config, '接口响应格式异常')
    return Promise.reject(new ApiError('接口响应格式异常', -1, response.status))
  },
  async (error: AxiosError<ApiResponse | Blob>) => {
    if (axios.isCancel(error)) return Promise.reject(error)
    const config = error.config as RequestConfig | undefined
    const res = error.response
    if (!res) {
      const msg = error.code === 'ECONNABORTED' ? '请求超时，请稍后重试' : '网络连接失败，请检查网络或后端服务'
      notify(config, msg)
      return Promise.reject(new ApiError(msg, -1))
    }
    let body: ApiResponse | null = null
    if (res.data instanceof Blob) body = await parseBlobError(res.data)
    else if (res.data && typeof res.data === 'object' && 'code' in res.data) body = res.data
    if (body) return Promise.reject(handleBusinessError(body.code, body.message, res.status, config))
    const fallback: Record<number, string> = {
      401: '未登录或 Token 过期',
      403: '无功能权限',
      404: '接口不存在',
      500: '服务器内部错误',
      502: '后端服务不可用',
      503: '服务暂不可用',
      504: '后端服务响应超时'
    }
    return Promise.reject(handleBusinessError(res.status, fallback[res.status] ?? `请求失败（${res.status}）`, res.status, config))
  }
)

export async function request<T>(config: RequestConfig): Promise<T> {
  const res = await http.request<ApiResponse<T>>(config)
  return res.data.data
}

export const get = <T>(url: string, params?: object, config?: RequestConfig) =>
  request<T>({ ...config, method: 'GET', url, params })
export const post = <T>(url: string, data?: unknown, config?: RequestConfig) =>
  request<T>({ ...config, method: 'POST', url, data })
export const put = <T>(url: string, data?: unknown, config?: RequestConfig) =>
  request<T>({ ...config, method: 'PUT', url, data })
export const patch = <T>(url: string, data?: unknown, config?: RequestConfig) =>
  request<T>({ ...config, method: 'PATCH', url, data })
export const del = <T>(url: string, config?: RequestConfig) => request<T>({ ...config, method: 'DELETE', url })

/** 通用文件上传：POST /files/upload（file + bizType） */
export function uploadFile(file: File, bizType: 'product' | 'site', config?: RequestConfig) {
  const form = new FormData()
  form.append('file', file)
  form.append('bizType', bizType)
  return request<{ url: string }>({
    ...config,
    method: 'POST',
    url: '/files/upload',
    data: form,
    headers: { 'Content-Type': 'multipart/form-data' }
  })
}

function filenameFromDisposition(disposition?: string): string | null {
  if (!disposition) return null
  const star = /filename\*=(?:UTF-8'')?([^;]+)/i.exec(disposition)
  if (star) return decodeURIComponent(star[1].trim().replace(/^"|"$/g, ''))
  const plain = /filename="?([^";]+)"?/i.exec(disposition)
  return plain ? decodeURIComponent(plain[1]) : null
}

/** 通用 Excel Blob 下载，例如 downloadExcel('/inventory/export', filters, '库存.xlsx') */
export async function downloadExcel(url: string, params?: object, fallbackName = 'export.xlsx') {
  const res = await http.request<Blob>({ method: 'GET', url, params, responseType: 'blob', timeout: 120000 })
  const name = filenameFromDisposition(res.headers['content-disposition'] as string | undefined) ?? fallbackName
  const href = URL.createObjectURL(res.data)
  const a = document.createElement('a')
  a.href = href
  a.download = name
  document.body.appendChild(a)
  a.click()
  a.remove()
  setTimeout(() => URL.revokeObjectURL(href), 1000)
}

export default http
