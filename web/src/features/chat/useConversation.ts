import { useCallback, useEffect, useRef, useState } from 'react'
import { api, ApiError, errorMessage } from '../../lib/api'
import { usePersonalRefresh } from '../../lib/personalRefresh'
import { currentScope, isActive, isRunning } from './types'
import type { ChatScope, Submission, Turn } from './types'

interface PendingAction { path: string; body: { clientRequestId: string; expectedRevision?: number; kind?: string; text?: string } }
interface Draft { text: string; context: ChatScope; pending?: Submission; pendingAction?: PendingAction }
function load(key: string): Draft {
  try { const value = JSON.parse(sessionStorage.getItem(key) || 'null') as Draft | null
    if (value && typeof value.text === 'string' && ['NOW', 'PERIOD'].includes(value.context.scope)) return value
  } catch { /* A missing or invalid local draft is not conversation history. */ }
  return { text: '', context: currentScope }
}
function merge(previous: Turn[], incoming: Turn[]) {
  const byId = new Map(previous.map(turn => [turn.id, turn]))
  incoming.forEach(turn => byId.set(turn.id, turn))
  return [...byId.values()].sort((a, b) => a.ordinal - b.ordinal)
}
export function useConversation(conversationId: string, storageScope: string, onAccepted: () => void) {
  const key = 'healthpal.chat.v1.' + storageScope + '.' + conversationId
  const [draft, setDraft] = useState<Draft>(() => load(key))
  const [turns, setTurns] = useState<Turn[]>([]), [loading, setLoading] = useState(true)
  const [error, setError] = useState(''), [sending, setSending] = useState(false), [older, setOlder] = useState(false)
  const live = useRef(true), busy = useRef(false), pages = useRef<(number | null)[]>([null])
  const base = '/conversations/' + conversationId + '/turns'
  const initialPending = useRef(draft.pending)
  const initialAction = useRef(draft.pendingAction)
  const acceptedCallback = useRef(onAccepted); acceptedCallback.current = onAccepted
  useEffect(() => {
    try { sessionStorage.setItem(key, JSON.stringify(draft)) } catch { /* In-memory draft remains usable. */ }
  }, [key, draft])
  const refresh = useCallback(async () => {
    try {
      const results = await Promise.all(pages.current.map(before => api.get<Turn[]>(base + (before ? '?beforeOrdinal=' + before : ''))))
      if (live.current) { setTurns(previous => merge(previous, results.flat())); setOlder(results.at(-1)!.length === 30); setError('') }
    } catch (e) { if (live.current) setError(errorMessage(e)) }
    finally { if (live.current) setLoading(false) }
  }, [base])
  usePersonalRefresh(refresh, false)
  const transmit = useCallback(async (request: Submission, lookup: boolean) => {
    if (busy.current) return
    busy.current = true; setSending(true); setError('')
    const accept = (turn: Turn) => {
      if (!live.current) return
      setTurns(previous => merge(previous, [turn]))
      setDraft(previous => ({ ...previous, text: '', pending: undefined }))
      acceptedCallback.current()
    }
    try {
      if (lookup) {
        try { accept(await api.get<Turn>(base + '/by-request/' + request.clientRequestId)); return }
        catch (e) { if (!(e instanceof ApiError) || e.status !== 404) throw e }
      }
      accept(await api.post<Turn>(base, request))
    } catch (e) {
      if (!live.current) return
      if (e instanceof ApiError && (e.status === 0 || e.status >= 500) && !['CHAT_DISABLED', 'CHAT_CONFIG_INVALID', 'EXTERNAL_PROCESSING_DISABLED'].includes(e.code || '')) {
        try { accept(await api.get<Turn>(base + '/by-request/' + request.clientRequestId)) }
        catch { if (live.current) setError('Связь прервалась. Проверь отправку перед новым вопросом.') }
      } else {
        setDraft(previous => ({ ...previous, pending: undefined }))
        setError(errorMessage(e))
        if (e instanceof ApiError && e.code === 'TURN_IN_PROGRESS') void refresh()
      }
    } finally { busy.current = false; if (live.current) setSending(false) }
  }, [base, refresh])
  const performAction = useCallback(async (action: PendingAction) => {
    if (busy.current) return
    busy.current = true; setSending(true); setError('')
    try {
      const turn = await api.post<Turn>(action.path, action.body)
      if (live.current) { setTurns(previous => merge(previous, [turn])); setDraft(previous => ({ ...previous, pendingAction: undefined })); acceptedCallback.current() }
    } catch (e) {
      if (live.current) {
        setError(errorMessage(e))
        if (e instanceof ApiError && ((e.status > 0 && e.status < 500) || ['CHAT_DISABLED', 'CHAT_CONFIG_INVALID', 'EXTERNAL_PROCESSING_DISABLED'].includes(e.code || ''))) setDraft(previous => ({ ...previous, pendingAction: undefined }))
      }
    } finally { busy.current = false; if (live.current) setSending(false) }
  }, [])
  useEffect(() => {
    live.current = true; void refresh()
    if (initialPending.current) void transmit(initialPending.current, true)
    else if (initialAction.current) void performAction(initialAction.current)
    const focus = () => { if (!document.hidden) void refresh() }
    window.addEventListener('focus', focus); document.addEventListener('visibilitychange', focus)
    const timer = window.setInterval(focus, 30_000)
    return () => { live.current = false; clearInterval(timer); window.removeEventListener('focus', focus); document.removeEventListener('visibilitychange', focus) }
  }, [refresh, transmit, performAction])
  const active = turns.find(isActive)
  useEffect(() => {
    if (!active || !isRunning(active)) return
    let cancelled = false, timer: ReturnType<typeof setTimeout>
    const started = Date.now()
    const poll = async () => {
      let finished = false
      try {
        const turn = await api.get<Turn>(base + '/' + active.id)
        if (!cancelled) { setTurns(previous => merge(previous, [turn])); finished = !isRunning(turn) }
      } catch (e) { if (!cancelled) setError(errorMessage(e)) }
      if (!cancelled && !finished) timer = setTimeout(poll, Date.now() - started > 15_000 ? 5000 : 1500)
    }
    timer = setTimeout(poll, 1500)
    return () => { cancelled = true; clearTimeout(timer) }
  }, [active?.id, active?.status, base])
  function send(text = draft.text, context = draft.context) {
    if (busy.current || draft.pending || draft.pendingAction || active || !text.trim()) return
    const request = { clientRequestId: crypto.randomUUID(), text, context }
    const pendingDraft = { text, context, pending: request }
    try { sessionStorage.setItem(key, JSON.stringify(pendingDraft)) } catch { /* Keep the pending request in memory. */ }
    setDraft(pendingDraft); void transmit(request, false)
  }
  async function loadOlder() {
    if (!turns.length || loading) return
    const before = turns[0].ordinal
    setLoading(true)
    if (!pages.current.includes(before)) pages.current.push(before)
    await refresh()
  }
  async function cancel(turn: Turn) {
    try { const result = await api.post<Turn>(base + '/' + turn.id + '/cancel')
      if (live.current) setTurns(previous => merge(previous, [result]))
    } catch (e) { if (live.current) { setError(errorMessage(e)); void refresh() } }
  }
  function act(path: string, body: PendingAction['body']) {
    if (busy.current || draft.pendingAction || draft.pending) return
    const pendingAction = { path, body }, updated = { ...draft, pendingAction }
    try { sessionStorage.setItem(key, JSON.stringify(updated)) } catch { /* Retain the same request in memory. */ }
    setDraft(updated); void performAction(pendingAction)
  }
  return { turns, loading, error, sending, older, active, draft, send, cancel, loadOlder,
    continueTurn: (turn: Turn, kind: 'CONFIRM' | 'CLARIFY', text?: string) => act(base + '/' + turn.id + '/continue', { clientRequestId: crypto.randomUUID(), expectedRevision: turn.continuationVersion, kind, text }),
    undo: (id: string) => act('/conversations/' + conversationId + '/operations/' + id + '/undo', { clientRequestId: crypto.randomUUID() }),
    setText: (text: string) => setDraft(previous => ({ ...previous, text })),
    setContext: (context: ChatScope) => setDraft(previous => ({ ...previous, context })),
    recover: () => { if (draft.pending) void transmit(draft.pending, true); else if (draft.pendingAction) void performAction(draft.pendingAction) } }
}
