import { Send } from 'lucide-react'
import type { ChatScope } from './types'
export function MessageComposer({ text, context, blocked, pending, sending, disabledReason, onText, onContext, onSend, onRecover }: {
  text: string; context: ChatScope; blocked: boolean; pending: boolean; sending: boolean; disabledReason: string
  onText: (value: string) => void; onContext: (value: ChatScope) => void; onSend: () => void; onRecover: () => void
}) {
  const validPeriod = context.scope === 'NOW' || Boolean(context.fromDate && context.toDate && context.fromDate <= context.toDate)
  return <form className="chat-composer" onSubmit={e => { e.preventDefault(); if (!blocked && !pending && validPeriod) onSend() }}>
    <div className="chat-scope"><label>Контекст ответа <select aria-label="Контекст ответа" value={context.scope} disabled={pending || blocked}
      onChange={e => onContext({ scope: e.target.value as ChatScope['scope'], fromDate: null, toDate: null })}>
      <option value="NOW">Сейчас</option><option value="PERIOD">За период</option></select></label>
      {context.scope === 'PERIOD' ? <><label>С <input aria-label="Начало периода" type="date" value={context.fromDate || ''} disabled={pending || blocked}
        onChange={e => onContext({ ...context, fromDate: e.target.value })} /></label>
      <label>По <input aria-label="Конец периода" type="date" value={context.toDate || ''} disabled={pending || blocked}
        onChange={e => onContext({ ...context, toDate: e.target.value })} /></label></> : null}</div>
    <label className="composer-label" htmlFor="chat-question">Твой вопрос</label>
    <textarea id="chat-question" rows={3} value={text} maxLength={8000} disabled={pending || Boolean(disabledReason)}
      placeholder="Что хочется понять или обсудить?" onChange={e => onText(e.target.value)}
      onKeyDown={e => { if (e.key === 'Enter' && !e.shiftKey && !e.nativeEvent.isComposing) {
        e.preventDefault(); if (!blocked && !pending && validPeriod) onSend()
      } }} />
    {disabledReason ? <p className="field-help">{disabledReason}</p> : null}
    <div className="composer-bottom"><small className="muted">Enter — отправить · Shift + Enter — новая строка</small>
      {pending && !sending ? <button className="button" type="button" onClick={onRecover}>Проверить отправку</button> :
      <button className="button" type="submit" disabled={blocked || pending || !text.trim() || !validPeriod || Boolean(disabledReason)}>
        <Send size={16} aria-hidden="true" />{sending ? 'Отправляем…' : 'Отправить'}</button>}</div>
  </form>
}
