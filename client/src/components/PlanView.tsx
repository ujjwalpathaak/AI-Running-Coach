import { Link } from 'react-router-dom'
import type { CompletionReport, FitnessProfile, GarminRunRow, ResyncHistory, SavedPlan } from '../types'
import { formatDate, formatDuration, formatPace } from '../utils/format'
import './FitnessWidget.css'

function timing(profile: FitnessProfile, label: string, statistic: 'BEST' | 'MEDIAN') {
  const distance = profile.distances.find((item) => item.label === label)
  return statistic === 'BEST' ? distance?.best : distance?.median
}

function timeChange(start: number | null, current: number | null) {
  if (start == null) return 'New'
  if (current == null) return 'Unavailable'
  if (current === start) return 'No change'
  return `${formatDuration(Math.abs(current - start))} ${current < start ? 'faster' : 'slower'}`
}

function Assessment({ report }: { report: CompletionReport }) {
  return (
    <section className="fitness-widget" aria-labelledby="assessment-heading">
      <div className="fitness-widget__heading">
        <h2 id="assessment-heading">Plan assessment</h2>
      </div>
      <p className="fitness-widget__message">{report.assessment.summary}</p>
      {report.assessment.improvements.length > 0 && (
        <div className="fitness-widget__table-wrap">
          <table>
            <thead>
              <tr>
                <th scope="col">Distance</th>
                <th scope="col">Result</th>
                <th scope="col">Start time</th>
                <th scope="col">Current time</th>
                <th scope="col">Time change</th>
                <th scope="col">Start pace</th>
                <th scope="col">Current pace</th>
                <th scope="col">Start HR</th>
                <th scope="col">Current HR</th>
              </tr>
            </thead>
            <tbody>
              {report.assessment.improvements.map((item) => {
                const start = timing(report.startingProfile, item.label, item.statistic)
                const current = timing(report.currentProfile, item.label, item.statistic)
                return (
                  <tr key={`${item.label}-${item.statistic}`}>
                    <th scope="row">{item.label}</th>
                    <td>{item.statistic === 'BEST' ? 'Best' : 'Median'}</td>
                    <td>{item.startTimeSec == null ? '—' : formatDuration(item.startTimeSec)}</td>
                    <td>{item.currentTimeSec == null ? '—' : formatDuration(item.currentTimeSec)}</td>
                    <td>{timeChange(item.startTimeSec, item.currentTimeSec)}</td>
                    <td>{start ? formatPace(start.paceSecPerKm) : '—'}</td>
                    <td>{current ? formatPace(current.paceSecPerKm) : '—'}</td>
                    <td>{start?.avgHr == null ? '—' : `${start.avgHr} bpm`}</td>
                    <td>{current?.avgHr == null ? '—' : `${current.avgHr} bpm`}</td>
                  </tr>
                )
              })}
            </tbody>
          </table>
        </div>
      )}
    </section>
  )
}

function Resyncs({ history, planId }: { history: ResyncHistory[]; planId: string }) {
  if (history.length === 0) return null
  return (
    <section className="fitness-widget" aria-labelledby="resync-heading">
      <div className="fitness-widget__heading"><h2 id="resync-heading">Weekly resync history</h2></div>
      {history.map((entry) => (
        <details key={entry.weekStart}>
          <summary>Week of {formatDate(entry.weekStart)} · {entry.reductionPercent == null
            ? 'Earlier resync' : `${entry.reductionPercent}% reduction`}</summary>
          {entry.plannedDistanceKm != null && entry.actualDistanceKm != null && (
            <p className="fitness-widget__message">
              Previous week: {entry.actualDistanceKm.toFixed(2)} km recorded / {entry.plannedDistanceKm.toFixed(2)} km planned.
            </p>
          )}
          {entry.changes.length === 0 ? <p className="fitness-widget__message">No session changes recorded.</p> : (
            <ul>
              {entry.changes.map((change, index) => (
                <li key={`${change.date}-${index}`}>
                  {formatDate(change.date)}: {change.previousDistanceKm ?? '—'} → {change.newDistanceKm ?? '—'} km. {change.reason}
                </li>
              ))}
            </ul>
          )}
          <p><Link to={`/coach?${new URLSearchParams({ type: 'resync', reference: entry.weekStart, planId })}`}>
            Explain this resync
          </Link></p>
        </details>
      ))}
    </section>
  )
}

