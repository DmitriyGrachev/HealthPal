import { useCallback, useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { useSession } from '../../app/SessionProvider'
import { api, errorMessage } from '../../lib/api'
import { usePersonalRefresh } from '../../lib/personalRefresh'
import { dayInZone } from '../context/types'
import type { Overview } from '../overview/types'
import '../../styles/routines.css'
export function JournalToday() {
  const { settings } = useSession(), [data, setData] = useState<Overview>(), [error, setError] = useState('')
  const zone = settings!.timeZone
  const refresh = useCallback(async () => { const today = dayInZone(zone)
    try { setData(await api.get<Overview>('/overview?fromDate=' + today + '&toDate=' + today)); setError('') } catch (e) { setData(undefined); setError(errorMessage(e)) }
  }, [zone])
  useEffect(() => { void refresh(); const timer = setInterval(() => { if (!document.hidden) void refresh() }, 60_000); return () => clearInterval(timer) }, [refresh])
  usePersonalRefresh(refresh)
  const food = data?.summary.nutrition, training = data?.summary.training
  return <div className="journal-today">
    <section className="panel" aria-label="Питание сегодня"><h2><Link to="/nutrition">Питание</Link></h2>
      {food ? <><p>Приёмов пищи: {food.meals}. {food.completeDays ? 'День отмечен полным.' : 'Полнота дня не подтверждена.'}</p>
        <p className="field-help">HealthPal: {food.origins.HEALTHPAL || 0} · личный CSV: {food.origins.USER_FILE || 0}. {food.totals.kcal.missingLines ? 'Ккал неизвестны в ' + food.totals.kcal.missingLines + ' строках.' : food.lines ? 'Ккал указаны для внесённых строк.' : 'Еда ещё не записана.'} FatSecret доступен отдельно в журнале.</p></> : <p className="muted">{error || 'Открываем записи дня…'}</p>}
      <div className="actions"><Link className="button" to="/nutrition?action=add">Добавить еду</Link><Link to="/nutrition?action=repeat">Повторить</Link><Link to="/nutrition?action=import">Импорт</Link></div>
    </section>
    <section className="panel" aria-label="Тренировки сегодня"><h2><Link to="/workouts">Тренировки</Link></h2>
      {training ? <><p>Тренировок: {training.sessions} · подходов: {training.sets}.</p><p className="field-help">HealthPal: {training.nativeSessions} · Jefit: {training.importedSessions}. {training.unknownWeightSets ? 'Вес неизвестен в ' + training.unknownWeightSets + ' подходах.' : 'Учтены внесённые записи.'} Исключено: {training.excluded}.</p></> : <p className="muted">{error || 'Открываем записи дня…'}</p>}
      <div className="actions"><Link className="button" to="/workouts?action=add">Добавить тренировку</Link><Link to="/workouts?action=repeat">Повторить</Link><Link to="/workouts?action=import">Импорт Jefit</Link></div>
    </section>
  </div>
}
