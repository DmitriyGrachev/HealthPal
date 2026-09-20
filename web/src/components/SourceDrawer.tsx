import { useEffect, useState } from 'react'
import { api, errorMessage } from '../lib/api'
import { ContextDialog } from './ContextDialog'
import { period } from '../features/context/types'
import type { Fact, Note } from '../features/context/types'
import { ChatSourceDrawer } from '../features/chat/ChatSourceDrawer'
import type { ChatSourceRef } from '../features/chat/types'
export function SourceDrawer(props: { fact: Fact; onClose: () => void } | { chatSource: ChatSourceRef; onClose: () => void }) {
  return 'fact' in props ? <FactSourceDrawer {...props} /> : <ChatSourceDrawer source={props.chatSource} onClose={props.onClose} />
}
function FactSourceDrawer({ fact, onClose }: { fact: Fact; onClose: () => void }) {
  const [source, setSource] = useState<{ fact: Fact; originalNote: Note | null; noteState: string }>(), [error, setError] = useState('')
  useEffect(() => { let live = true; void api.get<typeof source>('/facts/' + fact.entryId + '/sources/' + fact.claimId)
    .then(value => { if (live) setSource(value) }).catch(e => { if (live) setError(errorMessage(e)) }); return () => { live = false }
  }, [fact.entryId, fact.claimId])
  return <ContextDialog title="Источник сведений" onClose={onClose} drawer>{error ? <p role="alert">{error}</p> : !source ? <p>Загружаем источник…</p> :
    <div className="form-stack"><p><strong>{source.fact.value}</strong></p><p>Со слов владельца · {source.fact.origin === 'MANUAL' ? 'ручной ввод' : 'из выбранной заметки'}</p>
      <p>{period(source.fact)}<br /><span className="muted">Начало: {source.fact.timeZone}; окончание: {source.fact.untilTimeZone}</span></p>
      <p>Записано: {new Date(source.fact.recordedAt).toLocaleString('ru-RU')}</p>
      {source.originalNote ? <blockquote>{source.originalNote.content}<small> Заметка за {source.originalNote.relatedDate}</small></blockquote> : source.noteState === 'DELETED' ? <p>Исходная заметка удалена.</p> : null}
      <p className="muted">Это сохранённые сведения со слов владельца, без оценки модели.</p></div>}</ContextDialog>
}
