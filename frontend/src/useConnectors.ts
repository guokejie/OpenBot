import { useCallback, useEffect, useRef, useState } from 'react'
import { apiRequest, errorMessage } from './apiRequest'
import { githubDeviceAccountId, useGithubSignIn } from './useGithubSignIn'

export interface ConnectorCard {
  slug: string
  label: string
  blurb: string
  categories: string[]
}

export interface ConnectorAccount {
  id: string
  provider: string
  alias: string
  status: string
}

interface ConnectorAccounts {
  accounts: ConnectorAccount[]
}

interface ConnectorInventory extends ConnectorAccounts {
  availableProviders: string[]
  status: ConnectorStatus
}

export interface ConnectorStatus {
  configured: boolean
  ownerId: string
  composioUserId: string
  sessionReady: boolean
  mcpType: string | null
}

interface PendingAuthorization {
  provider: string
  url: string
  connectionId: string
  expiresAt: number
}

function connectorRequest<T>(path = '', method = 'GET', signal?: AbortSignal): Promise<T> {
  return apiRequest<T>(`/api/connectors${path}`, method, signal)
}

export function loadConnectorCatalog(signal: AbortSignal) {
  return connectorRequest<{ cards: ConnectorCard[] }>('/catalog', 'GET', signal)
}

export function useConnectors() {
  const github = useGithubSignIn()
  const [inventory, setInventory] = useState<ConnectorInventory>({
    availableProviders: [],
    accounts: [],
    status: { configured: false, ownerId: '', composioUserId: '', sessionReady: false, mcpType: null },
  })
  const [loading, setLoading] = useState(true)
  const [pending, setPending] = useState<PendingAuthorization | null>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const running = useRef(false)
  const readRequest = useRef<AbortController | null>(null)

  const refresh = useCallback(async (scope: 'inventory' | 'connected' = 'inventory') => {
    readRequest.current?.abort()
    const request = new AbortController()
    readRequest.current = request
    try {
      const result = scope === 'connected'
        ? await connectorRequest<ConnectorAccounts>('/connected', 'GET', request.signal)
        : await connectorRequest<ConnectorInventory>('', 'GET', request.signal)
      if (!request.signal.aborted) {
        setInventory((current) => ({ ...current, ...result }))
        return result
      }
    } catch (cause) {
      if (!request.signal.aborted) {
        setError(errorMessage(cause))
      }
    } finally {
      if (!request.signal.aborted && scope === 'inventory') {
        setLoading(false)
      }
    }
  }, [])

  useEffect(() => {
    void refresh()
    return () => readRequest.current?.abort()
  }, [refresh])

  useEffect(() => {
    if (!pending) {
      return
    }
    let stopped = false
    let timer: number
    async function poll(authorization: PendingAuthorization) {
      const result = await refresh()
      if (stopped) {
        return
      }
      const connected = result?.accounts.some((account) =>
        account.id === authorization.connectionId && account.provider === authorization.provider && account.status === 'ACTIVE',
      )
      if (connected) {
        setPending(null)
        setError(null)
      } else if (Date.now() >= authorization.expiresAt) {
        setPending(null)
        setError('等待授权已超时，请重新连接')
      } else {
        timer = window.setTimeout(() => void poll(authorization), 5000)
      }
    }
    timer = window.setTimeout(() => void poll(pending), 1000)
    return () => {
      stopped = true
      window.clearTimeout(timer)
    }
  }, [pending, refresh])

  async function authorize(provider: string) {
    if (running.current || github.busy || pending || github.state?.status === 'pending') {
      return
    }
    if (provider === 'github') {
      await github.change('start')
      return
    }
    running.current = true
    setBusy(true)
    setError(null)
    let popup: Window | null = null
    try {
      popup = window.open('', '_blank')
      if (popup) {
        popup.opener = null
      }
    } catch {
      popup?.close()
      popup = null
    }
    try {
      const result = await connectorRequest<{ authorizationUrl: string; connectionId: string }>(`/${provider}/authorize`, 'POST')
      const url = new URL(result.authorizationUrl)
      if (url.origin !== 'https://connect.composio.dev' || url.username || url.password) {
        throw new Error('授权地址无效')
      }
      setPending({
        provider,
        url: url.href,
        connectionId: result.connectionId,
        expiresAt: Date.now() + 10 * 60 * 1000,
      })
      if (popup && !popup.closed) {
        popup.location.replace(url.href)
      }
    } catch (cause) {
      popup?.close()
      setError(errorMessage(cause))
    } finally {
      running.current = false
      setBusy(false)
    }
  }

  async function disconnect(provider: string, id: string) {
    if (running.current || github.busy) {
      return
    }
    if (provider === 'github' && id === githubDeviceAccountId) {
      await github.change('sign-out')
      return
    }
    running.current = true
    setBusy(true)
    setError(null)
    try {
      await connectorRequest(`/${provider}/accounts/${encodeURIComponent(id)}`, 'DELETE')
      setInventory((current) => ({
        ...current,
        accounts: current.accounts.filter((account) => account.id !== id),
      }))
      await refresh()
    } catch (cause) {
      setError(errorMessage(cause))
    } finally {
      running.current = false
      setBusy(false)
    }
  }

  async function ensureSession() {
    if (running.current || github.busy) {
      return inventory.status
    }
    running.current = true
    setBusy(true)
    setError(null)
    try {
      const status = await connectorRequest<ConnectorStatus>('/session/ensure', 'POST')
      setInventory((current) => ({ ...current, status }))
      return status
    } catch (cause) {
      setError(errorMessage(cause))
      throw cause
    } finally {
      running.current = false
      setBusy(false)
    }
  }

  function stopWaiting() {
    setPending(null)
  }

  const accounts = github.state?.status === 'connected'
    ? [...inventory.accounts, { id: githubDeviceAccountId, provider: 'github', alias: github.state.login ?? '', status: 'ACTIVE' }]
    : inventory.accounts
  const availableProviders = [...new Set([...inventory.availableProviders, 'github'])]

  return {
    accounts, toolAccounts: inventory.accounts, availableProviders, toolProviders: inventory.availableProviders,
    github, loading, pending, busy: busy || github.busy,
    error, status: inventory.status, authorize, disconnect, ensureSession, refresh, stopWaiting,
  }
}

export type ConnectorState = ReturnType<typeof useConnectors>
