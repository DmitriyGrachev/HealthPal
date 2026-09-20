import { useEffect, useState } from 'react'
import { api, errorMessage } from '../../lib/api'
import { ContextDialog } from '../../components/ContextDialog'
import { period } from './types'
import type { Fact } from './types'
export function FactCatalog({ onClose, onHistory, onResume, onForget, locked }: {
  onClose: () => void; onHistory: (fact: Fact) => void; onResume: (fact: Fact) => void; onForget: (fact: Fact) => void; locked: boolean
}) {
  const [items, setItems] = useState<{ fact: Fact; empty: boolean }[]>(), [error, setError] = useState('')
  useEffect(() => { let live = true
    void api.get<{ fact: Fact; empty: boolean }[]>('/facts').then(value => { if (live) setItems(value) }).catch(e => { if (live) setError(errorMessage(e)) })
    return () => { live = false }
  }, [])
  return <ContextDialog title="Все записи и история" onClose={onClose}>
    {error ? <p role="alert">{error}</p> : !items ? <p>Загружаем записи…</p> : !items.length ? <p>Записей пока нет.</p> : items.map(({ fact, empty }) => {
      const ended = empty || Boolean(fact.validUntil && Date.parse(fact.validUntil) <= Date.now())
      return <section className="note-choice" key={fact.entryId}><span className="fact-kicker">{fact.label}</span><h3>{fact.value}</h3>
        <p className="muted">{empty ? 'Все периоды отменены · показана последняя версия из истории' : period(fact)}</p>
        <div className="actions"><button className="text-button" onClick={() => onHistory(fact)}>История</button>
          {ended && fact.kind !== 'EVENT' ? <button className="text-button" disabled={locked} onClick={() => onResume(fact)}>Возобновить с даты</button> : null}
          <button className="text-button danger" disabled={locked} onClick={() => onForget(fact)}>Удалить из памяти</button></div>
      </section>
    })}
  </ContextDialog>
}
