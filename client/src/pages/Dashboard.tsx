import { useCallback, useEffect, useState } from 'react'
import type { FormEvent } from 'react'
import { api } from '../api'
import { FitnessWidget } from '../components/FitnessWidget'
import { MainNavigation } from '../components/MainNavigation'
import { PlanView } from '../components/PlanView'
import type { GarminRunRow, GoalAssessment, GoalInput, ResyncHistory, SavedPlan } from '../types'
import { daysUntil, formatDate, formatDuration, formatPace, todayStamp } from '../utils/format'
import './Dashboard.css'

const emptySetup = {
  title: '',
  raceDistanceKm: '21.1',
  raceGoalHours: '1',
  raceGoalMinutes: '45',
  targetDate: '',
  runningDaysPerWeek: '3',
}

export function Dashboard() {
  const [plan, setPlan] = useState<SavedPlan | null>(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [notices, setNotices] = useState<string[]>([])
  const [history, setHistory] = useState<ResyncHistory[]>([])
  const [runs, setRuns] = useState<GarminRunRow[] | null>(null)
  const [runNotice, setRunNotice] = useState<string | null>(null)
  const [runsVersion, setRunsVersion] = useState(0)
  const [saving, setSaving] = useState(false)
  const [ending, setEnding] = useState(false)
  const [setup, setSetup] = useState(emptySetup)
  const [preview, setPreview] = useState<{ input: GoalInput; assessment: GoalAssessment } | null>(null)

  const goalInput: GoalInput = {
    title: setup.title.trim(),
    raceDistanceKm: Number(setup.raceDistanceKm),
    targetTimeSec: (Number(setup.raceGoalHours) * 60 + Number(setup.raceGoalMinutes)) * 60,
    raceDate: setup.targetDate,
    runningDaysPerWeek: Number(setup.runningDaysPerWeek),
  }
  const reviewed = preview && JSON.stringify(preview.input) === JSON.stringify(goalInput) ? preview : null

  // Loading the dashboard triggers the weekly resync and the race-eve assessment.
  useEffect(() => {
    let active = true
    api
      .syncPlan()
      .then((result) => {
        if (!active) return
        setPlan(result.plan)
        setHistory(result.resyncHistory)
        setNotices([result.resyncError, result.completionError].filter((n): n is string => !!n))
      })
      .catch((err: unknown) => {
        if (active) setError(err instanceof Error ? err.message : 'Could not load your plan.')
      })
      .finally(() => {
        if (active) setLoading(false)
      })
    return () => {
      active = false
    }
  }, [])

  const planId = plan?.id
  const refreshRuns = useCallback(() => setRunsVersion((version) => version + 1), [])
  useEffect(() => {
    if (!planId) return
    let active = true
    api.getGarminRuns()
      .then((result) => {
        if (!active) return
        if (!result.runs) {
          setRunNotice(result.error || 'Could not load Garmin runs.')
          return
        }
        setRuns(result.runs)
        setRunNotice(result.error || result.syncError
          || (!result.configured ? 'Garmin is disconnected; showing stored runs only.' : null))
      })
      .catch((err: unknown) => {
        if (active) setRunNotice(err instanceof Error ? err.message : 'Could not load Garmin runs.')
      })
    return () => { active = false }
  }, [planId, runsVersion])

  async function handleAssessGoal(e: FormEvent) {
    e.preventDefault()
    try {
      setSaving(true)
      setError(null)
      setPreview(null)
      const assessment = await api.assessGoal(goalInput)
      setPreview({ input: goalInput, assessment })
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to assess goal')
    } finally {
      setSaving(false)
    }
  }

  async function handleCreatePlan() {
    if (!reviewed) return
    try {
      setSaving(true)
      setError(null)
      const created = await api.createGoal(reviewed.input)
      setPlan(created)
      setNotices([])
      setHistory([])
      setRuns(null)
      setRunNotice(null)
      setSetup(emptySetup)
      setPreview(null)
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to create plan')
    } finally {
      setSaving(false)
    }
  }

  async function handleEndPlan() {
    if (!window.confirm('End this plan? You will need to set up a new plan from scratch.')) return
    try {
      setEnding(true)
      setError(null)
      await api.endPlan()
      setPlan(null)
      setHistory([])
      setRuns(null)
      setRunNotice(null)
      setNotices([])
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to end plan')
    } finally {
      setEnding(false)
    }
  }

  const planActive = plan != null && plan.goal.raceDate >= todayStamp()

  return (
    <div className="dash">
      <header className="dash__top">
        <div>
          <p className="dash__brand">Adaptive Running Coach</p>
          <p className="dash__greeting">Dashboard</p>
        </div>
        <MainNavigation active="dashboard" />
      </header>

      {error && (
        <p className="dash__error" role="alert">
          {error}
        </p>
      )}
      {notices.map((notice) => (
        <p className="dash__error" role="status" key={notice}>
          {notice}
        </p>
      ))}

      <FitnessWidget onRefresh={refreshRuns} />

      {loading && <p className="dash__loading">Loading your saved plan…</p>}

      {!loading && plan && (
        <>
          <section className="dash__goal" aria-labelledby="goal-heading">
            <div className="dash__goal-main">
              <p className="dash__eyebrow">{planActive ? 'Active plan' : 'Past plan'}</p>
              <h1 id="goal-heading">{plan.goal.title}</h1>
              <p className="dash__goal-meta">
                {plan.goal.raceDistanceKm} km · goal {formatDuration(plan.goal.targetTimeSec)} ·{' '}
                {planActive && `${daysUntil(plan.goal.raceDate)} days out · `}
                race day {formatDate(plan.goal.raceDate)}
              </p>
              <p className="dash__goal-meta">
                {plan.goal.runningDaysPerWeek} running days · goal pace{' '}
                {formatPace(plan.targets.targetPaceSecPerKm)}
              </p>
            </div>
            <button
              className="btn btn--danger"
              type="button"
              onClick={() => void handleEndPlan()}
              disabled={ending}
            >
              {ending ? 'Ending…' : 'End plan'}
            </button>
          </section>
          <PlanView plan={plan} runs={runs} runNotice={runNotice} history={history} />
        </>
      )}

      {!loading && !planActive && (
        <section className="dash__setup" aria-labelledby="setup-heading">
          <p className="dash__eyebrow">No active plan</p>
          <h1 id="setup-heading">Set up your training plan</h1>
          <form className="setup-form" onSubmit={handleAssessGoal}>
            <label>
              Race / goal title
              <input
                type="text"
                value={setup.title}
                onChange={(e) => setSetup((s) => ({ ...s, title: e.target.value }))}
                placeholder="City Half Marathon"
                required
              />
            </label>
            <div className="setup-form__row">
              <label>
                Race distance (km)
                <input
                  type="number"
                  step="any"
                  min="0"
                  value={setup.raceDistanceKm}
                  onChange={(e) => setSetup((s) => ({ ...s, raceDistanceKm: e.target.value }))}
                  required
                />
              </label>
              <fieldset className="setup-form__goal-time">
                <legend>Race goal time</legend>
                <div>
                  <label>
                    Hours
                    <input
                      type="number"
                      min="0"
                      max="99"
                      step="1"
                      value={setup.raceGoalHours}
                      onChange={(e) => setSetup((s) => ({ ...s, raceGoalHours: e.target.value }))}
                      required
                    />
                  </label>
                  <label>
                    Minutes
                    <input
                      type="number"
                      min="0"
                      max="59"
                      step="1"
                      value={setup.raceGoalMinutes}
                      onChange={(e) => setSetup((s) => ({ ...s, raceGoalMinutes: e.target.value }))}
                      required
                    />
                  </label>
                </div>
              </fieldset>
            </div>
            <label>
              Target race date
              <input
                type="date"
                value={setup.targetDate}
                onChange={(e) => setSetup((s) => ({ ...s, targetDate: e.target.value }))}
                required
              />
            </label>
            <label>
              Running days per week
              <input
                type="number"
                step="1"
                min="1"
                max="7"
                value={setup.runningDaysPerWeek}
                onChange={(e) => setSetup((s) => ({ ...s, runningDaysPerWeek: e.target.value }))}
                required
              />
            </label>
            <button className="btn btn--primary" type="submit" disabled={saving}>
              {saving ? 'Please wait…' : 'Check feasibility'}
            </button>
            {reviewed && (
              <div className="setup-requirements" aria-live="polite">
                <p className="setup-requirements__title">
                  {reviewed.assessment.feasibility.level === 'ALREADY_MET'
                    ? 'At or slower than your baseline'
                    : reviewed.assessment.feasibility.level === 'WITHIN_BENCHMARK'
                      ? 'Within the benchmark'
                      : 'Ambitious goal'}
                </p>
                <ul>
                  <li>
                    Required improvement: {reviewed.assessment.feasibility.requiredWeeklyImprovementPercent.toFixed(3)}% per week
                    {' '}· benchmark: {reviewed.assessment.feasibility.benchmarkWeeklyImprovementPercent}% per week
                  </li>
                  <li>
                    {reviewed.assessment.feasibility.estimated ? 'Estimated current time' : 'Current best'}:{' '}
                    {formatDuration(reviewed.assessment.feasibility.estimatedCurrentTimeSec)}
                    {' '}(based on {reviewed.assessment.feasibility.baselineLabel} best of{' '}
                    {formatDuration(reviewed.assessment.feasibility.baselineTimeSec)})
                  </li>
                  <li>
                    This is a rough comparison, not a prediction or guarantee. Estimates across distances
                    can be inaccurate, especially for longer races.
                  </li>
                </ul>
                <button className="btn btn--primary" type="button" onClick={() => void handleCreatePlan()} disabled={saving}>
                  Start plan
                </button>
              </div>
            )}
          </form>
        </section>
      )}
    </div>
  )
}
