import { useState, type FormEvent } from 'react'
import { useWorkoutStorageKey } from './useWorkoutCommand'
import type { WorkoutDraft, WorkoutEntry } from './types'

export function WorkoutEditor({ initial, entry, busy, onSave, onClose }: {
  initial: WorkoutDraft; entry?: WorkoutEntry; busy: boolean
  onSave: (draft: WorkoutDraft, revision?: string) => Promise<void>; onClose: () => void
}) {
  const key = useWorkoutStorageKey() + '.draft.' + (entry?.key || 'new')
  const [form, setForm] = useState<{ draft: WorkoutDraft; revision?: string }>(() => {
    try { return JSON.parse(sessionStorage.getItem(key) || 'null') || { draft: structuredClone(initial), revision: entry?.revision } }
    catch { return { draft: structuredClone(initial), revision: entry?.revision } }
  })
  const draft = form.draft
  function change(next: WorkoutDraft) {
    const value = { ...form, draft: next }; setForm(value)
    try { sessionStorage.setItem(key, JSON.stringify(value)) } catch { /* The form remains usable without storage. */ }
  }
  function fresh() {
    const value = { draft: structuredClone(initial), revision: entry?.revision }; setForm(value)
    try { sessionStorage.removeItem(key) } catch { /* No stored draft. */ }
  }
  function exercise(index: number, update: Partial<WorkoutDraft['exercises'][number]>) {
    change({ ...draft, exercises: draft.exercises.map((item, i) => i === index ? { ...item, ...update } : item) })
  }
  function cardio(index: number, update: Partial<WorkoutDraft['cardio'][number]>) {
    change({ ...draft, cardio: draft.cardio.map((item, i) => i === index ? { ...item, ...update } : item) })
  }
  async function submit(event: FormEvent) { event.preventDefault(); await onSave(draft, form.revision) }
  const stale = Boolean(entry && form.revision !== entry.revision)
  return <form className="form-stack workout-editor" onSubmit={e => void submit(e)}>
    {!entry ? <p className="field-help">Незавершённый ввод сохраняется в этой вкладке. Если здесь прежний черновик, кнопка ниже заменит его выбранной записью или шаблоном. <button type="button" className="text-button" disabled={busy} onClick={fresh}>Начать новый черновик</button></p> : null}
    {stale ? <div className="request-status"><p>Запись изменилась после начала черновика. Сверь её перед сохранением.</p>
      <button className="button" type="button" onClick={fresh}>Загрузить актуальную запись</button></div> : null}
    <fieldset className="form-stack" disabled={busy}>
      <div className="workout-fields"><label>Дата тренировки<input type="date" required value={draft.date} onChange={e => change({ ...draft, date: e.target.value })} /></label>
        <label>Название тренировки<input autoFocus required maxLength={160} value={draft.title} onChange={e => change({ ...draft, title: e.target.value })} /></label></div>
      {draft.exercises.map((item, index) => <section className="workout-exercise" key={index}>
        <div className="workout-row"><label>Упражнение {index + 1}<input required maxLength={250} value={item.name} onChange={e => exercise(index, { name: e.target.value })} /></label>
          <button type="button" className="text-button" aria-label={'Убрать упражнение ' + (index + 1)} onClick={() => change({ ...draft, exercises: draft.exercises.filter((_, i) => i !== index) })}>Убрать</button></div>
        {item.sets.map((set, n) => <div className="workout-set" key={n}><span className="muted">{n + 1}</span>
          <label>Повторы {index + 1}.{n + 1}<input type="number" required min={1} max={1000} value={set.reps} onChange={e => exercise(index, { sets: item.sets.map((s, j) => j === n ? { ...s, reps: Number(e.target.value) } : s) })} /></label>
          <label>Вес, кг {index + 1}.{n + 1}<input type="number" min={0} max={2000} step="0.001" placeholder="Неизвестен" value={set.weightKg ?? ''} onChange={e => exercise(index, { sets: item.sets.map((s, j) => j === n ? { ...s, weightKg: e.target.value === '' ? null : Number(e.target.value) } : s) })} /></label>
          <button type="button" className="text-button" aria-label={'Убрать подход ' + (index + 1) + '.' + (n + 1)} onClick={() => exercise(index, { sets: item.sets.filter((_, j) => j !== n) })}>×</button></div>)}
        <button className="text-button" type="button" disabled={item.sets.length >= 50} onClick={() => exercise(index, { sets: [...item.sets, { ...(item.sets.at(-1) || { reps: 8, weightKg: null }) }] })}>Добавить подход</button>
      </section>)}
      <button type="button" className="button" disabled={draft.exercises.length >= 50} onClick={() => change({ ...draft, exercises: [...draft.exercises, { name: '', sets: [{ reps: 8, weightKg: null }] }] })}>Добавить упражнение</button>
      {draft.cardio.map((item, index) => <section className="workout-exercise" key={index}>
        <label>Вид кардио {index + 1}<input required maxLength={250} value={item.name} onChange={e => cardio(index, { name: e.target.value })} /></label>
        <div className="workout-fields"><label>Длительность, мин {index + 1}<input type="number" required min={0.0166666667} step="any" max={1440} value={item.durationSeconds / 60} onChange={e => cardio(index, { durationSeconds: Math.round(Number(e.target.value) * 60) })} /></label>
          <label>Дистанция {index + 1}<input type="number" min={0} max={10000} step="0.001" value={item.distance ?? ''} onChange={e => cardio(index, { distance: e.target.value === '' ? null : Number(e.target.value), distanceUnit: e.target.value === '' ? null : item.distanceUnit || 'KM' })} /></label>
          <label>Единица {index + 1}<select value={item.distanceUnit || 'KM'} onChange={e => cardio(index, { distanceUnit: item.distance == null ? null : e.target.value })}>{item.distanceUnit === 'SOURCE' ? <option value="SOURCE">Уточни единицу</option> : null}<option value="KM">км</option><option value="M">м</option><option value="MILE">мили</option></select></label></div>
        <button className="text-button" type="button" onClick={() => change({ ...draft, cardio: draft.cardio.filter((_, i) => i !== index) })}>Убрать кардио</button>
      </section>)}
      <button type="button" className="button" disabled={draft.cardio.length >= 20} onClick={() => change({ ...draft, cardio: [...draft.cardio, { name: 'Ходьба', durationSeconds: 1200, distance: null, distanceUnit: null }] })}>Добавить кардио</button>
      <label>Заметка<textarea rows={2} maxLength={2000} value={draft.note || ''} onChange={e => change({ ...draft, note: e.target.value })} /></label>
      <p className="field-help">Вес — внешнее отягощение. Для собственного веса укажи 0; оставь поле пустым, если вес неизвестен.</p>
      <button className="button primary" disabled={stale || draft.cardio.some(c => c.distance != null && c.distanceUnit === 'SOURCE') || (!draft.exercises.length && !draft.cardio.length)}>Сохранить тренировку</button>
    </fieldset>
    <button type="button" className="text-button" disabled={busy} onClick={onClose}>Закрыть форму</button>
  </form>
}
