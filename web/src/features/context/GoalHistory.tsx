import { useEffect, useRef, useState } from 'react'
import { api, errorMessage } from '../../lib/api'
import { ContextDialog } from '../../components/ContextDialog'
import type { Goal, Receipt, Submit } from './types'
export function GoalHistory({ submit, onClose }: { submit: Submit; onClose: () => void }) {
  const commandId = useRef(crypto.randomUUID())
  const [goals, setGoals] = useState<Goal[]>(), [ops, setOps] = useState<Receipt[]>([]), [error, setError] = useState(''), [busy, setBusy] = useState(false)
  useEffect(() => { let live = true; void Promise.all([api.get<Goal[]>('/goals'), api.get<Receipt[]>('/goal-operations')])
    .then(([g, o]) => { if (live) { setGoals(g); setOps(o) } }).catch(e => { if (live) setError(errorMessage(e)) }); return () => { live = false } }, [])
  const statuses: Record<string, string> = { ACTIVE: 'Действует', SUPERSEDED: 'Заменена', ACHIEVED: 'Достигнута', ABANDONED: 'Завершена', PAUSED: 'На паузе', DRAFT: 'Черновик' }
  return <ContextDialog title="История целей" onClose={onClose}>{error ? <p role="alert">{error}</p> : null}{!goals ? <p>Загружаем…</p> : goals.map(g => {
    const undo = ops.find(o => o.undoEligibleAtCommit && o.goalId === g.id && o.afterVersion === g.version && g.status === 'ACTIVE' && g.primary)
    return <section className="note-choice" key={g.id}><strong>{g.name}</strong><p className="muted">{statuses[g.status] || g.status}</p>
      {g.minimum !== null || g.maximum !== null ? <p>{g.minimum ?? '…'} — {g.maximum ?? '…'} {g.unit}</p> : null}
      {undo ? <button className="text-button" disabled={busy} onClick={async () => { setBusy(true)
        try { await submit('goal', '/goal-operations/' + undo.operationId + '/undo', { commandId: commandId.current, expectedGoalVersion: g.version }); onClose() }
        catch (e) { setError(errorMessage(e)) } finally { setBusy(false) }
      }}>Отменить замену цели</button> : null}</section>
  })}</ContextDialog>
}
