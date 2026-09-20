import { useRef, useState } from 'react'
import { ContextDialog } from '../../components/ContextDialog'
import { api, errorMessage } from '../../lib/api'
import type { Goal, Submit } from './types'
export function GoalEditor({ goal, submit, onClose }: { goal?: Goal; submit: Submit; onClose: () => void }) {
  const [name, setName] = useState(goal?.name || ''), [type, setType] = useState(goal?.type || 'HABIT')
  const [metric, setMetric] = useState(goal?.metric || 'CUSTOM'), [min, setMin] = useState(goal?.minimum?.toString() || '')
  const [max, setMax] = useState(goal?.maximum?.toString() || ''), [unit, setUnit] = useState(goal?.unit || '')
  const [deadline, setDeadline] = useState(goal?.deadline || ''), [error, setError] = useState(''), [busy, setBusy] = useState(false)
  const [current, setCurrent] = useState(goal), [unknown, setUnknown] = useState(false)
  const pending = useRef<Record<string, unknown> | null>(null)
  const save = async () => { setBusy(true); setError('')
    pending.current ??= { commandId: crypto.randomUUID(), expectedGoalVersion: current?.version || 0,
      parameters: { name, type, metric, minimum: min ? Number(min) : null, maximum: max ? Number(max) : null, unit: min || max ? unit : null, deadline: deadline || null } }
    try { await submit('goal', current ? '/goals/' + current.id + '/replacements' : '/goals', pending.current); onClose() }
    catch (e) { setError(errorMessage(e)); const uncertain = (e as { code?: string }).code === 'CONNECTION_UNKNOWN'; setUnknown(uncertain); if (!uncertain) pending.current = null }
    finally { setBusy(false) }
  }
  return <ContextDialog title={goal ? 'Изменить цель' : 'Выбрать цель'} onClose={onClose}><form className="form-stack" onSubmit={e => { e.preventDefault(); void save() }}>
    <fieldset className="form-stack" disabled={busy || unknown}>
    <label>Моя цель<input required maxLength={160} value={name} onChange={e => setName(e.target.value)} /></label>
    <div className="date-fields"><label>Направление<select value={type} onChange={e => setType(e.target.value)}>{Object.entries({ HABIT: 'Привычка', HEALTH: 'Самочувствие', PERFORMANCE: 'Результат', MAINTENANCE: 'Поддержание', WEIGHT_LOSS: 'Снижение веса', MUSCLE_GAIN: 'Набор мышц', CUSTOM: 'Другое' }).map(([k, v]) => <option key={k} value={k}>{v}</option>)}</select></label>
    <label>Показатель<select value={metric} onChange={e => setMetric(e.target.value)}>{Object.entries({ CUSTOM: 'Без обязательного показателя', FREQUENCY: 'Частота', STRENGTH: 'Сила', WEIGHT: 'Вес', BODY_FAT: 'Доля жира', VOLUME: 'Объём', CALORIES: 'Калории' }).map(([k, v]) => <option key={k} value={k}>{v}</option>)}</select></label></div>
    <p className="muted">Числовой ориентир и срок необязательны.</p>
    <div className="date-fields"><label>От<input type="number" step="any" value={min} onChange={e => setMin(e.target.value)} /></label><label>До<input type="number" step="any" value={max} onChange={e => setMax(e.target.value)} /></label></div>
    {min || max ? <label>Единица<input required maxLength={32} placeholder="Например, раз/неделю" value={unit} onChange={e => setUnit(e.target.value)} /></label> : null}
    <label>Срок<input type="date" value={deadline} onChange={e => setDeadline(e.target.value)} /></label>
    </fieldset>
    {error ? <p role="alert" className="request-status error">{error}</p> : null}
    {error && !unknown ? <button type="button" className="text-button" onClick={() => { void api.get<Goal[]>('/goals').then(items => { const active = items.find(g => g.primary && g.status === 'ACTIVE'); setCurrent(active); setError('Актуальная цель: ' + (active?.name || 'не выбрана') + '. Проверь черновик перед заменой.') }).catch(e => setError(errorMessage(e))) }}>Сверить актуальную цель</button> : null}
    <button className="button primary" disabled={busy}>{busy ? 'Сохраняем…' : unknown ? 'Проверить и повторить ту же команду' : 'Сохранить цель'}</button>
  </form></ContextDialog>
}
