import { useState } from 'react'
import { Link } from 'react-router-dom'
import { ApiError, errorMessage } from '../../lib/api'
import type { Turn } from './types'

const statuses: Record<string, string> = { APPLIED: 'Сохранено', UNDONE: 'Изменение отменено', WAITING_INPUT: 'Ожидает твоего решения',
  PROPOSED: 'Подготовлено', APPROVED: 'Применяется', FAILED: 'Не сохранено', CANCELLED: 'Не применено', REDACTED: 'Сведения удалены' }
const operations: Record<string, string> = { personal_create: 'Добавить', personal_change: 'Изменить с даты', personal_correct: 'Исправить запись', personal_retire: 'Завершить действие',
  personal_undo: 'Отменить изменение', goal_choose: 'Выбрать цель', goal_replace: 'Заменить цель', goal_complete: 'Завершить цель', goal_undo: 'Отменить замену',
  question_create: 'Сохранить вопрос', question_edit: 'Изменить вопрос', question_resolve: 'Завершить вопрос', question_reopen: 'Открыть снова', question_archive: 'Архивировать', question_decide: 'Записать решение',
  review_schedule: 'Назначить', review_reschedule: 'Перенести', review_cancel: 'Отменить', review_complete: 'Завершить пересмотр' }
export function ActionCards({ turn, disabled, canContinue, onContinue, onUndo, onCancel }: {
  turn: Turn; disabled: boolean; canContinue: boolean; onContinue: (kind: 'CONFIRM' | 'CLARIFY', text?: string) => void; onUndo: (id: string) => void; onCancel: () => void
}) {
  const [text, setText] = useState('')
  const pending = turn.actions.filter(action => action.status === 'WAITING_INPUT')
  const needsText = pending.some(action => action.needsClarification)
  return <div className="chat-actions">
    {turn.actions.map(action => <section className={'chat-action ' + action.status.toLowerCase()} key={action.id} aria-label={action.label}>
      <small>{statuses[action.status] || 'Обработка'} · {operations[action.tool] || 'Изменение'}</small>
      <h3>{action.label}</h3>{action.value ? <p>{action.value}</p> : null}
      {action.fromDate ? <p className="field-help">{action.tool === 'question_decide' ? 'Дата решения: ' : /^(meal|workout)_/.test(action.tool) ? 'День записи: ' : 'С '}{action.fromDate}{action.untilDateExclusive ? ' до ' + action.untilDateExclusive + ' (не включая)' : ''} · {action.timeZone}</p> : null}
      {action.details.length && action.status === 'WAITING_INPUT' ? <ul className="change-details">{action.details.map((detail, i) => <li key={i}>{detail}</li>)}</ul> : null}
      {action.status === 'FAILED' ? <p className="error">{errorMessage(new ApiError({ code: action.errorCode || 'OPERATION_FAILED', status: 409, message: 'Изменение не сохранено.' }))}</p> : null}
      {action.status === 'APPLIED' ? <div className="action-buttons">{action.resource?.kind === 'QUESTION' ? <Link className="text-button" to={'/questions/' + action.resource.id}>Открыть вопрос</Link> : action.resource?.kind === 'MEAL' || action.resource?.kind === 'WORKOUT' ? <Link className="text-button" to={(action.resource.kind === 'MEAL' ? '/nutrition' : '/workouts') + '?date=' + action.resource.date}>{action.resource.kind === 'MEAL' ? 'Открыть питание' : 'Открыть тренировку'}</Link> : <Link className="text-button" to="/me">Открыть «Обо мне»</Link>}
        {action.canUndo ? <button className="text-button" disabled={disabled} onClick={() => onUndo(action.id)}>Отменить изменение</button> : null}</div> : null}
    </section>)}
    {turn.status === 'WAITING_INPUT' ? <div className="action-input">
      <p>{turn.pendingPrompt}</p>
      <form onSubmit={event => { event.preventDefault(); if (!disabled && canContinue && text.trim()) onContinue('CLARIFY', text.trim()) }}>
        <label htmlFor={'clarification-' + turn.id}>{needsText ? 'Уточнение' : 'Или уточни команду'}</label>
        <textarea id={'clarification-' + turn.id} value={text} onChange={event => setText(event.target.value)} maxLength={1000} rows={2} disabled={disabled} />
        <div className="action-buttons">
          {!needsText ? <button type="button" className="button" disabled={disabled || !canContinue} onClick={() => onContinue('CONFIRM')}>Применить изменения</button> : null}
          <button className={needsText ? 'button' : 'text-button'} disabled={disabled || !canContinue || !text.trim()}>Отправить уточнение</button>
          <button type="button" className="text-button" disabled={disabled} onClick={onCancel}>Отменить команду</button>
        </div>
      </form>
    </div> : null}
  </div>
}
