import { useRef, useState } from 'react'
import { useSession } from '../../app/SessionProvider'
import { api, ApiError, errorMessage } from '../../lib/api'
import type { Command, Confirmation, Pending, Receipt } from './types'
export function useNutritionStorageKey() { const { session } = useSession(); return 'healthpal.nutrition.v1.' + session!.owner.id + '.' + session!.owner.lifecycleEpoch }
export function useNutritionCommand() {
  const prefix = useNutritionStorageKey(), key = prefix + '.pending'
  const [pending, setPending] = useState<Pending | null>(() => { try { return JSON.parse(sessionStorage.getItem(key) || 'null') } catch { return null } })
  const running = useRef(false), [busy, setBusy] = useState(false), [error, setError] = useState('')
  function retain(value: Pending | null) { setPending(value); try { if (value) sessionStorage.setItem(key, JSON.stringify(value)); else sessionStorage.removeItem(key) } catch { /* Memory still keeps the current request. */ } }
  async function run(value: Pending): Promise<Receipt | undefined> {
    if (running.current) return
    running.current = true; setBusy(true); setError(''); retain(value)
    try {
      const receipt = await api.post<Receipt>('/nutrition' + value.path, value.body); retain(null)
      if (value.path === '/commands') {
        const c = value.body
        if (c.action === 'CREATE_MEAL' || c.action === 'UPDATE_MEAL' || c.action === 'CREATE_FOOD' || c.action === 'UPDATE_FOOD') {
          try { sessionStorage.removeItem(prefix + '.draft.' + (c.action.endsWith('_FOOD') ? 'food.' : 'meal.') + (c.targetId || 'new')) } catch { /* Optional draft storage. */ }
        }
      }
      return receipt
    } catch (e) {
      setError(errorMessage(e))
      if (e instanceof ApiError && e.status >= 400 && e.status < 500 && !['CSRF_INVALID', 'RATE_LIMIT_EXCEEDED'].includes(e.code)) retain(null)
    } finally { running.current = false; setBusy(false) }
  }
  return { pending, busy, error, retry: () => pending ? run(pending) : Promise.resolve(undefined),
    submit: (body: Command) => pending ? Promise.resolve(undefined) : run({ path: '/commands', body: { ...body, commandId: crypto.randomUUID() } }),
    importFile: (body: Confirmation) => pending ? Promise.resolve(undefined) : run({ path: '/imports/confirm', body: { ...body, commandId: crypto.randomUUID() } }) }
}
