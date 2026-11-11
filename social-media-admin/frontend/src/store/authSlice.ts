import { createAsyncThunk, createSlice, type PayloadAction } from '@reduxjs/toolkit'
import { authService } from '@/services/auth/authService'
import { toApiError } from '@/services/api/client'
import type { AdminProfile } from '@/types/api'

interface AuthState {
  admin: AdminProfile | null
  status: 'booting' | 'anonymous' | 'authenticated'
  mfaChallengeToken: string | null
  error: string | null
}
const initialState: AuthState = { admin: null, status: 'booting', mfaChallengeToken: null, error: null }

export const restoreSession = createAsyncThunk('auth/restore', async () => authService.restore().catch(() => null))

export const login = createAsyncThunk('auth/login', async (a: { identifier: string; password: string }, { rejectWithValue }) => {
  try { return await authService.login(a.identifier, a.password) } catch (e) { return rejectWithValue(toApiError(e).message) }
})
export const verifyMfa = createAsyncThunk('auth/mfa', async (a: { token: string; code: string }, { rejectWithValue }) => {
  try { return await authService.verifyMfa(a.token, a.code) } catch (e) { return rejectWithValue(toApiError(e).message) }
})
export const logout = createAsyncThunk('auth/logout', async () => { await authService.logout().catch(() => undefined) })

const slice = createSlice({
  name: 'auth',
  initialState,
  reducers: {
    sessionExpired: (s: AuthState) => { s.admin = null; s.status = 'anonymous'; s.error = 'Your session expired. Please sign in again.' },
    clearError: (s: AuthState) => { s.error = null },
    cancelMfa: (s: AuthState) => { s.mfaChallengeToken = null },
  },
  extraReducers: (b) => {
    b.addCase(restoreSession.fulfilled, (s, a: PayloadAction<AdminProfile | null>) => {
      s.admin = a.payload; s.status = a.payload ? 'authenticated' : 'anonymous'
    })
    b.addCase(restoreSession.rejected, (s) => { s.status = 'anonymous' })
    b.addCase(login.fulfilled, (s, a) => {
      s.error = null
      if (a.payload.mfaRequired) { s.mfaChallengeToken = a.payload.mfaChallengeToken ?? null; return }
      s.admin = a.payload.admin; s.status = 'authenticated'
    })
    b.addCase(login.rejected, (s, a) => { s.error = (a.payload as string) ?? 'Sign-in failed.' })
    b.addCase(verifyMfa.fulfilled, (s, a) => { s.admin = a.payload.admin; s.status = 'authenticated'; s.mfaChallengeToken = null; s.error = null })
    b.addCase(verifyMfa.rejected, (s, a) => { s.error = (a.payload as string) ?? 'Verification failed.' })
    b.addCase(logout.fulfilled, (s) => { s.admin = null; s.status = 'anonymous'; s.mfaChallengeToken = null })
  },
})
export const { sessionExpired, clearError, cancelMfa } = slice.actions
export default slice.reducer
