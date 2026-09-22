import { useState, type FormEvent } from 'react'
import { useSession } from '../../app/SessionProvider'
import { ReferencePicker } from './ContextReferences'
import { useQuestionCommand, useQuestionDraft } from './useQuestionCommand'
import type { ContextReference, QuestionDetails, Receipt } from './types'
export function QuestionEditor({ details, initialText = '', conversationId, initialReferences = [], draftScope, onSaved, onCancel }: {
  details?: QuestionDetails; initialText?: string; conversationId?: string; initialReferences?: ContextReference[]; draftScope?: string; onSaved: (receipt: Receipt) => void; onCancel: () => void
}) {
  const { settings } = useSession()
  const scope = details ? 'edit.' + details.question.id : 'new.' + (draftScope || conversationId || 'manual')
  const { draft, setDraft, clear } = useQuestionDraft(scope, { title: details?.question.title || initialText.slice(0, 160),
    problemStatement: details?.question.problemStatement || initialText, references: details?.references.map(r => r.reference) || initialReferences, expectedVersion: details?.question.version ?? 0 })
  const command = useQuestionCommand(scope)
  const [committed, setCommitted] = useState(false)
  function saved(receipt?: Receipt) { if (receipt) { setCommitted(true); clear(); onSaved(receipt) } }
  async function submit(event: FormEvent) { event.preventDefault()
    saved(await command.submit(details ? '/questions/' + details.question.id + '/edit' : '/questions',
      { title: draft.title, problemStatement: draft.problemStatement, references: draft.references,
        ...(details ? { expectedVersion: draft.expectedVersion } : { conversationId: conversationId || null }) }))
  }
  return <form className="form-stack" onSubmit={e => void submit(e)}>
    {details && draft.expectedVersion !== details.question.version && !command.pending ? <div className="request-status"><p>Вопрос изменился после начала черновика. Текущая формулировка: {details.question.title} — {details.question.problemStatement}</p>
      <button type="button" className="button" onClick={() => setDraft({ ...draft, expectedVersion: details.question.version })}>Продолжить с текущей версией</button></div> : null}
    <fieldset disabled={committed || command.busy || Boolean(command.pending)} className="form-stack">
      <label>Название вопроса<input required maxLength={160} autoFocus value={draft.title} onChange={e => setDraft({ ...draft, title: e.target.value })} /></label>
      <label>Что хочу понять<textarea required maxLength={4000} rows={4} value={draft.problemStatement} onChange={e => setDraft({ ...draft, problemStatement: e.target.value })} /></label>
      <ReferencePicker value={draft.references} onChange={references => setDraft({ ...draft, references })} zone={settings!.timeZone} />
    </fieldset>
    {command.error ? <p role="alert" className="request-status error">{command.error}</p> : null}
    {command.pending ? <div className="request-status"><p>Сохранение ещё не подтверждено. Повтор безопасен.</p>
      <button type="button" className="button primary" disabled={command.busy} onClick={async () => saved(await command.retry())}>Проверить сохранение</button></div> :
      <button className="button primary" disabled={committed || command.busy || Boolean(details && draft.expectedVersion !== details.question.version)}>{committed ? 'Сохранено' : 'Сохранить вопрос'}</button>}
    <button type="button" className="text-button" disabled={command.busy} onClick={onCancel}>Закрыть форму</button>
  </form>
}
