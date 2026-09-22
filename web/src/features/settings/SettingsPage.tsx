import { useState } from 'react'
import type { FormEvent } from 'react'
import { useSession } from '../../app/SessionProvider'
import { api, ApiError, errorMessage } from '../../lib/api'
import type { SettingsView } from '../../lib/contracts'
import { RequestStatus } from '../../components/RequestStatus'

export function SettingsPage() {
  const { settings, updateSettings, logout } = useSession()
  const [zone, setZone] = useState(settings!.timeZone)
  const [busy, setBusy] = useState(false)
  const [message, setMessage] = useState('')
  const [failed, setFailed] = useState(false)
  const [exporting, setExporting] = useState(false)
  const [exportError, setExportError] = useState('')
  const [exported, setExported] = useState(false)
  async function downloadExport() {
    if (exporting) return
    setExporting(true); setExportError(''); setExported(false)
    try {
      const data = await api.get<{ manifestVersion: number; modules: unknown[] }>('/export')
      if (data.manifestVersion !== 2 || !Array.isArray(data.modules)) throw new Error('Invalid export')
      const url = URL.createObjectURL(new Blob([JSON.stringify(data, null, 2)], { type: 'application/json;charset=utf-8' }))
      const link = document.createElement('a')
      link.href = url; link.download = `healthpal-export-${new Date().toISOString().slice(0, 10)}.json`
      document.body.appendChild(link); link.click(); link.remove()
      window.setTimeout(() => URL.revokeObjectURL(url), 30_000)
      setExported(true)
    } catch (error) { setExportError(errorMessage(error)) }
    finally { setExporting(false) }
  }
  async function save(event: FormEvent) {
    event.preventDefault(); if (busy) return
    setBusy(true); setMessage(''); setFailed(false)
    const requested = zone.trim()
    try {
      const saved = await api.patch<SettingsView>('/settings', { timeZone: requested, expectedVersion: settings!.version })
      updateSettings(saved); setZone(saved.timeZone); setMessage('Часовой пояс сохранён.')
    } catch (error) {
      setFailed(true); setMessage(errorMessage(error))
      if (error instanceof ApiError && ['CONNECTION_UNKNOWN', 'SETTINGS_VERSION_CONFLICT'].includes(error.code)) {
        try {
          const current = await api.get<SettingsView>('/settings')
          updateSettings(current)
          if (current.timeZone === requested) { setFailed(false); setMessage('Проверили: часовой пояс сохранён.') }
          else setMessage(error.code === 'SETTINGS_VERSION_CONFLICT' ? errorMessage(error) : 'Проверили: это изменение пока не сохранено. Твой ввод остался в форме.')
        } catch { setMessage('Связь не восстановилась. Не удалось подтвердить сохранение; твой ввод остался в форме.') }
      }
    } finally { setBusy(false) }
  }
  return <section className="page narrow"><div className="heading"><h1>Настройки</h1><p className="muted">Небольшие детали, чтобы день начинался вовремя.</p></div>
    <form className="panel form-stack" onSubmit={event => void save(event)}>
      <label>Часовой пояс<input value={zone} onChange={event => { setZone(event.target.value); setMessage('') }} required maxLength={64} disabled={busy} list="time-zones" /></label>
      <datalist id="time-zones">{['Europe/Chisinau', 'Europe/Kyiv', 'Europe/Paris', 'Europe/London', 'Asia/Tokyo', 'America/New_York', 'UTC'].map(value => <option key={value} value={value} />)}</datalist>
      <p className="field-help">Сейчас сохранено: {settings!.timeZone}</p>
      {message ? <RequestStatus message={message} error={failed} /> : null}
      <button className="button primary" disabled={busy || (!failed && zone.trim() === settings!.timeZone)}>{busy ? 'Сохраняем…' : 'Сохранить'}</button>
    </form>
    <section className="settings-section"><h2>Подключения</h2>
      <dl className="detail-list"><div><dt>AI</dt><dd>{settings!.chat?.state === 'READY' ? 'Включён' : settings!.chat?.state === 'MISCONFIGURED' ? 'Нужно настроить' : 'Выключен'}</dd></div>
        {settings!.chat?.model ? <div><dt>Модель</dt><dd>{settings!.chat.model}</dd></div> : null}
        {settings!.chat?.provider ? <div><dt>Провайдер</dt><dd>{settings!.chat.provider}</dd></div> : null}
        <div><dt>Обработка</dt><dd>{settings!.aiProcessingMode === 'CLOUD' ? 'Облачная модель' : settings!.aiProcessingMode === 'LOCAL' ? 'Локальная модель' : 'Ответы AI выключены'}</dd></div>
        <div><dt>Векторная память</dt><dd>Выключена</dd></div>
        <div><dt>Telegram</dt><dd>Выключен</dd></div><div><dt>FatSecret</dt><dd>Выключен</dd></div></dl>
      <p className="field-help">{settings!.chat?.state === 'READY' ? 'Вопрос, подходящая история, личные сведения, собственное питание и тренировки выбранного периода отправляются подключённой модели. Содержимое FatSecret остаётся на экране питания. Переписка сохраняется в твоей базе данных.' : 'Чат включается в локальной конфигурации с выбранной моделью и разрешением обработки личного контекста. История доступна и без AI.'}</p>
      <p className="field-help">Ключ подключения меняется в приватном файле конфигурации с перезапуском приложения.</p>
    </section>
    <section className="settings-section"><h2>Мои данные</h2>
      <p>Личные сведения, переписка, вопросы, решения и пересмотры сохраняются в выбранной базе PostgreSQL.</p>
      {settings!.storage ? <dl className="detail-list"><div><dt>База</dt><dd>{settings!.storage.database}</dd></div><div><dt>Адрес</dt><dd>{settings!.storage.host}:{settings!.storage.port}</dd></div></dl> : null}
      <p className="field-help">Файлами базы управляет PostgreSQL. По умолчанию приватная конфигурация приложения находится в папке HealthPal/config внутри Local AppData; при запуске можно выбрать другой файл.</p>
      <button className="button secondary" type="button" disabled={exporting} onClick={() => void downloadExport()}>{exporting ? 'Готовим выгрузку…' : 'Скачать мои данные'}</button>
      {exportError ? <RequestStatus message={exportError} error /> : exported ? <RequestStatus message="Выгрузка передана браузеру для сохранения." /> : null}
      <p className="field-help">JSON содержит личные данные для просмотра и переноса. Он не заменяет резервную копию для восстановления приложения.</p>
      <details><summary>Как сохранить резервную копию</summary>
        <p>Останови приложение и выполни scripts/backup-local.ps1. Сохрани полученные архив и manifest, а исходные ключи из приватной конфигурации — отдельно.</p>
        <p>Восстанавливай через scripts/restore-local.ps1 в отдельную пустую базу. Для первой проверки запусти scripts/start-local.ps1 с параметром -RecoveryMode: AI и фоновые задания будут выключены.</p>
      </details>
      <p className="field-help">Забывание сведений и удаление разговоров очищают рабочую базу. Ранее скачанные выгрузки и резервные копии остаются у тебя; их нужно удалять отдельно.</p>
    </section>
    <button className="text-button logout" type="button" onClick={() => void logout()}>Выйти из аккаунта</button>
  </section>
}
