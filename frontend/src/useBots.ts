import { useCallback, useEffect, useState } from 'react'
import { apiRequest, errorMessage } from './apiRequest'

export interface Bot {
  id: string
  name: string
  description: string
  soul: string
  avatar: string
  color: string
  aiProviderId: string | null
  aiModel: string | null
  pinned: boolean
  coordinator: boolean
  connectedAppsEnabled: boolean
  connectorScopes: Record<string, 'read' | 'write'>
  createdAt: number
  updatedAt: number
}

export type BotPatch = Partial<Pick<Bot, 'name' | 'description' | 'soul' | 'avatar' | 'color' | 'aiProviderId' | 'aiModel' | 'pinned' | 'connectedAppsEnabled' | 'connectorScopes'>>
export type NewBot = Pick<Bot, 'name' | 'description' | 'avatar' | 'color'>

function sortBots(bots: Bot[]): Bot[] {
  return [...bots].sort((left, right) =>
    Number(right.pinned) - Number(left.pinned)
    || left.createdAt - right.createdAt
    || left.id.localeCompare(right.id),
  )
}

export function useBots() {
  const [bots, setBots] = useState<Bot[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)

  const reload = useCallback(async () => {
    setLoading(true)
    setError(null)
    try {
      setBots(sortBots(await apiRequest<Bot[]>('/api/bots')))
    } catch (cause) {
      setError(errorMessage(cause))
    } finally {
      setLoading(false)
    }
  }, [])

  useEffect(() => {
    void reload()
  }, [reload])

  const updateBot = useCallback(async (id: string, patch: BotPatch) => {
    const updated = await apiRequest<Bot>(`/api/bots/${encodeURIComponent(id)}`, 'PATCH', undefined, JSON.stringify(patch))
    setBots((current) => sortBots(current.map((bot) => bot.id === id ? updated : bot)))
    return updated
  }, [])

  const replaceBot = useCallback((updated: Bot) => {
    setBots((current) => sortBots(current.map((bot) => bot.id === updated.id ? updated : bot)))
  }, [])

  const createBot = useCallback(async (bot: NewBot) => {
    const created = await apiRequest<Bot>('/api/bots', 'POST', undefined, JSON.stringify(bot))
    setBots((current) => sortBots([...current, created]))
    return created
  }, [])

  const setCoordinator = useCallback(async (id: string, enabled: boolean) => {
    const next = await apiRequest<Bot[]>(
      `/api/bots/${encodeURIComponent(id)}/coordinator`,
      enabled ? 'PUT' : 'DELETE',
    )
    const coordinatorId = next.find((bot) => bot.coordinator)?.id
    setBots((current) => current.map((bot) => ({ ...bot, coordinator: bot.id === coordinatorId })))
  }, [])

  const deleteBot = useCallback(async (id: string) => {
    await apiRequest<boolean>(`/api/bots/${encodeURIComponent(id)}`, 'DELETE')
    setBots((current) => current.filter((bot) => bot.id !== id))
  }, [])

  return { bots, loading, error, reload, updateBot, replaceBot, createBot, setCoordinator, deleteBot }
}
