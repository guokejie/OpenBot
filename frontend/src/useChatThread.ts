import { useCallback, useEffect, useRef, useState } from 'react'
import { apiRequest, errorMessage } from './apiRequest'

export interface ChatAttachment {
  id: string
  name: string
  size: number
}

export function attachmentUrl(botId: string, threadId: string, messageId: string, attachmentId: string) {
  return `/api/bots/${encodeURIComponent(botId)}/threads/${encodeURIComponent(threadId)}/messages/${encodeURIComponent(messageId)}/attachments/${encodeURIComponent(attachmentId)}`
}

export interface ChatMessage {
  id: string
  role: 'user' | 'assistant'
  kind: string
  text: string
  sourceThreadId?: string | null
  attachments?: ChatAttachment[]
  createdAt: number
}

export interface AgentTurn {
  id: string
  status: 'running' | 'completed' | 'failed' | 'cancelled'
  answerText: string
  error: string | null
  createdAt: number
  updatedAt: number
}

export interface AgentEvent {
  id: number
  turnId: string
  type: string
  data: Record<string, unknown>
  createdAt: number
}

export interface TurnFileChange {
  path: string
  kind: string
  diff: string
  additions: number
  deletions: number
}

export interface TurnArtifact {
  name: string
  size: number
}

export interface TurnUsage {
  inputTokens: number
  outputTokens: number
  cachedInputTokens: number
  reported: boolean
}

export interface TurnReceipt {
  id: string
  status: 'running' | 'completed' | 'failed' | 'cancelled'
  prompt: string
  error: string | null
  failureKind: string | null
  retryOf: string | null
  workspacePath: string | null
  externalActivity: string[]
  createdAt: number
  updatedAt: number
  durationMs: number
  toolCount: number
  failedToolCount: number
  files: TurnFileChange[]
  artifacts: TurnArtifact[]
  usage: TurnUsage | null
}

export interface ConversationSummary {
  id: string
  botId: string
  title: string
  workspacePath: string | null
  modelId: string | null
  archived: boolean
  activeTurnId: string | null
  activeTurnStatus: string | null
  createdAt: number
  updatedAt: number
}

export interface ChatThread {
  id: string
  botId: string
  title: string
  workspacePath: string | null
  modelId: string | null
  archived: boolean
  createdAt: number
  updatedAt: number
  messages: ChatMessage[]
  activeTurn: AgentTurn | null
  events: AgentEvent[]
  receipts: TurnReceipt[]
  eventCursor: number
}

export interface NewConversation {
  title?: string
  workspacePath?: string
}

export type ConversationPatch = Partial<Pick<ConversationSummary, 'title' | 'workspacePath' | 'archived'>>

function stringValue(value: unknown): string {
  return typeof value === 'string' ? value : ''
}

function summaryOf(thread: ChatThread): ConversationSummary {
  return {
    id: thread.id,
    botId: thread.botId,
    title: thread.title,
    workspacePath: thread.workspacePath,
    modelId: thread.modelId,
    archived: thread.archived,
    activeTurnId: thread.activeTurn?.id ?? null,
    activeTurnStatus: thread.activeTurn?.status ?? null,
    createdAt: thread.createdAt,
    updatedAt: thread.updatedAt,
  }
}

