import { useState, type FormEvent } from 'react'
import { useSession } from '../../app/SessionProvider'
import { dayInZone } from '../context/types'
import { ReferencePicker } from './ContextReferences'
import { useQuestionCommand, useQuestionDraft } from './useQuestionCommand'
import type { ContextReference, Question, Receipt } from './types'
export function DecisionEditor({ question, initialReferences = [], onSaved, onCancel }: { question: Question; initialReferences?: ContextReference[]; onSaved: (receipt: Receipt) => void; onCancel: () => void }) {
  const { settings } = useSession(), zone = settings!.timeZone
  const scope = 'decision.' + question.id
  const { draft, setDraft, clear } = useQuestionDraft(scope, { actionKind: 'ACTION', actionText: '', reason: '', decisionDate: dayInZone(zone), references: initialReferences,
    expectedQuestionVersion: question.version, expectedCurrentDecisionId: question.currentDecision?.id || null })
  const command = useQuestionCommand(scope)
  const [committed, setCommitted] = useState(false)
  function saved(receipt?: Receipt) { if (receipt) { setCommitted(true); clear(); onSaved(receipt) } }
  async function submit(event: FormEvent) { event.preventDefault()
    saved(await command.submit('/questions/' + question.id + '/decisions', { ...draft, actionText: draft.actionKind === 'NO_CHANGE' ? null : draft.actionText }))
  }
  return <form className="form-stack" onSubmit={e => void submit(e)}>
    <p className="field-help">Это твой выбор. Его результат можно будет оценить позже; прежняя запись останется в истории.</p>
    {draft.expectedQuestionVersion !== question.version && !command.pending ? <div className="request-status"><p>Вопрос изменился после начала черновика. Текущий выбор: {question.currentDecision?.actionText || 'ещё не записан'}.</p>
      <button type="button" className="button" onClick={() => setDraft({ ...draft, expectedQuestionVersion: question.version, expectedCurrentDecisionId: question.currentDecision?.id || null })}>Продолжить с текущей версией</button></div> : null}
    <fieldset className="form-stack" disabled={committed || command.busy || Boolean(command.pending)}>
      <label>Мой выбор<select value={draft.actionKind} onChange={e => setDraft({ ...draft, actionKind: e.target.value })}><option value="ACTION">Попробовать изменение</option><option value="NO_CHANGE">Пока ничего не менять</option></select></label>
      {draft.actionKind === 'ACTION' ? <label>Что решил сделать<textarea required maxLength={2000} rows={3} value={draft.actionText} onChange={e => setDraft({ ...draft, actionText: e.target.value })} /></label> : null}
      <label>Почему так — необязательно<textarea maxLength={2000} rows={3} value={draft.reason} onChange={e => setDraft({ ...draft, reason: e.target.value })} /></label>
      <label>Дата решения<input type="date" required max={dayInZone(zone)} value={draft.decisionDate} onChange={e => setDraft({ ...draft, decisionDate: e.target.value })} /></label>
      <ReferencePicker value={draft.references} onChange={references => setDraft({ ...draft, references })} zone={zone} />
    </fieldset>
    {command.error ? <p role="alert" className="request-status error">{command.error}</p> : null}
    {command.pending ? <div className="request-status"><p>Сохранение ещё не подтверждено. Повтор безопасен.</p><button type="button" className="button primary" disabled={command.busy} onClick={async () => saved(await command.retry())}>Проверить сохранение</button></div> :
      <button className="button primary" disabled={committed || command.busy || draft.expectedQuestionVersion !== question.version}>{committed ? 'Сохранено' : 'Сохранить решение'}</button>}
    <button type="button" className="text-button" disabled={command.busy} onClick={onCancel}>Закрыть форму</button>
  </form>
}
