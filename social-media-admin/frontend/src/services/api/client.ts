import axios, { AxiosError, type AxiosRequestConfig, type InternalAxiosRequestConfig } from 'axios'
import type { ApiErrorBody, LoginResult } from '@/types/api'

/**
 * Centralised Axios client.
 * - Access token lives in memory only (never localStorage/sessionStorage → not readable by XSS persistence).
 * - Refresh token is an httpOnly, SameSite=Strict cookie set by the backend; the browser sends it
 *   automatically (withCredentials) and JS can never read it.
 * - State-changing requests carry X-Requested-With as a CSRF guard the backend must enforce.
 */
let accessToken: string | null = null
let onSessionExpired: (() => void) | null = null

export const tokenStore = {
  get: () => accessToken,
  set: (t: string | null) => { accessToken = t },
}
export const setSessionExpiredHandler = (fn: () => void) => { onSessionExpired = fn }

export const api = axios.create({
  baseURL: `${import.meta.env.VITE_API_BASE_URL ?? ''}/api/admin`,
  timeout: Number(import.meta.env.VITE_API_TIMEOUT_MS ?? 15000),
  withCredentials: true,
  headers: { 'X-Requested-With': 'admin-panel' },
})

api.interceptors.request.use((config: InternalAxiosRequestConfig) => {
  if (accessToken) config.headers.Authorization = `Bearer ${accessToken}`
  return config
})

let refreshing: Promise<string | null> | null = null

/** Single-flight refresh so parallel 401s trigger exactly one refresh call. */
export function refreshAccessToken(): Promise<string | null> {
  refreshing ??= axios
    .post<LoginResult>(`${api.defaults.baseURL}/auth/refresh`, null, {
      withCredentials: true,
      headers: { 'X-Requested-With': 'admin-panel' },
      timeout: api.defaults.timeout,
    })
    .then((res) => { accessToken = res.data.accessToken; return accessToken })
    .catch(() => { accessToken = null; return null })
    .finally(() => { refreshing = null })
  return refreshing
}

api.interceptors.response.use(
  (res) => res,
  async (error: AxiosError<ApiErrorBody>) => {
    const original = error.config as (AxiosRequestConfig & { _retried?: boolean }) | undefined
    const isAuthCall = original?.url?.startsWith('/auth/')
    if (error.response?.status === 401 && original && !original._retried && !isAuthCall) {
      original._retried = true
      const token = await refreshAccessToken()
      if (token) return api(original)
      onSessionExpired?.()
    }
    if (error.response?.status === 403 && (error.response.data as { code?: string } | undefined)?.code === 'MFA_SETUP_REQUIRED' && window.location.pathname !== '/security') {
      window.location.assign('/security')
    }
    return Promise.reject(error)
  },
)

export class ApiError extends Error {
  status?: number
  requestId?: string
  fieldErrors?: Record<string, string>
  constructor(message: string, status?: number, requestId?: string, fieldErrors?: Record<string, string>) {
    super(message)
    this.status = status
    this.requestId = requestId
    this.fieldErrors = fieldErrors
  }
}

/** Normalises any thrown value into a user-presentable ApiError. */
export function toApiError(e: unknown): ApiError {
  if (axios.isAxiosError<ApiErrorBody>(e)) {
    if (!e.response) return new ApiError(e.code === 'ECONNABORTED' ? 'The request timed out.' : 'Cannot reach the server.')
    const b = e.response.data
    const fallback = e.response.status === 403 ? 'You do not have permission to do that.' : 'Request failed.'
    return new ApiError(b?.message ?? b?.error ?? fallback, e.response.status, b?.requestId, b?.fieldErrors)
  }
  return new ApiError(e instanceof Error ? e.message : 'Unexpected error.')
}
