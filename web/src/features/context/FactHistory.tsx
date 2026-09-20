import { useEffect, useRef, useState } from 'react'
import { api, errorMessage } from '../../lib/api'
import { ContextDialog } from '../../components/ContextDialog'
import { actionLabels, period } from './types'
import type { Details, Fact, History, Submit } from './types'
export function FactHistory({ fact, submit, onClose }: { fact: Fact; submit: Submit; onClose: () => void }) {
  const commandId = useRef(crypto.randomUUID())
  const [history, setHistory] = useState<History>(), [details, setDetails] = useState<Details>(), [error, setError] = useState(''), [busy, setBusy] = useState(false)
  useEffect(() => { let live = true
    void Promise.all([api.get<History>('/facts/' + fact.entryId + '/history'), api.get<Details>('/facts/' + fact.entryId)])
      .then(([h, d]) => { if (live) { setHistory(h); setDetails(d) } }).catch(e => { if (live) setError(errorMessage(e)) })
    return () => { live = false }
  }, [fact.entryId])
  const more = async () => { try { const page = await api.get<History>('/facts/' + fact.entryId + '/history?cursor=' + history!.nextCursor)
    setHistory(h => ({ ...page, operations: [...h!.operations, ...page.operations], revisions: [...h!.revisions, ...page.revisions] }))
  } catch (e) { setError(errorMessage(e)) } }
  return <ContextDialog title="История сведений" onClose={onClose}>{error ? <p role="alert" className="request-status error">{error}</p> : null}
    {!history ? <p>Загружаем историю…</p> : <div className="timeline">{history.operations.map(op => <section key={op.operationId}>
      <strong>{actionLabels[op.action] || op.action}</strong><p className="muted">{new Date(op.committedAt).toLocaleString('ru-RU')}</p>
      {(op.afterClaims || []).map(id => history.revisions.find(s => s.claimId === id)).filter((s): s is Fact => Boolean(s)).map(s => <p key={s.claimId}>{s.value}<br /><small>{period(s)}</small></p>)}
      {!op.afterClaims?.length ? <p>Действующих периодов не осталось.</p> : null}
      {op.undoEligibleAtCommit && op.afterVersion === details?.version ? <button className="text-button" disabled={busy} onClick={async () => {
        setBusy(true); try { await submit('fact', '/fact-operations/' + op.operationId + '/undo', { commandId: commandId.current, expectedEntryVersion: details.version }); onClose() }
        catch (e) { setError(errorMessage(e)) } finally { setBusy(false) }
      }}>Отменить это изменение</button> : null}
    </section>)}{history.nextCursor ? <button className="text-button" onClick={() => void more()}>Предыдущие изменения</button> : null}</div>}
  </ContextDialog>
}
