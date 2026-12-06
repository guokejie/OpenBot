import { useEffect, useRef, useState } from 'react'
import { apiRequest, errorMessage } from './apiRequest'

const endpoint = '/api/github/sign-in'
export const githubDeviceAccountId = 'native:github'

interface GithubSignIn {
  configured: boolean
  deviceFlowConfigured: boolean
  status: 'disconnected' | 'pending' | 'connected' | 'expired' | 'denied'
  userCode: string | null
  verificationUrl: string | null
  expiresAt: string | null
  pollAfterMillis: number
  login: string | null
}

export function useGithubSignIn() {
  const [state, setState] = useState<GithubSignIn | null>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const running = useRef(false)

  useEffect(() => {
    const request = new AbortController()
    void apiRequest<GithubSignIn>(endpoint, 'GET', request.signal).then((status) => {
      if (!request.signal.aborted) {
        setState(status)
      }
    }).catch((cause) => {
      if (!request.signal.aborted) {
        setError(errorMessage(cause))
      }
    })
    return () => request.abort()
  }, [])

  useEffect(() => {
    if (!state || state.status !== 'pending' || busy) {
      return
    }

    const request = new AbortController()
    const expiresAt = state.expiresAt ? Date.parse(state.expiresAt) : 0
    let timer: number

    async function poll() {
      try {
        const nextState = await apiRequest<GithubSignIn>(`${endpoint}/poll`, 'POST', request.signal)
        if (!request.signal.aborted) {
          setState(nextState)
          if (nextState.status !== 'disconnected') {
            setError(null)
          }
        }
      } catch (cause) {
        if (!request.signal.aborted) {
          setError(errorMessage(cause))
          if (Date.now() < expiresAt) {
            timer = window.setTimeout(() => void poll(), 5000)
          } else {
            setState((current) => current ? { ...current, status: 'expired' } : current)
          }
        }
      }
    }

    timer = window.setTimeout(() => void poll(), Math.max(250, state.pollAfterMillis))
    return () => {
      request.abort()
      window.clearTimeout(timer)
    }
  }, [state, busy])

  async function act(action: 'start' | 'cancel' | 'sign-out' | 'token', body?: string) {
    if (running.current) {
      return
    }
    running.current = true
    setBusy(true)
    setError(null)
    try {
      setState(await apiRequest<GithubSignIn>(`${endpoint}/${action}`, 'POST', undefined, body))
    } catch (cause) {
      setError(errorMessage(cause))
    } finally {
      running.current = false
      setBusy(false)
    }
  }

  function change(action: 'start' | 'cancel' | 'sign-out') {
    return act(action)
  }

  function saveToken(token: string) {
    return act('token', JSON.stringify({ token }))
  }

  async function pollNow(): Promise<GithubSignIn | null> {
    if (running.current || state?.status !== 'pending') {
      return state
    }
    running.current = true
    setBusy(true)
    setError(null)
    try {
      const next = await apiRequest<GithubSignIn>(`${endpoint}/poll`, 'POST')
      setState(next)
      return next
    } catch (cause) {
      setError(errorMessage(cause))
      return null
    } finally {
      running.current = false
      setBusy(false)
    }
  }

  return { state, busy, error, change, saveToken, pollNow }
}
