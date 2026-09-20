import { useState } from 'react'
import { Link } from 'react-router-dom'
import { ContextDialog } from '../../components/ContextDialog'
import { useQuestionCommand, useQuestionDraft } from '../questions/useQuestionCommand'
import { ReviewEditor } from './ReviewEditor'
import type { Review } from './types'
const states: Record<string, string> = { UPCOMING: 'Договорились вернуться', DUE: 'Время вернуться к вопросу', OVERDUE: 'Можно вернуться к вопросу', COMPLETED: 'Пересмотр состоялся', CANCELLED: 'Пересмотр отменён' }
export function ReviewCard({ review, onChanged }: { review: Review; onChanged: () => void }) {
  const [editor, setEditor] = useState<'move' | 'finish' | 'cancel'>()
  const command = useQuestionCommand('review-action.' + review.id)
  const { draft, setDraft, clear } = useQuestionDraft('review-result.' + review.id, { note: '' })
  async function finish(action: 'complete' | 'cancel') {
    if (await command.submit('/reviews/' + review.id + '/' + action, { questionId: review.questionId, expectedQuestionVersion: review.questionVersion, expectedReviewVersion: review.version,
      ...(action === 'complete' ? { resultNote: draft.note } : {}) })) { clear(); setEditor(undefined); onChanged() }
  }
  return <article className={'review-card ' + review.dueState.toLowerCase()}><p className="eyebrow">{states[review.dueState]}</p>
    <h3><Link to={'/questions/' + review.questionId}>{review.questionTitle}</Link></h3>
    <p className="review-time">{review.localDate} · {review.localTime.slice(0, 5)} · {review.timeZone} (UTC{review.utcOffset === 'Z' ? '+00:00' : review.utcOffset})</p>
    {review.resultNote ? <p>{review.resultNote}</p> : null}
    {command.error ? <p role="alert" className="request-status error">{command.error}</p> : null}
    {command.pending ? <button className="button" disabled={command.busy} onClick={async () => { if (await command.retry()) { clear(); setEditor(undefined); onChanged() } }}>Проверить сохранение</button> : null}
    {review.status === 'SCHEDULED' ? <div className="review-actions"><Link className="button" to={'/questions/' + review.questionId}>Открыть вопрос</Link>
      <button className="button primary" disabled={command.busy || Boolean(command.pending)} onClick={() => setEditor('finish')}>Пересмотр состоялся</button>
      <button className="text-button" disabled={command.busy || Boolean(command.pending)} onClick={() => setEditor('move')}>Перенести</button>
      <button className="text-button" disabled={command.busy || Boolean(command.pending)} onClick={() => setEditor('cancel')}>Отменить пересмотр</button></div> : null}
    {editor === 'move' ? <ContextDialog title="Перенести пересмотр" onClose={() => setEditor(undefined)}><ReviewEditor review={review} question={{ id: review.questionId, version: review.questionVersion }}
      onClose={() => setEditor(undefined)} onSaved={() => { setEditor(undefined); onChanged() }} /></ContextDialog> : null}
    {editor === 'finish' || editor === 'cancel' ? <ContextDialog title={editor === 'finish' ? 'Пересмотр состоялся' : 'Отменить пересмотр?'} onClose={() => setEditor(undefined)}>
      <div className="form-stack"><p>{editor === 'finish' ? 'Вопрос и решение сохранятся. Новый выбор можно записать отдельно в карточке вопроса.' : 'Договорённость уйдёт с «Моего дня». Вопрос и история останутся.'}</p>
        {editor === 'finish' ? <label>Что заметил — необязательно<textarea rows={3} maxLength={2000} value={draft.note} onChange={e => setDraft({ note: e.target.value })} /></label> : null}
        <button className="button primary" disabled={command.busy || Boolean(command.pending)} onClick={() => void finish(editor === 'finish' ? 'complete' : 'cancel')}>{editor === 'finish' ? 'Отметить завершённым' : 'Подтвердить отмену'}</button>
        {command.error ? <p role="alert">{command.error}</p> : null}
        {command.pending ? <button className="button" disabled={command.busy} onClick={async () => { if (await command.retry()) { clear(); setEditor(undefined); onChanged() } }}>Проверить сохранение</button> : null}
      </div></ContextDialog> : null}
  </article>
}
