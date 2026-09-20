import { useEffect, useState } from 'react'
import { Link, useLocation, useNavigate } from 'react-router-dom'
import { api, errorMessage } from '../../lib/api'
import { usePersonalRefresh } from '../../lib/personalRefresh'
import { ContextDialog } from '../../components/ContextDialog'
import { QuestionEditor } from './QuestionEditor'
import { statusLabel, type Question } from './types'
import '../../styles/questions.css'
export function QuestionsPage() {
  const location = useLocation(), navigate = useNavigate()
  const seed = location.state as { text?: string; conversationId?: string } | null
  const [status, setStatus] = useState('OPEN'), [items, setItems] = useState<Question[]>([]), [loading, setLoading] = useState(true), [error, setError] = useState('')
  const [editing, setEditing] = useState(Boolean(seed?.text)), [revision, setRevision] = useState(0)
  usePersonalRefresh(() => setRevision(v => v + 1))
  useEffect(() => { let live = true; setLoading(true); setError('')
    void api.get<Question[]>('/questions?status=' + status).then(data => { if (live) setItems(data) }).catch(e => { if (live) setError(errorMessage(e)) }).finally(() => { if (live) setLoading(false) })
    return () => { live = false }
  }, [status, revision])
  return <section className="page questions-page"><Link className="text-button" to="/today">← Мой день</Link>
    <div className="context-heading"><div className="heading"><h1>Мои вопросы</h1><p className="muted">Что хочу понять и что решил попробовать.</p></div><button className="button primary" onClick={() => setEditing(true)}>Новый вопрос</button></div>
    <div className="question-filters" role="group" aria-label="Состояние вопросов">{[['OPEN', 'Открытые'], ['RESOLVED', 'Завершённые'], ['ARCHIVED', 'Архив']].map(([value, label]) =>
      <button className={'button' + (status === value ? ' selected' : '')} aria-pressed={status === value} key={value} onClick={() => setStatus(value)}>{label}</button>)}</div>
    {error ? <div role="alert" className="request-status error"><p>{error}</p><button className="text-button" onClick={() => setRevision(v => v + 1)}>Повторить загрузку</button></div> :
      loading ? <p role="status">Загружаем вопросы…</p> : items.length ? <div className="question-list">{items.map(item =>
        <Link className="panel question-card" key={item.id} to={'/questions/' + item.id}><span className="eyebrow">{statusLabel[item.status] || item.status}</span><h2>{item.title}</h2>
          <p>{item.problemStatement}</p>{item.currentDecision ? <div className="question-choice"><small>Мой текущий выбор</small><p>{item.currentDecision.actionText}</p></div> : <small className="muted">Решение ещё не записано</small>}</Link>)}</div> :
        <div className="panel welcome"><h2>{status === 'OPEN' ? 'Можно начать с одного вопроса' : 'Здесь пока пусто'}</h2><p className="muted">Сохрани то, к чему хочешь вернуться. Решение можно принять позже.</p></div>}
    {editing ? <ContextDialog title="Новый вопрос" onClose={() => setEditing(false)}>
      <QuestionEditor initialText={seed?.text} conversationId={seed?.conversationId} onCancel={() => setEditing(false)} onSaved={receipt => navigate('/questions/' + receipt.questionId, { replace: true, state: null })} />
    </ContextDialog> : null}
  </section>
}
