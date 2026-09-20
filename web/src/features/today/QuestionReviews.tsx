import { useCallback, useEffect, useState } from 'react'
import { api, errorMessage } from '../../lib/api'
import { usePersonalRefresh } from '../../lib/personalRefresh'
import { ContextDialog } from '../../components/ContextDialog'
import type { Question } from '../questions/types'
import { ReviewCard } from './ReviewCard'
import { ReviewEditor } from './ReviewEditor'
import type { Review } from './types'
import '../../styles/today.css'
export function QuestionReviews({ question, onChanged }: { question: Question; onChanged: () => void }) {
  const [reviews, setReviews] = useState<Review[]>([]), [loading, setLoading] = useState(true), [error, setError] = useState(''), [editing, setEditing] = useState(false)
  const refresh = useCallback(async () => {
    try { setReviews(await api.get<Review[]>('/questions/' + question.id + '/reviews')); setError('') } catch (e) { setError(errorMessage(e)) } finally { setLoading(false) }
  }, [question.id])
  useEffect(() => { void refresh() }, [refresh, question.version])
  usePersonalRefresh(refresh)
  const active = reviews.find(review => review.status === 'SCHEDULED'), history = reviews.filter(review => review.status !== 'SCHEDULED')
  function changed() { void refresh(); onChanged() }
  return <section className="panel"><h2>Когда вернуться к вопросу</h2>
    {error ? <div role="alert"><p>{error}</p><button className="text-button" onClick={() => void refresh()}>Повторить загрузку</button></div> : loading ? <p role="status">Загружаем договорённости…</p> : <>
      {active ? <><ReviewCard key={active.id} review={active} onChanged={changed} /><p className="field-help">Завершение или архивация вопроса отменит этот пересмотр.</p></> :
        !['ARCHIVED', 'RESOLVED'].includes(question.status) ? <><p className="muted">Можно назначить время для спокойного пересмотра.</p><button className="button" onClick={() => setEditing(true)}>Назначить пересмотр</button></> : <p className="muted">Активных договорённостей нет.</p>}
      {history.length ? <details><summary>История пересмотров · {history.length}</summary>{history.map(review => <ReviewCard key={review.id} review={review} onChanged={changed} />)}</details> : null}
    </>}
    {editing ? <ContextDialog title="Назначить пересмотр" onClose={() => setEditing(false)}><ReviewEditor question={question} onClose={() => setEditing(false)}
      onSaved={() => { setEditing(false); changed() }} /></ContextDialog> : null}
  </section>
}
