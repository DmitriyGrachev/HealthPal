import { useEffect, useState } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import { useSession } from '../../app/SessionProvider'
import { api, errorMessage } from '../../lib/api'
import { journalDate } from '../../lib/journalDate'
import { ContextDialog } from '../../components/ContextDialog'
import { dayInZone } from '../context/types'
import { QuestionEditor } from '../questions/QuestionEditor'
import { periodReference, shiftDate, type Overview, type Average, type Nutrient, type Exercise } from './types'
import '../../styles/overview.css'
const number = (value: number) => new Intl.NumberFormat('ru', { maximumFractionDigits: 3 }).format(value)
function average(value: Average) { return value.value === null ? '— · 0 дней' : number(value.value) + ' · ' + value.days + ' дн.' }
function known(value: Nutrient, lines: number) { return lines === 0 ? 'Нет строк' : value.missingLines === lines ? '— · все строки неизвестны' : number(value.knownTotal) + (value.missingLines ? ' · неизвестно: ' + value.missingLines + ' строк' : '') }
function group(items: Exercise[], names: string[]) { return items.filter(e => names.includes(e.name)).reduce((a, e) => ({ sets: a.sets + e.sets, reps: a.reps + e.reps, volume: a.volume + e.knownVolumeKg, unknown: a.unknown + e.unknownWeightSets }), { sets: 0, reps: 0, volume: 0, unknown: 0 }) }
export function OverviewPage() {
  const { settings } = useSession(), [params] = useSearchParams(), navigate = useNavigate()
  const today = dayInZone(settings!.timeZone), monday = shiftDate(today, -((new Date(today + 'T12:00:00Z').getUTCDay() + 6) % 7))
  const [from, setFrom] = useState(() => params.get('from') ? journalDate(params.get('from'), today) : monday), [to, setTo] = useState(() => journalDate(params.get('to'), today))
  const [range, setRange] = useState({ from, to, week: !params.get('from') }), [data, setData] = useState<Overview>(), [previous, setPrevious] = useState<Overview>()
  const [error, setError] = useState(''), [question, setQuestion] = useState(false), [names, setNames] = useState<string[]>([])
  useEffect(() => { let active = true; setData(undefined); setPrevious(undefined); setError(''); setNames([])
    const count = Math.round((Date.parse(range.to) - Date.parse(range.from)) / 86400000) + 1
    const beforeTo = shiftDate(range.week ? range.to : range.from, range.week ? -7 : -1), beforeFrom = shiftDate(range.from, range.week ? -7 : -count)
    const query = (left: string, right: string) => api.get<Overview>('/overview?fromDate=' + left + '&toDate=' + right)
    void Promise.all([query(range.from, range.to), beforeFrom >= '1900-01-01' ? query(beforeFrom, beforeTo) : Promise.resolve(undefined)])
      .then(([current, old]) => { if (active) { setData(current); setPrevious(old) } }).catch(e => { if (active) setError(errorMessage(e)) })
    return () => { active = false }
  }, [range])
  function choose(left: string, right: string) { setFrom(left); setTo(right); setRange({ from: left, to: right, week: true }) }
  const currentFood = data?.summary.nutrition, oldFood = previous?.summary.nutrition, currentTraining = data?.summary.training, oldTraining = previous?.summary.training
  const exercises = [...new Set([...(currentTraining?.exercises || []), ...(oldTraining?.exercises || [])].map(e => e.name))].sort()
  const selected = group(currentTraining?.exercises || [], names), oldSelected = group(oldTraining?.exercises || [], names)
  return <section className="page overview-page"><div className="heading"><h1>Обзор</h1><p className="muted">Что записано за период и насколько полна эта картина.</p></div>
    <form className="overview-period" onSubmit={e => { e.preventDefault(); setRange({ from, to, week: false }) }}><label>С даты<input type="date" required min="1900-01-01" max={to} value={from} onChange={e => setFrom(e.target.value)} /></label><label>По дату<input type="date" required min={from} max={today} value={to} onChange={e => setTo(e.target.value)} /></label><button className="button">Показать обзор</button></form>
    <div className="actions"><button className="text-button" onClick={() => choose(monday, today)}>Эта неделя</button><button className="text-button" onClick={() => choose(shiftDate(monday, -7), shiftDate(monday, -1))}>Прошлая неделя</button></div>
    {error ? <p role="alert" className="request-status error">{error}</p> : !data ? <p role="status">Считаем по журналам…</p> : <>
      <p>{data.fromDate} — {data.toDate} · {data.timeZone}. {previous ? `Сравнение с ${previous.fromDate} — ${previous.toDate} (${previous.days} дн.).` : 'Предыдущий период недоступен.'}</p>
      {params.get('basis') && params.get('basis') !== data.fingerprint ? <p className="stale-context">Основание изменилось после выбора. Сейчас показан текущий обзор; прежнее решение осталось без изменений.</p> : null}
      <section className="panel"><h2>Питание</h2><p>Записи есть в {currentFood!.recordedDays} из {data.days} дней. Полными отмечены: {currentFood!.completeDays}. Внесено приёмов пищи: {currentFood!.meals}.</p>
        <div className="overview-scroll"><table><thead><tr><th>По внесённой еде</th><th>Этот период</th><th>Предыдущий</th></tr></thead><tbody>
          {(['kcal', 'proteinG', 'fatG', 'carbsG'] as const).map((key, i) => <tr key={key}><th>{['Ккал', 'Белки, г', 'Жиры, г', 'Углеводы, г'][i]}</th><td>{known(currentFood!.totals[key], currentFood!.lines)}</td><td>{oldFood ? known(oldFood.totals[key], oldFood.lines) : '—'}</td></tr>)}
          {(['kcalAverage', 'proteinAverage', 'fatAverage', 'carbsAverage'] as const).map((key, i) => <tr key={key}><th>{['Средние ккал', 'Средние белки, г', 'Средние жиры, г', 'Средние углеводы, г'][i]}</th><td>{average(currentFood![key])}</td><td>{oldFood ? average(oldFood[key]) : '—'}</td></tr>)}
        </tbody></table></div><p className="field-help">Средние — только по отмеченным полным дням без неизвестных строк для этого показателя. Рядом число таких дней. Пустые неотмеченные дни не считаются нулевым рационом.</p>
        <p className="field-help">Источники: HealthPal {currentFood!.origins.HEALTHPAL || 0}, собственный файл {currentFood!.origins.USER_FILE || 0}. <Link to="/nutrition">FatSecret смотрим отдельно на экране питания</Link>.</p>
      </section>
      <section className="panel"><h2>Тренировки</h2><div className="overview-scroll"><table><thead><tr><th>По учтённым записям</th><th>Этот период</th><th>Предыдущий</th></tr></thead><tbody>
        <tr><th>Сессии</th><td>{currentTraining!.sessions}</td><td>{oldTraining?.sessions ?? '—'}</td></tr><tr><th>Подходы</th><td>{currentTraining!.sets}</td><td>{oldTraining?.sets ?? '—'}</td></tr>
        <tr><th>Известный объём, кг × повторы</th><td>{number(currentTraining!.knownVolumeKg)}</td><td>{oldTraining ? number(oldTraining.knownVolumeKg) : '—'}</td></tr>
        <tr><th>Подходы с неизвестным весом</th><td>{currentTraining!.unknownWeightSets}</td><td>{oldTraining?.unknownWeightSets ?? '—'}</td></tr><tr><th>Кардио, минуты</th><td>{number(currentTraining!.cardioSeconds / 60)}</td><td>{oldTraining ? number(oldTraining.cardioSeconds / 60) : '—'}</td></tr>
      </tbody></table></div><p className="field-help">HealthPal: {currentTraining!.nativeSessions}, Jefit: {currentTraining!.importedSessions}. Исключено из подсчёта: {currentTraining!.excluded}. Разница описывает записи, а не эффект для здоровья.</p>
        <details><summary>Сравнить упражнение</summary><p className="field-help">Выбери одно название или несколько, которые ты сам считаешь одним упражнением.</p><div className="exercise-choices">{exercises.map(name => <label key={name}><input type="checkbox" checked={names.includes(name)} onChange={e => setNames(e.target.checked ? [...names, name] : names.filter(n => n !== name))} />{name}</label>)}</div>
          {names.length ? <p>Выбрано: {names.join(', ')}. Сейчас: {selected.sets} подходов, {selected.reps} повторов, {number(selected.volume)} кг × повторы, неизвестный вес в {selected.unknown} подходах. Ранее: {oldSelected.sets} подходов, {oldSelected.reps} повторов, {number(oldSelected.volume)} кг × повторы, неизвестный вес в {oldSelected.unknown}.</p> : <p className="field-help">Упражнение ещё не выбрано.</p>}</details>
      </section>
      <section className="panel"><h2>Дни и основания</h2><div className="overview-days">{data.dayRows.map(day => <article key={day.date}><strong>{day.date}</strong><p>Еда: {day.nutrition.meals} записей · {day.nutrition.complete ? 'полный день' : 'полнота не подтверждена'}. Тренировки: {day.training.sessions}.</p><div className="actions"><Link to={'/nutrition?date=' + day.date}>Питание</Link><Link to={'/workouts?date=' + day.date}>Тренировки</Link></div></article>)}</div></section>
      <button className="button primary" onClick={() => setQuestion(true)}>Сохранить вопрос по этому периоду</button>
      {question ? <ContextDialog title="Мой вопрос по периоду" onClose={() => setQuestion(false)}><QuestionEditor initialText={`Что хочу изменить по итогам ${data.fromDate} — ${data.toDate}?`} initialReferences={[periodReference(data)]} draftScope={'overview.' + data.fingerprint} onSaved={receipt => navigate('/questions/' + receipt.questionId)} onCancel={() => setQuestion(false)} /></ContextDialog> : null}
    </>}
  </section>
}
