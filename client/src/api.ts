import type {
  AiChatRequest,
  AiChatResponse,
  FitnessProfile,
  FitnessRefreshResponse,
  GarminConnectionStatus,
  GarminRunDetail,
  GarminRunsResponse,
  GoalInput,
  GoalAssessment,
  PlanSyncResponse,
  SavedPlan,
  StrategySettingsResponse,
} from './types'

let onAuthExpired = () => {}

export function setAuthExpiredHandler(handler: () => void) {
  onAuthExpired = handler
}

async function authenticatedFetch(path: string, init?: RequestInit): Promise<Response> {
  const headers = new Headers(init?.headers)
  if (!headers.has('Content-Type')) headers.set('Content-Type', 'application/json')

  const res = await fetch(path, { ...init, headers, credentials: 'include' })
  if (res.status === 401) {
    const body = (await res.clone().json().catch(() => null)) as { code?: string } | null
    if (body?.code === 'SESSION_REQUIRED') onAuthExpired()
  }
  return res
}

async function errorMessage(res: Response): Promise<string> {
  let message = `Request failed: ${res.status}`
  try {
    const body = (await res.json()) as { error?: string }
    if (body.error) message = body.error
  } catch {
    // keep default message
  }
  return message
}

async function request<T>(path: string, init?: RequestInit): Promise<T> {
  const res = await authenticatedFetch(path, init)
  if (!res.ok) throw new Error(await errorMessage(res))
  return res.json() as Promise<T>
}

export const api = {
  createGoogleSession: (credential: string) =>
    request<{ authenticated: true }>('/api/auth/session', {
      method: 'POST',
      body: JSON.stringify({ credential }),
    }),
  getCurrentAuthSession: async () => {
    const res = await authenticatedFetch('/api/auth/session')
    if (res.status === 401) return null
    if (!res.ok) throw new Error(await errorMessage(res))
    return res.json() as Promise<{ authenticated: true }>
  },
  deleteGoogleSession: () =>
    request<{ signedOut: true }>('/api/auth/session', { method: 'DELETE' }),
  getStrategySettings: () => request<StrategySettingsResponse>('/api/engine/settings'),
  saveStrategySettings: (selections: Record<string, string>) =>
    request<StrategySettingsResponse>('/api/engine/settings', {
      method: 'PUT',
      body: JSON.stringify({ selections }),
    }),
  getFitnessProfile: () =>
    request<{ profile: FitnessProfile | null; lastSuccessfulRefreshDate: string | null; refreshDue: boolean }>(
      '/api/engine/fitness-profile',
    ),
  refreshFitnessProfile: () =>
    request<FitnessRefreshResponse>('/api/engine/fitness-profile', { method: 'POST' }),
  assessGoal: (input: GoalInput) =>
    request<GoalAssessment>('/api/engine/goals/assessment', { method: 'POST', body: JSON.stringify(input) }),
  createGoal: (input: GoalInput) =>
    request<SavedPlan>('/api/engine/goals', { method: 'POST', body: JSON.stringify(input) }),
  syncPlan: () => request<PlanSyncResponse>('/api/engine/plan/sync', { method: 'POST' }),
  endPlan: () => request<{ ended: true }>('/api/engine/plan/end', { method: 'POST' }),
  getGarminRuns: async () => {
    const res = await authenticatedFetch('/api/garmin/runs')
    const body = (await res.json()) as GarminRunsResponse
    if (!res.ok && res.status !== 503) {
      throw new Error(body.error || `Request failed: ${res.status}`)
    }
    return body
  },
  getGarminStatus: () => request<GarminConnectionStatus>('/api/garmin/status'),
  getAiConnection: () => request<{ connected: boolean }>('/api/engine/ai/connection'),
  connectAi: (apiKey: string) =>
    request<{ connected: boolean }>('/api/engine/ai/connection', {
      method: 'PUT',
      body: JSON.stringify({ apiKey }),
    }),
  disconnectAi: () =>
    request<{ disconnected: boolean }>('/api/engine/ai/connection', { method: 'DELETE' }),
  askAi: (input: AiChatRequest) =>
    request<AiChatResponse>('/api/engine/ai/chat', {
      method: 'POST',
      body: JSON.stringify(input),
    }),
  connectGarmin: (apiKey: string) =>
    request<{ connected: true; connectedAt: string }>('/api/garmin/connection', {
      method: 'PUT',
      body: JSON.stringify({ apiKey }),
    }),
  disconnectGarmin: () =>
    request<{ disconnected: boolean }>('/api/garmin/connection', {
      method: 'DELETE',
    }),
  getGarminRunDetail: (id: string) =>
    request<{
      configured: true
      source: string
      cache: 'hit' | 'miss'
      store: 'redis' | 'none'
      run: GarminRunDetail
    }>(`/api/garmin/runs/${encodeURIComponent(id)}`),
  clearGarminCache: () =>
    request<{ cleared: true; removed: number; store: 'redis' | 'memory' }>(
      '/api/garmin/cache/clear',
      { method: 'POST' },
    ),
}
