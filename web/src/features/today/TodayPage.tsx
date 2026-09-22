import { useCallback, useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { Sun } from 'lucide-react'
import { useSession } from '../../app/SessionProvider'
import { api, errorMessage } from '../../lib/api'
import { usePersonalRefresh } from '../../lib/personalRefresh'
import { ReviewCard } from './ReviewCard'
import type { Today } from './types'
import '../../styles/today.css'
export function TodayPage() {
  const { session, settings } = useSession()
  const [data, setData] = useState<Today>(), [error, setError] = useState(''), [loading, setLoading] = useState(true)
  const refresh = useCallback(async () => {
    try { setData(await api.get<Today>('/today')); setError('') } catch (e) { setError(errorMessage(e)) } finally { setLoading(false) }
  }, [])
  usePersonalRefresh(refresh)
  useEffect(() => { void refresh(); const timer = setInterval(() => { if (!document.hidden) void refresh() }, 60_000); return () => clearInterval(timer) }, [refresh])
  let date: string | undefined
  try { date = new Intl.DateTimeFormat('ru', { timeZone: settings!.timeZone, day: 'numeric', month: 'long', weekday: 'long' }).format(new Date()) } catch { /* The profile may contain an unsupported legacy zone. */ }
  return <section className="page"><div className="today-heading"><div className="heading"><p className="date">{date || 'Сегодня'}</p><h1>Мой день</h1><p className="muted">Привет, {session!.owner.username}.</p></div>
    <Link className="text-button" to="/questions">Мои вопросы</Link></div>
    {error ? <div className="request-status error" role="alert"><p>{error}</p><button className="button" onClick={() => void refresh()}>Повторить загрузку</button></div> : null}
    {loading ? <p role="status">Собираем твои договорённости…</p> : data ? <div className="today-grid">
      <section className="panel today-focus" aria-label="Текущее дело">{data.dueReview ? <>
        <ol className="today-steps" aria-label="Шаги пересмотра"><li className="current">1. Открыть тему</li><li>2. Проверить свой выбор</li><li>3. Отметить пересмотр</li></ol>
        <ReviewCard key={data.dueReview.id} review={data.dueReview} onChanged={() => void refresh()} />
        <p className="field-help">Можно перенести встречу с собой. Простое открытие вопроса ничего не завершает.</p>
      </> : data.openQuestion ? <><p className="eyebrow">Можно продолжить свою тему</p><h2>{data.openQuestion.title}</h2>
        <p className="muted">{data.openQuestion.currentDecision?.actionText || data.openQuestion.problemStatement}</p><Link className="button primary" to={'/questions/' + data.openQuestion.id}>Продолжить вопрос</Link>
        <p className="field-help">Двигайся в своём темпе. Новых обязательных задач нет.</p></> :
        <><Sun size={30} aria-hidden="true" /><h2>Сегодня можно просто жить</h2><p className="muted">Договорённостей на сейчас нет. Если захочешь разобраться в чём-то, начни с одного вопроса.</p><Link className="button primary" to="/questions">Сохранить свой вопрос</Link></>}
      </section><aside className="panel"><h2>Ближайшая договорённость</h2>{data.nextReview ? <ReviewCard key={data.nextReview.id} review={data.nextReview} onChanged={() => void refresh()} /> :
        <p className="muted">Будущих пересмотров пока нет. Время можно выбрать в карточке вопроса.</p>}</aside>
    </div> : null}
    <div className="today-shortcuts"><Link to="/workouts">Тренировки</Link><Link to="/nutrition">Питание</Link><Link to="/overview">Обзор</Link><Link to="/chat">Перейти в диалог</Link><Link to="/me">Посмотреть «Обо мне»</Link><Link to="/questions">Все вопросы и решения</Link></div>
  </section>
}
