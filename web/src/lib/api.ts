import type { ApiErrorBody } from './contracts'
import { notifyPersonalChange } from './personalRefresh'

export class ApiError extends Error {
  constructor(public readonly body: ApiErrorBody) { super(body.message) }
  get status() { return this.body.status }
  get code() { return this.body.code }
}
let csrf: { headerName: string; token: string } | undefined
let csrfLoading: Promise<typeof csrf> | undefined
export function clearCsrf() { csrf = undefined; csrfLoading = undefined }
const readTimeout = Number(import.meta.env.VITE_READ_TIMEOUT_MS) || 10_000
const writeTimeout = Number(import.meta.env.VITE_WRITE_TIMEOUT_MS) || 15_000

async function request<T>(path: string, method = 'GET', body?: unknown, quietAuth = false, extraHeaders?: Record<string, string>): Promise<T> {
  const writing = method !== 'GET'
  const headers: Record<string, string> = { Accept: 'application/json', ...extraHeaders }
  if (writing) {
    if (!csrf) {
      csrfLoading ??= request<{ headerName: string; token: string }>('/auth/csrf')
        .then(value => { csrf = value; return value }).finally(() => { csrfLoading = undefined })
      await csrfLoading
    }
    if (csrf) headers[csrf.headerName] = csrf.token
    if (body !== undefined && !(body instanceof FormData)) headers['Content-Type'] = 'application/json'
  }
  let response: Response
  try {
    response = await fetch('/web-api' + path, {
      method, headers, credentials: 'same-origin', cache: 'no-store',
      body: body === undefined ? undefined : body instanceof FormData ? body : JSON.stringify(body),
      signal: AbortSignal.timeout(writing ? writeTimeout : readTimeout),
    })
  } catch {
    throw new ApiError({ code: 'CONNECTION_UNKNOWN', status: 0,
      message: writing ? 'Не удалось подтвердить сохранение. Проверим состояние на сервере.' : 'Нет связи с локальным приложением.' })
  }
  if (!response.ok) {
    let error: ApiErrorBody
    try { error = await response.json() as ApiErrorBody } catch {
      error = { code: 'UNEXPECTED_RESPONSE', status: response.status, message: 'Приложение вернуло неожиданный ответ.' }
    }
    if (error.code === 'CSRF_INVALID') clearCsrf()
    if (response.status === 401 && !quietAuth) window.dispatchEvent(new Event('healthpal:unauthorized'))
    throw new ApiError({ ...error, status: response.status })
  }
  if (response.status === 204) { if (writing) notifyPersonalChange(path); return undefined as T }
  try { const result = await response.json() as T; if (writing) notifyPersonalChange(path); return result } catch {
    // A response body can be interrupted after the server has already committed a write.
    throw new ApiError({ code: writing ? 'CONNECTION_UNKNOWN' : 'UNEXPECTED_RESPONSE', status: 0,
      message: writing ? 'Не удалось подтвердить сохранение. Проверим состояние на сервере.' : 'Не удалось прочитать ответ приложения.' })
  }
}
export const api = {
  delete: <T>(path: string, commandId?: string, version?: number) => request<T>(path, 'DELETE', undefined, false, commandId ? { 'X-Command-Id': commandId, 'If-Match': '"' + version + '"' } : undefined),
  get: <T>(path: string, quietAuth = false) => request<T>(path, 'GET', undefined, quietAuth),
  post: <T>(path: string, body?: unknown) => request<T>(path, 'POST', body),
  patch: <T>(path: string, body: unknown) => request<T>(path, 'PATCH', body),
}
const messages: Record<string, string> = {
  INVALID_TEMPLATE: 'Проверь имя и состав шаблона. Нужна заполненная еда или тренировка.',
  SHORTCUT_LIMIT: 'Можно сохранить до 100 шаблонов и до 100 избранных продуктов. Удали ненужные.',
  FATSECRET_DISABLED: 'Подключение FatSecret выключено в настройках локального запуска.',
  FATSECRET_NOT_CONNECTED: 'Сначала подключи аккаунт FatSecret.',
  FATSECRET_UNAVAILABLE: 'FatSecret сейчас не отвечает. Попробуй прочитать день позже.',
  FATSECRET_RESPONSE_INVALID: 'Ответ FatSecret не удалось проверить. Итог не рассчитан; попробуй ещё раз.',
  FATSECRET_AUTH_REQUIRED: 'FatSecret отклонил доступ. Отключи источник и пройди авторизацию заново.',
  FATSECRET_AUTH_EXPIRED: 'Срок запроса на подключение истёк. Начни авторизацию заново в этой вкладке.',
  FATSECRET_CONNECTION_CHANGED: 'Подключение FatSecret изменилось. Прочитай день заново.',
  FATSECRET_SELECTION_CHANGED: 'Состав дня изменился. Прочитай его заново и проверь исключения.',
  INVALID_SELECTION: 'Проверь выбранные источники и исключённые записи.',
  INVALID_NUTRITION: 'Проверь название, количество и единицы продуктов. Неизвестные числа оставь пустыми.',
  FUTURE_MEAL: 'Выбери сегодня или прошедший день для съеденной еды.',
  INVALID_IMPORT: 'Проверь строки CSV и исправь ошибки перед импортом.',
  IMPORT_MODE_REQUIRED: 'Выбери: добавить отдельный пакет или заменить прежний.',
  IMPORT_PREVIEW_CHANGED: 'Данные импорта изменились. Выполни предварительный просмотр ещё раз.',
  INVALID_WORKOUT: 'Проверь тренировку: нужен хотя бы один подход или кардио с длительностью.',
  FUTURE_WORKOUT: 'В журнале учитываются выполненные тренировки. Выбери сегодня или прошедший день.',
  READ_ONLY_SOURCE: 'Импортированная запись изменяется через исходный файл или приложение.',
  INVALID_DUPLICATE: 'Выбери другую учитываемую запись того же дня.',
  INVALID_IMPORT_FILE: 'Выбери непустой файл Jefit CSV размером до 1 МБ.',
  PERIOD_TOO_LARGE: 'Слишком много записей. Выбери меньший период.',
  INVALID_REVIEW_TIME: 'Это местное время недоступно или смещение ему не соответствует. Выбери другое время.',
  AMBIGUOUS_REVIEW_TIME: 'Этот час встречается дважды. Укажи нужное смещение UTC.',
  REVIEW_TIME_PASSED: 'Выбранное время уже прошло. Назначь новую дату или время.',
  REVIEW_ALREADY_SCHEDULED: 'Для этого вопроса уже есть пересмотр. Открой его, чтобы перенести.',
  REVIEW_STATE_CONFLICT: 'Пересмотр уже завершён или отменён. Обнови карточку.',
  DECISION_CHANGED: 'Решение уже пересмотрено. Обнови страницу и сравни с черновиком.',
  QUESTION_STATE_CONFLICT: 'Состояние вопроса изменилось. Завершённый вопрос нужно открыть снова; архивный доступен для чтения.',
  COMMAND_ID_REUSED: 'Команда уже сохранена с другими данными. Обнови страницу.',
  CONTINUATION_CONFLICT: 'Эта команда уже продолжена или отменена. Обнови разговор.',
  CONTINUATION_LIMIT: 'Достигнут предел уточнений. Отмени команду и сформулируй её заново.',
  CLARIFICATION_REQUIRED: 'Сначала дополни сведения для этого изменения.',
  MODEL_TOOL_INVALID: 'Модель предложила некорректное изменение. Оно не применено.',
  MODEL_TOOL_LIMIT: 'Слишком много действий за один запрос. Раздели его на несколько команд.',
  TOOL_NOT_ALLOWED: 'Для изменения нужна прямая просьба: например, «Запомни: с сегодня…».',
  CHAT_DISABLED: 'Ответы AI выключены. История разговоров доступна.',
  CHAT_CONFIG_INVALID: 'Для чата нужно настроить модель и ключ подключения.',
  EXTERNAL_PROCESSING_DISABLED: 'Передача личного контекста модели пока не включена.',
  MODEL_UNAVAILABLE: 'Модель сейчас недоступна. Вопрос сохранён; можно повторить позже.',
  MODEL_TIMEOUT: 'Модель не успела ответить. Можно повторить вопрос.',
  MODEL_BUSY: 'Предыдущий вызов модели ещё завершается. Попробуй немного позже.',
  MODEL_OUTPUT_INVALID: 'Ответ модели не прошёл проверку формата или источников. Можно повторить вопрос.',
  CONTEXT_CHANGED: 'Сведения изменились во время подготовки. Можно повторить вопрос.',
  CONTEXT_TOO_LARGE: 'Обязательные сведения не помещаются в запрос. Сократи вопрос или уточни период.',
  AI_BUDGET_EXCEEDED: 'Достигнут часовой лимит запросов к модели. Попробуй позже.',
  EXECUTION_LOST: 'Подготовка прервалась после перезапуска. Можно повторить вопрос.',
  SOURCE_FORGOTTEN: 'Основание этого ответа удалено из памяти.',
  TURN_IN_PROGRESS: 'В этом разговоре уже готовится ответ.',
  CONVERSATION_ARCHIVED: 'Сначала верни разговор из архива.',
  REQUEST_ID_REUSED: 'Эта отправка уже зарегистрирована с другим текстом. Обнови разговор.',
  INVALID_CONTEXT: 'Выбери прошедший период длиной не более 366 дней.',
  INVALID_REQUEST: 'Проверь вопрос: максимум 4000 символов.',
  NOT_FOUND: 'Запись или источник больше не доступны.',
  VERSION_CONFLICT: 'Запись уже изменилась. Сверь актуальную версию; твой черновик сохранён.',
  PRIMARY_GOAL_CHANGED: 'Основная цель изменилась. Сверь её перед сохранением.',
  PERIOD_OVERLAP: 'Период пересекается с другим значением. Проверь границы.',
  TIME_ZONE_CHANGED: 'Часовой пояс изменился. Обнови страницу и проверь даты перед сохранением.',
  UNDO_CONFLICT: 'После этой операции запись уже менялась. Автоматическая отмена недоступна.',
  FACT_ALREADY_EXISTS: 'Это поле уже заполнено. Открой существующую запись и измени её период.',
  NOTHING_TO_CHANGE: 'Эта команда не меняет запись.',
  INVALID_PERIOD: 'Проверь начало и окончание выбранного периода.',
  BAD_CREDENTIALS: 'Имя или пароль не подошли. Используй аккаунт владельца.',
  CSRF_INVALID: 'Срок защиты формы истёк. Нажми кнопку ещё раз, чтобы повторить запрос.',
  RATE_LIMIT_EXCEEDED: 'Слишком много попыток. Подожди минуту и попробуй снова.',
  SETTINGS_VERSION_CONFLICT: 'Настройки уже изменились в другой вкладке. Мы загрузили их; твой ввод сохранён.',
  LOCAL_STORAGE_UNAVAILABLE: 'Не удалось подключиться к базе. Твои данные не считаются пустыми — попробуй ещё раз.',
  USER_ALREADY_EXISTS: 'Такое имя или почта уже используются.',
  BAD_REQUEST: 'Проверь введённые значения. Для часового пояса используй название вроде Europe/Chisinau.',
  VALIDATION_ERROR: 'Проверь поля формы и требования к паролю.',
  UNAUTHORIZED: 'Сессия закончилась. Войди снова.',
  SETUP_ALREADY_COMPLETED: 'Владелец уже настроен. Обновляем состояние.',
  SETUP_MODE_NOT_ALLOWED: 'Состояние установки изменилось. Обновляем экран.',
}
export function errorMessage(error: unknown) {
  if (error instanceof ApiError && error.body.fieldErrors) {
    const fields: Record<string, string> = { username: 'имя пользователя', email: 'электронную почту', password: 'пароль', timeZone: 'часовой пояс' }
    const labels = Object.keys(error.body.fieldErrors).map(name => fields[name.split('.').at(-1)!]).filter(Boolean)
    if (labels.length) return 'Проверь ' + [...new Set(labels)].join(', ') + '. Требования указаны под полями.'
  }
  return error instanceof ApiError ? messages[error.code] ?? error.message : 'Не удалось выполнить действие. Попробуй ещё раз.'
}
