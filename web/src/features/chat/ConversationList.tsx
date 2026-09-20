import type { Conversation } from './types'
export function ConversationList({ items, selected, archived, onSelect, onArchiveView, next, onMore }: {
  items: Conversation[]; selected: string | null; archived: boolean; onSelect: (id: string) => void
  onArchiveView: (value: boolean) => void; next: boolean; onMore: () => void
}) {
  return <aside className="conversation-list" aria-label="Разговоры">
    <div className="conversation-list-heading"><h2>Разговоры</h2><label className="archive-toggle"><input type="checkbox" checked={archived} onChange={e => onArchiveView(e.target.checked)} /> Архив</label></div>
    {!items.length ? <p className="muted">Здесь появятся твои разговоры.</p> : <ul>{items.map(item =>
      <li key={item.id}><button aria-pressed={selected === item.id} onClick={() => onSelect(item.id)}>
        <span>{item.title}</span><small>{new Date(item.createdAt).toLocaleDateString('ru-RU')}</small>
      </button></li>)}</ul>}
    {next ? <button className="text-button" onClick={onMore}>Больше разговоров</button> : null}
  </aside>
}
