import { useEffect, useRef, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { api, errorMessage } from '../../lib/api'
import { format, type Macros, type NutritionDay, type Nutrient } from './types'

type Mode = 'NATIVE' | 'FATSECRET' | 'MIXED'
interface Connection { enabled: boolean; connected: boolean; connectionEpoch: string | null }
interface Entry { id: string; name: string; description: string | null; meal: string | null; macros: Macros }
interface Selection { date: string; mode: Mode; excludedNativeIds: string[]; excludedExternalIds: string[]; seenExternalIds: string[]; nativeVersion: number; connectionEpoch: string; expectedVersion: number }
interface LiveDay { date: string; connectionEpoch: string; fetchedAt: string; availability: string; own: NutritionDay; entries: Entry[]; preference: { version: number; selection: Selection } | null; needsReview: boolean; totals: { kcal: Nutrient; proteinG: Nutrient; fatG: Nutrient; carbsG: Nutrient; lineCount: number } | null }
interface LiveMonth { month: string; connectionEpoch: string; fetchedAt: string; days: { date: string; macros: Macros }[] }
const path = '/nutrition/fatsecret'

/** Provider contents stay in component memory. Only metadata travels between tabs. */
export function FatSecretPanel({ date, ownVersion }: { date: string; ownVersion?: number }) {
  const [params] = useSearchParams(), callback = params.get('fatsecret')
  const [open, setOpen] = useState(Boolean(callback)), [status, setStatus] = useState<Connection>(), [error, setError] = useState('')
  const [view, setView] = useState<LiveDay>(), [month, setMonth] = useState<LiveMonth>(), [busy, setBusy] = useState(false)
  const [mode, setMode] = useState<Mode>('NATIVE'), [nativeExcluded, setNativeExcluded] = useState<string[]>([]), [externalExcluded, setExternalExcluded] = useState<string[]>([])
  const generation = useRef(0), statusGeneration = useRef(0), statusRef = useRef<Connection | undefined>(undefined), mounted = useRef(true), channel = useRef<BroadcastChannel | undefined>(undefined)
  function invalidate() { generation.current++; setView(undefined); setMonth(undefined); setBusy(false) }
  async function refreshStatus() {
    const current = ++statusGeneration.current
    try {
      const next = await api.get<Connection>(path + '/status')
      if (!mounted.current || current !== statusGeneration.current) return
      if (statusRef.current && (next.connectionEpoch !== statusRef.current.connectionEpoch || next.enabled !== statusRef.current.enabled)) invalidate()
      statusRef.current = next; setStatus(next)
    } catch (e) { if (mounted.current && current === statusGeneration.current) { invalidate(); setError(errorMessage(e)) } }
  }
  useEffect(() => {
    mounted.current = true; void refreshStatus()
    const changed = () => { invalidate(); void refreshStatus() }
    const visibility = () => { invalidate(); if (!document.hidden) void refreshStatus() }
    try { channel.current = new BroadcastChannel('healthpal-fatsecret'); channel.current.onmessage = changed } catch { /* Focus and status polling remain available. */ }
    window.addEventListener('focus', changed); document.addEventListener('visibilitychange', visibility)
    const timer = setInterval(() => { if (!document.hidden) void refreshStatus() }, 15_000)
    return () => { mounted.current = false; generation.current++; statusGeneration.current++; clearInterval(timer); channel.current?.close(); window.removeEventListener('focus', changed); document.removeEventListener('visibilitychange', visibility) }
  }, [])
  useEffect(() => { invalidate(); setError('') }, [date, ownVersion])
  function accept(next: LiveDay) {
    if (next.connectionEpoch !== statusRef.current?.connectionEpoch) { invalidate(); void refreshStatus(); setError('Подключение изменилось. Прочитай день заново.'); return }
    setView(next); setMode(next.preference?.selection.mode || 'NATIVE')
    setNativeExcluded((next.preference?.selection.excludedNativeIds || []).filter(id => next.own.meals.some(m => m.id === id)))
    setExternalExcluded((next.preference?.selection.excludedExternalIds || []).filter(id => next.entries.some(e => e.id === id)))
  }
  async function readDay() {
    if (busy) return
    invalidate(); const current = generation.current; setBusy(true); setError('')
    try { const next = await api.get<LiveDay>(path + '/day?date=' + date); if (mounted.current && current === generation.current) accept(next) }
    catch (e) { if (mounted.current && current === generation.current) setError(errorMessage(e)) }
    finally { if (mounted.current && current === generation.current) setBusy(false) }
  }
  async function connect() {
    if (busy) return
    setBusy(true); setError('')
    try { const result = await api.post<{ url: string }>(path + '/connect'); const url = new URL(result.url)
      if (url.protocol !== 'https:' || url.hostname !== 'authentication.fatsecret.com' || url.pathname !== '/oauth/authorize') throw new Error('Invalid authorization URL')
      window.location.assign(url.href)
    } catch (e) { setError(errorMessage(e)); setBusy(false) }
  }
  async function disconnect() {
    if (busy) return
    invalidate(); setBusy(true); setError(''); channel.current?.postMessage('connection-changing')
    try { const next = await api.post<Connection>(path + '/disconnect'); statusRef.current = next; setStatus(next) }
    catch (e) { setError(errorMessage(e)); await refreshStatus() }
    finally { setBusy(false); channel.current?.postMessage('connection-changed') }
  }
  async function apply() {
    if (!view || busy) return
    const current = ++generation.current; setBusy(true); setError('')
    const selection: Selection = { date, mode, excludedNativeIds: mode === 'MIXED' ? nativeExcluded : [], excludedExternalIds: mode === 'MIXED' ? externalExcluded : [],
      seenExternalIds: view.entries.map(e => e.id), nativeVersion: view.own.version, connectionEpoch: view.connectionEpoch, expectedVersion: view.preference?.version || 0 }
    try { const next = await api.post<LiveDay>(path + '/selection', selection); if (mounted.current && current === generation.current) accept(next) }
    catch (e) { if (mounted.current && current === generation.current) { setView(undefined); setError(errorMessage(e)) } }
    finally { if (mounted.current && current === generation.current) setBusy(false) }
  }
  async function readMonth() {
    if (busy) return
    const current = ++generation.current; setBusy(true); setError(''); setMonth(undefined)
    try { const next = await api.get<LiveMonth>(path + '/month?month=' + date.slice(0, 7)); if (mounted.current && current === generation.current) {
      if (next.connectionEpoch === statusRef.current?.connectionEpoch) setMonth(next); else { invalidate(); void refreshStatus() }
    } } catch (e) { if (mounted.current && current === generation.current) { setView(undefined); setError(errorMessage(e)) } }
    finally { if (mounted.current && current === generation.current) setBusy(false) }
  }
  const toggle = (values: string[], id: string, checked: boolean) => checked ? values.filter(v => v !== id) : [...values, id]
  return <details className="panel fatsecret-panel" open={open} onToggle={e => { const next = e.currentTarget.open; setOpen(next); if (!next) invalidate() }}>
    <summary>FatSecret</summary><div className="form-stack">
      {callback === 'connected' ? <p className="field-help">Авторизация завершена. Выбери день для чтения.</p> : callback === 'failed' ? <p className="request-status error">Не удалось завершить подключение. Начни авторизацию заново.</p> : null}
      {!status ? <p>Проверяем подключение…</p> : !status.enabled ? <p className="muted">Подключение FatSecret выключено в настройках локального запуска.</p> : !status.connected ? <><p className="muted">Подключи свой аккаунт, чтобы читать дневник выбранного дня.</p><button className="button" disabled={busy} onClick={() => void connect()}>Подключить FatSecret</button></> : <>
        <p className="muted">Аккаунт подключён. Внешние записи доступны только в текущем просмотре. После закрытия блока их нужно прочитать заново.</p>
        <div className="actions"><button className="button" disabled={busy || ownVersion == null} onClick={() => void readDay()}>{view ? 'Обновить FatSecret' : 'Прочитать день FatSecret'}</button><button className="text-button danger" disabled={busy} onClick={() => void disconnect()}>Отключить FatSecret</button></div>
        {view ? <div className="form-stack"><p className="field-help">FatSecret · {view.date} · получено {new Date(view.fetchedAt).toLocaleTimeString('ru-RU')}. Полнота дневника неизвестна.</p>
          {view.availability === 'EMPTY' ? <p className="request-status">За выбранный день FatSecret не вернул записей. Это не означает, что еды не было.</p> : view.entries.map(entry => <article className="external-entry" key={entry.id}><strong>{entry.name}</strong><p>{entry.description || 'Порция не описана'} · {entry.macros.kcal == null ? 'Ккал неизвестны' : format(entry.macros.kcal) + ' ккал'}</p><p className="field-help">{entry.meal || 'Приём пищи не указан'}</p></article>)}
          {view.needsReview ? <p className="request-status">Записи изменились. Проверь исключения и подтверди учёт заново.</p> : null}
          <label>Что учитывать<select value={mode} disabled={busy} onChange={e => setMode(e.target.value as Mode)}><option value="NATIVE">Только HealthPal</option><option value="FATSECRET">Только FatSecret</option><option value="MIXED">Оба источника с моими исключениями</option></select></label>
          {mode === 'MIXED' ? <fieldset className="external-choices" disabled={busy}><legend>Проверь повторы и убери лишние записи из подсчёта</legend>
            {view.own.meals.map(meal => <label className="checkbox-label" key={meal.id}><input type="checkbox" checked={!nativeExcluded.includes(meal.id)} onChange={e => setNativeExcluded(toggle(nativeExcluded, meal.id, e.target.checked))} />Учитывать: {meal.draft.title} (HealthPal)</label>)}
            {view.entries.map(entry => <label className="checkbox-label" key={entry.id}><input type="checkbox" checked={!externalExcluded.includes(entry.id)} onChange={e => setExternalExcluded(toggle(externalExcluded, entry.id, e.target.checked))} />Учитывать: {entry.name}</label>)}
          </fieldset> : null}
          <button className="button" disabled={busy} onClick={() => void apply()}>Подтвердить учёт</button>
          {view.totals ? <><p className="field-help">Подтверждённый итог: {{ NATIVE: 'HealthPal', FATSECRET: 'FatSecret', MIXED: 'оба источника с исключениями' }[view.preference?.selection.mode || 'NATIVE']}. Частичные данные.</p><div className="nutrition-totals external-totals">{(['kcal', 'proteinG', 'fatG', 'carbsG'] as const).map(key => <div key={key}><span>{{ kcal: 'Ккал', proteinG: 'Белки, г', fatG: 'Жиры, г', carbsG: 'Углеводы, г' }[key]}</span><strong>{view.totals!.lineCount === view.totals![key].missingLines ? '—' : format(view.totals![key].knownTotal)}</strong><small>{view.totals![key].missingLines ? 'Неизвестно: ' + view.totals![key].missingLines : 'Сумма известных'}</small></div>)}</div></> : null}
        </div> : null}
        <button className="text-button" disabled={busy} onClick={() => void readMonth()}>Прочитать месяц FatSecret</button>
        {month ? <div className="nutrition-preview"><p className="field-help">FatSecret · {month.month}. Дней с записями: {month.days.length}; остальные дни не считаются нулевыми.</p><table><thead><tr><th>День</th><th>Ккал</th></tr></thead><tbody>{month.days.map(day => <tr key={day.date}><td>{day.date}</td><td>{format(day.macros.kcal)}</td></tr>)}</tbody></table></div> : null}
      </>}
      {busy ? <p role="status">Обращаемся к источнику…</p> : null}
      {error ? <p className="request-status error" role="alert">{error}</p> : null}
      <a className="field-help" href="https://www.fatsecret.com/" target="_blank" rel="noreferrer">Данные внешнего дневника — FatSecret</a>
    </div>
  </details>
}
