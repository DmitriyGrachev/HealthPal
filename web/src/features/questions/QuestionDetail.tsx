import { useCallback, useEffect, useRef, useState } from 'react'
import { Link, useParams } from 'react-router-dom'
import { api, errorMessage } from '../../lib/api'
import { usePersonalRefresh } from '../../lib/personalRefresh'
import { ContextDialog } from '../../components/ContextDialog'
import { QuestionEditor } from './QuestionEditor'
import { DecisionEditor } from './DecisionEditor'
import { ContextReferences } from './ContextReferences'
import { useQuestionCommand } from './useQuestionCommand'
import { QuestionReviews } from '../today/QuestionReviews'
import { statusLabel, type QuestionDetails } from './types'
import '../../styles/questions.css'
export function QuestionDetail() {
  const { id } = useParams()
  return <QuestionWorkspace key={id} id={id!} />
}
function QuestionWorkspace({ id }: { id: string }) {
  const [data, setData] = useState<QuestionDetails>(), [error, setError] = useState(''), [loading, setLoading] = useState(true)
  const [editor, setEditor] = useState<'question' | 'decision' | 'archive'>()
  const command = useQuestionCommand('details.' + id)
  const generation = useRef(0)
  const refresh = useCallback(async () => {
    const version = ++generation.current; setLoading(true)
    try { const next = await api.get<QuestionDetails>('/questions/' + id); if (version === generation.current) { setData(next); setError('') } }
    catch (e) { if (version === generation.current) setError(errorMessage(e)) } finally { if (version === generation.current) setLoading(false) }
  }, [id])
  useEffect(() => { void refresh() }, [refresh])
  usePersonalRefresh(refresh)
  if (!data) return <section className="page"><Link to="/questions">← Мои вопросы</Link>{error ? <p role="alert">{error}</p> : <p role="status">Загружаем вопрос…</p>}<button className="text-button" onClick={() => void refresh()}>Повторить загрузку</button></section>
  const q = data.question, archived = q.status === 'ARCHIVED', resolved = q.status === 'RESOLVED'
  async function transition(action: string) {
    const result = await command.submit('/questions/' + id + '/' + action, { expectedVersion: q.version })
    if (result) { setEditor(undefined); await refresh() }
  }
  async function createConversation() {
    const conversationId = crypto.randomUUID()
    if (await command.submit('/questions/' + id + '/conversations', { expectedVersion: q.version, conversationId }, conversationId)) await refresh()
  }
  return <section className="page question-detail"><Link className="text-button" to="/questions">← Мои вопросы</Link>
    <div className="heading"><p className="eyebrow">{statusLabel[q.status] || q.status}</p><h1>{q.title}</h1><p className="question-problem">{q.problemStatement}</p></div>
    {error || command.error ? <p role="alert" className="request-status error">{error || command.error}</p> : null}
    {command.pending ? <div className="request-status"><p>Нужно подтвердить результат последней команды.</p><button className="button" disabled={command.busy} onClick={async () => { if (await command.retry()) { setEditor(undefined); await refresh() } }}>Проверить сохранение</button></div> : null}
    <div className="question-actions">
      {!archived ? <><button className="button" disabled={command.busy || Boolean(command.pending)} onClick={() => setEditor('question')}>Редактировать вопрос</button>
        {resolved ? <button className="button" disabled={command.busy || Boolean(command.pending)} onClick={() => void transition('reopen')}>Открыть снова</button> :
          <button className="button" disabled={command.busy || Boolean(command.pending)} onClick={() => void transition('resolve')}>Завершить вопрос</button>}
        <button className="text-button" disabled={command.busy || Boolean(command.pending)} onClick={() => setEditor('archive')}>В архив</button></> : null}
      <button className="text-button" disabled={loading} onClick={() => void refresh()}>Обновить сведения</button>
    </div>
    <div className="question-columns"><div className="question-main">
      <section className="panel question-current"><p className="eyebrow">Мой текущий выбор</p>
        {q.currentDecision ? <><h2>{q.currentDecision.actionText}</h2>{q.currentDecision.reason ? <p>{q.currentDecision.reason}</p> : null}
          <p className="field-help">Принято {q.currentDecision.decisionDate} · {q.currentDecision.timeZone}</p></> :
          <><h2>Можно пока оставить вопрос открытым</h2><p className="muted">Запиши решение, когда определишься.</p></>}
        {!archived && !resolved ? <button className="button primary" onClick={() => setEditor('decision')}>{q.currentDecision ? 'Пересмотреть решение' : 'Записать решение'}</button> : null}
        <p className="field-help">Записанный выбор сам по себе не подтверждает, что изменение помогло.</p>
      </section>
      <QuestionReviews question={q} onChanged={() => void refresh()} />
      <section className="panel"><h2>История решений</h2>{data.decisions.length ? <ol className="decision-history">{data.decisions.map(({ decision: d, references }, index) =>
        <li key={d.id}><small>{index === 0 ? 'Текущее' : 'Предыдущее'} · {d.decisionDate}</small><h3>{d.actionText}</h3>{d.reason ? <p>{d.reason}</p> : null}<ContextReferences references={references} /></li>)}</ol> : <p className="muted">Здесь появится история твоего выбора.</p>}</section>
    </div><aside className="question-aside"><section className="panel"><h2>Основания вопроса</h2><ContextReferences references={data.references} /></section>
      <section className="panel"><h2>Связанные разговоры</h2>{data.conversations.length ? <ul>{data.conversations.map((conversation, index) => <li key={conversation}><Link to={'/chat?conversation=' + conversation}>Открыть разговор {index + 1}</Link></li>)}</ul> : <p className="muted">Можно обсудить вопрос в чате.</p>}
        {!archived ? <button className="button" disabled={command.busy || Boolean(command.pending)} onClick={() => void createConversation()}>Создать связанный разговор</button> : null}</section></aside></div>
    {editor === 'question' ? <ContextDialog title="Изменить вопрос" onClose={() => setEditor(undefined)}><QuestionEditor details={data} onCancel={() => setEditor(undefined)} onSaved={async () => { await refresh(); setEditor(undefined) }} /></ContextDialog> : null}
    {editor === 'decision' ? <ContextDialog title={q.currentDecision ? 'Пересмотреть решение' : 'Моё решение'} onClose={() => setEditor(undefined)}><DecisionEditor question={q} initialReferences={data.references.map(r => r.reference)} onCancel={() => setEditor(undefined)} onSaved={async () => { await refresh(); setEditor(undefined) }} /></ContextDialog> : null}
    {editor === 'archive' ? <ContextDialog title="Отправить вопрос в архив?" onClose={() => setEditor(undefined)}><div className="form-stack"><p>Вопрос и история останутся доступны в архиве. Редактирование и новые решения будут закрыты. Если хочешь вернуться к вопросу позже, выбери «Завершить вопрос».</p><button className="button" disabled={command.busy || Boolean(command.pending)} onClick={() => void transition('archive')}>Архивировать вопрос</button></div></ContextDialog> : null}
  </section>
}
