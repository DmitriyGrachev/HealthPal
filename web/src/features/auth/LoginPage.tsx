import { useState } from 'react'
import type { FormEvent } from 'react'
import { api, ApiError, clearCsrf, errorMessage } from '../../lib/api'
import type { SessionView } from '../../lib/contracts'
import { useSession } from '../../app/SessionProvider'
import { RequestStatus } from '../../components/RequestStatus'

export function LoginPage() {
  const { refresh } = useSession()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); if (busy) return
    setBusy(true); setError('')
    const data = new FormData(event.currentTarget)
    try {
      await api.post<SessionView>('/auth/login', { username: data.get('username'), password: data.get('password') })
      clearCsrf(); await refresh()
    } catch (failure) {
      if (failure instanceof ApiError && failure.code === 'CONNECTION_UNKNOWN') { clearCsrf(); await refresh() }
      else setError(errorMessage(failure))
    } finally { setBusy(false) }
  }
  return <section className="auth-panel"><div className="heading"><h1>С возвращением</h1><p className="muted">Войди в своё локальное пространство.</p></div>
    <form onSubmit={event => void submit(event)} className="form-stack">
      <label>Имя пользователя<input name="username" autoComplete="username" maxLength={64} required disabled={busy} /></label>
      <label>Пароль<input name="password" type="password" autoComplete="current-password" maxLength={128} required disabled={busy} /></label>
      {error ? <RequestStatus error message={error} /> : null}
      <button className="button primary" disabled={busy}>{busy ? 'Входим…' : 'Войти'}</button>
    </form></section>
}
