export type SetupMode = 'CREATE' | 'USE_EXISTING'
export interface SetupStatus {
  state: 'SETUP_REQUIRED' | 'EXISTING_ACCOUNT_REQUIRED' | 'OWNER_SELECTION_REQUIRED' | 'READY' | 'RECOVERY_REQUIRED'
  allowedModes: SetupMode[]
  reasonCode: string | null
}
export interface SessionView { authenticated: true; owner: { id: number; username: string; lifecycleEpoch: string }; idleTimeoutSeconds: number }
export interface SettingsView {
  timeZone: string; version: number; aiProcessingMode: 'DISABLED' | 'CLOUD' | 'LOCAL'
  chat?: { state: 'DISABLED' | 'MISCONFIGURED' | 'READY'; processingMode: string; provider: string; model: string }
  storage?: { engine: string; host: string; port: number; database: string }
  capabilities: Record<'chat' | 'personalContext' | 'questions' | 'reviews', 'NOT_IMPLEMENTED' | 'AVAILABLE'>
  integrations: Record<'ai' | 'embeddings' | 'telegram' | 'fatsecret', 'DISABLED' | 'AVAILABLE'>
}
export interface ApiErrorBody { code: string; message: string; status: number; fieldErrors?: Record<string, string[]> }
