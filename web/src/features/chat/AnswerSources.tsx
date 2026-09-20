import type { Turn, ChatSourceRef } from './types'
export function AnswerSources({ turn, onOpen }: { turn: Turn; onOpen: (source: ChatSourceRef) => void }) {
  if (!turn.sources.length && !turn.historyOmitted) return null
  return <details className="answer-sources"><summary>На что опираюсь</summary>
    <p className="field-help">Сохранённые тобой сведения. Выводы в ответе — интерпретация модели.</p>
    {turn.historyOmitted ? <p className="field-help">Часть прежней переписки не учитывалась: изменились сведения, выбранный период или достигнут предел объёма.</p> : null}
    <div className="actions">{turn.sources.map(source => <button className="text-button" key={source.alias}
      onClick={() => onOpen({ conversationId: turn.conversationId, turnId: turn.id, alias: source.alias })}>{source.label}</button>)}</div>
  </details>
}
