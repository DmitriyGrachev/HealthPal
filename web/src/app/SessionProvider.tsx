import { createContext, useCallback, useContext, useEffect, useRef, useState } from 'react'
import type { ReactNode } from 'react'
import { api, ApiError, clearCsrf, errorMessage } from '../lib/api'
import type { SessionView, SettingsView, SetupStatus } from '../lib/contracts'
import { clearChatDrafts } from '../features/chat/types'

type Phase = 'checking' | 'setup' | 'login' | 'ready' | 'unavailable' | 'logout-pending' | 'logout-unconfirmed'
interface State { phase: Phase; setup?: SetupStatus; session?: SessionView; settings?: SettingsView; message?: string }
interface SessionContextValue extends State {
  refresh: () => Promise<void>
  updateSettings: (settings: SettingsView) => void
  logout: () => Promise<void>
}
const SessionContext = createContext<SessionContextValue | null>(null)

export function SessionProvider({ children }: { children: ReactNode }) {
  const [state, setState] = useState<State>({ phase: 'checking' })
  const generation = useRef(0)
  const phase = useRef(state.phase)
  phase.current = state.phase
  const refresh = useCallback(async () => {
    const current = ++generation.current
    try {
      const [setup, session] = await Promise.all([
        api.get<SetupStatus>('/auth/setup-status', true),
        api.get<SessionView>('/auth/session', true).catch(error => {
          if (error instanceof ApiError && error.status === 401) return undefined
          throw error
        }),
      ])
      let next: State
      if (setup.state !== 'READY') next = { phase: 'setup', setup }
      else if (!session) next = { phase: 'login', setup }
      else next = { phase: 'ready', setup, session, settings: await api.get<SettingsView>('/settings') }
      if (generation.current === current) setState(next)
    } catch (error) {
      if (generation.current === current) setState({ phase: 'unavailable', message: errorMessage(error) })
    }
  }, [])
  useEffect(() => {
    void refresh()
    const unauthorized = () => { generation.current++; clearCsrf(); clearChatDrafts(); setState({ phase: 'login' }) }
    const focus = () => { if (phase.current === 'ready') void refresh() }
    window.addEventListener('healthpal:unauthorized', unauthorized)
    window.addEventListener('focus', focus)
    return () => { generation.current++; window.removeEventListener('healthpal:unauthorized', unauthorized); window.removeEventListener('focus', focus) }
  }, [refresh])
  const updateSettings = useCallback((settings: SettingsView) => setState(previous => ({ ...previous, settings })), [])
  const logout = useCallback(async () => {
    clearChatDrafts()
    generation.current++
    setState({ phase: 'logout-pending' })
    try {
      await api.post<void>('/auth/logout')
      clearCsrf()
      setState({ phase: 'login' })
    } catch {
      try {
        await api.get<SessionView>('/auth/session', true)
        setState({ phase: 'logout-unconfirmed', message: 'Сессия ещё открыта. Повтори выход.' })
      } catch (error) {
        if (error instanceof ApiError && error.status === 401) { clearCsrf(); setState({ phase: 'login' }) }
        else setState({ phase: 'logout-unconfirmed', message: 'Не удалось подтвердить выход. Личные разделы скрыты до проверки.' })
      }
    }
  }, [])
  return <SessionContext.Provider value={{ ...state, refresh, updateSettings, logout }}>{children}</SessionContext.Provider>
}
export function useSession() {
  const value = useContext(SessionContext)
  if (!value) throw new Error('SessionProvider is required')
  return value
}
