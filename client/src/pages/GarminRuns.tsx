import { useEffect, useState } from 'react'
import type { FormEvent } from 'react'
import { useNavigate } from 'react-router-dom'
import { api } from '../api'
import { MainNavigation } from '../components/MainNavigation'
import type { GarminRunRow } from '../types'
import { formatDate, formatDuration, formatPace } from '../utils/format'
import './Dashboard.css'
import './GarminRuns.css'

export function GarminRuns() {
  const navigate = useNavigate()
  const [runs, setRuns] = useState<GarminRunRow[]>([])
  const [configured, setConfigured] = useState(false)
  const [setupUrl, setSetupUrl] = useState<string | null>(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [apiKey, setApiKey] = useState('')
  const [savingKey, setSavingKey] = useState(false)
  const [startDate, setStartDate] = useState('')
  const [endDate, setEndDate] = useState('')
  const [activityType, setActivityType] = useState('')
  const [sortBy, setSortBy] = useState('newest')

  const activityTypes = [...new Set(runs.map((run) => run.activityType))].sort()
  const invalidDateRange = Boolean(startDate && endDate && startDate > endDate)
  const visibleRuns = runs.filter((run) => {
    const day = new Date(run.startTime).toISOString().slice(0, 10)
    return !invalidDateRange &&
      (!startDate || day >= startDate) &&
      (!endDate || day <= endDate) &&
      (!activityType || run.activityType === activityType)
  }).sort((a, b) => {
    switch (sortBy) {
      case 'oldest': return Date.parse(a.startTime) - Date.parse(b.startTime)
      case 'longest': return b.distanceKm - a.distanceKm
      case 'shortest': return a.distanceKm - b.distanceKm
      case 'fastest':
      case 'slowest': {
        if (a.avgPaceSecPerKm == null) return b.avgPaceSecPerKm == null ? 0 : 1
        if (b.avgPaceSecPerKm == null) return -1
        return sortBy === 'fastest'
          ? a.avgPaceSecPerKm - b.avgPaceSecPerKm
          : b.avgPaceSecPerKm - a.avgPaceSecPerKm
      }
      default: return Date.parse(b.startTime) - Date.parse(a.startTime)
    }
  })

  async function loadRuns() {
    try {
      const data = await api.getGarminRuns()
      setConfigured(data.configured)
      setSetupUrl(data.setupUrl ?? null)
      setRuns(data.runs ?? [])
      setError(data.syncError ?? null)
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Failed to load Garmin runs')
    } finally {
      setLoading(false)
    }
  }

  async function handleConnectGarmin(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    try {
      setSavingKey(true)
      setError(null)
      await api.connectGarmin(apiKey.trim())
      setApiKey('')
      setLoading(true)
      await loadRuns()
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not connect Garmin')
    } finally {
      setSavingKey(false)
    }
  }

  async function handleDisconnectGarmin() {
    if (
      !window.confirm(
        'Remove your saved Garmin key from this app? Revoke the key in Garmin Connect separately if you no longer need it.',
      )
    ) {
      return
    }
    try {
      setError(null)
      await api.disconnectGarmin()
      setLoading(true)
      await loadRuns()
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not disconnect Garmin')
    }
  }

  useEffect(() => {
    void loadRuns()
  }, [])

  return (
    <div className="dash">
      <header className="dash__top">
        <div>
          <p className="dash__brand">Adaptive Running Coach</p>
          <p className="dash__greeting">Garmin runs</p>
        </div>
        <MainNavigation active="runs" />
      </header>

      <section className="runs" aria-labelledby="runs-heading">
        <p className="dash__eyebrow">Your Garmin Connect Personal API</p>
        <h1 id="runs-heading">Your imported runs</h1>
        {loading && <p className="dash__loading">Loading Garmin activities…</p>}

        {!loading && !configured && (
          <div className="runs__setup" role="status">
            <p>Connect your own Garmin account to import your running activities.</p>
            <ol>
              <li>
                Create a Personal API key in{' '}
                <a href={setupUrl ?? 'https://connect.garmin.com/app/settings/personalApiToken'} target="_blank" rel="noreferrer">
                  Garmin Connect
                </a>
                .
              </li>
              <li>Paste the key below. It is encrypted before storage and cannot be viewed again.</li>
            </ol>
            <form className="garmin-key-form" onSubmit={(event) => void handleConnectGarmin(event)}>
              <label htmlFor="garmin-api-key">Garmin Personal API key</label>
              <input
                id="garmin-api-key"
                type="password"
                autoComplete="off"
                value={apiKey}
                onChange={(event) => setApiKey(event.target.value)}
                required
              />
              <button className="btn btn--primary" type="submit" disabled={savingKey}>
                {savingKey ? 'Verifying key…' : 'Connect Garmin'}
              </button>
            </form>
          </div>
        )}

        {!loading && error && (
          <p className="dash__error" role="alert">
            {error}
          </p>
        )}

        {!loading && configured && (
          <div className="runs__actions">
            <button type="button" className="auth-signout" onClick={() => void handleDisconnectGarmin()}>
              Disconnect Garmin
            </button>
          </div>
        )}

        {!loading && configured && !error && runs.length === 0 && (
          <p className="dash__section-support">No running activities found.</p>
        )}

        {!loading && runs.length > 0 && (
          <div className="runs__filters" role="group" aria-label="Filter and sort runs">
            <label>
              From
              <input type="date" value={startDate} onChange={(event) => setStartDate(event.target.value)} />
            </label>
            <label>
              To
              <input type="date" value={endDate} onChange={(event) => setEndDate(event.target.value)} />
            </label>
            <label>
              Activity type
              <select value={activityType} onChange={(event) => setActivityType(event.target.value)}>
                <option value="">All types</option>
                {activityTypes.map((type) => <option key={type} value={type}>{type.replaceAll('_', ' ')}</option>)}
              </select>
            </label>
            <label>
              Sort by
              <select value={sortBy} onChange={(event) => setSortBy(event.target.value)}>
                <option value="newest">Newest first</option>
                <option value="oldest">Oldest first</option>
                <option value="longest">Longest distance</option>
                <option value="shortest">Shortest distance</option>
                <option value="fastest">Fastest pace</option>
                <option value="slowest">Slowest pace</option>
              </select>
            </label>
            <button type="button" className="auth-signout" onClick={() => {
              setStartDate('')
              setEndDate('')
              setActivityType('')
              setSortBy('newest')
            }}>
              Reset
            </button>
            <p className="runs__filter-status" aria-live="polite">
              {invalidDateRange
                ? 'From date must be on or before To date.'
                : `${visibleRuns.length} of ${runs.length} runs`}
            </p>
          </div>
        )}

        {!loading && runs.length > 0 && visibleRuns.length === 0 && !invalidDateRange && (
          <p className="dash__section-support">No runs match these filters.</p>
        )}

        {!loading && visibleRuns.length > 0 && (
          <div className="runs__table-wrap">
            <table className="runs__table">
              <thead>
                <tr>
                  <th scope="col">Date</th>
                  <th scope="col">Name</th>
                  <th scope="col">Distance</th>
                  <th scope="col">Time</th>
                  <th scope="col">Pace</th>
                  <th scope="col">Avg HR</th>
                  <th scope="col">Type</th>
                </tr>
              </thead>
              <tbody>
                {visibleRuns.map((run) => (
                  <tr
                    key={run.id}
                    onClick={() => navigate(`/runs/${run.id}`)}
                    onKeyDown={(e) => {
                      if (e.key === 'Enter' || e.key === ' ') {
                        e.preventDefault()
                        navigate(`/runs/${run.id}`)
                      }
                    }}
                    tabIndex={0}
                    role="link"
                  >
                    <td>{formatDate(run.startTime)}</td>
                    <td>{run.name}</td>
                    <td>{run.distanceKm.toFixed(2)} km</td>
                    <td>{formatDuration(run.durationSec)}</td>
                    <td>
                      {run.avgPaceSecPerKm != null ? formatPace(run.avgPaceSecPerKm) : '—'}
                    </td>
                    <td>{run.avgHr != null ? run.avgHr : '—'}</td>
                    <td>{run.activityType}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </section>
    </div>
  )
}
