import { useState } from 'react'
import { Link } from 'react-router-dom'
import { SourceDrawer } from '../../components/SourceDrawer'
import { TurnStatus } from './TurnStatus'
import { AnswerSources } from './AnswerSources'
import { ActionCards } from './ActionCards'
import type { ChatSourceRef, Turn } from './types'
const kinds: Record<string, string> = { SUGGESTION: 'Можно попробовать', HYPOTHESIS: 'Предположение', MISSING: 'Чего не хватает', QUESTION: 'Уточнение' }
export function MessageList({ turns, onCancel, onRetry, canRetry, actionsDisabled, canContinue, onContinue, onUndo }: { turns: Turn[]; onCancel: (turn: Turn) => void; onRetry: (turn: Turn) => void; canRetry: boolean;
  actionsDisabled: boolean; canContinue: boolean; onContinue: (turn: Turn, kind: 'CONFIRM' | 'CLARIFY', text?: string) => void; onUndo: (id: string) => void }) {
  const [source, setSource] = useState<ChatSourceRef>()
  return <div className="message-list" aria-label="История диалога">
    {turns.map(turn => <article className="chat-turn" key={turn.id}>
      <div className="user-message"><small>Ты</small><p>{turn.text}</p>{!turn.redacted ? <Link className="text-button" to="/questions" state={{ text: turn.text, conversationId: turn.conversationId }}>Сохранить вопрос</Link> : null}</div>
      {turn.clarifications.map((text, i) => <div className="user-message clarification" key={i}><small>Твоё уточнение</small><p>{text}</p></div>)}
      <ActionCards turn={turn} disabled={actionsDisabled} canContinue={canContinue} onContinue={(kind, text) => onContinue(turn, kind, text)} onUndo={onUndo} onCancel={() => onCancel(turn)} />
      {turn.answer && !turn.redacted ? <div className="assistant-message" data-testid="chat-answer">
        <small className="answer-byline">HealthPal · {turn.context.scope === 'NOW' ? 'на момент ответа' : turn.context.fromDate + ' — ' + turn.context.toDate}</small>
        {turn.freshness === 'STALE' ? <p className="stale-context">Сведения изменились после ответа</p> : null}
        {turn.answer.blocks.map((block, i) => <div className={'answer-block ' + block.kind.toLowerCase()} key={i}>
          {kinds[block.kind] ? <strong>{kinds[block.kind]}</strong> : null}<p>{block.text}</p>
          {block.sourceAliases.length ? <div className="citation-links">{block.sourceAliases.map(alias => <button className="text-button" key={alias}
            aria-label={'Открыть основание ' + alias} onClick={() => setSource({ conversationId: turn.conversationId, turnId: turn.id, alias })}>{alias}</button>)}</div> : null}
        </div>)}
        <AnswerSources turn={turn} onOpen={setSource} />
        {turn.contextOmitted ? <p className="field-help">В ответ вошла часть сведений. Обязательные ограничения сохранены.</p> : null}
        <time className="answer-time" dateTime={turn.finishedAt || turn.createdAt}>{new Date(turn.finishedAt || turn.createdAt).toLocaleString('ru-RU')}</time>
      </div> : null}
      <TurnStatus turn={turn} onCancel={() => onCancel(turn)} onRetry={() => onRetry(turn)} canRetry={canRetry} />
    </article>)}
    {source ? <SourceDrawer chatSource={source} onClose={() => setSource(undefined)} /> : null}
  </div>
}
