import { useState } from 'react'
import type { FormEvent } from 'react'
import { api, ApiError, clearCsrf, errorMessage } from '../../lib/api'
import type { SessionView, SetupStatus } from '../../lib/contracts'
import { useSession } from '../../app/SessionProvider'
import { RequestStatus } from '../../components/RequestStatus'

export function SetupPage({ status }: { status: SetupStatus }) {
  const { refresh } = useSession()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const creating = status.allowedModes.includes('CREATE')
  const existing = status.allowedModes.includes('USE_EXISTING')
  const [zone, setZone] = useState(() => Intl.DateTimeFormat().resolvedOptions().timeZone || 'UTC')
  if (!creating && !existing) return <section className="auth-panel">
    <h1>{status.state === 'RECOVERY_REQUIRED' ? 'Нужно восстановить установку' : 'Выбери владельца'}</h1>
    <p className="muted">{status.state === 'RECOVERY_REQUIRED'
      ? 'Привязка владельца недоступна. Восстанови установку из резервной копии — повторная регистрация здесь закрыта.'
      : 'В базе есть существующие аккаунты. Укажи аккаунт владельца в локальной конфигурации и перезапусти приложение.'}</p>
    <button className="button" onClick={() => void refresh()}>Проверить состояние</button>
  </section>
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (busy) return
    setBusy(true); setError('')
    const form = new FormData(event.currentTarget)
    const body = { mode: creating ? 'CREATE' : 'USE_EXISTING', username: form.get('username'), password: form.get('password'),
      ...(creating ? { email: form.get('email'), timeZone: zone } : {}) }
    try {
      await api.post<SessionView>('/auth/setup', body)
      clearCsrf(); await refresh()
    } catch (failure) {
      if (failure instanceof ApiError && ['CONNECTION_UNKNOWN', 'SETUP_ALREADY_COMPLETED', 'SETUP_MODE_NOT_ALLOWED'].includes(failure.code)) {
        clearCsrf(); await refresh()
      } else setError(errorMessage(failure))
    } finally { setBusy(false) }
  }
  return <section className="auth-panel">
    <div className="heading"><h1>{creating ? 'Твоё личное пространство' : 'Подключи свой аккаунт'}</h1>
      <p className="muted">{creating ? 'Создай аккаунт владельца. Он сохранится на этом компьютере.' : 'Войди в существующий аккаунт, чтобы привязать его к этой установке.'}</p></div>
    <form onSubmit={event => void submit(event)} className="form-stack">
      <label>Имя пользователя<input name="username" autoComplete="username" maxLength={64} required disabled={busy} /></label>
      {creating ? <label>Электронная почта<input name="email" type="email" autoComplete="email" maxLength={255} required disabled={busy} /></label> : null}
      <label>Пароль<input name="password" type="password" autoComplete={creating ? 'new-password' : 'current-password'}
        minLength={creating ? 8 : undefined} maxLength={128} required disabled={busy} aria-describedby={creating ? 'password-help' : undefined} /></label>
      {creating ? <><p id="password-help" className="field-help">От 8 символов, до 72 байт: строчная и заглавная буквы, цифра и специальный символ. Без пробелов.</p>
        <label>Часовой пояс<input value={zone} onChange={event => setZone(event.target.value)} maxLength={64} required disabled={busy} aria-describedby="zone-help" /></label>
        <p id="zone-help" className="field-help">Предложен по настройкам браузера. Проверь перед сохранением.</p></> : null}
      {error ? <RequestStatus error message={error} /> : null}
      <button className="button primary" disabled={busy}>{busy ? 'Настраиваем…' : creating ? 'Создать пространство' : 'Использовать этот аккаунт'}</button>
    </form>
  </section>
}
