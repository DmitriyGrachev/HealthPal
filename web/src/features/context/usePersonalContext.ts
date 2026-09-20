import { useCallback, useEffect, useRef, useState } from 'react'
import { api, ApiError, errorMessage } from '../../lib/api'
import { usePersonalRefresh } from '../../lib/personalRefresh'
import type { Definition, Receipt, Snapshot, Submit } from './types'

export function usePersonalContext(owner: number, zone: string, range: string) {
  const [data, setData] = useState<Snapshot>()
  const [definitions, setDefinitions] = useState<Definition[]>([])
  const [loading, setLoading] = useState(true), [error, setError] = useState('')
  const [notice, setNotice] = useState(''), [busy, setBusy] = useState(false)
  const storageKey = 'healthpal:pending-context:' + owner
  const [pending, setPending] = useState<{ kind: 'fact' | 'goal'; commandId: string } | null>(() => {
    try { return JSON.parse(sessionStorage.getItem(storageKey) || 'null') } catch { return null }
  })
  const generation = useRef(0)
  const lastCommand = useRef<{ kind: 'fact' | 'goal'; path: string; body: Record<string, unknown>; remove?: { id: string; version: number } } | null>(null)
  const reload = useCallback(async () => {
    const version = ++generation.current; setLoading(true); setError('')
    try {
      const [snapshot, defs] = await Promise.all([api.get<Snapshot>('/context' + range), api.get<Definition[]>('/fact-definitions')])
      if (version === generation.current) { setData(snapshot); setDefinitions(defs) }
    } catch (e) { if (version === generation.current) setError(errorMessage(e)) }
    finally { if (version === generation.current) setLoading(false) }
  }, [range])
  usePersonalRefresh(reload)
  useEffect(() => { void reload()
    return () => { generation.current++ }
  }, [reload, zone])
  useEffect(() => {
    if (!data?.nextValidityBoundary) return
    const delay = Math.min(2_147_483_647, Math.max(500, Date.parse(data.nextValidityBoundary) - Date.now() + 150))
    const timer = setTimeout(() => void reload(), delay)
    return () => clearTimeout(timer)
  }, [data?.nextValidityBoundary, reload])
  const clearPending = useCallback(() => { sessionStorage.removeItem(storageKey); setPending(null); lastCommand.current = null }, [storageKey])
  const checkPending = useCallback(async () => {
    if (!pending) return
    try { await api.get<Receipt>('/' + pending.kind + '-commands/' + pending.commandId); clearPending(); setNotice('Сохранение подтверждено.'); await reload() }
    catch { setNotice('Результат пока неизвестен. Проверь сохранение ещё раз. Новая запись не отправлена.') }
  }, [pending, clearPending, reload])
  useEffect(() => { if (pending) void checkPending() }, []) // Recover only once on mount; never resend a persisted payload.
  const submit: Submit = async (kind, path, body, remove) => {
    const commandId = String(body.commandId)
    if (pending && pending.commandId !== commandId) throw new Error('Сначала проверь предыдущее сохранение.')
    lastCommand.current = { kind, path, body, remove }
    setBusy(true)
    const meta = { kind, commandId }; setPending(meta); sessionStorage.setItem(storageKey, JSON.stringify(meta))
    try {
      let receipt: Receipt
      try { receipt = remove ? await api.delete<Receipt>(path, commandId, remove.version) : await api.post<Receipt>(path, body) }
      catch (e) {
        if (e instanceof ApiError && e.status > 0 && e.status < 500) { clearPending(); throw e }
        receipt = await api.get<Receipt>('/' + kind + '-commands/' + commandId).catch(() => {
          throw new ApiError({ code: 'CONNECTION_UNKNOWN', status: 0, message: 'Результат пока неизвестен. Повтори проверку сохранения.' })
        })
      }
      clearPending(); setNotice(receipt.outcome === 'FORGOTTEN' ? 'Запись удалена из памяти.' : 'Сохранено.'); await reload()
      return receipt
    } finally { setBusy(false) }
  }
  const retryPending = async () => {
    const command = lastCommand.current
    if (!command) return
    try { await submit(command.kind, command.path, command.body, command.remove) }
    catch (e) { setNotice(errorMessage(e)) }
  }
  return { data, definitions, loading, error, notice, busy, pending, reload, submit, checkPending, setNotice,
    canRetry: Boolean(lastCommand.current), retryPending }
}
