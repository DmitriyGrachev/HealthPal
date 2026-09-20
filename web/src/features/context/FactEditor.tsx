import { useId, useRef, useState } from 'react'
import { api, errorMessage } from '../../lib/api'
import { ContextDialog } from '../../components/ContextDialog'
import type { Action, Definition, Details, Fact, Note, Submit } from './types'
import { dayInZone, period, shiftDay } from './types'
export function FactEditor({ action, fact, note, append, definitions, zone, submit, onClose }: {
  action: Action; fact?: Fact; note?: Note; append?: boolean; definitions: Definition[]; zone: string; submit: Submit; onClose: () => void
}) {
  const descriptionId = useId()
  const [key, setKey] = useState(fact?.key || 'context.other')
  const [value, setValue] = useState(note?.content || fact?.value || '')
  const [from, setFrom] = useState(action === 'CORRECT' ? fact!.fromDate : dayInZone(zone))
  const [until, setUntil] = useState(action === 'CORRECT' && fact?.untilDateExclusive ? shiftDay(fact.untilDateExclusive, -1) : '')
  const [version, setVersion] = useState(fact?.entryVersion || 0)
  const [mode, setMode] = useState(append || fact?.validUntil && Date.parse(fact.validUntil) < Date.now() ? 'APPEND' : 'SPLIT')
  const [preview, setPreview] = useState<{ before: Fact[]; after: Fact[] }>()
  const [error, setError] = useState(''), [latest, setLatest] = useState(''), [busy, setBusy] = useState(false)
  const [unknown, setUnknown] = useState(false)
  const command = useRef<Record<string, unknown> | null>(null)
  const event = definitions.find(d => d.key === key)?.kind === 'EVENT'
  const labels = { CREATE: 'Добавить сведения', CHANGE: 'Изменилось с даты', CORRECT: 'Исправить ошибку', RETIRE: 'Больше не актуально' }
  const changed = () => { setPreview(undefined); command.current = null; setError('') }
  const make = () => ({ commandId: crypto.randomUUID(), action, entryId: fact?.entryId, segmentId: fact?.segmentId,
    expectedEntryVersion: version, key, value, fromDate: from, untilDateExclusive: until ? shiftDay(until, 1) : null,
    eventDate: event ? from : null, timeZone: zone, legacyNoteId: action === 'CREATE' ? note?.id : undefined, mode })
  const inspect = async () => { setBusy(true); setError('')
    try { command.current = make(); setPreview(await api.post('/fact-previews', command.current)) }
    catch (e) { setError(errorMessage(e)) } finally { setBusy(false) }
  }
  const save = async () => { if (!command.current) return; setBusy(true); setError('')
    const suffix = { CREATE: '', CHANGE: '/changes', CORRECT: '/corrections', RETIRE: '/retire' }[action]
    try { await submit('fact', action === 'CREATE' ? '/facts' : '/facts/' + fact!.entryId + suffix, command.current); onClose() }
    catch (e) { setError(errorMessage(e)); setUnknown((e as { code?: string }).code === 'CONNECTION_UNKNOWN') }
    finally { setBusy(false) }
  }
  const refresh = async () => { if (!fact) return
    try { const current = await api.get<Details>('/facts/' + fact.entryId); setVersion(current.version)
      setLatest(current.segments.map(s => s.value + ' — ' + period(s)).join('; ') || 'Действие завершено')
      changed()
    } catch (e) { setError(errorMessage(e)) }
  }
  return <ContextDialog title={labels[action]} onClose={onClose}><form className="form-stack" onSubmit={e => { e.preventDefault(); void (preview ? save() : inspect()) }}>
    <fieldset disabled={busy || unknown} className="form-stack">
      {action === 'CREATE' ? <label>Что запомнить<select value={key} onChange={e => { setKey(e.target.value); changed() }}>{definitions.map(d => <option key={d.key} value={d.key}>{d.label}</option>)}</select></label> : <p className="muted">{fact?.label}</p>}
      {action !== 'RETIRE' ? <div className="form-field"><label htmlFor={descriptionId}>Описание</label><textarea id={descriptionId} required maxLength={2000} value={value} onChange={e => { setValue(e.target.value); changed() }} /></div> : <p>Действие завершится с этой даты. Запланированные позднее периоды тоже будут отменены; история сохранится.</p>}
      {action === 'CHANGE' ? <label>Как изменить<select value={mode} onChange={e => { setMode(e.target.value); changed() }}><option value="SPLIT">Изменить выбранный период</option><option value="APPEND">Добавить новый период после перерыва</option></select></label> : null}
      <div className="date-fields"><label>{event ? 'День события' : 'Учитывать с'}<input type="date" required value={from} onChange={e => { setFrom(e.target.value); changed() }} /></label>
      {!event && action !== 'RETIRE' && (action !== 'CHANGE' || mode === 'APPEND') ? <label>По включительно<input type="date" value={until} min={from} onChange={e => { setUntil(e.target.value); changed() }} /></label> : null}</div>
      <p className="field-help">Даты в часовом поясе {zone}. {action === 'CORRECT' ? 'Исправляется весь выбранный период; ошибочная версия остаётся только в истории.' : 'Пустая дата окончания означает бессрочное действие.'}</p>
      {note ? <p className="field-help">Источник: выбранная заметка. Исходная заметка останется отдельно.</p> : null}
    </fieldset>
    {latest ? <p className="request-status">Актуальная запись: {latest}. Твой черновик сохранён; проверь новый предпросмотр.</p> : null}
    {preview ? <div className="change-preview"><h3>После сохранения</h3>{preview.after.length ? preview.after.map((s, i) => <p key={i}><strong>{s.value}</strong><br /><span className="muted">{period(s)}</span></p>) : <p>Действующих и запланированных периодов не останется.</p>}</div> : null}
    {error ? <p className="request-status error" role="alert">{error}</p> : null}
    <div className="actions"><button className="button primary" disabled={busy} type="submit">{busy ? 'Сохраняем…' : unknown ? 'Проверить и повторить ту же команду' : preview ? 'Сохранить' : 'Посмотреть изменения'}</button>
    {error && fact && !unknown ? <button type="button" className="text-button" onClick={() => void refresh()}>Загрузить актуальную версию</button> : null}</div>
  </form></ContextDialog>
}
