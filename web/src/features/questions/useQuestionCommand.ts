import { useRef, useState } from 'react'
import { api, ApiError, errorMessage } from '../../lib/api'
import { useSession } from '../../app/SessionProvider'
import type { Receipt } from './types'
interface Pending { path: string; body: Record<string, unknown>; createConversation?: string }
export function useQuestionCommand(scope: string) {
  const { session } = useSession()
  const key = 'healthpal.questions.v1.' + session!.owner.id + '.' + session!.owner.lifecycleEpoch + '.' + scope
  const [pending, setPending] = useState<Pending | null>(() => { try { return JSON.parse(sessionStorage.getItem(key) || 'null') as Pending | null } catch { return null } })
  const [busy, setBusy] = useState(false), [error, setError] = useState('')
  const running = useRef(false)
  function retain(value: Pending | null) {
    setPending(value)
    try { if (value) sessionStorage.setItem(key, JSON.stringify(value)); else sessionStorage.removeItem(key) } catch { /* In-memory recovery remains available. */ }
  }
  async function run(request: Pending): Promise<Receipt | undefined> {
    if (running.current) return
    running.current = true; setBusy(true); setError(''); retain(request)
    try {
      if (request.createConversation) await api.post('/conversations', { id: request.createConversation })
      const result = await api.post<Receipt>(request.path, request.body)
      retain(null); return result
    } catch (e) {
      setError(errorMessage(e))
      if (e instanceof ApiError && e.status >= 400 && e.status < 500 && !['RATE_LIMIT_EXCEEDED', 'CSRF_INVALID'].includes(e.code)) retain(null)
    } finally { running.current = false; setBusy(false) }
  }
  return { busy, error, pending, retry: () => pending ? run(pending) : Promise.resolve(undefined),
    submit: (path: string, body: Record<string, unknown>, createConversation?: string) =>
      run(pending || { path, body: { ...body, commandId: crypto.randomUUID() }, createConversation }) }
}
export function useQuestionDraft<T>(scope: string, initial: T) {
  const { session } = useSession()
  const key = 'healthpal.questions.v1.' + session!.owner.id + '.' + session!.owner.lifecycleEpoch + '.draft.' + scope
  const [draft, setState] = useState<T>(() => { try { return JSON.parse(sessionStorage.getItem(key) || 'null') as T || initial } catch { return initial } })
  function setDraft(value: T) { setState(value); try { sessionStorage.setItem(key, JSON.stringify(value)) } catch { /* Keep the current form usable. */ } }
  function clear() { try { sessionStorage.removeItem(key) } catch { /* No persisted draft. */ } }
  return { draft, setDraft, clear }
}
