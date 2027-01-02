import { useEffect, useState } from 'react'
import { api } from '../api'
import type { FitnessProfile, FitnessRefreshResponse } from '../types'
import { formatDuration, formatPace } from '../utils/format'
import './FitnessWidget.css'

export function FitnessWidget({ onRefresh }: { onRefresh: () => void }) {
  const [profile, setProfile] = useState<FitnessProfile | null>(null)
  const [message, setMessage] = useState<string | null>(null)
  const [updating, setUpdating] = useState(true)

  function show(result: FitnessRefreshResponse) {
    setProfile(result.profile)
    setMessage(result.syncError)
  }

  function fail(err: unknown) {
    setMessage(err instanceof Error ? err.message : 'Could not update your fitness profile.')
  }

  async function update() {
    setUpdating(true)
    setMessage(null)
    try {
      show(await api.refreshFitnessProfile())
      onRefresh()
    } catch (err) {
      fail(err)
    } finally {
      setUpdating(false)
    }
  }

  useEffect(() => {
    let active = true
    async function load() {
      try {
        const saved = await api.getFitnessProfile()
        if (!active) return
        setProfile(saved.profile)
        if (saved.profile && saved.refreshDue === false) return
        const result = await api.refreshFitnessProfile()
        if (active) {
          show(result)
          onRefresh()
        }
      } catch (err) {
        if (active) fail(err)
      } finally {
        if (active) setUpdating(false)
      }
    }
    void load()
    return () => {
      active = false
    }
  }, [onRefresh])

  return (
    <section className="fitness-widget" aria-labelledby="fitness-widget-heading">
      <div className="fitness-widget__heading">
        <h2 id="fitness-widget-heading">Fitness profile</h2>
        <button
          type="button"
          className="fitness-widget__refresh"
          onClick={() => void update()}
          disabled={updating}
        >
          {updating ? 'Updating…' : 'Update profile'}
        </button>
      </div>
      {message && <p className="fitness-widget__error" role="alert">{message}</p>}
      {!profile && !updating && <p className="fitness-widget__message">No fitness profile yet.</p>}
      {profile && (
        <div className="fitness-widget__table-wrap">
          <table>
            <thead>
              <tr>
                <th scope="col">Distance</th>
                <th scope="col">Result</th>
                <th scope="col">Time</th>
                <th scope="col">Pace</th>
                <th scope="col">Avg HR</th>
              </tr>
            </thead>
            <tbody>
              {profile.distances.flatMap((distance) =>
                (['best', 'median'] as const).map((statistic) => {
                  const timing = distance[statistic]
                  return (
                    <tr key={`${distance.label}-${statistic}`}>
                      <th scope="row">{distance.label}</th>
                      <td>{statistic === 'best' ? 'Best' : 'Median'}</td>
                      <td>{timing ? formatDuration(timing.timeSec) : '—'}</td>
                      <td>{timing ? formatPace(timing.paceSecPerKm) : '—'}</td>
                      <td>{timing?.avgHr == null ? '—' : `${timing.avgHr} bpm`}</td>
                    </tr>
                  )
                }),
              )}
            </tbody>
          </table>
        </div>
      )}
    </section>
  )
}