function runDate(run: GarminRunRow) {
  return new Date(run.startTime).toISOString().slice(0, 10)
}

function RunLink({ run }: { run: GarminRunRow }) {
  return (
    <Link to={`/runs/${encodeURIComponent(run.id)}`}>
      {run.name} · {run.distanceKm} km · {formatDuration(run.durationSec)}
    </Link>
  )
}

export function PlanView({ plan, runs, runNotice, history }: {
  plan: SavedPlan
  runs: GarminRunRow[] | null
  runNotice: string | null
  history: ResyncHistory[]
}) {
  return (
    <>
      {plan.completion && <Assessment report={plan.completion} />}
      <Resyncs history={history} planId={plan.id} />
      <p className="fitness-widget__message">
        Runs are matched by UTC date only when there is one planned run and one recorded run that day.
        Matches are suggestions, not confirmed completions.
      </p>
      {runNotice && <p className="fitness-widget__error" role="status">{runNotice}</p>}
      {!runs && !runNotice && <p className="fitness-widget__message">Loading recorded runs…</p>}
      {plan.schedule.weeks.map((week) => {
        const end = new Date(`${week.startDate}T00:00:00Z`)
        end.setUTCDate(end.getUTCDate() + 7)
        const endDate = end.toISOString().slice(0, 10)
        const weekRuns = runs?.filter((run) => runDate(run) >= week.startDate && runDate(run) < endDate) ?? []
        const matches = new Map<string, GarminRunRow>()
        for (const session of week.sessions) {
          if (session.distanceKm == null) continue
          const daySessions = week.sessions.filter((item) => item.date === session.date && item.distanceKm != null)
          const dayRuns = weekRuns.filter((run) => runDate(run) === session.date)
          if (daySessions.length === 1 && dayRuns.length === 1) matches.set(session.date, dayRuns[0])
        }
        const unmatched = weekRuns.filter((run) => matches.get(runDate(run))?.id !== run.id)
        return (
          <section className="fitness-widget" key={week.number}>
            <div className="fitness-widget__heading">
              <h2>
                Week {week.number} · {week.focus}
              </h2>
            </div>
            <div className="fitness-widget__table-wrap">
              <table>
                <thead>
                  <tr>
                    <th scope="col">Day</th>
                    <th scope="col">Session</th>
                    <th scope="col">Distance</th>
                    <th scope="col">Pace</th>
                    <th scope="col">Details</th>
                    <th scope="col">Recorded run</th>
                  </tr>
                </thead>
                <tbody>
                  {week.sessions.map((session) => {
                    const match = session.distanceKm == null ? undefined : matches.get(session.date)
                    return (
                      <tr key={`${session.date}-${session.title}`}>
                        <th scope="row">{formatDate(session.date)}</th>
                        <td>{session.title}</td>
                        <td>{session.distanceKm == null ? '—' : `${session.distanceKm} km`}</td>
                        <td>
                          {session.targetPaceSecPerKm == null
                            ? '—'
                            : formatPace(session.targetPaceSecPerKm)}
                        </td>
                        <td>
                          {session.description}{' '}
                          <Link to={`/coach?${new URLSearchParams({ type: 'workout', reference: session.date, planId: plan.id })}`}>
                            Explain workout
                          </Link>
                        </td>
                        <td>{match ? <><span>Suggested: </span><RunLink run={match} /></> : '—'}</td>
                      </tr>
                    )
                  })}
                </tbody>
              </table>
            </div>
            {unmatched.length > 0 && (
              <>
                <p className="fitness-widget__message">Other recorded runs (not matched):</p>
                <ul>{unmatched.map((run) => (
                  <li key={run.id}>{formatDate(runDate(run))}: <RunLink run={run} /></li>
                ))}</ul>
              </>
            )}
          </section>
        )
      })}
    </>
  )
}
