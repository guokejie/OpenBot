import { useEffect, useRef, useState } from 'react'
import { apiRequest } from './apiRequest'
import type { Bot } from './useBots'
import type { ChatMessage, ChatThread, ConversationSummary } from './useChatThread'

export interface BotMessagePreview {
  text: string
  createdAt: number
}

type Preview = BotMessagePreview | null
type Previews = Partial<Record<string, Preview>>
type CachedThread = { updatedAt: number, preview: Preview }

export function messagePreview(message?: ChatMessage): Preview {
  if (!message) return null
  const attachment = message.attachments?.[0]
  return {
    text: message.text.trim() || (attachment ? `[附件] ${attachment.name}` : ''),
    createdAt: message.createdAt,
  }
}

async function readConversationPreview(botId: string, cache: Map<string, CachedThread>, signal: AbortSignal) {
  const path = `/api/bots/${encodeURIComponent(botId)}/threads`
  const conversations = await apiRequest<ConversationSummary[]>(`${path}?archived=true`, 'GET', signal)
  let latest: Preview = null
  for (const conversation of conversations) {
    if (conversation.archived) continue
    let entry = cache.get(conversation.id)
    if (entry?.updatedAt !== conversation.updatedAt) {
      const thread = await apiRequest<ChatThread>(`${path}/${encodeURIComponent(conversation.id)}`, 'GET', signal)
      entry = { updatedAt: thread.updatedAt, preview: messagePreview(thread.messages.at(-1)) }
      cache.set(conversation.id, entry)
    }
    if (entry.preview && (!latest || entry.preview.createdAt > latest.createdAt)) latest = entry.preview
  }
  return latest
}

export function useBotMessagePreviews(bots: Bot[], enabled: boolean, messageId?: string, conversations?: ConversationSummary[]) {
  const [previews, setPreviews] = useState<Previews>({})
  const cache = useRef(new Map<string, CachedThread>())

  useEffect(() => {
    if (!enabled || !bots.length) return
    const request = new AbortController()
    const threadCache = cache.current
    let refreshing = false

    async function refresh() {
      if (document.hidden || refreshing) return
      refreshing = true
      try {
        const result = await apiRequest<Record<string, BotMessagePreview>>('/api/bots/message-previews', 'GET', request.signal)
        if (!request.signal.aborted) setPreviews(Object.fromEntries(bots.map(({ id }) => [id, result[id] ?? null])))
        threadCache.clear()
      } catch {
        // Older backends can still provide previews through their conversation endpoints.
        if (request.signal.aborted) return
        const results = await Promise.allSettled(bots.map(async ({ id }) =>
          [id, await readConversationPreview(id, threadCache, request.signal)] as const,
        ))
        if (!request.signal.aborted) {
          setPreviews((current) => ({
            ...current,
            ...Object.fromEntries(results.flatMap((result) => result.status === 'fulfilled' ? [result.value] : [])),
          }))
        }
      } finally {
        refreshing = false
      }
    }

    void refresh()
    const timer = window.setInterval(refresh, 10_000)
    document.addEventListener('visibilitychange', refresh)
    return () => {
      request.abort()
      window.clearInterval(timer)
      document.removeEventListener('visibilitychange', refresh)
    }
  }, [bots, enabled, messageId, conversations])

  return previews
}
