import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { periodReference, shiftDate, type Overview } from '../overview/types'
import { api, errorMessage } from '../../lib/api'
import { dayInZone, type Fact, type Snapshot } from '../context/types'
import type { ContextReference, ReferenceView } from './types'
export function ContextReferences({ references }: { references: ReferenceView[] }) {
  if (!references.length) return <p className="field-help">Основания не прикреплены.</p>
  return <ul className="question-references">{references.map(item => <li key={item.reference.segmentId || item.reference.fingerprint}>
    <strong>{item.label || 'Личное сведение'}</strong>{item.value ? <span> — {item.value}</span> : null}
    <small>{item.state === 'FORGOTTEN' ? 'Сведение забыто; текст удалён' : item.state === 'UNAVAILABLE' ? 'Основание недоступно' :
      item.state === 'CHANGED' ? 'Сведение изменилось после выбора' : 'Выбранная версия актуальна'}</small>
    {item.reference.scope === 'PERIOD' ? <small>{item.reference.fromDate} — {item.reference.toDate}</small> : null}
    {item.reference.kind === 'JOURNAL_PERIOD' ? <Link to={'/overview?from=' + item.reference.fromDate + '&to=' + item.reference.toDate + '&basis=' + item.reference.fingerprint}>Открыть обзор основания</Link> : null}
  </li>)}</ul>
}
export function ReferencePicker({ value, onChange, zone }: { value: ContextReference[]; onChange: (value: ContextReference[]) => void; zone: string }) {
  const [scope, setScope] = useState<'NOW' | 'PERIOD'>('NOW'), [from, setFrom] = useState(dayInZone(zone)), [to, setTo] = useState(dayInZone(zone))
  const [query, setQuery] = useState(''), [snapshot, setSnapshot] = useState<Snapshot>(), [error, setError] = useState(''), [loading, setLoading] = useState(true)
  const [journalError, setJournalError] = useState(''), [addingJournal, setAddingJournal] = useState(false)
  useEffect(() => { let live = true; setLoading(true); setSnapshot(undefined); setError('')
    void api.get<Snapshot>('/context' + query).then(data => { if (live) setSnapshot(data) }).catch(e => { if (live) setError(errorMessage(e)) }).finally(() => { if (live) setLoading(false) })
    return () => { live = false }
  }, [query])
  const facts = snapshot ? [...new Map([...snapshot.requiredConstraints, ...snapshot.facts, ...snapshot.events].map(f => [f.segmentId, f])).values()] : []
  function reference(f: Fact): ContextReference { return { entryId: f.entryId, segmentId: f.segmentId, claimId: f.claimId, entryVersion: f.entryVersion, sourceVersion: f.sourceVersion,
    scope: snapshot!.scope as 'NOW' | 'PERIOD', fromDate: snapshot!.scope === 'NOW' ? null : snapshot!.fromDate, toDate: snapshot!.scope === 'NOW' ? null : snapshot!.toDate } }
  async function addJournal() { setAddingJournal(true); setJournalError('')
    const left = scope === 'NOW' ? shiftDate(dayInZone(zone), -6) : from, right = scope === 'NOW' ? dayInZone(zone) : to
    try { const data = await api.get<Overview>('/overview?fromDate=' + left + '&toDate=' + right)
      const retained = value.filter(ref => ref.kind !== 'JOURNAL_PERIOD' || ref.fromDate !== left || ref.toDate !== right)
      if (retained.length >= 10) throw new Error('Уже выбрано 10 оснований')
      onChange([...retained, periodReference(data)])
    } catch (e) { setJournalError(errorMessage(e)) } finally { setAddingJournal(false) }
  }
  return <details className="reference-picker"><summary>Основания · выбрано {value.length} из 10</summary>
    <p className="field-help">Необязательно. Сохраняется ссылка на выбранную версию сведений.</p>
    <label>Период оснований<select value={scope} onChange={e => setScope(e.target.value as 'NOW' | 'PERIOD')}><option value="NOW">Сейчас</option><option value="PERIOD">Прошедший период</option></select></label>
    {scope === 'PERIOD' ? <div className="form-row"><label>С даты<input type="date" value={from} max={to} onChange={e => setFrom(e.target.value)} /></label><label>По дату<input type="date" value={to} max={dayInZone(zone)} min={from} onChange={e => setTo(e.target.value)} /></label></div> : null}
    <button className="text-button" type="button" onClick={() => setQuery(scope === 'NOW' ? '' : '?fromDate=' + from + '&toDate=' + to)}>Показать сведения</button>
    <button className="text-button" type="button" disabled={addingJournal} onClick={() => void addJournal()}>Прикрепить текущий обзор периода</button>
    <p className="field-help">Для «Сейчас» обзор содержит последние 7 дней. Для периода — до 31 дня. Повторный выбор обновит основание до текущей версии.</p>
    {journalError ? <p role="alert">{journalError}</p> : null}
    {value.filter(ref => ref.kind === 'JOURNAL_PERIOD').map(ref => <p key={ref.fingerprint}>Обзор {ref.fromDate} — {ref.toDate} <button type="button" className="text-button" onClick={() => onChange(value.filter(v => v !== ref))}>Убрать обзор</button></p>)}
    {error ? <p role="alert">{error}</p> : loading ? <p role="status">Загружаем основания…</p> : facts.length ? facts.map(f => <label className="check-row" key={f.segmentId}>
      <input type="checkbox" checked={value.some(r => r.segmentId === f.segmentId)} disabled={value.length >= 10 && !value.some(r => r.segmentId === f.segmentId)}
        onChange={e => onChange(e.target.checked ? [...value, reference(f)] : value.filter(r => r.segmentId !== f.segmentId))} />{f.label}: {f.value}
    </label>) : <p className="field-help">В выбранном периоде сведений нет.</p>}
    {value.length ? <button type="button" className="text-button" onClick={() => onChange([])}>Убрать выбранные основания</button> : null}
  </details>
}
