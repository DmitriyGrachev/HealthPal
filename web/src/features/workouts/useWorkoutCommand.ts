import { useRef, useState } from 'react'
import { useSession } from '../../app/SessionProvider'
import { api, ApiError, errorMessage } from '../../lib/api'
import type { WorkoutCommand, WorkoutReceipt } from './types'

export function useWorkoutStorageKey() {
  const { session } = useSession()
  return 'healthpal.workouts.v1.' + session!.owner.id + '.' + session!.owner.lifecycleEpoch
}
export function useWorkoutCommand() {
  const prefix = useWorkoutStorageKey(), key = prefix + '.pending'
  const [pending, setPending] = useState<WorkoutCommand | null>(() => {
    try { return JSON.parse(sessionStorage.getItem(key) || 'null') as WorkoutCommand | null } catch { return null }
  })
  const running = useRef(false)
  const [busy, setBusy] = useState(false), [error, setError] = useState('')
  function retain(value: WorkoutCommand | null) {
    setPending(value)
    try { if (value) sessionStorage.setItem(key, JSON.stringify(value)); else sessionStorage.removeItem(key) } catch { /* Memory still protects the current request. */ }
  }
  async function run(body: WorkoutCommand): Promise<WorkoutReceipt | undefined> {
    if (running.current) return
    running.current = true; setBusy(true); setError(''); retain(body)
    try {
      const result = await api.post<WorkoutReceipt>('/workouts/commands', body)
      retain(null)
      if (body.action === 'CREATE' || body.action === 'UPDATE') {
        try { sessionStorage.removeItem(prefix + '.draft.' + (body.targetKey || 'new')) } catch { /* Optional draft storage. */ }
      }
      return result
    } catch (e) {
      setError(errorMessage(e))
      if (e instanceof ApiError && e.status >= 400 && e.status < 500 && !['RATE_LIMIT_EXCEEDED', 'CSRF_INVALID'].includes(e.code)) retain(null)
    } finally { running.current = false; setBusy(false) }
  }
  return { busy, error, pending, retry: () => pending ? run(pending) : Promise.resolve(undefined),
    submit: (body: WorkoutCommand) => pending ? Promise.resolve(undefined) : run({ ...body, commandId: crypto.randomUUID() }) }
}