export function useChatThread(botId: string | undefined) {
  const [conversations, setConversations] = useState<ConversationSummary[]>([])
  const [activeThreadId, setActiveThreadId] = useState<string | null>(null)
  const [thread, setThread] = useState<ChatThread | null>(null)
  const [loading, setLoading] = useState(false)
  const [starting, setStarting] = useState(false)
  const [activeTurn, setActiveTurn] = useState<AgentTurn | null>(null)
  const [events, setEvents] = useState<AgentEvent[]>([])
  const [error, setError] = useState<string | null>(null)
  const streamed = useRef<{ threadId: string, id: number } | null>(null)
  const activeBot = useRef<string | undefined>(botId)
  const activeThread = useRef<string | null>(activeThreadId)
  activeBot.current = botId
  activeThread.current = activeThreadId

  const loadThread = useCallback(async (targetBotId: string, threadId: string, showLoading = true) => {
    if (showLoading) setLoading(true)
    try {
      const next = await apiRequest<ChatThread>(
        `/api/bots/${encodeURIComponent(targetBotId)}/threads/${encodeURIComponent(threadId)}`,
      )
      if (activeBot.current === targetBotId && activeThread.current === threadId) {
        setThread(next)
        if (streamed.current?.threadId !== threadId || streamed.current.id <= next.eventCursor) {
          setActiveTurn(next.activeTurn)
        }
        setEvents((current) => {
          if (streamed.current?.threadId !== threadId || streamed.current.id <= next.eventCursor) return next.events
          const known = new Map(next.events.map((event) => [event.id, event]))
          for (const event of current) {
            if (event.id > next.eventCursor) known.set(event.id, event)
          }
          return [...known.values()]
        })
      }
      return next
    } catch (cause) {
      if (activeBot.current === targetBotId && activeThread.current === threadId) {
        setError(errorMessage(cause))
      }
      return null
    } finally {
      if (activeBot.current === targetBotId && activeThread.current === threadId) {
        setLoading(false)
      }
    }
  }, [])

  const loadConversations = useCallback(async (targetBotId: string, selectId?: string) => {
    setError(null)
    try {
      let list = await apiRequest<ConversationSummary[]>(
        `/api/bots/${encodeURIComponent(targetBotId)}/threads?archived=true`,
      )
      if (list.length === 0) {
        const created = await apiRequest<ChatThread>(
          `/api/bots/${encodeURIComponent(targetBotId)}/threads`,
          'POST',
          undefined,
          JSON.stringify({}),
        )
        list = [summaryOf(created)]
      }
      if (activeBot.current !== targetBotId) return list
      setConversations(list)
      const requested = selectId && list.some((conversation) => conversation.id === selectId) ? selectId : null
      const current = activeThread.current && list.some((conversation) => conversation.id === activeThread.current)
        ? activeThread.current
        : null
      const savedId = sessionStorage.getItem(`openbot.thread.${targetBotId}`)
      const saved = list.find((conversation) => conversation.id === savedId)?.id
      const nextId = requested
        ?? current
        ?? saved
        ?? list.find((conversation) => !conversation.archived)?.id
        ?? list[0].id
      if (nextId !== activeThread.current) {
        setActiveThreadId(nextId)
        activeThread.current = nextId
        streamed.current = null
        setThread(null)
        setActiveTurn(null)
        setEvents([])
        await loadThread(targetBotId, nextId)
      }
      return list
    } catch (cause) {
      if (activeBot.current === targetBotId) setError(errorMessage(cause))
      return []
    }
  }, [loadThread])

  useEffect(() => {
    setConversations([])
    setActiveThreadId(null)
    setStarting(false)
    activeThread.current = null
    streamed.current = null
    setThread(null)
    setActiveTurn(null)
    setEvents([])
    setError(null)
    if (botId) void loadConversations(botId)
  }, [botId, loadConversations])

  useEffect(() => {
    if (botId && thread?.botId === botId && thread.id === activeThreadId) {
      sessionStorage.setItem(`openbot.thread.${botId}`, thread.id)
    }
  }, [botId, thread?.botId, thread?.id, activeThreadId])

  useEffect(() => {
    if (!botId || !thread?.id || thread.botId !== botId) return
    const subscribedBotId = botId
    const subscribedThreadId = thread.id
    const source = new EventSource(
      `/api/bots/${encodeURIComponent(subscribedBotId)}/threads/${encodeURIComponent(subscribedThreadId)}/events?after=${thread.eventCursor}`,
    )

    function receive(event: MessageEvent<string>) {
      let next: AgentEvent
      try {
        next = JSON.parse(event.data) as AgentEvent
      } catch {
        return
      }
      if (activeBot.current !== subscribedBotId || activeThread.current !== subscribedThreadId) return
      if (streamed.current?.threadId === subscribedThreadId && next.id <= streamed.current.id) return
      streamed.current = { threadId: subscribedThreadId, id: next.id }
      setEvents((current) => current.some((item) => item.id === next.id) ? current : [...current, next])
      if (next.type === 'turn.started') {
        setActiveTurn((current) => current ?? {
          id: next.turnId,
          status: 'running',
          answerText: '',
          error: null,
          createdAt: next.createdAt,
          updatedAt: next.createdAt,
        })
      }
      if (next.type === 'assistant.delta') {
        const delta = stringValue(next.data.delta)
        setActiveTurn((current) => {
          const turn = current ?? {
            id: next.turnId,
            status: 'running' as const,
            answerText: '',
            error: null,
            createdAt: next.createdAt,
            updatedAt: next.createdAt,
          }
          return { ...turn, status: 'running', answerText: turn.answerText + delta, updatedAt: next.createdAt }
        })
      } else if (next.type === 'turn.failed') {
        const message = stringValue(next.data.message) || 'Agent 回复失败'
        setError(message)
        setActiveTurn(null)
        void loadThread(subscribedBotId, subscribedThreadId, false)
        void loadConversations(subscribedBotId, subscribedThreadId)
      } else if (next.type === 'automation.result') {
        void loadThread(subscribedBotId, subscribedThreadId, false)
      } else if (next.type === 'turn.completed' || next.type === 'turn.cancelled') {
        setActiveTurn(null)
        void loadThread(subscribedBotId, subscribedThreadId, false)
        void loadConversations(subscribedBotId, subscribedThreadId)
      }
    }

    source.addEventListener('agent', receive as EventListener)
    return () => {
      source.removeEventListener('agent', receive as EventListener)
      source.close()
    }
  }, [botId, loadConversations, loadThread, thread?.id])

  async function select(id: string) {
    if (!botId || id === activeThread.current) return
    activeThread.current = id
    setActiveThreadId(id)
    setStarting(false)
    streamed.current = null
    setThread(null)
    setActiveTurn(null)
    setEvents([])
    setError(null)
    await loadThread(botId, id)
  }

  async function create(input: NewConversation = {}): Promise<ChatThread> {
    if (!botId) throw new Error('请先选择一个 Bot')
    const created = await apiRequest<ChatThread>(
      `/api/bots/${encodeURIComponent(botId)}/threads`,
      'POST',
      undefined,
      JSON.stringify(input),
    )
    setConversations((current) => [summaryOf(created), ...current])
    activeThread.current = created.id
    setActiveThreadId(created.id)
    setStarting(false)
    streamed.current = null
    setThread(created)
    setActiveTurn(created.activeTurn)
    setEvents(created.events)
    return created
  }

  async function update(id: string, patch: ConversationPatch) {
    if (!botId) return
    const updated = await apiRequest<ConversationSummary>(
      `/api/bots/${encodeURIComponent(botId)}/threads/${encodeURIComponent(id)}`,
      'PATCH',
      undefined,
      JSON.stringify(patch),
    )
    const nextConversations = conversations.map((conversation) => conversation.id === id ? updated : conversation)
    setConversations(nextConversations)
    if (activeThread.current === id) {
      setThread((current) => current ? {
        ...current,
        title: updated.title,
        workspacePath: updated.workspacePath,
        archived: updated.archived,
        updatedAt: updated.updatedAt,
      } : current)
    }
    if (activeThread.current === id && updated.archived) {
      const next = nextConversations.find((conversation) => !conversation.archived)
      if (next) {
        await select(next.id)
      } else {
        await create()
      }
    }
  }

  async function setModel(id: string, modelId: string | null) {
    if (!botId) return
    const updated = await apiRequest<ChatThread>(
      `/api/bots/${encodeURIComponent(botId)}/threads/${encodeURIComponent(id)}/model`,
      'PUT',
      undefined,
      JSON.stringify({ modelId }),
    )
    if (activeBot.current !== botId) return
    setConversations((current) => current.map((conversation) =>
      conversation.id === id ? { ...conversation, modelId: updated.modelId } : conversation,
    ))
    if (activeThread.current === id) {
      setThread((current) => current?.id === id ? { ...current, modelId: updated.modelId } : current)
    }
  }

  async function remove(id: string) {
    if (!botId) return
    await apiRequest<boolean>(
      `/api/bots/${encodeURIComponent(botId)}/threads/${encodeURIComponent(id)}`,
      'DELETE',
    )
    const remaining = conversations.filter((conversation) => conversation.id !== id)
    setConversations(remaining)
    if (activeThread.current === id) {
      const nextId = remaining.find((conversation) => !conversation.archived)?.id ?? remaining[0]?.id ?? null
      if (nextId) {
        await select(nextId)
      } else {
        await create()
      }
    }
  }

  async function send(text: string, files: File[] = []): Promise<boolean> {
    if (!botId || !activeThreadId || (!text.trim() && !files.length) || starting || activeTurn?.status === 'running') return false
    const targetThreadId = activeThreadId
    let body: string | FormData = JSON.stringify({ text: text.trim() })
    if (files.length) {
      const form = new FormData()
      form.set('text', text.trim())
      for (const file of files) form.append('files', file)
      body = form
    }
    setStarting(true)
    setError(null)
    const pending: ChatMessage = {
      id: `pending-${Date.now()}`,
      role: 'user',
      kind: 'text',
      text: text.trim(),
      createdAt: Date.now(),
    }
    if (!files.length) {
      setThread((current) => current ? { ...current, messages: [...current.messages, pending] } : current)
    }
    try {
      await apiRequest<AgentTurn>(
        `/api/bots/${encodeURIComponent(botId)}/threads/${encodeURIComponent(targetThreadId)}/turns`,
        'POST',
        undefined,
        body,
      )
      if (activeBot.current === botId && activeThread.current === targetThreadId) {
        await loadThread(botId, targetThreadId, false)
        if (activeBot.current === botId && activeThread.current === targetThreadId) {
          void loadConversations(botId)
        }
      }
      return true
    } catch (cause) {
      if (activeBot.current === botId && activeThread.current === targetThreadId) {
        setError(errorMessage(cause))
        await loadThread(botId, targetThreadId, false)
      }
      return false
    } finally {
      if (activeBot.current === botId && activeThread.current === targetThreadId) setStarting(false)
    }
  }

  async function cancel() {
    if (!botId || !activeThreadId || !activeTurn || activeTurn.status !== 'running') return
    try {
      await apiRequest<AgentTurn>(
        `/api/bots/${encodeURIComponent(botId)}/threads/${encodeURIComponent(activeThreadId)}/turns/${encodeURIComponent(activeTurn.id)}/cancel`,
        'POST',
      )
    } catch (cause) {
      setError(errorMessage(cause))
    }
  }

  async function cancelDelegation(turnId: string) {
    if (!botId || !activeThreadId) return
    const threadId = activeThreadId
    try {
      await apiRequest<void>(
        `/api/bots/${encodeURIComponent(botId)}/threads/${encodeURIComponent(threadId)}/turns/${encodeURIComponent(turnId)}/delegation/cancel`,
        'POST',
      )
      await loadThread(botId, threadId, false)
    } catch (cause) {
      if (activeBot.current === botId && activeThread.current === threadId) setError(errorMessage(cause))
    }
  }

  async function decideApproval(requestId: string, allow: boolean) {
    if (!botId || !activeThreadId || !activeTurn) return
    try {
      await apiRequest<void>(
        `/api/bots/${encodeURIComponent(botId)}/threads/${encodeURIComponent(activeThreadId)}/turns/${encodeURIComponent(activeTurn.id)}/approval`,
        'POST',
        undefined,
        JSON.stringify({ requestId, allow }),
      )
    } catch (cause) {
      setError(errorMessage(cause))
    }
  }

  async function answerQuestion(turnId: string, requestId: string, answers: Record<string, string>) {
    if (!botId || !activeThreadId || activeTurn?.id !== turnId) {
      throw new Error('这条追问已失效')
    }
    await apiRequest<void>(
      `/api/bots/${encodeURIComponent(botId)}/threads/${encodeURIComponent(activeThreadId)}/turns/${encodeURIComponent(turnId)}/answer`,
      'POST',
      undefined,
      JSON.stringify({ requestId, answers }),
    )
  }

  async function retry(turnId: string, acknowledgeActivity: boolean): Promise<AgentTurn> {
    if (!botId || !activeThreadId) {
      throw new Error('请先选择一个对话')
    }
    const targetBotId = botId
    const targetThreadId = activeThreadId
    const next = await apiRequest<AgentTurn>(
      `/api/bots/${encodeURIComponent(targetBotId)}/threads/${encodeURIComponent(targetThreadId)}/turns/${encodeURIComponent(turnId)}/retry?acknowledgeActivity=${acknowledgeActivity}`,
      'POST',
    )
    if (activeBot.current === targetBotId && activeThread.current === targetThreadId) {
      setError(null)
      setActiveTurn(next)
      await loadThread(targetBotId, targetThreadId, false)
      void loadConversations(targetBotId, targetThreadId)
    }
    return next
  }

  const sending = starting || activeTurn?.status === 'running'
  return {
    conversations,
    activeThreadId,
    thread,
    loading,
    sending,
    activeTurn,
    events,
    error,
    select,
    create,
    update,
    setModel,
    remove,
    reload: async (threadId?: string) => {
      if (botId) await loadConversations(botId, threadId ?? activeThread.current ?? undefined)
    },
    send,
    cancel,
    cancelDelegation,
    decideApproval,
    answerQuestion,
    retry,
  }
}
