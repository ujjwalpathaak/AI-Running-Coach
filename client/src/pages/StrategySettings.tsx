import { useEffect, useState } from 'react'
import type { FormEvent } from 'react'
import { api } from '../api'
import { MainNavigation } from '../components/MainNavigation'
import type { StrategySettingsResponse } from '../types'
import './Dashboard.css'
import './StrategySettings.css'

export function StrategySettings() {
  const [settings, setSettings] = useState<StrategySettingsResponse | null>(null)
  const [selections, setSelections] = useState<Record<string, string>>({})
  const [error, setError] = useState<string | null>(null)
  const [saved, setSaved] = useState(false)
  const [saving, setSaving] = useState(false)

  useEffect(() => {
    let active = true
    api.getStrategySettings().then((result) => {
      if (!active) return
      setSettings(result)
      setSelections(Object.fromEntries(result.stages.map((stage) => [stage.id, stage.selected])))
    }).catch((err: unknown) => {
      if (active) setError(err instanceof Error ? err.message : 'Could not load strategy settings.')
    })
    return () => { active = false }
  }, [])

  async function save(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setSaving(true)
    setError(null)
    setSaved(false)
    try {
      const result = await api.saveStrategySettings(selections)
      setSettings(result)
      setSelections(Object.fromEntries(result.stages.map((stage) => [stage.id, stage.selected])))
      setSaved(true)
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Could not save strategy settings.')
    } finally {
      setSaving(false)
    }
  }

  return (
    <div className="dash">
      <header className="dash__top">
        <div>
          <p className="dash__brand">Adaptive Running Coach</p>
          <p className="dash__greeting">Settings</p>
        </div>
        <MainNavigation active="settings" />
      </header>
      <main className="strategy-settings">
        <h1>Training strategies</h1>
        <p>Your choices apply to new plans only. Strategies marked “not implemented” have no training logic yet.</p>
        {error && <p className="dash__error" role="alert">{error}</p>}
        {!settings && !error && <p className="dash__loading">Loading settings…</p>}
        {settings && (
          <form className="setup-form" onSubmit={(event) => void save(event)}>
            {settings.stages.map((stage) => (
              <label key={stage.id}>
                {stage.name}
                <select
                  value={selections[stage.id] ?? ''}
                  disabled={saving}
                  onChange={(event) => {
                    setSelections({ ...selections, [stage.id]: event.target.value })
                    setSaved(false)
                  }}
                >
                  {stage.options.map((option) => (
                    <option key={option.id} value={option.id}>
                      {option.name}{option.implemented ? '' : ' (not implemented)'}
                    </option>
                  ))}
                </select>
              </label>
            ))}
            <button type="submit" className="btn btn--primary" disabled={saving}>
              {saving ? 'Saving…' : 'Save preferences'}
            </button>
            {saved && <p role="status">Preferences saved.</p>}
          </form>
        )}
      </main>
    </div>
  )
}
