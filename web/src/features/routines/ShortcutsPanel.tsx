import { useState } from 'react'
import { api, errorMessage } from '../../lib/api'
import { ContextDialog } from '../../components/ContextDialog'
import type { MealDraft } from '../nutrition/types'
import type { WorkoutDraft } from '../workouts/types'
import type { Draft, Template } from './types'
import type { Shortcuts } from './useShortcuts'
import '../../styles/routines.css'
export function ShortcutStatus({ value, onRecovered }: { value: Shortcuts; onRecovered?: () => void }) {
  return <>{value.error ? <p role="alert" className="request-status error">{value.error}</p> : null}{value.pending ? <div className="request-status"><p>Результат действия пока неизвестен. Повторная проверка безопасна.</p><button className="button" disabled={value.busy} onClick={async () => { if (await value.retry()) onRecovered?.() }}>Проверить действие с шаблоном или избранным</button></div> : null}</>
}
export function ShortcutsPanel({ value, kind, today, onApply, open }: { value: Shortcuts; kind: 'meal' | 'workout'; today: string; onApply: (draft: Draft) => void; open?: boolean }) {
  const [error, setError] = useState(''), [loading, setLoading] = useState(false), [deleting, setDeleting] = useState<Template>()
  const blocked = value.busy || Boolean(value.pending), templates = value.templates.filter(t => t[kind])
  async function apply(id: string) { setLoading(true); setError(''); try { onApply(await api.get<Draft>('/routines/templates/' + id + '/draft')) } catch (e) { setError(errorMessage(e)) } finally { setLoading(false) } }
  return <details className="panel shortcuts-panel" open={open || undefined}><summary>Шаблоны и недавнее</summary><div className="form-stack">
    <p className="field-help">Повтор открывает черновик на сегодня. Запись появится только после сохранения формы.</p>
    {value.loadError ? <p role="alert">{value.loadError} <button className="text-button" onClick={() => void value.refresh()}>Повторить загрузку</button></p> : null}
    {error ? <p role="alert">{error}</p> : null}
    {templates.map(t => <div className="shortcut-row" key={t.id}><strong>{t.name}</strong><div className="actions"><button className="button" disabled={blocked || loading} onClick={() => void apply(t.id)}>В черновик на сегодня</button><button className="text-button danger" disabled={blocked} onClick={() => setDeleting(t)}>Удалить шаблон</button></div></div>)}
    {!templates.length ? <p className="muted">У сохранённой записи нажми «Сохранить шаблон», чтобы повторять её быстрее.</p> : null}
    <h3>Недавние записи</h3>{value.recent ? <><p className="field-help">До 10 записей за {value.recent.fromDate} — {value.recent.toDate}.</p>
      {kind === 'meal' ? value.recent.meals.map(m => <div className="shortcut-row" key={m.id}><span>{m.draft.title} · {m.draft.date} · {m.origin === 'HEALTHPAL' ? 'HealthPal' : 'личный CSV'}</span><button className="text-button" disabled={blocked} onClick={() => onApply({ meal: { ...structuredClone(m.draft), date: today }, workout: null })}>Повторить еду</button></div>) : value.recent.workouts.map(w => <div className="shortcut-row" key={w.key}><span>{w.draft.title} · {w.draft.date} · {w.origin === 'HEALTHPAL' ? 'HealthPal' : 'Jefit'}</span><button className="text-button" disabled={blocked} onClick={() => onApply({ meal: null, workout: { ...structuredClone(w.draft), date: today } })}>Повторить тренировку</button></div>)}
    </> : <p className="muted">Недавние записи пока недоступны.</p>}
    {deleting ? <ContextDialog title="Удалить шаблон?" onClose={() => setDeleting(undefined)}><div className="form-stack"><p>Удалить «{deleting.name}» из шаблонов? Записи журнала сохранятся.</p><ShortcutStatus value={value} onRecovered={() => setDeleting(undefined)} /><button className="button danger" disabled={blocked} onClick={async () => { if (await value.submit({ action: 'DELETE_TEMPLATE', targetId: deleting.id, expectedVersion: deleting.version })) setDeleting(undefined) }}>Подтвердить удаление шаблона</button></div></ContextDialog> : null}
  </div></details>
}
export function SaveTemplateDialog({ value, meal, workout, onClose }: { value: Shortcuts; meal?: MealDraft; workout?: WorkoutDraft; onClose: () => void }) {
  const [name, setName] = useState((meal || workout)!.title), [selected, setSelected] = useState<Template>()
  const options = value.templates.filter(t => meal ? t.meal : t.workout), blocked = value.busy || Boolean(value.pending)
  return <ContextDialog title="Сохранить шаблон" onClose={onClose}><form className="form-stack" onSubmit={async e => { e.preventDefault()
    if (await value.submit({ action: 'SAVE_TEMPLATE', name, ...(selected ? { targetId: selected.id, expectedVersion: selected.version } : {}),
      ...(meal ? { meal: { title: meal.title, note: meal.note, lines: meal.lines } } : { workout: { title: workout!.title, note: workout!.note, exercises: workout!.exercises, cardio: workout!.cardio } }) })) onClose()
  }}><p className="field-help">Состав выбранной записи сохранится без даты выполнения. Для изменения шаблона выбери его ниже; история журнала останется прежней.</p><fieldset className="form-stack" disabled={blocked}>
    <label>Новый или существующий шаблон<select value={selected?.id || ''} onChange={e => { const item = options.find(t => t.id === e.target.value); setSelected(item); setName(item?.name || (meal || workout)!.title) }}><option value="">Создать новый</option>{options.map(t => <option key={t.id} value={t.id}>{t.name}</option>)}</select></label>
    <label>Имя шаблона<input required maxLength={100} value={name} onChange={e => setName(e.target.value)} /></label><button className="button primary">{selected ? 'Заменить состав шаблона' : 'Сохранить новый шаблон'}</button></fieldset><ShortcutStatus value={value} onRecovered={onClose} /><button className="text-button" type="button" disabled={value.busy} onClick={onClose}>Закрыть форму</button></form></ContextDialog>
}
