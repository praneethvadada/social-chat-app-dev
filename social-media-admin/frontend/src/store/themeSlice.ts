import { createSlice } from '@reduxjs/toolkit'

type Theme = 'light' | 'dark'
const KEY = 'admin-theme'
const read = (): Theme => {
  try { const v = localStorage.getItem(KEY); if (v === 'light' || v === 'dark') return v } catch { /* storage unavailable */ }
  return window.matchMedia?.('(prefers-color-scheme: dark)').matches ? 'dark' : 'light'
}
export const applyTheme = (t: Theme) => {
  document.documentElement.classList.toggle('dark', t === 'dark')
  try { localStorage.setItem(KEY, t) } catch { /* ignore */ }
}
const slice = createSlice({
  name: 'theme',
  initialState: { mode: read() as Theme },
  reducers: { toggleTheme: (s) => { s.mode = s.mode === 'dark' ? 'light' : 'dark'; applyTheme(s.mode) } },
})
export const { toggleTheme } = slice.actions
export default slice.reducer
