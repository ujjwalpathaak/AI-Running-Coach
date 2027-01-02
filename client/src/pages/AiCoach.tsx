import { useEffect, useState } from 'react'
import type { FormEvent } from 'react'
import { Link, useSearchParams } from 'react-router-dom'
import { api } from '../api'
import { MainNavigation } from '../components/MainNavigation'
import type { AiChatRequest } from '../types'
import './Dashboard.css'
import './AiCoach.css'

type ContextType = AiChatRequest['type']
type Message = { role: 'user' | 'assistant'; text: string; sources?: string[] }

const initialQuestions: Record<ContextType, string> = {
  general: '',
  workout: 'Explain this workout and its purpose.',
  resync: 'Why did these sessions change?',
  run: 'What insights can you give me about this run?',
}

export function AiCoach() {
  const [params, setParams] = useSearchParams()
  const rawType = params.get('type')
  const type: ContextType = rawType === 'workout' || rawType === 'resync' || rawType === 'run' ? rawType : 'general'
  const reference = params.get('reference') ?? ''
  const planId = params.get('planId') ?? ''
  const [connected, setConnected] = useState<boolean | null>(null)
  const [apiKey, setApiKey] = useState('')
  const [connectionBusy, setConnectionBusy] = useState(false)
  const [connectionError, setConnectionError] = useState<string | null>(null)
  const [messages, setMessages] = useState<Message[]>([])
  const [question, setQuestion] = useState(initialQuestions[type])
  const [consent, setConsent] = useState(false)
  const [startDate, setStartDate] = useState('')
  const [endDate, setEndDate] = useState('')
  const [asking, setAsking] = useState(false)
  const [chatError, setChatError] = useState<string | null>(null)

  useEffect(() => {
    let active = true
    api.getAiConnection().then((result) => {
      if (active) setConnected(result.connected)
    }).catch((err: unknown) => {
      if (active) setConnectionError(err instanceof Error ? err.message : 'Could not load Gemini connection.')
    })
    return () => { active = false }
  }, [])

  async function connect(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setConnectionBusy(true)
    setConnectionError(null)
    try {
      await api.connectAi(apiKey)
      setApiKey('')
      setConnected(true)
    } catch (err) {
      setConnectionError(err instanceof Error ? err.message : 'Could not connect Gemini.')
    } finally {
      setConnectionBusy(false)
    }
  }

  async function disconnect() {
    if (!window.confirm('Remove the saved Gemini key from this app? Revoke it in Google AI Studio separately.')) return
    setConnectionBusy(true)
    setConnectionError(null)
    try {
      await api.disconnectAi()
      setConnected(false)
      setConsent(false)
      setMessages([])
    } catch (err) {
      setConnectionError(err instanceof Error ? err.message : 'Could not disconnect Gemini.')
    } finally {
      setConnectionBusy(false)
    }
  }

  async function ask(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!consent || asking) return
    const text = question.trim()
    if (!text) return
    setAsking(true)
    setChatError(null)
    try {
      const result = await api.askAi({
        question: text,
        type,
        reference: reference || undefined,
        planId: planId || undefined,
        startDate: type === 'general' && startDate ? startDate : undefined,
        endDate: type === 'general' && endDate ? endDate : undefined,
        consent,
        history: messages.slice(-6).map((message) => ({
          role: message.role,
          text: message.text.length > 3000 ? `${message.text.slice(0, 2979)} [message truncated]` : message.text,
        })),
      })
      setMessages((previous) => [
        ...previous,
        { role: 'user', text },
        { role: 'assistant', text: result.answer, sources: result.sources },
      ])
      setQuestion('')
    } catch (err) {
      setChatError(err instanceof Error ? err.message : 'Could not get an answer from Gemini.')
    } finally {
      setAsking(false)
    }
  }

  function clearContext() {
    setParams({})
    setMessages([])
    setQuestion('')
    setConsent(false)
    setChatError(null)
  }

  return (
    <div className="dash">
      <header className="dash__top">
        <div>
          <p className="dash__brand">Adaptive Running Coach</p>
          <p className="dash__greeting">AI coach</p>
        </div>
        <MainNavigation active="coach" />
      </header>
      <main className="ai-coach">
        <section className="fitness-widget" aria-labelledby="gemini-heading">
          <h1 id="gemini-heading">Gemini connection</h1>
          <p>
            {connected == null ? (connectionError ? 'Connection status unavailable.' : 'Checking connection…') : connected ? 'Gemini is connected.' : 'Connect your own Gemini API key.'}
            {' '}Keys are encrypted before storage and cannot be viewed again.
          </p>
          <p>
            Create a key in <a href="https://aistudio.google.com/apikey" target="_blank" rel="noreferrer">Google AI Studio</a>.
            Verifying it sends a short test request to Google and may incur charges.
          </p>
          {connectionError && <p className="dash__error" role="alert">{connectionError}</p>}
          {connected != null && (
            <form className="setup-form ai-coach__key-form" onSubmit={(event) => void connect(event)}>
              <label>
                {connected ? 'Replace Gemini API key' : 'Gemini API key'}
                <input type="password" autoComplete="off" value={apiKey} maxLength={4096}
                  onChange={(event) => setApiKey(event.target.value)} required />
              </label>
              <button type="submit" className="btn btn--primary" disabled={connectionBusy}>
                {connectionBusy ? 'Working…' : connected ? 'Verify and replace key' : 'Verify and connect'}
              </button>
              {connected && <button type="button" className="fitness-widget__refresh" disabled={connectionBusy || asking}
                onClick={() => void disconnect()}>Disconnect Gemini</button>}
            </form>
          )}
        </section>

        <section className="fitness-widget" aria-labelledby="ai-chat-heading">
          <h2 id="ai-chat-heading">Ask your coach</h2>
          <p>Read-only answers may be inaccurate and are not medical advice. They use stored data, which may be out of date.</p>
          {connected === false && <p>Connect Gemini above to ask a question.</p>}
          {type !== 'general' && (
            <p>
              Selected {type}: {reference}.{' '}
              <button type="button" className="fitness-widget__refresh" disabled={asking} onClick={clearContext}>Ask a general question instead</button>
            </p>
          )}
          <p>
            {type === 'general'
              ? 'Context: your goal, fitness profile, selected-date runs and plan sessions, and up to three recent resyncs.'
              : type === 'workout'
                ? 'Context: the selected workout and current goal.'
                : type === 'resync'
                  ? 'Context: the selected saved resync and its recorded changes.'
                  : 'Context: the selected stored run, including available pace and heart rate.'}
          </p>
          {messages.length > 0 && (
            <div className="ai-coach__messages" aria-live="polite">
              {messages.map((message, index) => (
                <article key={index} className="ai-coach__message">
                  <strong>{message.role === 'user' ? 'You' : 'Gemini'}</strong>
                  <p>{message.text}</p>
                  {message.sources && <details>
                    <summary>Data used</summary>
                    <ul>{message.sources.map((source, sourceIndex) => <li key={sourceIndex}>{source}</li>)}</ul>
                  </details>}
                </article>
              ))}
            </div>
          )}
          <form className="setup-form ai-coach__chat-form" onSubmit={(event) => void ask(event)}>
            {type === 'general' && <fieldset className="ai-coach__dates">
              <legend>Optional UTC date range (up to 366 days)</legend>
              <label>From <input type="date" value={startDate} onChange={(event) => setStartDate(event.target.value)} /></label>
              <label>To <input type="date" value={endDate} onChange={(event) => setEndDate(event.target.value)} /></label>
              <p>Without dates: last 28 days of runs and the next 14 days of workouts.</p>
            </fieldset>}
            <label>
              Your question
              <textarea rows={4} maxLength={2000} value={question} onChange={(event) => setQuestion(event.target.value)}
                placeholder="What does my next workout involve?" required />
            </label>
            <label className="ai-coach__consent">
              <input type="checkbox" checked={consent} onChange={(event) => setConsent(event.target.checked)} required />
              <span>
                I agree to send my question, the context described above (which can include heart rate), and up to six
                previous chat messages (up to 3,000 characters each) to Google Gemini. Usage may incur charges.{' '}
                <a href="https://ai.google.dev/gemini-api/terms" target="_blank" rel="noreferrer">Google’s data-use terms</a>
              </span>
            </label>
            {chatError && <p className="dash__error" role="alert">{chatError}</p>}
            <button type="submit" className="btn btn--primary" disabled={!connected || !consent || asking}>
              {asking ? 'Asking Gemini…' : 'Send question'}
            </button>
          </form>
          <p>Conversation stays on this page and is not saved by the app. <Link to="/">Back to dashboard</Link></p>
        </section>
      </main>
    </div>
  )
}
