import { useCallback, useEffect, useRef, useState } from 'react'
import { useSession } from '../../app/SessionProvider'
import { api, ApiError, errorMessage } from '../../lib/api'
import { usePersonalRefresh } from '../../lib/personalRefresh'
import type { FavoriteFood, Recent, ShortcutCommand, Template } from './types'
type Pending = ShortcutCommand & { commandId: string }
export function useShortcuts() {
  const { session } = useSession(), owner = session!.owner
  const key = 'healthpal.routines.v1.' + owner.id + '.' + owner.lifecycleEpoch + '.pending'
  const [templates, setTemplates] = useState<Template[]>([]), [foods, setFoods] = useState<FavoriteFood[]>([]), [recent, setRecent] = useState<Recent>()
  const [loadError, setLoadError] = useState(''), [error, setError] = useState(''), [busy, setBusy] = useState(false), running = useRef(false)
  const [pending, setPending] = useState<Pending | null>(() => { try { return JSON.parse(sessionStorage.getItem(key) || 'null') } catch { return null } })
  const generation = useRef(0)
  const refresh = useCallback(async () => {
    const current = ++generation.current
    const results = await Promise.allSettled([api.get<Template[]>('/routines/templates'), api.get<FavoriteFood[]>('/routines/foods'), api.get<Recent>('/routines/recent')])
    if (current !== generation.current) return
    const [t, f, r] = results
    if (t.status === 'fulfilled') setTemplates(t.value)
    if (f.status === 'fulfilled') setFoods(f.value)
    if (r.status === 'fulfilled') setRecent(r.value)
    setLoadError(results.some(v => v.status === 'rejected') ? 'Часть быстрых действий не загрузилась. Можно продолжать через обычные формы.' : '')
  }, [])
  useEffect(() => { void refresh(); return () => { generation.current++ } }, [refresh])
  usePersonalRefresh(refresh)
  function retain(value: Pending | null) { setPending(value); try { if (value) sessionStorage.setItem(key, JSON.stringify(value)); else sessionStorage.removeItem(key) } catch { /* Current request remains in memory. */ } }
  async function run(value: Pending) {
    if (running.current) return false
    running.current = true; setBusy(true); setError(''); retain(value)
    try { await api.post('/routines/commands', value); retain(null); await refresh(); return true }
    catch (e) { setError(errorMessage(e)); if (e instanceof ApiError && e.status >= 400 && e.status < 500 && !['CSRF_INVALID', 'RATE_LIMIT_EXCEEDED'].includes(e.code)) retain(null); await refresh(); return false }
    finally { running.current = false; setBusy(false) }
  }
  return { templates, foods, recent, loadError, error, busy, pending, refresh,
    submit: (value: ShortcutCommand) => pending ? Promise.resolve(false) : run({ ...value, commandId: crypto.randomUUID() }),
    retry: () => pending ? run(pending) : Promise.resolve(false) }
}
export type Shortcuts = ReturnType<typeof useShortcuts>
