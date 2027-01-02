export interface EffortTiming {
  timeSec: number
  paceSecPerKm: number
  avgHr: number | null
}

export interface FitnessProfile {
  distances: {
    label: string
    distanceKm: number
    best: EffortTiming | null
    median: EffortTiming | null
  }[]
}

export interface FitnessRefreshResponse {
  profile: FitnessProfile
  syncError: string | null
}

export interface GoalInput {
  title: string
  raceDistanceKm: number
  targetTimeSec: number
  raceDate: string
  runningDaysPerWeek: number
}

export interface GoalAssessment {
  feasibility: {
    level: 'ALREADY_MET' | 'WITHIN_BENCHMARK' | 'AMBITIOUS'
    requiredWeeklyImprovementPercent: number
    benchmarkWeeklyImprovementPercent: number
    estimatedCurrentTimeSec: number
    baselineLabel: string
    baselineDistanceKm: number
    baselineTimeSec: number
    estimated: boolean
  }
}

export interface PlanSchedule {
  weeks: {
    number: number
    startDate: string
    focus: string
    sessions: {
      date: string
      type: string
      title: string
      description: string
      distanceKm: number | null
      targetPaceSecPerKm: number | null
    }[]
  }[]
}

export interface CompletionReport {
  startingProfile: FitnessProfile
  currentProfile: FitnessProfile
  assessment: {
    summary: string
    improvements: {
      label: string
      distanceKm: number
      statistic: 'MEDIAN' | 'BEST'
      startTimeSec: number | null
      currentTimeSec: number | null
    }[]
  }
}

export interface SavedPlan {
  id: string
  goal: GoalInput
  targets: {
    targetPaceSecPerKm: number
    distanceGapKm: number
    paceGapSecPerKm: number
    weeksAvailable: number
  }
  startingProfile: FitnessProfile
  schedule: PlanSchedule
  createdAt: string
  completion: CompletionReport | null
}

export interface PlanSyncResponse {
  plan: SavedPlan | null
  resyncError: string | null
  completionError: string | null
  resyncHistory: ResyncHistory[]
}

export interface ResyncHistory {
  weekStart: string
  createdAt: string
  plannedDistanceKm: number | null
  actualDistanceKm: number | null
  reductionPercent: number | null
  changes: {
    date: string
    previousDistanceKm: number | null
    newDistanceKm: number | null
    reason: string
  }[]
}

export interface GarminRunRow {
  id: string
  name: string
  startTime: string
  distanceKm: number
  durationSec: number
  avgPaceSecPerKm: number | null
  avgHr: number | null
  activityType: string
}

export interface StrategySettingsResponse {
  stages: {
    id: string
    name: string
    selected: string
    options: { id: string; name: string; implemented: boolean }[]
  }[]
}

export interface GarminRunsResponse {
  configured: boolean
  source?: string
  runs?: GarminRunRow[]
  error?: string
  syncError?: string
  setupUrl?: string
}

export interface GarminConnectionStatus {
  connected: boolean
}

export interface AiChatRequest {
  question: string
  type: 'general' | 'workout' | 'resync' | 'run'
  reference?: string
  planId?: string
  startDate?: string
  endDate?: string
  consent: boolean
  history: { role: 'user' | 'assistant'; text: string }[]
}

export interface AiChatResponse {
  answer: string
  sources: string[]
}

export interface GarminLap {
  index: number
  distanceKm: number
  durationSec: number
  movingDurationSec: number | null
  avgPaceSecPerKm: number | null
  avgHr: number | null
  maxHr: number | null
  avgCadence: number | null
  elevationGainM: number | null
  elevationLossM: number | null
  calories: number | null
  startTime: string | null
  intensity: string | null
  trigger: string | null
}

export interface GarminKmSplit {
  index: number
  label: string
  distanceKm: number
  durationSec: number
  avgPaceSecPerKm: number | null
  avgHr: number | null
  avgCadence: number | null
}

export interface GarminRunDetail {
  id: string
  name: string
  activityType: string
  eventType: string | null
  locationName: string | null
  startTimeLocal: string | null
  startTimeGmt: string | null
  overview: Record<string, string | number | boolean | null>
  performance: Record<string, string | number | null>
  heartRate: Record<string, string | number | null>
  elevation: Record<string, string | number | null>
  training: Record<string, string | number | null>
  laps: GarminLap[]
  lapsSource: 'fit' | 'metrics' | 'none'
  kmSplits: GarminKmSplit[]
  splitSummaries: Array<Record<string, string | number | null>>
  workout: {
    name: string | null
    phrase: string | null
    sport: string | null
    steps: Array<Record<string, string | number | boolean | null>>
  } | null
  metadata: Record<string, string | number | boolean | null>
  series: {
    descriptors: Array<{ key: string; unit: string | null }>
    sampleCount: number
    heartRate: number[]
    speedMps: number[]
    cadence: number[]
  }
  availableEndpoints: Record<string, 'ok' | 'missing' | 'error'>
}
