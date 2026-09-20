import { useEffect, useState, type FormEvent } from 'react'
import { useSession } from '../../app/SessionProvider'
import { api, errorMessage } from '../../lib/api'
import { dayInZone, shiftDay } from '../context/types'
import { useQuestionCommand, useQuestionDraft } from '../questions/useQuestionCommand'
import type { Receipt } from '../questions/types'
import type { Review } from './types'
export function ReviewEditor({ question, review, onSaved, onClose }: {
  question: { id: number; version: number; currentDecision?: { id: number } | null }; review?: Review; onSaved: () => void; onClose: () => void
}) {
  const { settings } = useSession(), zone = review?.timeZone || settings!.timeZone
  const scope = 'review.' + (review?.id || 'new.' + question.id), command = useQuestionCommand(scope)
  const { draft, setDraft, clear } = useQuestionDraft(scope, { localDate: review?.localDate || shiftDay(dayInZone(zone), 1),
    localTime: review?.localTime.slice(0, 5) || '09:00', timeZone: zone, utcOffset: review?.utcOffset || '',
    expectedQuestionVersion: question.version, expectedReviewVersion: review?.version, decisionId: question.currentDecision?.id || null })
  const [offsets, setOffsets] = useState<string[]>([]), [timeError, setTimeError] = useState(''), [checking, setChecking] = useState(true)
  useEffect(() => { let live = true; setChecking(true); setTimeError(''); setOffsets([])
    if (!draft.localDate || !draft.localTime) { setChecking(false); return }
    void api.get<{ offsets: string[] }>('/reviews/time-options?date=' + draft.localDate + '&time=' + encodeURIComponent(draft.localTime) + '&zone=' + encodeURIComponent(draft.timeZone))
      .then(result => { if (live) { setOffsets(result.offsets); if (!result.offsets.length) setTimeError('В этот день такого местного времени нет. Выбери другое время.') } })
      .catch(e => { if (live) setTimeError(errorMessage(e)) }).finally(() => { if (live) setChecking(false) })
    return () => { live = false }
  }, [draft.localDate, draft.localTime, draft.timeZone])
  const stale = draft.expectedQuestionVersion !== question.version || Boolean(review && draft.expectedReviewVersion !== review.version)
  function saved(receipt?: Receipt) { if (receipt) { clear(); onSaved() } }
  async function submit(event: FormEvent) { event.preventDefault()
    saved(await command.submit(review ? '/reviews/' + review.id + '/reschedule' : '/reviews', {
      questionId: question.id, expectedQuestionVersion: draft.expectedQuestionVersion, localDate: draft.localDate, localTime: draft.localTime, timeZone: draft.timeZone,
      utcOffset: offsets.length === 1 ? offsets[0] : draft.utcOffset,
      ...(review ? { expectedReviewVersion: draft.expectedReviewVersion } : { decisionId: draft.decisionId }),
    }))
  }
  return <form className="form-stack" onSubmit={e => void submit(e)}><p>Выбери время, когда хочешь вернуться к этому вопросу. Договорённость появится на «Моём дне».</p>
    {stale && !command.pending ? <div className="request-status"><p>Вопрос или договорённость уже изменились. Проверь карточку перед сохранением.</p><button className="button" type="button"
      onClick={() => setDraft({ ...draft, expectedQuestionVersion: question.version, expectedReviewVersion: review?.version, decisionId: question.currentDecision?.id || null })}>Продолжить с текущей версией</button></div> : null}
    <fieldset className="form-stack" disabled={command.busy || Boolean(command.pending)}>
      <label>Дата пересмотра<input type="date" required value={draft.localDate} onChange={e => setDraft({ ...draft, localDate: e.target.value, utcOffset: '' })} /></label>
      <label>Время пересмотра<input type="time" required value={draft.localTime} onChange={e => setDraft({ ...draft, localTime: e.target.value, utcOffset: '' })} /></label>
      <p className="field-help">Часовой пояс: {draft.timeZone}. Смена настройки профиля не передвинет эту договорённость.</p>
      {offsets.length > 1 ? <label>Это время встречается дважды<select required value={draft.utcOffset} onChange={e => setDraft({ ...draft, utcOffset: e.target.value })}>
        <option value="">Выбери смещение UTC</option>{offsets.map(offset => <option key={offset} value={offset}>UTC{offset}</option>)}</select></label> : null}
    </fieldset>
    {timeError ? <p role="alert" className="request-status error">{timeError}</p> : null}{command.error ? <p role="alert" className="request-status error">{command.error}</p> : null}
    {command.pending ? <button className="button primary" type="button" disabled={command.busy} onClick={async () => saved(await command.retry())}>Проверить сохранение</button> :
      <button className="button primary" disabled={command.busy || checking || stale || !offsets.length || (offsets.length > 1 && !offsets.includes(draft.utcOffset))}>{review ? 'Сохранить новое время' : 'Назначить пересмотр'}</button>}
    <button className="text-button" type="button" disabled={command.busy} onClick={onClose}>Закрыть форму</button>
  </form>
}
