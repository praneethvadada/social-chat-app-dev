import { useEffect } from 'react'
import { BrowserRouter } from 'react-router-dom'
import { Toaster } from 'sonner'
import { ErrorBoundary } from '@/components/common/ErrorBoundary'
import { setSessionExpiredHandler } from '@/services/api/client'
import AppRoutes from '@/routes/AppRoutes'
import { useAppDispatch, useAppSelector } from '@/store'
import { restoreSession, sessionExpired } from '@/store/authSlice'
import { applyTheme } from '@/store/themeSlice'

export default function App() {
  const dispatch = useAppDispatch()
  const theme = useAppSelector((s) => s.theme.mode)
  useEffect(() => { applyTheme(theme) }, [theme])
  useEffect(() => {
    setSessionExpiredHandler(() => dispatch(sessionExpired()))
    dispatch(restoreSession())
  }, [dispatch])
  return (<ErrorBoundary fullPage><BrowserRouter><AppRoutes /><Toaster richColors position="top-right" /></BrowserRouter></ErrorBoundary>)
}
