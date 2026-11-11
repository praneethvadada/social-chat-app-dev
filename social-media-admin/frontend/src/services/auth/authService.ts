import { api, refreshAccessToken, tokenStore } from '@/services/api/client'
import type { AdminProfile, LoginResult } from '@/types/api'

export const authService = {
  async login(identifier: string, password: string): Promise<LoginResult> {
    const { data } = await api.post<LoginResult>('/auth/login', { identifier, password })
    if (!data.mfaRequired) tokenStore.set(data.accessToken)
    return data
  },
  async verifyMfa(challengeToken: string, code: string): Promise<LoginResult> {
    const { data } = await api.post<LoginResult>('/auth/mfa/verify', { token: challengeToken, code })
    tokenStore.set(data.accessToken)
    return data
  },
  /** Restores a session after a page reload using the httpOnly refresh cookie. */
  async restore(): Promise<AdminProfile | null> {
    if (!(await refreshAccessToken())) return null
    const { data } = await api.get<AdminProfile>('/auth/me')
    return data
  },
  async logout(): Promise<void> {
    try { await api.post('/auth/logout') } finally { tokenStore.set(null) }
  },
  mfaStatus: () => api.get<{ enabled: boolean; recoveryCodesLeft: number; requiredForYou: boolean; requiredFromRank: number }>('/auth/mfa/status').then((r) => r.data),
  mfaSetup: () => api.post<{ secret: string; otpauthUri: string }>('/auth/mfa/setup').then((r) => r.data),
  mfaEnable: (code: string) => api.post<{ recoveryCodes: string[] }>('/auth/mfa/enable', { code }).then((r) => r.data),
  mfaRecoveryCodes: (code: string) => api.post<{ recoveryCodes: string[] }>('/auth/mfa/recovery-codes', { code }).then((r) => r.data),
  mfaDisable: (password: string, code: string) => api.post('/auth/mfa/disable', { password, code }).then((r) => r.data),
}
