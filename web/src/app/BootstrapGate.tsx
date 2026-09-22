import { Navigate, useLocation } from 'react-router-dom'
import type { ReactNode } from 'react'
import { useSession } from './SessionProvider'
import { RequestStatus } from '../components/RequestStatus'
import { SetupPage } from '../features/auth/SetupPage'
import { LoginPage } from '../features/auth/LoginPage'

function isLocalPage(path: string) { return ['/today', '/chat', '/me', '/settings', '/questions', '/workouts', '/nutrition', '/overview'].includes(path) || /^\/questions\/\d+$/.test(path) }

export function BootstrapGate({ children }: { children: ReactNode }) {
  const state = useSession()
  const location = useLocation()
  if (state.phase === 'checking' || state.phase === 'logout-pending')
    return <section className="auth-panel"><RequestStatus message={state.phase === 'checking' ? 'Открываем твоё пространство…' : 'Выходим…'} /></section>
  if (state.phase === 'unavailable')
    return <section className="auth-panel"><h1>Приложение недоступно</h1><RequestStatus error message={state.message!} retry={() => void state.refresh()} /></section>
  if (state.phase === 'logout-unconfirmed')
    return <section className="auth-panel"><h1>Проверим выход</h1><RequestStatus error message={state.message!} retry={() => void state.logout()} /></section>
  if (state.phase === 'setup') {
    if (location.pathname !== '/setup') return <Navigate to="/setup" replace />
    return <SetupPage status={state.setup!} />
  }
  if (state.phase === 'login') {
    if (location.pathname !== '/login') {
      const next = isLocalPage(location.pathname) ? location.pathname : '/today'
      return <Navigate to={'/login?next=' + encodeURIComponent(next)} replace />
    }
    return <LoginPage />
  }
  if (['/setup', '/login', '/'].includes(location.pathname)) {
    const next = new URLSearchParams(location.search).get('next')
    return <Navigate to={next && isLocalPage(next) ? next : '/today'} replace />
  }
  return children
}
