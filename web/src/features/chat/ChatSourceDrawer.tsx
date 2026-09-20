import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { api, errorMessage } from '../../lib/api'
import { ContextDialog } from '../../components/ContextDialog'
import { period } from '../context/types'
import type { Fact } from '../context/types'
import type { ChatSourceRef } from './types'
type Source = { kind: 'FACT'; fact: Fact; changed: boolean } | { kind: 'GOAL'; changed: boolean; goal: { name: string; metric: string; minimum: number | null; maximum: number | null; unit: string; deadline: string | null } }
  | { kind: 'QUESTION'; changed: boolean; question: { id: number; title: string; problemStatement: string; currentDecision: { actionText: string; reason: string | null } | null; activeReview?: { localDate: string; localTime: string; timeZone: string } | null } }
export function ChatSourceDrawer({ source: ref, onClose }: { source: ChatSourceRef; onClose: () => void }) {
  const [source, setSource] = useState<Source>(), [error, setError] = useState('')
  useEffect(() => { let live = true
    void api.get<Source>('/conversations/' + ref.conversationId + '/turns/' + ref.turnId + '/sources/' + ref.alias)
      .then(result => { if (live) setSource(result) }).catch(e => { if (live) setError(errorMessage(e)) })
    return () => { live = false }
  }, [ref.conversationId, ref.turnId, ref.alias])
  return <ContextDialog title="Основание ответа" onClose={onClose} drawer>
    {error ? <p role="alert">{error}</p> : !source ? <p>Загружаем источник…</p> : <div className="form-stack">
      {source.changed ? <p className="stale-context">{source.kind === 'FACT' ? 'Запись исправлена. Здесь показана использованная версия.' : source.kind === 'QUESTION' ? 'Вопрос или решение изменились. Здесь показана текущая версия.' : 'Цель изменена. Здесь показана текущая цель; прежняя версия недоступна.'}</p> : null}
      {source.kind === 'FACT' ? <><h3>{source.fact.label}</h3><p className="source-value">{source.fact.value}</p>
        <p>{period(source.fact)}</p><p className="muted">Со слов владельца · {source.fact.timeZone}</p></> :
        source.kind === 'QUESTION' ? <><h3>{source.question.title}</h3><p>{source.question.problemStatement}</p>
          {source.question.currentDecision ? <><strong>Собственный выбор</strong><p>{source.question.currentDecision.actionText}</p><p>{source.question.currentDecision.reason}</p></> : null}
          {source.question.activeReview ? <p>Вернуться к вопросу: {source.question.activeReview.localDate} · {source.question.activeReview.localTime.slice(0, 5)} · {source.question.activeReview.timeZone}</p> : null}
          <Link className="text-button" to={'/questions/' + source.question.id}>Открыть вопрос</Link></> :
        <><h3>{source.goal.name}</h3><p>{source.goal.metric}: {source.goal.minimum ?? '—'} — {source.goal.maximum ?? '—'} {source.goal.unit}</p>
          {source.goal.deadline ? <p>Срок: {source.goal.deadline}</p> : null}</>}
      <p className="field-help">Источник показывает сохранённые сведения. Связь между ними и предложением в ответе оценивает модель.</p>
    </div>}
  </ContextDialog>
}
