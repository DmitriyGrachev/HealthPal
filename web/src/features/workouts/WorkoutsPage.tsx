import { useCallback, useEffect, useRef, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { journalDate } from '../../lib/journalDate'
import { Link } from 'react-router-dom'
import { Dumbbell } from 'lucide-react'
import { useSession } from '../../app/SessionProvider'
import { ContextDialog } from '../../components/ContextDialog'
import { api, errorMessage } from '../../lib/api'
import { usePersonalRefresh } from '../../lib/personalRefresh'
import { WorkoutEditor } from './WorkoutEditor'
import { useWorkoutCommand } from './useWorkoutCommand'
import { number, todayIn, type ImportResult, type WorkoutCommand, type WorkoutDay, type WorkoutDraft, type WorkoutEntry, type WorkoutReceipt } from './types'
import '../../styles/workouts.css'
import { useShortcuts } from '../routines/useShortcuts'
import { ShortcutsPanel, ShortcutStatus, SaveTemplateDialog } from '../routines/ShortcutsPanel'

const blank = (date: string): WorkoutDraft => ({ date, title: 'Тренировка', note: null, exercises: [{ name: '', sets: [{ reps: 8, weightKg: null }] }], cardio: [] })
function shift(date: string, days: number) { const value = new Date(date + 'T12:00:00Z'); value.setUTCDate(value.getUTCDate() + days); return value.toISOString().slice(0, 10) }
export function WorkoutsPage() {
  const { settings, session } = useSession()
  return <Journal key={session!.owner.id + '.' + session!.owner.lifecycleEpoch} zone={settings!.timeZone} />
}
function Journal({ zone }: { zone: string }) {
  const [params] = useSearchParams()
  const today = todayIn(zone), [date, setDate] = useState(() => journalDate(params.get('date'), today))
  const [day, setDay] = useState<WorkoutDay>(), [loadError, setLoadError] = useState('')
  const generation = useRef(0), command = useWorkoutCommand()
  const [editor, setEditor] = useState<{ draft: WorkoutDraft; entry?: WorkoutEntry } | undefined>(() => params.get('action') === 'add' ? { draft: blank(date) } : undefined)
  const shortcuts = useShortcuts(), [template, setTemplate] = useState<WorkoutDraft>()
  const [deleting, setDeleting] = useState<WorkoutEntry>(), [receipt, setReceipt] = useState<WorkoutReceipt>()
  const [file, setFile] = useState<File>(), [importing, setImporting] = useState(false), importRunning = useRef(false)
  const [importResult, setImportResult] = useState<ImportResult>(), [importError, setImportError] = useState('')
  const refresh = useCallback(async () => {
    const current = ++generation.current
    try { const value = await api.get<WorkoutDay>('/workouts/day?date=' + date); if (current === generation.current) { setDay(value); setLoadError('') } }
    catch (e) { if (current === generation.current) setLoadError(errorMessage(e)) }
  }, [date])
  useEffect(() => { void refresh(); return () => { generation.current++ } }, [refresh])
  usePersonalRefresh(refresh)
  const blocked = command.busy || Boolean(command.pending) || importing || shortcuts.busy || Boolean(shortcuts.pending)
  async function saved(result: WorkoutReceipt | undefined, savedDate?: string) {
    if (!result) { await refresh(); return }
    setReceipt(result); setEditor(undefined); setDeleting(undefined); if (savedDate) setDate(savedDate); await refresh()
  }
  async function submit(body: WorkoutCommand) { await saved(await command.submit(body), body.draft?.date) }
  function close() { if (!command.busy) { setEditor(undefined); setDeleting(undefined) } }
  async function importFile() {
    if (!file || importRunning.current || blocked) return
    if (!file.size || file.size > 1_048_576) { setImportError('Выбери непустой CSV размером до 1 МБ.'); return }
    importRunning.current = true; setImporting(true); setImportError(''); setImportResult(undefined)
    try { const body = new FormData(); body.append('file', file); setImportResult(await api.post<ImportResult>('/workouts/import/jefit', body)); await refresh() }
    catch (e) { setImportError(errorMessage(e)) }
    finally { importRunning.current = false; setImporting(false) }
  }
  const feedback = <>{command.error ? <p className="request-status error" role="alert">{command.error}</p> : null}
    {command.pending ? <div className="request-status" role="status"><p>Сохранение пока не подтверждено. Проверка повторит ту же команду без создания дубля.</p>
      <button className="button" disabled={command.busy} onClick={() => void savedFromRetry()}>Проверить сохранение</button></div> : null}</>
  async function savedFromRetry() { const savedDate = command.pending?.draft?.date; await saved(await command.retry(), savedDate) }
  const visible = day?.date === date ? day : undefined
  const currentEntry = editor?.entry ? visible?.entries.find(e => e.key === editor.entry!.key) ?? editor.entry : undefined
  return <section className="page workout-page">
    <Link className="text-button" to="/today">← Мой день</Link>
    <div className="context-heading"><div className="heading"><p className="eyebrow">Движение в своём ритме</p><h1>Тренировки</h1><p className="muted">Свой журнал и история из Jefit.</p></div>
      <button className="button primary" disabled={blocked} onClick={() => setEditor({ draft: blank(date) })}>Добавить тренировку</button></div>
    <div className="workout-date"><button className="button" aria-label="Предыдущий день" onClick={() => setDate(shift(date, -1))}>←</button>
      <label>День журнала<input type="date" min="1900-01-01" max="9999-12-30" value={date} onChange={e => { if (e.target.value && e.target.validity.valid) setDate(e.target.value) }} /></label>
      <button className="button" aria-label="Следующий день" onClick={() => setDate(shift(date, 1))}>→</button><button className="text-button" onClick={() => setDate(today)}>Сегодня</button></div>
    {!editor && !deleting ? feedback : null}
    {!template ? <ShortcutStatus value={shortcuts} /> : null}
    {receipt ? <div className="request-status workout-feedback" role="status"><span>{receipt.action === 'UNDO' ? 'Изменение отменено.' : 'Изменение сохранено.'}</span>
      {receipt.undoable ? <button className="text-button" disabled={blocked} onClick={() => void submit({ action: 'UNDO', undoCommandId: receipt.commandId })}>Отменить изменение</button> : null}</div> : null}
    {loadError ? <div className="request-status error" role="alert"><p>{loadError}</p><button className="text-button" onClick={() => void refresh()}>Повторить загрузку</button></div> : null}
    {!visible ? <p role="status">Открываем журнал…</p> : <>
      <div className="workout-totals" aria-label="Итоги дня"><div><strong>{number(visible.countedSessions)}</strong><span>тренировок учтено</span></div>
        <div><strong>{number(visible.knownVolumeKg)} <small>кг</small></strong><span>объём известного веса</span></div>
        <div><strong>{number(visible.sets)}</strong><span>подходов</span></div><div><strong>{number(visible.cardioDurationSeconds / 60)} <small>мин</small></strong><span>кардио</span></div></div>
      {visible.unknownWeightSets > 0 ? <p className="muted">Вес не указан в {visible.unknownWeightSets} подходах — они не вошли в объём веса.</p> : null}
      {!visible.entries.length ? <div className="context-empty"><Dumbbell aria-hidden="true" /><h2>В этот день записей пока нет</h2><p className="muted">Добавь выполненную тренировку или загрузи историю из Jefit.</p></div> :
        <div className="workout-list">{visible.entries.map(entry => <WorkoutCard key={entry.key} entry={entry} entries={visible.entries} disabled={blocked || Boolean(loadError)}
          onEdit={() => setEditor({ draft: entry.draft, entry })} onRepeat={() => setEditor({ draft: { ...structuredClone(entry.draft), date }, entry: undefined })}
          onTemplate={() => setTemplate(entry.draft)} onDelete={() => setDeleting(entry)} onCount={(counted, duplicateOf) => void submit({ action: 'SET_COUNTED', targetKey: entry.key, expectedRevision: entry.revision, counted, duplicateOf })} />)}</div>}
    </>}
    <ShortcutsPanel value={shortcuts} kind="workout" today={today} open={params.get('action') === 'repeat'} onApply={value => { if (value.workout) setEditor({ draft: value.workout }) }} />
    <details className="panel workout-import" open={params.get('action') === 'import' || undefined}><summary>Импорт из Jefit</summary><div className="form-stack"><p className="muted">Выбери CSV-экспорт. Повторная загрузка обновляет известные записи; отсутствие строки в файле ничего не удаляет.</p>
      <label>Файл Jefit CSV<input type="file" accept=".csv,text/csv" disabled={blocked} onChange={e => { setFile(e.target.files?.[0]); setImportResult(undefined); setImportError('') }} /></label>
      <button className="button" disabled={!file || blocked} onClick={() => void importFile()}>{importing ? 'Импортируем…' : 'Импортировать Jefit'}</button>
      {importError ? <p className="request-status error" role="alert">{importError} Файл можно загрузить повторно.</p> : null}
      {importResult ? <div role="status"><p>Обработано: {importResult.importedCount}. Изменено: {importResult.changedCount}. Пропущено: {importResult.skippedCount}.</p>
        {importResult.warnings.length ? <ul>{importResult.warnings.map((w, i) => <li key={i}>{w.section}, строка {w.lineNumber}: {w.reason}</li>)}</ul> : <p className="muted">Импорт завершён без предупреждений.</p>}</div> : null}
    </div></details>
    {template ? <SaveTemplateDialog value={shortcuts} workout={template} onClose={() => setTemplate(undefined)} /> : null}
    {editor ? <ContextDialog title={editor.entry ? 'Изменить тренировку' : 'Добавить тренировку'} onClose={close}>{feedback}
      <WorkoutEditor initial={currentEntry?.draft || editor.draft} entry={currentEntry} busy={blocked} onClose={close} onSave={async (draft, revision) => {
        await submit({ action: editor.entry ? 'UPDATE' : 'CREATE', ...(editor.entry ? { targetKey: editor.entry.key, expectedRevision: revision } : {}), draft })
      }} /></ContextDialog> : null}
    {deleting ? <ContextDialog title="Удалить тренировку?" onClose={close}><div className="form-stack">{feedback}<p>«{deleting.draft.title}» исчезнет из журнала и итогов дня. Изменение можно отменить.</p>
      <button className="button danger" disabled={blocked} onClick={() => void submit({ action: 'DELETE', targetKey: deleting.key, expectedRevision: deleting.revision })}>Удалить тренировку</button></div></ContextDialog> : null}
  </section>
}

function WorkoutCard({ entry, entries, disabled, onEdit, onRepeat, onDelete, onCount, onTemplate }: {
  entry: WorkoutEntry; entries: WorkoutEntry[]; disabled: boolean; onEdit: () => void; onRepeat: () => void; onTemplate: () => void; onDelete: () => void; onCount: (counted: boolean, duplicateOf?: string | null) => void
}) {
  const others = entries.filter(e => e.key !== entry.key && e.counted), [duplicate, setDuplicate] = useState('')
  const linked = entries.find(e => e.key === entry.duplicateOf)
  return <article className={'panel workout-card' + (!entry.counted ? ' workout-excluded' : '')}>
    <div className="workout-row"><div><p className="eyebrow">{entry.editable ? 'HealthPal · своя запись' : 'Jefit · импорт'}</p><h2>{entry.draft.title}</h2></div><span className="workout-badge">{entry.counted ? 'В итогах' : 'Не учитывается'}</span></div>
    {entry.draft.exercises.map((e, i) => <div className="workout-detail" key={i}><strong>{e.name}</strong><p>{e.sets.map(s => `${s.reps} × ${s.weightKg == null ? 'вес неизвестен' : number(s.weightKg) + ' кг'}`).join(' · ')}</p></div>)}
    {entry.draft.cardio.map((c, i) => <div className="workout-detail" key={i}><strong>{c.name}</strong><p>{number(c.durationSeconds / 60)} мин{c.distance == null ? '' : ` · ${number(c.distance)} ${({ KM: 'км', M: 'м', MILE: 'мили' } as Record<string, string>)[c.distanceUnit || ''] || '(единица источника не указана)'}`}</p></div>)}
    {entry.reportedCalories != null ? <p className="muted">{number(entry.reportedCalories)} ккал по данным Jefit</p> : null}
    {entry.draft.note ? <p className="workout-note">{entry.draft.note}</p> : null}
    {entry.duplicateOf ? <p className="muted">Отмечена дублем: {linked?.draft.title || 'связанная запись недоступна в этом дне'}.</p> : null}
    <div className="actions"><button className="text-button" disabled={disabled} onClick={onRepeat}>Повторить</button><button className="text-button" disabled={disabled} onClick={onTemplate}>Сохранить шаблон</button>
      {entry.editable ? <><button className="text-button" disabled={disabled} onClick={onEdit}>Изменить</button><button className="text-button danger" disabled={disabled} onClick={onDelete}>Удалить</button></> : null}
      <button className="text-button" disabled={disabled} onClick={() => onCount(!entry.counted, null)}>{entry.counted ? 'Не учитывать' : 'Учитывать'}</button></div>
    {others.length ? <details><summary>Это дубль другой записи</summary><div className="workout-duplicate"><label>Учитываемая запись<select value={duplicate} onChange={e => setDuplicate(e.target.value)}><option value="">Выбери тренировку</option>{others.map(e => <option key={e.key} value={e.key}>{e.draft.title} · {e.editable ? 'HealthPal' : 'Jefit'}</option>)}</select></label>
      <button className="button" disabled={disabled || !others.some(e => e.key === duplicate)} onClick={() => onCount(false, duplicate)}>Связать и не учитывать</button></div></details> : null}
  </article>
}
