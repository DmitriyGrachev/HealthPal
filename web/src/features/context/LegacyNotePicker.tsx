import { useEffect, useState } from 'react'
import { api, errorMessage } from '../../lib/api'
import { ContextDialog } from '../../components/ContextDialog'
import type { Note } from './types'
export function LegacyNotePicker({ onSelect, onClose }: { onSelect: (note: Note) => void; onClose: () => void }) {
  const [notes, setNotes] = useState<Note[]>(), [error, setError] = useState(''), [more, setMore] = useState(false)
  useEffect(() => { let live = true; void api.get<Note[]>('/legacy-notes').then(items => { if (live) { setNotes(items); setMore(items.length === 30) } })
    .catch(e => { if (live) setError(errorMessage(e)) }); return () => { live = false } }, [])
  return <ContextDialog title="Добавить из заметки" onClose={onClose}><p className="muted">Выбери одну заметку и укажи период. Исходная заметка останется отдельно.</p>
    {error ? <p role="alert">{error}</p> : null}{!notes ? <p>Загружаем…</p> : notes.length ? notes.map(n => <article className="note-choice" key={n.id}><small>{n.relatedDate}</small><p>{n.content}</p><button className="text-button" onClick={() => onSelect(n)}>Использовать эту заметку</button></article>) : <p>Старых заметок пока нет.</p>}
    {more ? <button className="text-button" onClick={async () => { try { const items = await api.get<Note[]>('/legacy-notes?cursor=' + notes!.at(-1)!.id); setNotes(n => [...n!, ...items]); setMore(items.length === 30) } catch (e) { setError(errorMessage(e)) } }}>Ещё заметки</button> : null}
  </ContextDialog>
}
