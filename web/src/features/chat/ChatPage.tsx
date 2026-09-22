import { useCallback, useEffect, useState } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { MessageCircle, Plus } from 'lucide-react'
import { useSession } from '../../app/SessionProvider'
import { api, errorMessage } from '../../lib/api'
import { ContextDialog } from '../../components/ContextDialog'
import { ConversationList } from './ConversationList'
import { MessageList } from './MessageList'
import { MessageComposer } from './MessageComposer'
import { useConversation } from './useConversation'
import type { Conversation, ConversationPage } from './types'
import '../../styles/chat.css'

export function ChatPage() {
  const [params, setParams] = useSearchParams(), selected = params.get('conversation')
  const [items, setItems] = useState<Conversation[]>([]), [next, setNext] = useState<string | null>(null)
  const [archived, setArchived] = useState(false), [showList, setShowList] = useState(false), [error, setError] = useState('')
  const [creating, setCreating] = useState(false), [pendingCreate, setPendingCreate] = useState<string>(), [removing, setRemoving] = useState<Conversation>()
  const refreshList = useCallback(async () => {
    try { const page = await api.get<ConversationPage>('/conversations?archived=' + archived)
      setItems(page.items); setNext(page.nextCursor); setError('')
    } catch (e) { setError(errorMessage(e)) }
  }, [archived])
  useEffect(() => { let live = true
    void api.get<ConversationPage>('/conversations?archived=' + archived).then(page => {
      if (live) { setItems(page.items); setNext(page.nextCursor); setError('') }
    }).catch(e => { if (live) setError(errorMessage(e)) })
    return () => { live = false }
  }, [archived])
  async function create() {
    if (creating) return
    setCreating(true); const id = pendingCreate || crypto.randomUUID(); setPendingCreate(id)
    try { await api.post<Conversation>('/conversations', { id }); setPendingCreate(undefined); setParams({ conversation: id }); setShowList(false); await refreshList() }
    catch (e) { setError(errorMessage(e)) }
    finally { setCreating(false) }
  }
  async function more() {
    if (!next) return
    try { const page = await api.get<ConversationPage>('/conversations?archived=' + archived + '&cursor=' + encodeURIComponent(next))
      setItems(previous => [...new Map([...previous, ...page.items].map(item => [item.id, item])).values()]); setNext(page.nextCursor)
    } catch (e) { setError(errorMessage(e)) }
  }
  async function archive(item: Conversation) {
    try { await api.patch('/conversations/' + item.id, { archived: !item.archivedAt }); setParams({}); await refreshList() }
    catch (e) { setError(errorMessage(e)) }
  }
  const current = items.find(item => item.id === selected)
  return <section className="page chat-page">
    <div className="context-heading"><div className="heading"><h1>Диалог</h1><p className="muted">Разобраться в своём ритме — с учётом того, что важно сейчас.</p></div>
      <button className="button" disabled={creating} onClick={() => void create()}><Plus size={17} aria-hidden="true" />Новый разговор</button></div>
    {error ? <p className="request-status error" role="alert">{error}</p> : null}
    <button className="text-button mobile-conversations" aria-expanded={showList} onClick={() => setShowList(!showList)}>Разговоры</button>
    <div className={'chat-layout' + (showList ? ' show-conversations' : '')}>
      <ConversationList items={items} selected={selected} archived={archived} onArchiveView={setArchived}
        onSelect={id => { setParams({ conversation: id }); setShowList(false) }} next={Boolean(next)} onMore={() => void more()} />
      {selected ? <div className="chat-workspace">
        <header className="chat-header"><h2>{current?.title || 'Разговор'}</h2>{current ? <details className="chat-menu"><summary>Действия</summary>
          <button className="text-button" onClick={() => void archive(current)}>{current.archivedAt ? 'Вернуть из архива' : 'Архивировать'}</button>
          <button className="text-button danger" onClick={() => setRemoving(current)}>Удалить разговор</button></details> : null}</header>
        <Workspace key={selected} conversationId={selected} archived={Boolean(current?.archivedAt)} onAccepted={() => void refreshList()} />
      </div> : <div className="welcome panel chat-welcome"><span className="empty-icon"><MessageCircle size={30} aria-hidden="true" /></span>
        <h2>Место для твоих вопросов</h2><p>Начни новый разговор или продолжи один из сохранённых.</p>
        <p className="muted">Личные сведения можно посмотреть и исправить в <Link to="/me">«Обо мне»</Link>.</p></div>}
    </div>
    {removing ? <ContextDialog title="Удалить разговор?" onClose={() => setRemoving(undefined)}>
      <div className="form-stack"><p>Сообщения и ответы этого разговора будут удалены. Личные сведения в «Обо мне» сохранятся.</p>
        <button className="button danger" onClick={async () => {
          try { await api.delete('/conversations/' + removing.id); setRemoving(undefined); setParams({}); await refreshList() }
          catch (e) { setError(errorMessage(e)) }
        }}>Удалить переписку</button></div></ContextDialog> : null}
  </section>
}
function Workspace({ conversationId, archived, onAccepted }: { conversationId: string; archived: boolean; onAccepted: () => void }) {
  const { session, settings } = useSession()
  const chat = useConversation(conversationId, session!.owner.id + '.' + session!.owner.lifecycleEpoch, onAccepted)
  const ready = settings?.chat?.state === 'READY'
  const disabledReason = archived ? 'Разговор в архиве. Верни его, чтобы продолжить.' : ready ? '' :
    settings?.chat?.state === 'MISCONFIGURED' ? 'Нужно настроить модель и ключ подключения. Сохранённые разговоры доступны.' :
    'Ответы AI выключены. История доступна; подключение настраивается в локальной конфигурации.'
  const blocked = !ready || archived || Boolean(chat.active) || chat.sending
  return <>
    <div className="chat-thread">
      {chat.loading && !chat.turns.length ? <p role="status">Загружаем разговор…</p> : null}
      {chat.older ? <button className="text-button" disabled={chat.loading} onClick={() => void chat.loadOlder()}>Предыдущие сообщения</button> : null}
      {!chat.loading && !chat.turns.length ? <div className="conversation-start"><h3>С чего начнём?</h3>
        <div className="conversation-prompts">{['Что ты сейчас учитываешь обо мне?', 'Как распределить тренировки при моём режиме?', 'Каких сведений не хватает для ответа?'].map(text =>
          <button key={text} onClick={() => chat.setText(text)}>{text}</button>)}</div></div> : null}
      <MessageList turns={chat.turns} onCancel={turn => void chat.cancel(turn)} onRetry={turn => chat.send(turn.text, turn.context)}
        canRetry={!blocked && !chat.draft.pending && !chat.draft.pendingAction}
        actionsDisabled={chat.sending || Boolean(chat.draft.pendingAction) || archived} canContinue={ready} onContinue={chat.continueTurn} onUndo={chat.undo} />
    </div>
    {chat.error ? <p className="request-status error" role="alert">{chat.error}</p> : null}
    <MessageComposer text={chat.draft.text} context={chat.draft.context} onText={chat.setText} onContext={chat.setContext}
      blocked={blocked} pending={Boolean(chat.draft.pending || chat.draft.pendingAction)} sending={chat.sending} disabledReason={disabledReason}
      onSend={() => chat.send()} onRecover={chat.recover} />
    <p className="chat-note">Можно записать еду или тренировку, сохранить сведения и изменить цель. Например: «Запиши сегодня завтрак: йогурт 150 г». Перед записью проверь карточку. «Сейчас» включает журналы последних 7 дней; выбранный период — до 31 дня. {ready ? 'Выбранный контекст обрабатывает подключённая модель.' : ''}</p>
  </>
}
