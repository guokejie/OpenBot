import { Fragment, useEffect, useRef, useState } from 'react'
import type { FormEvent, KeyboardEvent, ReactNode } from 'react'
import ConnectorDialog from './ConnectorDialog'
import BotAvatar from './BotAvatar'
import BotSettingsPanel from './BotSettingsPanel'
import AutomationInbox from './AutomationInbox'
import BotModelPicker from './BotModelPicker'
import CreateBotDialog from './CreateBotDialog'
import CreateChatMenu from './CreateChatMenu'
import ConversationDialog from './ConversationDialog'
import ConversationSwitcher from './ConversationSwitcher'
import DeleteBotDialog from './DeleteBotDialog'
import DeleteConversationDialog from './DeleteConversationDialog'
import DeleteRoomDialog from './DeleteRoomDialog'
import EditBotDialog from './EditBotDialog'
import MarkdownMessage from './MarkdownMessage'
import ProjectRoomView from './ProjectRoomView'
import RoomSettingsDialog from './RoomSettingsDialog'
import RoomMembersAvatar from './RoomMembersAvatar'
import { roomUrl, type ProjectRoom, type RoomSettings } from './projectRooms'
import { apiRequest, errorMessage } from './apiRequest'
import QuestionCard, { readQuestions } from './QuestionCard'
import SearchDialog, { type SearchHit } from './SearchDialog'
import SettingsDialog from './SettingsDialog'
import TurnDiagnosticsDialog from './TurnDiagnosticsDialog'
import TurnReceiptCard from './TurnReceiptCard'
import WorkspaceDialog from './WorkspaceDialog'
import { useConnectors } from './useConnectors'
import { useBots, type Bot } from './useBots'
import { messagePreview, useBotMessagePreviews, type BotMessagePreview } from './useBotMessagePreviews'
import {
  attachmentUrl,
  useChatThread,
  type AgentEvent,
  type ChatMessage,
  type ConversationSummary,
} from './useChatThread'

interface HealthResponse {
  code: number
  data: { status: string } | null
}

const attachmentAccept = '.txt,.md,.csv'
const attachmentMaxBytes = 25 * 1024 * 1024

function fileSize(bytes: number) {
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`
}

function UserAvatar({ className = '' }: { className?: string }) {
  return (
    <span aria-hidden="true" className={`grid shrink-0 place-items-center rounded-full bg-[#EFEFEC] font-semibold text-[#444641] ring-1 ring-[#d4d4cf] ${className}`}>
      KE
    </span>
  )
}

function useBackendHealth() {
  const [health, setHealth] = useState<'pending' | 'online' | 'offline'>('pending')

  useEffect(() => {
    const controller = new AbortController()

    async function checkHealth() {
      try {
        const response = await fetch('/api/health', { signal: controller.signal })
        if (!response.ok) {
          throw new Error('健康检查请求失败')
        }
        const result: HealthResponse = await response.json()
        setHealth(result?.code === 0 && result.data?.status === 'UP' ? 'online' : 'offline')
      } catch {
        if (!controller.signal.aborted) {
          setHealth('offline')
        }
      }
    }

    void checkHealth()
    return () => controller.abort()
  }, [])

  return health
}

const healthLabels = {
  pending: '正在连接后端',
  online: '后端已连接',
  offline: '后端未连接',
}

function looksLikeMarkdownDocument(text: string): boolean {
  return /(^|\n)(?: {0,3}(?:#{1,6}\s|>|[-*+]\s|\d+\.\s)|\s*```|\s*\|.+\|)/.test(text)
}

function sidebarTime(timestamp: number) {
  return new Intl.DateTimeFormat('zh-CN', {
    hour: '2-digit',
    minute: '2-digit',
    hour12: false,
  }).format(timestamp)
}

function BotChatLabel({ name, preview }: { name: string, preview?: BotMessagePreview | null }) {
  const timestamp = preview ? new Date(preview.createdAt) : null
  const text = preview ? preview.text.replace(/\s+/g, ' ').trim() || '消息' : preview === null ? '暂无消息' : ''
  return (
    <span className="min-w-0 flex-1">
      <span className="flex min-w-0 items-center gap-1.5">
        <span className="min-w-0 flex-1 truncate text-[12px] font-semibold">{name}</span>
        {timestamp && (
          <time dateTime={timestamp.toISOString()} title={timestamp.toLocaleString('zh-CN')} className="shrink-0 text-[10px] text-[#64665e]">
            {sidebarTime(timestamp.getTime())}
          </time>
        )}
      </span>
      <span title={preview ? text : undefined} className="mt-0.5 block truncate pr-11 text-[11px] text-[#64665e]">{text}</span>
    </span>
  )
}

export default function App() {
  const {
    bots,
    loading: botsLoading,
    error: botsError,
    reload: reloadBots,
    updateBot,
    replaceBot,
    createBot,
    setCoordinator,
    deleteBot,
  } = useBots()
  const [rooms, setRooms] = useState<ProjectRoom[]>([])
  const [roomListError, setRoomListError] = useState('')
  const roomListGeneration = useRef(0)
  const [activeRoomId, setActiveRoomId] = useState(() => sessionStorage.getItem('openbot.activeRoom') ?? '')
  const [roomEditor, setRoomEditor] = useState<ProjectRoom | 'new' | null>(null)
  const [activeBotId, setActiveBotId] = useState(() => sessionStorage.getItem('openbot.activeBot') ?? '')
  const [botSearchOpen, setBotSearchOpen] = useState(false)
  const [botQuery, setBotQuery] = useState('')
  const [createBotOpen, setCreateBotOpen] = useState(false)
  const [botMenuId, setBotMenuId] = useState<string | null>(null)
  const [roomMenuId, setRoomMenuId] = useState<string | null>(null)
  const [editBotId, setEditBotId] = useState<string | null>(null)
  const [editBotTab, setEditBotTab] = useState<'general' | 'advanced'>('general')
  const [deleteTarget, setDeleteTarget] = useState<Bot | null>(null)
  const [conversationDialog, setConversationDialog] = useState<'new' | ConversationSummary | null>(null)
  const [deleteConversation, setDeleteConversation] = useState<ConversationSummary | null>(null)
  const [deleteRoomTarget, setDeleteRoomTarget] = useState<ProjectRoom | null>(null)
  const [botActionError, setBotActionError] = useState<string | null>(null)
  const [draft, setDraft] = useState('')
  const [files, setFiles] = useState<File[]>([])
  const [fileError, setFileError] = useState('')
  const fileInputRef = useRef<HTMLInputElement>(null)
  const [sidebarOpen, setSidebarOpen] = useState(() => window.matchMedia('(min-width: 768px)').matches)
  const [connectorsOpen, setConnectorsOpen] = useState(false)
  const [settingsOpen, setSettingsOpen] = useState(false)
  const [settingsStartPage, setSettingsStartPage] = useState<'overview' | 'ai'>('overview')
  const [accountMenuOpen, setAccountMenuOpen] = useState(false)
  const [searchOpen, setSearchOpen] = useState(false)
  const [inboxOpen, setInboxOpen] = useState(false)
  const [diagnosticsTurnId, setDiagnosticsTurnId] = useState<string | null>(null)
  const [workspaceOpen, setWorkspaceOpen] = useState(false)
  const [pendingConversation, setPendingConversation] = useState<{ botId: string, threadId: string } | null>(null)
  const [pendingEditBotId, setPendingEditBotId] = useState<string | null>(null)
  const connectors = useConnectors()
  const connectionCount = connectors.accounts.filter((account) => account.status === 'ACTIVE').length
  const health = useBackendHealth()
  const messageListRef = useRef<HTMLDivElement>(null)
  const composerRef = useRef<HTMLTextAreaElement>(null)
  const sidebarToggleRef = useRef<HTMLButtonElement>(null)
  const accountMenuRef = useRef<HTMLDivElement>(null)
  const botSearchRef = useRef<HTMLInputElement>(null)
  const editBot = bots.find((bot) => bot.id === editBotId)
  const activeBot = bots.find((bot) => bot.id === activeBotId) ?? bots[0] ?? null
  const chat = useChatThread(activeBot?.id)
  const latestMessage = chat.thread?.messages.at(-1)
  const confirmedMessage = latestMessage?.id.startsWith('pending-')
    ? chat.thread?.messages.at(-2)
    : latestMessage
  const botMessagePreviews = useBotMessagePreviews(bots, sidebarOpen && !botsLoading, confirmedMessage?.id, chat.conversations)
  const openChatPreview = chat.thread?.botId === activeBot?.id && !chat.thread?.archived
    ? messagePreview(confirmedMessage)
    : null

  function previewForBot(botId: string) {
    const preview = botMessagePreviews[botId]
    return botId === activeBot?.id && openChatPreview && (!preview || openChatPreview.createdAt > preview.createdAt)
      ? openChatPreview
      : preview
  }
  const composerScope = `${activeBot?.id ?? ''}/${chat.activeThreadId ?? ''}`
  const composerScopeRef = useRef(composerScope)
  composerScopeRef.current = composerScope
  const canSendWithModel = Boolean(chat.thread?.modelId || (activeBot?.aiProviderId === 'codex' && activeBot.aiModel))
  const composerDisabled = chat.sending || !chat.activeThreadId || !canSendWithModel

  useEffect(() => {
    const request = new AbortController()
    const generation = roomListGeneration.current
    void apiRequest<ProjectRoom[]>('/api/rooms', 'GET', request.signal).then((result) => {
      if (request.signal.aborted || roomListGeneration.current !== generation) return
      setRooms(result)
      setActiveRoomId((current) => result.some((room) => room.id === current) ? current : '')
      setRoomListError('')
    }).catch((cause) => {
      if (!request.signal.aborted) {
        setActiveRoomId('')
        setRoomListError(errorMessage(cause))
      }
    })
    return () => request.abort()
  }, [health])

  useEffect(() => {
    sessionStorage.setItem('openbot.activeRoom', activeRoomId)
  }, [activeRoomId])

  function selectRoom(id: string) {
    setRoomMenuId(null)
    setActiveRoomId(id)
    if (!window.matchMedia('(min-width: 768px)').matches) setSidebarOpen(false)
  }

  async function saveRoom(input: RoomSettings) {
    if (!roomEditor) return
    const path = roomEditor === 'new' ? '/api/rooms' : roomUrl(roomEditor.id)
    const saved = await apiRequest<ProjectRoom>(path, roomEditor === 'new' ? 'POST' : 'PUT', undefined, JSON.stringify(input))
    roomListGeneration.current++
    setRooms((current) => [saved, ...current.filter((room) => room.id !== saved.id)])
    setRoomEditor(null)
    selectRoom(saved.id)
  }

  async function deleteRoom(room: ProjectRoom) {
    await apiRequest<boolean>(roomUrl(room.id), 'DELETE')
    setRooms((current) => current.filter((candidate) => candidate.id !== room.id))
    if (activeRoomId === room.id) setActiveRoomId('')
    setRoomMenuId(null)
  }

  useEffect(() => {
    setDraft('')
    setFiles([])
    setFileError('')
  }, [composerScope])

  const currentMessages = chat.thread?.messages ?? []
  const recentWorkspaces = [...new Set(
    chat.conversations
      .map((conversation) => conversation.workspacePath)
      .filter((path): path is string => Boolean(path)),
  )]
  const normalizedBotQuery = botQuery.trim().toLowerCase()
  const filteredBots = normalizedBotQuery
    ? bots.filter((bot) => [bot.name, bot.description, bot.soul, bot.aiProviderId ?? '', bot.aiModel ?? '']
      .join(' ')
      .toLowerCase()
      .includes(normalizedBotQuery))
    : bots
  const filteredRooms = normalizedBotQuery
    ? rooms.filter((room) => room.name.toLowerCase().includes(normalizedBotQuery))
    : rooms

  useEffect(() => {
    if (activeBot && activeBot.id === activeBotId) sessionStorage.setItem('openbot.activeBot', activeBotId)
  }, [activeBot, activeBotId])

  useEffect(() => {
    function openSearch(event: globalThis.KeyboardEvent) {
      if ((event.metaKey || event.ctrlKey) && event.key.toLowerCase() === 'k') {
        event.preventDefault()
        setSearchOpen(true)
      }
    }
    document.addEventListener('keydown', openSearch)
    return () => document.removeEventListener('keydown', openSearch)
  }, [])

  useEffect(() => {
    if (!pendingConversation || activeBot?.id !== pendingConversation.botId) return
    if (chat.conversations.some((conversation) => conversation.id === pendingConversation.threadId)) {
      if (chat.activeThreadId !== pendingConversation.threadId) {
        void chat.select(pendingConversation.threadId)
      }
      setPendingConversation(null)
    }
  }, [activeBot?.id, chat.activeThreadId, chat.conversations, pendingConversation])

  useEffect(() => {
    if (!pendingEditBotId || activeBot?.id !== pendingEditBotId) return
    setPendingEditBotId(null)
    setEditBotTab('advanced')
    setEditBotId(activeBot.id)
  }, [activeBot, pendingEditBotId])

  useEffect(() => {
    if (bots.length && !bots.some((bot) => bot.id === activeBotId)) {
      setActiveBotId(bots[0].id)
    }
  }, [bots, activeBotId])

  useEffect(() => {
    const list = messageListRef.current
    if (list) list.scrollTop = currentMessages.length > 0 ? list.scrollHeight : 0
  }, [activeBotId, currentMessages.length, chat.events.length, chat.activeTurn?.answerText.length, chat.sending])

  useEffect(() => {
    if (botSearchOpen) window.requestAnimationFrame(() => botSearchRef.current?.focus())
  }, [botSearchOpen])

  useEffect(() => {
    if (!accountMenuOpen) {
      return
    }

    function closeOnOutsidePress(event: PointerEvent) {
      if (event.target instanceof Node && !accountMenuRef.current?.contains(event.target)) {
        setAccountMenuOpen(false)
      }
    }

    function closeOnEscape(event: globalThis.KeyboardEvent) {
      if (event.key === 'Escape') {
        setAccountMenuOpen(false)
      }
    }

    document.addEventListener('pointerdown', closeOnOutsidePress)
    document.addEventListener('keydown', closeOnEscape)
    return () => {
      document.removeEventListener('pointerdown', closeOnOutsidePress)
      document.removeEventListener('keydown', closeOnEscape)
    }
  }, [accountMenuOpen])

  useEffect(() => {
    if (!botMenuId) return
    const closeOutside = (event: PointerEvent) => {
      if (!(event.target instanceof Element) || !event.target.closest('[data-bot-actions]')) {
        setBotMenuId(null)
      }
    }
    const closeEscape = (event: globalThis.KeyboardEvent) => {
      if (event.key === 'Escape') setBotMenuId(null)
    }
    document.addEventListener('pointerdown', closeOutside)
    document.addEventListener('keydown', closeEscape)
    return () => {
      document.removeEventListener('pointerdown', closeOutside)
      document.removeEventListener('keydown', closeEscape)
    }
  }, [botMenuId])

  function openConnectors() {
    setConnectorsOpen(true)
    void connectors.refresh()
  }

  function openSettings(page: 'overview' | 'ai' = 'overview') {
    setSettingsStartPage(page)
    setSettingsOpen(true)
  }

  function openSearchHit(hit: SearchHit) {
    setSearchOpen(false)
    setAccountMenuOpen(false)
    if (hit.type === 'memory' || hit.type === 'skill') {
      setPendingEditBotId(hit.botId)
      setEditBotTab('advanced')
      if (hit.botId !== activeBotId) setActiveBotId(hit.botId)
      return
    }
    if (!hit.threadId) {
      setActiveBotId(hit.botId)
      return
    }
    openConversation(hit.botId, hit.threadId)
  }

  function openConversation(botId: string, threadId: string) {
    setActiveRoomId('')
    sessionStorage.setItem(`openbot.thread.${botId}`, threadId)
    if (activeBot?.id === botId) {
      setPendingConversation(null)
      void chat.reload(threadId)
    } else {
      setPendingConversation({ botId, threadId })
      setActiveBotId(botId)
    }
    if (!window.matchMedia('(min-width: 768px)').matches) setSidebarOpen(false)
  }

  function selectBot(id: string) {
    setRoomMenuId(null)
    setActiveRoomId('')
    if (id !== activeBotId) {
      setActiveBotId(id)
      setDraft('')
    }
    if (!window.matchMedia('(min-width: 768px)').matches) {
      setSidebarOpen(false)
      sidebarToggleRef.current?.focus()
    }
  }

  function addFiles(picked: FileList) {
    if (composerDisabled || !picked.length) return
    const supported = Array.from(picked).filter((file) =>
      /\.(txt|md|csv)$/i.test(file.name) && !/[\\/:]/.test(file.name) && !file.name.startsWith('.'),
    )
    const combined = [...files, ...supported]
    if (combined.length > 10 || combined.reduce((total, file) => total + file.size, 0) > attachmentMaxBytes) {
      setFileError('一次最多发送 10 个附件，总大小不能超过 25 MB。')
      return
    }
    setFiles(combined)
    setFileError(supported.length === picked.length ? '' : '仅支持 .txt、.md、.csv 文件。')
  }

  async function sendMessage(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const content = draft.trim()
    if (composerDisabled || (!content && !files.length)) return
    setFileError('')
    const sent = await chat.send(content, files)
    if (composerScopeRef.current !== composerScope) return
    if (sent) {
      setDraft('')
      setFiles([])
    }
    composerRef.current?.focus()
  }

  function handleComposerKeyDown(event: KeyboardEvent<HTMLTextAreaElement>) {
    if (event.key === 'Enter' && !event.shiftKey && !event.nativeEvent.isComposing && event.keyCode !== 229) {
      event.preventDefault()
      event.currentTarget.form?.requestSubmit()
    }
  }

  function renderMessage(message: ChatMessage) {
    if (!activeBot) return null
    const isUser = message.role === 'user'
    const threadId = chat.thread?.id
    const sourceThreadId = message.sourceThreadId

    return (
      <li key={message.id} className={`flex items-start gap-2.5 ${isUser ? 'justify-end' : ''}`}>
        {!isUser && <BotAvatar bot={activeBot} crowned={activeBot.coordinator} className="size-6 text-[13px]" />}
        <div className={`min-w-0 ${isUser ? 'max-w-[80%]' : 'max-w-[calc(100%-2.2rem)] md:pr-9'}`}>
          {!isUser && <p className="mb-1 text-[11px] text-[#605f58]">{activeBot.name}</p>}
          {message.kind === 'automation_result' ? (
            <div className="max-w-full rounded-[15px] rounded-tl-[5px] border border-[#deded7] bg-[#fffefa] px-3 py-2.5">
              <p className="text-[11px] font-semibold text-[#526047]">自动化结果</p>
              <p className="mt-1 whitespace-pre-wrap wrap-anywhere text-[13px] leading-relaxed">{message.text}</p>
              {sourceThreadId && (
                <button
                  type="button"
                  onClick={() => openConversation(activeBot.id, sourceThreadId)}
                  className="mt-2 rounded text-[12px] font-medium text-[#465f3b] underline underline-offset-2"
                >
                  查看本次运行
                </button>
              )}
            </div>
          ) : message.text && (isUser ? (
            <p className="w-fit whitespace-pre-wrap wrap-anywhere rounded-[15px] rounded-tr-[5px] bg-[#EFEFEC] px-3 py-2 text-[13px] leading-[1.55]">
              <span className="sr-only">你说：</span>
              {message.text}
            </p>
          ) : (
            <div className={`${looksLikeMarkdownDocument(message.text) ? 'w-full' : 'w-fit'} max-w-full rounded-[15px] rounded-tl-[5px] bg-[#EFEFEC] px-3 py-2 text-[13px] leading-[1.55] text-[#292b25]`}>
              <MarkdownMessage text={message.text} />
            </div>
          ))}
          {threadId && !!message.attachments?.length && (
            <ul className={`space-y-1.5 ${message.text ? 'mt-1.5' : ''}`}>
              {message.attachments.map((file) => (
                <li key={file.id}>
                  <a
                    className="flex w-fit max-w-full items-center gap-2 rounded-lg border border-[#deded9] bg-[#fffefa] px-2.5 py-1.5 text-[12px] text-[#444641] hover:bg-[#efefe9]"
                    href={attachmentUrl(activeBot.id, threadId, message.id, file.id)}
                    download={file.name}
                    aria-label={`下载 ${file.name}`}
                  >
                    <span aria-hidden="true">↓</span>
                    <span className="min-w-0 truncate" title={file.name}>{file.name}</span>
                    <span className="shrink-0 text-[10px] text-[#71736a]">{fileSize(file.size)}</span>
                  </a>
                </li>
              ))}
            </ul>
          )}
        </div>
        {isUser && <UserAvatar className="mt-0.5 size-6 text-[9px]" />}
      </li>
    )
  }

  function eventString(event: AgentEvent, key: string): string {
    const value = event.data[key]
    return typeof value === 'string' ? value : ''
  }

  function renderEvent(event: AgentEvent, resolved?: AgentEvent): ReactNode {
    if (event.type === 'delegation.started') {
      const threadId = eventString(event, 'threadId')
      const botId = eventString(event, 'botId')
      const finished = chat.events.find((candidate) =>
        candidate.type === 'delegation.finished'
        && candidate.turnId === event.turnId
        && candidate.data.threadId === threadId,
      )
      const running = chat.events.filter((candidate) =>
        candidate.type === 'delegation.running'
        && candidate.turnId === event.turnId
        && candidate.data.threadId === threadId,
      ).at(-1)
      const review = chat.events.find((candidate) =>
        candidate.type === 'delegation.review_finished' && candidate.turnId === event.turnId,
      )
      const isBackground = Boolean(eventString(event, 'task'))
      const first = chat.events.find((candidate) =>
        candidate.type === 'delegation.started' && candidate.turnId === event.turnId,
      )?.id === event.id
      const status = finished?.data.status
      const labels: Record<string, string> = { completed: '已返回结果', failed: '执行失败', cancelled: '已停止' }
      const pending = isBackground || event.turnId === chat.activeTurn?.id
      const phase = running?.data.resumed === true ? '重启后继续'
        : running ? '执行中'
          : isBackground ? '已排队' : '等待子 Bot 返回'
      const label = typeof status === 'string' ? labels[status] : pending ? phase : '已中断'
      const error = finished ? eventString(finished, 'error') : ''
      const answer = finished ? eventString(finished, 'answer') : ''
      return (
        <li className="rounded-lg border border-[#deded9] bg-[#EFEFEC] px-3 py-2 text-[12px] text-[#3f423a]">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <span className="font-medium">已委派给 {eventString(event, 'botName')} · {label}</span>
            <div className="flex gap-3">
              {botId && threadId && (
                <button type="button" onClick={() => openConversation(botId, threadId)} className="text-[#465f3b] underline underline-offset-2">
                  查看子会话
                </button>
              )}
              {first && isBackground && !review && (
                <button type="button" onClick={() => void chat.cancelDelegation(event.turnId)} className="text-[#8d3e35] underline underline-offset-2">
                  停止委派
                </button>
              )}
            </div>
          </div>
          {answer && (
            <details className="mt-2">
              <summary className="cursor-pointer">查看返回内容</summary>
              <p className="mt-1 whitespace-pre-wrap break-words">{answer}</p>
            </details>
          )}
          {first && review?.data.status === 'failed' && (
            <p className="mt-1 break-words text-[#8d3e35]">自动汇总失败 · {eventString(review, 'error')}</p>
          )}
          {error && <p className="mt-1 break-words text-[#8d3e35]">{error}</p>}
        </li>
      )
    }

    if (event.type === 'tool.started') {
      const completed = chat.events.find((candidate) =>
        candidate.type === 'tool.completed'
        && candidate.turnId === event.turnId
        && candidate.data.itemId === event.data.itemId,
      )
      const live = event.turnId === chat.activeTurn?.id
      const status = completed
        ? completed.data.ok === false ? '失败' : '完成'
        : live ? '运行中' : '已中断'
      const summary = eventString(event, 'summary')
      return (
        <li className="flex items-start gap-2 rounded-lg border border-[#deded9] bg-[#EFEFEC] px-3 py-2 text-[11px] text-[#5f6259]">
          <span aria-hidden="true" className={`mt-1 size-1.5 shrink-0 rounded-full ${!completed && live ? 'animate-pulse bg-[#8b9480]' : completed?.data.ok === false ? 'bg-[#a45b50]' : !completed ? 'bg-[#9a9b91]' : 'bg-[#58713b]'}`} />
          <div className="min-w-0 flex-1">
            <p className="line-clamp-2 font-medium text-[#3f423a]">{eventString(event, 'tool') || 'Agent 工具'}</p>
            {summary && <p className="mt-0.5 line-clamp-2 text-[#777a70]">{summary}</p>}
          </div>
          <span className="shrink-0 text-[10px] text-[#85877e]">{status}</span>
        </li>
      )
    }

    if (event.type === 'question.requested') {
      const requestId = eventString(event, 'requestId')
      const questions = readQuestions(event.data.questions)
      if (!requestId || !questions.length) return null
      return (
        <QuestionCard
          requestId={requestId}
          questions={questions}
          live={event.turnId === chat.activeTurn?.id}
          resolved={resolved ? resolved.data.answers as Record<string, string> : undefined}
          onAnswer={(answers) => chat.answerQuestion(event.turnId, requestId, answers)}
        />
      )
    }

    if (event.type === 'approval.requested') {
      const requestId = eventString(event, 'requestId')
      const allowed = resolved?.data.allow === true
      const live = event.turnId === chat.activeTurn?.id
      return (
        <li className="rounded-xl border border-[#ddceb0] bg-[#fffaf0] p-3">
          <p className="text-[12px] font-semibold text-[#554727]">需要你的许可</p>
          <p className="mt-1 whitespace-pre-wrap break-words text-[12px] leading-5 text-[#655c49]">
            {eventString(event, 'summary') || eventString(event, 'tool') || 'Agent 想执行一个受保护的操作。'}
          </p>
          {resolved ? (
            <p className={`mt-2 text-[11px] font-medium ${allowed ? 'text-[#4f6b43]' : 'text-[#8d3e35]'}`}>
              {allowed ? '已允许' : '已拒绝'}
            </p>
          ) : !live ? (
            <p className="mt-2 text-[11px] font-medium text-[#8d8170]">回合已结束，这个请求已失效</p>
          ) : (
            <div className="mt-2.5 flex justify-end gap-2">
              <button
                type="button"
                onClick={() => void chat.decideApproval(requestId, false)}
                className="rounded-lg border border-[#d9d2c2] bg-white px-3 py-1.5 text-[11px] font-medium text-[#6a6255] hover:bg-[#f7f2e8]"
              >
                拒绝
              </button>
              <button
                type="button"
                onClick={() => void chat.decideApproval(requestId, true)}
                className="rounded-lg bg-[#66552f] px-3 py-1.5 text-[11px] font-medium text-white hover:bg-[#554523]"
              >
                允许
              </button>
            </div>
          )}
        </li>
      )
    }

    if (event.type === 'turn.failed') {
      return (
        <li role="alert" className="rounded-lg border border-[#ead4cf] bg-[#fff7f4] px-3 py-2 text-[12px] leading-5 text-[#8d3e35]">
          {eventString(event, 'message') || 'Agent 回合失败'}
        </li>
      )
    }

    if (event.type === 'turn.context_rebuilt') {
      return <li role="status" className="pl-8.5 text-[11px] text-[#777a70]">{eventString(event, 'message')}</li>
    }

    if (event.type === 'turn.cancelled') {
      return <li className="pl-8.5 text-[11px] text-[#777a70]">已停止这个回合</li>
    }
    return null
  }

  const requestResolutions = new Map<string, AgentEvent>()
  for (const event of chat.events) {
    if ((event.type === 'approval.resolved' || event.type === 'question.resolved') && typeof event.data.requestId === 'string') {
      requestResolutions.set(event.data.requestId, event)
    }
  }
  const timeline: Array<{ key: string, createdAt: number, node: ReactNode }> = currentMessages.map((message) => ({
    key: `message-${message.id}`,
    createdAt: message.createdAt,
    node: renderMessage(message),
  }))
  const receiptsByTurn = new Map((chat.thread?.receipts ?? []).map((receipt) => [receipt.id, receipt]))
  const terminalEventTimes = new Map<string, number>()
  for (const event of chat.events) {
    if (event.type === 'tool.started' || event.type === 'turn.context_rebuilt' || event.type === 'delegation.started') {
      timeline.push({
        key: `event-${event.id}`,
        createdAt: event.createdAt,
        node: renderEvent(event),
      })
    } else if (event.type === 'approval.requested' || event.type === 'question.requested') {
      const requestId = eventString(event, 'requestId')
      timeline.push({
        key: `event-${event.id}`,
        createdAt: event.createdAt,
        node: renderEvent(event, requestResolutions.get(requestId)),
      })
    } else if (event.type === 'turn.completed' || event.type === 'turn.failed' || event.type === 'turn.cancelled') {
      if (receiptsByTurn.has(event.turnId)) {
        terminalEventTimes.set(event.turnId, event.createdAt)
        continue
      }
      timeline.push({
        key: `event-${event.id}`,
        createdAt: event.createdAt,
        node: renderEvent(event),
      })
    }
  }
  for (const receipt of receiptsByTurn.values()) {
    if (receipt.status === 'running') continue
    timeline.push({
      key: `receipt-${receipt.id}`,
      createdAt: terminalEventTimes.get(receipt.id) ?? receipt.updatedAt,
      node: (
        <TurnReceiptCard
          receipt={receipt}
          onRetry={async (turnId, acknowledgeActivity) => {
            await chat.retry(turnId, acknowledgeActivity)
          }}
          onDiagnostics={setDiagnosticsTurnId}
          onOpenWorkspace={() => setWorkspaceOpen(true)}
        />
      ),
    })
  }
  timeline.sort((left, right) => left.createdAt - right.createdAt)
  const activeHasActivity = chat.events.some((event) =>
    event.turnId === chat.activeTurn?.id && (
      event.type === 'tool.started'
      || (event.type === 'question.requested' && !requestResolutions.has(eventString(event, 'requestId')))
    ),
  )

  if (botsLoading && bots.length === 0) {
    return (
      <div className="grid h-full place-items-center bg-[#e9e9e7] text-[13px] text-[#62655b]">
        正在加载 Bot…
      </div>
    )
  }

  if (botsError && bots.length === 0) {
    return (
      <div className="grid h-full place-items-center bg-[#e9e9e7] p-6">
        <div className="max-w-[420px] rounded-xl border border-[#deded7] bg-[#fffefa] p-5 text-center">
          <p className="text-[14px] font-semibold">无法加载 Bot</p>
          <p className="mt-2 text-[12px] leading-5 text-[#8d3e35]">{botsError}</p>
          <button type="button" onClick={() => void reloadBots()} className="mt-4 rounded-lg bg-[#46552c] px-4 py-2 text-[12px] font-medium text-white">
            重试
          </button>
        </div>
      </div>
    )
  }

  return (
    <div className="flex h-full min-h-0 gap-0 overflow-hidden bg-[#e9e9e7] text-[#292b25] md:gap-1 md:p-1.5">
      {sidebarOpen && (
        <>
          <button type="button" aria-label="关闭 Bot 列表" onClick={() => setSidebarOpen(false)} className="fixed inset-0 z-10 bg-black/15 md:hidden" />
          <aside id="bot-sidebar" aria-label="工作区" className="fixed inset-y-0 left-0 z-20 flex w-[204px] shrink-0 flex-col bg-[#e9e9e7] px-2 pb-2 pt-3 md:static md:z-auto md:w-[194px] md:pt-2">
            <div className="flex items-center gap-2.5 px-2 py-2">
              <img
                src={`${import.meta.env.BASE_URL}icons/openbot.png`}
                alt=""
                width={28}
                height={28}
                className="size-7 shrink-0 rounded-lg"
              />
              <span className="min-w-0 flex-1 truncate text-[13px] font-semibold tracking-tight">OpenBot 工作区</span>
            </div>
            <button
              type="button"
              onClick={() => setInboxOpen(true)}
              className="mx-1 mt-1 flex items-center gap-2 rounded-lg px-2 py-1.5 text-left text-[12px] font-medium text-[#444641] hover:bg-[#ddded8]"
            >
              <svg viewBox="0 0 20 20" className="size-4 shrink-0" fill="none" stroke="currentColor" strokeWidth="1.5" aria-hidden="true">
                <path d="M3.5 10.5 6 5h8l2.5 5.5V15H3.5z M3.5 10.5h4l1 2h3l1-2h4" strokeLinejoin="round" />
              </svg>
              自动化收件箱
            </button>

            <nav aria-label="Bot 列表" className="mt-4 min-h-0 flex-1 overflow-y-auto overscroll-contain">
              {roomListError && <p role="status" className="px-2 pb-2 text-[11px] text-[#8d3e35]">{roomListError}</p>}
              <div className="mb-1.5 flex items-center justify-between px-2">
                <h2 className="text-[11px] font-medium text-[#686a61]">Bot</h2>
                <div className="flex items-center gap-0.5">
                  <button
                    type="button"
                    aria-label={botSearchOpen ? '关闭搜索' : '搜索 Bot 和群聊'}
                    title={botSearchOpen ? '关闭搜索' : '搜索'}
                    aria-expanded={botSearchOpen}
                    aria-controls="bot-search"
                    onClick={() => {
                      if (botSearchOpen) setBotQuery('')
                      setBotSearchOpen((open) => !open)
                    }}
                    className="grid size-6 place-items-center rounded-md text-[#666960] hover:bg-[#e5e5e1] hover:text-[#31342d]"
                  >
                    <svg viewBox="0 0 20 20" className="size-3.5" fill="none" stroke="currentColor" strokeWidth="1.7" aria-hidden="true">
                      <circle cx="8.5" cy="8.5" r="5.2" />
                      <path d="m12.4 12.4 3.7 3.7" strokeLinecap="round" />
                    </svg>
                  </button>
                  <CreateChatMenu onCreateBot={() => setCreateBotOpen(true)} onCreateRoom={() => setRoomEditor('new')} />
                </div>
              </div>
              {botSearchOpen && (
                <label id="bot-search" className="mx-1 mb-2 flex h-8 items-center gap-1.5 rounded-lg border border-[#d7d7d2] bg-[#EFEFEC] px-2 focus-within:border-[#a6a6a0]">
                  <svg viewBox="0 0 20 20" className="size-3 shrink-0 text-[#85877e]" fill="none" stroke="currentColor" strokeWidth="1.8" aria-hidden="true">
                    <circle cx="8.5" cy="8.5" r="5.2" />
                    <path d="m12.4 12.4 3.7 3.7" strokeLinecap="round" />
                  </svg>
                  <input
                    ref={botSearchRef}
                    type="search"
                    value={botQuery}
                    onChange={(event) => setBotQuery(event.target.value)}
                    onKeyDown={(event) => {
                      if (event.key === 'Escape') {
                        setBotQuery('')
                        setBotSearchOpen(false)
                      }
                    }}
                    aria-label="搜索 Bot 和群聊"
                    placeholder="搜索 Bot 和群聊"
                    className="min-w-0 flex-1 bg-transparent text-[11px] outline-none placeholder:text-[#8a8c83]"
                  />
                </label>
              )}
              {botActionError && (
                <p role="alert" className="mx-1 mb-2 rounded-lg bg-[#fff0eb] px-2 py-1.5 text-[11px] leading-4 text-[#8d3e35]">
                  {botActionError}
                </p>
              )}
              <ul className="space-y-1">
                {filteredBots.map((bot) => (
                  <li key={bot.id} data-bot-actions className="relative">
                    <button
                      type="button"
                      aria-current={!activeRoomId && bot.id === activeBotId ? 'true' : undefined}
                      onClick={() => selectBot(bot.id)}
                      className="flex w-full items-center gap-2 rounded-[11px] px-2 py-2.5 text-left transition-colors hover:bg-[#e8e8e4] aria-[current=true]:bg-[#e4e4e0]"
                    >
                      <BotAvatar bot={bot} crowned={bot.coordinator} className="size-8 text-base" />
                      <BotChatLabel name={bot.name} preview={previewForBot(bot.id)} />
                    </button>
                    <div className="absolute right-1 bottom-1.5 flex items-center gap-0.5 rounded-md bg-[#e1e2da]/90 px-0.5 aria-[current=true]:bg-transparent">
                      <button
                        type="button"
                        aria-label={bot.pinned ? `取消置顶 ${bot.name}` : `置顶 ${bot.name}`}
                        title={bot.pinned ? '取消置顶' : '置顶'}
                        aria-pressed={bot.pinned}
                        onClick={() => {
                          setBotActionError(null)
                          void updateBot(bot.id, { pinned: !bot.pinned }).catch((cause) => {
                            setBotActionError(cause instanceof Error ? cause.message : String(cause))
                          })
                        }}
                        className={`grid size-5 place-items-center rounded hover:bg-[#deded9] ${bot.pinned ? 'text-[#444641]' : 'text-[#74776d]'}`}
                      >
                        <svg viewBox="0 0 20 20" className="size-3" fill={bot.pinned ? 'currentColor' : 'none'} stroke="currentColor" strokeWidth="1.5" aria-hidden="true">
                          <path d="M7 3h6l-1 5 2 2v1H6v-1l2-2-1-5Z" strokeLinejoin="round" />
                          <path d="M10 11v6" strokeLinecap="round" />
                        </svg>
                      </button>
                      <button
                        type="button"
                        aria-label={`${bot.name} 的更多操作`}
                        title="更多"
                        aria-haspopup="menu"
                        aria-expanded={botMenuId === bot.id}
                        onClick={() => setBotMenuId((current) => current === bot.id ? null : bot.id)}
                        className="grid size-5 place-items-center rounded text-[#74776d] hover:bg-[#deded9] hover:text-[#34372f]"
                      >
                        <svg viewBox="0 0 20 20" className="size-3.5" fill="currentColor" aria-hidden="true">
                          <circle cx="4" cy="10" r="1.4" />
                          <circle cx="10" cy="10" r="1.4" />
                          <circle cx="16" cy="10" r="1.4" />
                        </svg>
                      </button>
                    </div>
                    {botMenuId === bot.id && (
                      <div
                        role="menu"
                        aria-label={`${bot.name} 的更多操作`}
                        className="absolute top-8 right-1 z-50 w-[176px] overflow-hidden rounded-xl border border-[#deded7] bg-[#fffefa] p-1 text-[#292b25] shadow-[0_10px_28px_#24251c30]"
                      >
                        <button
                          type="button"
                          role="menuitem"
                          onClick={() => {
                            setBotMenuId(null)
                            setBotActionError(null)
                            void updateBot(bot.id, { pinned: !bot.pinned })
                              .catch((cause) => setBotActionError(cause instanceof Error ? cause.message : String(cause)))
                          }}
                          className="flex w-full items-center gap-2 rounded-lg px-2.5 py-2 text-left text-[12px] hover:bg-[#efefe9]"
                        >
                          <svg viewBox="0 0 20 20" className="size-3.5 shrink-0" fill={bot.pinned ? 'currentColor' : 'none'} stroke="currentColor" strokeWidth="1.5" aria-hidden="true">
                            <path d="M7 3h6l-1 5 2 2v1H6v-1l2-2-1-5Z" strokeLinejoin="round" />
                            <path d="M10 11v6" strokeLinecap="round" />
                          </svg>
                          {bot.pinned ? '取消固定' : '固定 Bot'}
                        </button>
                        <button
                          type="button"
                          role="menuitem"
                          onClick={() => {
                            setBotMenuId(null)
                            setBotActionError(null)
                            void setCoordinator(bot.id, !bot.coordinator)
                              .catch((cause) => setBotActionError(cause instanceof Error ? cause.message : String(cause)))
                          }}
                          className="flex w-full items-center gap-2 rounded-lg px-2.5 py-2 text-left text-[12px] hover:bg-[#efefe9]"
                        >
                          <svg viewBox="0 0 20 20" className="size-3.5 shrink-0" fill="none" stroke="currentColor" strokeWidth="1.5" aria-hidden="true">
                            <path d="M10 8v3m-5 3v-3h10v3" />
                            <rect x="7" y="3" width="6" height="5" rx="1" />
                            <rect x="3" y="14" width="4" height="3" rx="1" />
                            <rect x="13" y="14" width="4" height="3" rx="1" />
                          </svg>
                          {bot.coordinator ? '取消主 Bot' : '设为主 Bot'}
                        </button>
                        <button
                          type="button"
                          role="menuitem"
                          onClick={() => {
                            setBotMenuId(null)
                            setEditBotTab('general')
                            setEditBotId(bot.id)
                          }}
                          className="flex w-full items-center gap-2 rounded-lg px-2.5 py-2 text-left text-[12px] hover:bg-[#efefe9]"
                        >
                          <svg viewBox="0 0 20 20" className="size-3.5 shrink-0" fill="none" stroke="currentColor" strokeWidth="1.5" aria-hidden="true">
                            <path d="m4 14 1-4 8-8 5 5-8 8-4 1-2-2Z" strokeLinejoin="round" />
                            <path d="m11 4 5 5" />
                          </svg>
                          编辑 Bot
                        </button>
                        <button
                          type="button"
                          role="menuitem"
                          onClick={() => {
                            setBotMenuId(null)
                            setDeleteTarget(bot)
                          }}
                          className="flex w-full items-center gap-2 rounded-lg px-2.5 py-2 text-left text-[12px] text-[#9b332a] hover:bg-[#fff0eb]"
                        >
                          <svg viewBox="0 0 20 20" className="size-3.5 shrink-0" fill="none" stroke="currentColor" strokeWidth="1.5" aria-hidden="true">
                            <path d="M4 6h12M8 3h4l1 3H7l1-3ZM6 6l.6 11h6.8L14 6" strokeLinejoin="round" />
                          </svg>
                          删除 Bot
                        </button>
                      </div>
                    )}
                  </li>
                ))}
                {filteredRooms.map((room) => (
                  <li key={`room-${room.id}`} className="relative">
                    <div className={`group/room flex items-center rounded-[11px] pr-1 transition-colors ${
                      activeRoomId === room.id ? 'bg-[#e4e4e0]' : 'hover:bg-[#e8e8e4]'
                    }`}>
                      <button
                        type="button"
                        aria-current={activeRoomId === room.id ? 'true' : undefined}
                        aria-label={`打开群聊 ${room.name}`}
                        onClick={() => selectRoom(room.id)}
                        className="flex min-w-0 flex-1 items-center gap-2 py-2 pl-2 text-left"
                      >
                        <RoomMembersAvatar room={room} bots={bots} />
                        <span className="min-w-0 flex-1">
                          <span className="flex min-w-0 items-center gap-1.5">
                            <span className="min-w-0 flex-1 truncate text-[12px] font-semibold">{room.name}</span>
                            <time dateTime={new Date(room.updatedAt).toISOString()} className="shrink-0 text-[10px] text-[#95968f]">
                              {sidebarTime(room.updatedAt)}
                            </time>
                          </span>
                          <span className="mt-0.5 block truncate text-[11px] text-[#64665e]">{room.memberIds.length} 个 Bot</span>
                        </span>
                      </button>
                      <button
                        type="button"
                        aria-label={`${room.name} 的更多操作`}
                        title="更多"
                        aria-haspopup="menu"
                        aria-expanded={roomMenuId === room.id}
                        onClick={() => setRoomMenuId((current) => current === room.id ? null : room.id)}
                        className="grid size-6 shrink-0 place-items-center rounded-md text-[#74776d] hover:bg-[#deded9] hover:text-[#34372f]"
                      >
                        <svg viewBox="0 0 20 20" className="size-3.5" fill="currentColor" aria-hidden="true">
                          <circle cx="4" cy="10" r="1.4" />
                          <circle cx="10" cy="10" r="1.4" />
                          <circle cx="16" cy="10" r="1.4" />
                        </svg>
                      </button>
                    </div>
                    {roomMenuId === room.id && (
                      <div role="menu" aria-label={`${room.name} 的更多操作`}
                        className="absolute top-10 right-0 z-50 w-[142px] rounded-xl border border-[#deded7] bg-[#fffefa] p-1 text-[#292b25] shadow-[0_10px_28px_#24251c30]">
                        <button type="button" role="menuitem"
                          onClick={() => {
                            setRoomMenuId(null)
                            setRoomEditor(room)
                          }}
                          className="flex w-full items-center gap-2 rounded-lg px-2.5 py-2 text-left text-[12px] hover:bg-[#efefe9]">
                          <svg viewBox="0 0 20 20" className="size-3.5 shrink-0" fill="none" stroke="currentColor" strokeWidth="1.5" aria-hidden="true">
                            <path d="m4 14 1-4 8-8 5 5-8 8-4 1-2-2Z" strokeLinejoin="round" />
                            <path d="m11 4 5 5" />
                          </svg>
                          编辑群聊
                        </button>
                        <button type="button" role="menuitem"
                          onClick={() => {
                            setRoomMenuId(null)
                            setDeleteRoomTarget(room)
                          }}
                          className="flex w-full items-center gap-2 rounded-lg px-2.5 py-2 text-left text-[12px] text-[#9b332a] hover:bg-[#fff0eb]">
                          <svg viewBox="0 0 20 20" className="size-3.5 shrink-0" fill="none" stroke="currentColor" strokeWidth="1.5" aria-hidden="true">
                            <path d="M4 6h12M8 3h4l1 3H7l1-3ZM6 6l.6 11h6.8L14 6" strokeLinejoin="round" />
                          </svg>
                          删除群聊
                        </button>
                      </div>
                    )}
                  </li>
                ))}
                {normalizedBotQuery && (bots.length > 0 || rooms.length > 0) && filteredBots.length === 0 && filteredRooms.length === 0 && (
                  <li className="px-2 py-4 text-center text-[11px] leading-5 text-[#777a70]">没有找到匹配的会话</li>
                )}
              </ul>
            </nav>

            <div className="mt-3 flex items-center gap-2 px-1">
              <div ref={accountMenuRef} className="relative shrink-0">
                <button
                  type="button"
                  aria-label="打开账户菜单"
                  aria-haspopup="menu"
                  aria-expanded={accountMenuOpen}
                  onClick={() => setAccountMenuOpen((open) => !open)}
                  className="rounded-full ring-[#46552c]/20 transition-shadow hover:ring-4 focus-visible:ring-4"
                >
                  <UserAvatar className="size-7 text-[10px]" />
                </button>
                {accountMenuOpen && (
                  <div
                    role="menu"
                    aria-label="账户菜单"
                    className="absolute bottom-full left-0 z-40 mb-2 w-[220px] overflow-hidden rounded-xl border border-[#deded7] bg-[#fffefa] p-1.5 text-[#292b25] shadow-[0_12px_32px_#24251c2e]"
                  >
                    <div className="flex items-center gap-2.5 px-2 py-2">
                      <UserAvatar className="size-8 text-[10px]" />
                      <div className="min-w-0">
                        <p className="truncate text-[12px] font-semibold">KE</p>
                        <p className="mt-0.5 truncate text-[11px] text-[#6a6c63]">本地 OpenBot 工作区</p>
                      </div>
                    </div>
                    <div className="my-1 h-px bg-[#ecebe5]" />
                    <button
                      type="button"
                      role="menuitem"
                      onClick={() => {
                        setAccountMenuOpen(false)
                        setSearchOpen(true)
                      }}
                      className="flex w-full items-center gap-2.5 rounded-lg px-2 py-2 text-left text-[12px] hover:bg-[#efefe9]"
                    >
                      <span aria-hidden="true" className="w-4 text-center text-[14px] text-[#69705f]">⌕</span>
                      搜索所有对话
                      <span className="ml-auto text-[9px] text-[#96988f]">⌘K</span>
                    </button>
                    <button
                      type="button"
                      role="menuitem"
                      onClick={() => {
                        setAccountMenuOpen(false)
                        openConnectors()
                      }}
                      className="flex w-full items-center gap-2.5 rounded-lg px-2 py-2 text-left text-[12px] hover:bg-[#efefe9]"
                    >
                      <span aria-hidden="true" className="w-4 text-center text-[14px] text-[#69705f]">⌘</span>
                      连接器
                    </button>
                    <button
                      type="button"
                      role="menuitem"
                      onClick={() => {
                        setAccountMenuOpen(false)
                        openSettings()
                      }}
                      className="flex w-full items-center gap-2.5 rounded-lg px-2 py-2 text-left text-[12px] hover:bg-[#efefe9]"
                    >
                      <span aria-hidden="true" className="w-4 text-center text-[15px] text-[#69705f]">⚙</span>
                      设置
                    </button>
                  </div>
                )}
              </div>
              <button
                type="button"
                aria-haspopup="dialog"
                aria-controls={connectorsOpen ? 'connector-dialog' : undefined}
                onClick={openConnectors}
                className="flex min-h-7 min-w-0 flex-1 items-center justify-center gap-1.5 overflow-hidden whitespace-nowrap rounded-full border border-[#d7d7d2] bg-[#EFEFEC] px-2 text-[11px] font-medium hover:bg-[#e3e3df]"
              >
                连接器
                {connectionCount > 0 && (
                  <span aria-hidden="true" className="shrink-0 rounded-full bg-[#EFEFEC] px-1.5 text-[10px] text-[#555752]">
                    {connectionCount}
                  </span>
                )}
              </button>
              <span role="status" title={healthLabels[health]} className="grid size-6 shrink-0 place-items-center">
                <span aria-hidden="true" className={`size-2 rounded-full ${health === 'online' ? 'bg-[#58713b]' : 'bg-[#818378]'}`} />
                <span className="sr-only">{healthLabels[health]}</span>
              </span>
            </div>
          </aside>
        </>
      )}

      {activeRoomId ? (
        <ProjectRoomView key={activeRoomId} id={activeRoomId} bots={bots} sidebarOpen={sidebarOpen}
          onToggleSidebar={() => setSidebarOpen((open) => !open)} onEdit={setRoomEditor} />
      ) : (
      <main className="flex min-h-0 min-w-0 flex-1 flex-col overflow-hidden bg-[#f9f8f6] md:rounded-[13px] md:border md:border-[#deded7]">
        <header className="flex h-11 shrink-0 items-center gap-2 px-3 md:h-12">
          {activeBot && (
            <>
              <BotAvatar bot={activeBot} crowned={activeBot.coordinator} className="size-6 text-[13px]" />
              <h1 className="truncate text-[13px] font-semibold">
                {activeBot.name}
                {activeBot.coordinator && <span className="sr-only">（主 Bot）</span>}
              </h1>
              <ConversationSwitcher
                conversations={chat.conversations}
                activeId={chat.activeThreadId}
                onSelect={(id) => void chat.select(id)}
                onNew={() => setConversationDialog('new')}
                onEdit={setConversationDialog}
                onUpdate={chat.update}
                onDelete={setDeleteConversation}
              />
              <BotModelPicker
                key={composerScope}
                bot={activeBot}
                thread={chat.thread ? { modelId: chat.thread.modelId, running: chat.sending } : null}
                onThreadModelChange={async (modelId) => {
                  if (chat.activeThreadId) await chat.setModel(chat.activeThreadId, modelId)
                }}
                onBotUpdated={replaceBot}
                onOpenAiSettings={() => openSettings('ai')}
              />
            </>
          )}
          <button
            ref={sidebarToggleRef}
            type="button"
            aria-label={sidebarOpen ? '隐藏 Bot 列表' : '显示 Bot 列表'}
            aria-expanded={sidebarOpen}
            aria-controls={sidebarOpen ? 'bot-sidebar' : undefined}
            onClick={() => setSidebarOpen((open) => !open)}
            className="ml-auto grid size-8 shrink-0 place-items-center rounded-lg text-[#5c5f55] hover:bg-[#eeeee8]"
          >
            <span aria-hidden="true" className="panel-icon" />
          </button>
        </header>

        {activeBot ? (
          <>
            <div ref={messageListRef} className="min-h-0 flex-1 overflow-y-auto overscroll-contain px-3 md:px-6">
              <div role="log" aria-label={`${activeBot.name}的对话`} className="mx-auto max-w-[610px] space-y-4 pb-4 pt-3 md:pt-5">
                {chat.loading && currentMessages.length === 0 && (
                  <p role="status" className="py-10 text-center text-[12px] text-[#73766c]">正在加载对话…</p>
                )}
                {!chat.loading && currentMessages.length === 0 && (
                  <div className="py-12 text-center">
                    <p className="text-[14px] font-medium text-[#4e5148]">开始和 {activeBot.name} 对话</p>
                    <p className="mt-1 text-[12px] text-[#73766c]">
                      {canSendWithModel ? '消息会保存在本地数据库中。' : '请先在聊天顶部为这个 Bot 配置 AI。'}
                    </p>
                    {chat.thread && (
                      <p className="mx-auto mt-2 max-w-[420px] truncate font-mono text-[10px] text-[#898b82]" title={chat.thread.workspacePath ?? 'Bot 私有工作区'}>
                        工作目录：{chat.thread.workspacePath ?? 'Bot 私有工作区'}
                      </p>
                    )}
                  </div>
                )}
                {timeline.length > 0 && (
                  <ul className="space-y-2.5">
                    {timeline.map((item) => <Fragment key={item.key}>{item.node}</Fragment>)}
                    {chat.activeTurn?.answerText && (
                      <li className="flex items-start gap-2.5">
                        <BotAvatar bot={activeBot} crowned={activeBot.coordinator} className="size-6 text-[13px]" />
                        <div className="min-w-0 max-w-[calc(100%-2.2rem)] md:pr-9">
                          <p className="mb-1 text-[11px] text-[#605f58]">{activeBot.name}</p>
                          <div className={`${looksLikeMarkdownDocument(chat.activeTurn.answerText) ? 'w-full' : 'w-fit'} max-w-full rounded-[15px] rounded-tl-[5px] bg-[#EFEFEC] px-3 py-2 text-[13px] leading-[1.55] text-[#292b25]`}>
                            <MarkdownMessage text={chat.activeTurn.answerText} streaming />
                          </div>
                        </div>
                      </li>
                    )}
                  </ul>
                )}
                {chat.sending && !chat.activeTurn?.answerText && !activeHasActivity && (
                  <div role="status" className="flex items-center gap-2 pl-8.5 text-[12px] text-[#73766c]">
                    <span className="size-1.5 animate-pulse rounded-full bg-[#8b9480]" />
                    {activeBot.name} 正在分析任务…
                  </div>
                )}
                {chat.error && (
                  <div role="alert" className="mx-auto max-w-[520px] rounded-lg border border-[#ead4cf] bg-[#fff7f4] px-3 py-2 text-[12px] leading-5 text-[#8d3e35]">
                    {chat.error}
                  </div>
                )}
              </div>
            </div>

            <div className="shrink-0 px-3 pb-[max(0.75rem,env(safe-area-inset-bottom))] pt-2 md:px-6">
              <form
                onSubmit={sendMessage}
                onDragOver={(event) => {
                  if (event.dataTransfer.types.includes('Files')) event.preventDefault()
                }}
                onDrop={(event) => {
                  if (!event.dataTransfer.files.length) return
                  event.preventDefault()
                  addFiles(event.dataTransfer.files)
                }}
                className="mx-auto max-w-[548px] rounded-[10px] border border-[#e7e6e0] bg-[#fffefa] px-2.5 pb-1.5 pt-2 shadow-[0_2px_4px_#24251c08] focus-within:border-[#b9bfaf]">
                {files.length > 0 && (
                  <ul aria-label="待发送附件" className="mb-2 flex flex-wrap gap-1.5">
                    {files.map((file, index) => (
                      <li key={`${file.name}-${index}`} className="flex min-w-0 max-w-full items-center gap-1 rounded-md bg-[#efefe9] px-2 py-1 text-[11px]">
                        <span className="truncate" title={file.name}>{file.name}</span>
                        <button
                          type="button"
                          disabled={composerDisabled}
                          aria-label={`移除 ${file.name}`}
                          className="shrink-0 px-1 text-[#62655b] hover:text-[#8d3e35]"
                          onClick={() => {
                            setFiles((current) => current.filter((_, item) => item !== index))
                            setFileError('')
                          }}
                        >×</button>
                      </li>
                    ))}
                  </ul>
                )}
                {fileError && <p role="alert" className="mb-1 text-[11px] text-[#8d3e35]">{fileError}</p>}
                <textarea
                  ref={composerRef}
                  aria-label={`发消息到 ${activeBot.name}`}
                  placeholder={`发消息到 ${activeBot.name}`}
                  value={draft}
                  onChange={(event) => setDraft(event.target.value)}
                  onKeyDown={handleComposerKeyDown}
                  disabled={composerDisabled}
                  rows={1}
                  className="block min-h-7 w-full resize-none px-0.5 py-0.5 text-[13px] leading-5 outline-none placeholder:text-[#71736a] [field-sizing:content] max-h-32"
                />
                <div className="flex items-center justify-between">
                  <input
                    ref={fileInputRef}
                    type="file"
                    accept={attachmentAccept}
                    multiple
                    hidden
                    onChange={(event) => {
                      if (event.target.files) addFiles(event.target.files)
                      event.target.value = ''
                    }}
                  />
                  <button
                    type="button"
                    disabled={composerDisabled}
                    onClick={() => fileInputRef.current?.click()}
                    aria-label="添加附件"
                    title="添加附件"
                    className="grid size-8 place-items-center rounded-lg text-lg leading-none text-[#53564c] hover:bg-[#efefe9] disabled:opacity-40"
                  >
                    <span aria-hidden="true">＋</span>
                  </button>
                  {chat.sending ? (
                    <button
                      type="button"
                      onClick={() => void chat.cancel()}
                      aria-label="停止 Agent"
                      title="停止 Agent"
                      className="grid size-8 place-items-center rounded-lg bg-[#4d4f48] text-white hover:bg-[#383a34]"
                    >
                      <span aria-hidden="true" className="size-2.5 rounded-[2px] bg-current" />
                    </button>
                  ) : (
                      <button type="submit" disabled={composerDisabled || (!draft.trim() && !files.length)} aria-label="发送消息" className="grid size-8 place-items-center rounded-lg bg-[#444641] text-lg leading-none text-white transition-colors hover:bg-[#30322c] disabled:bg-transparent disabled:text-[#777970]">
                      <span aria-hidden="true">↑</span>
                    </button>
                  )}
                </div>
              </form>
            </div>
          </>
        ) : (
          <div className="grid flex-1 place-items-center px-4 pb-11 md:pb-12">
            <div className="text-center">
              <h1 className="text-sm font-semibold">还没有 Bot</h1>
              <button
                type="button"
                onClick={() => setCreateBotOpen(true)}
                className="mt-3 rounded-lg bg-[#46552c] px-4 py-2 text-[12px] font-medium text-white hover:bg-[#394523]"
              >
                新建 Bot
              </button>
            </div>
          </div>
        )}
      </main>
      )}
      {roomEditor && <RoomSettingsDialog key={roomEditor === 'new' ? 'new' : roomEditor.id}
        room={roomEditor === 'new' ? null : roomEditor} bots={bots} onSave={saveRoom} onClose={() => setRoomEditor(null)} />}
      {deleteRoomTarget && <DeleteRoomDialog room={deleteRoomTarget} onClose={() => setDeleteRoomTarget(null)}
        onDelete={() => deleteRoom(deleteRoomTarget)} />}
      {connectorsOpen && (
        <ConnectorDialog
          connectors={connectors}
          onClose={() => setConnectorsOpen(false)}
          offsetForSidebar={sidebarOpen}
        />
      )}
      {settingsOpen && (
        <SettingsDialog
          key={settingsStartPage}
          health={health}
          initialPage={settingsStartPage}
          sidebarOpen={sidebarOpen}
          onToggleSidebar={() => setSidebarOpen((open) => !open)}
          onClose={() => setSettingsOpen(false)}
        />
      )}
      {searchOpen && (
        <SearchDialog
          onOpenHit={openSearchHit}
          onClose={() => setSearchOpen(false)}
        />
      )}
      {inboxOpen && (
        <AutomationInbox
          onClose={() => setInboxOpen(false)}
          onOpenRun={(botId, threadId) => {
            setInboxOpen(false)
            openConversation(botId, threadId)
          }}
        />
      )}
      {diagnosticsTurnId && activeBot && chat.activeThreadId && (
        <TurnDiagnosticsDialog
          botId={activeBot.id}
          threadId={chat.activeThreadId}
          turnId={diagnosticsTurnId}
          onClose={() => setDiagnosticsTurnId(null)}
        />
      )}
      {workspaceOpen && activeBot && chat.activeThreadId && (
        <WorkspaceDialog
          botId={activeBot.id}
          threadId={chat.activeThreadId}
          onClose={() => setWorkspaceOpen(false)}
        />
      )}
      {createBotOpen && (
        <CreateBotDialog
          onClose={() => setCreateBotOpen(false)}
          onCreate={async (input) => {
            const created = await createBot(input)
            selectBot(created.id)
            setBotQuery('')
            setBotSearchOpen(false)
            return created
          }}
        />
      )}
      {editBot && (
        <EditBotDialog
          key={`${editBot.id}:${editBotTab}`}
          bot={editBot}
          initialTab={editBotTab}
          configuration={(
            <BotSettingsPanel
              bot={editBot}
              onBotUpdated={replaceBot}
              onOpenAiSettings={() => {
                setEditBotId(null)
                openSettings('ai')
              }}
              toolProviders={connectors.toolProviders}
              connectedProviders={[...new Set(connectors.toolAccounts.filter((account) => account.status === 'ACTIVE').map((account) => account.provider))]}
              connectorLoading={connectors.loading}
              onOpenConnectors={() => {
                setEditBotId(null)
                openConnectors()
              }}
            />
          )}
          onClose={() => {
            setEditBotId(null)
            setEditBotTab('general')
          }}
          onSave={(patch) => updateBot(editBot.id, patch)}
        />
      )}
      {deleteTarget && (
        <DeleteBotDialog
          bot={deleteTarget}
          onClose={() => setDeleteTarget(null)}
          onDelete={async () => {
            await deleteBot(deleteTarget.id)
            const next = bots.find((bot) => bot.id !== deleteTarget.id)
            setActiveBotId(next?.id ?? '')
            setDeleteTarget(null)
          }}
        />
      )}
      {conversationDialog && activeBot && (
        <ConversationDialog
          key={conversationDialog === 'new' ? 'new' : conversationDialog.id}
          conversation={conversationDialog === 'new' ? null : conversationDialog}
          recentWorkspaces={recentWorkspaces}
          onClose={() => setConversationDialog(null)}
          onSave={async (input) => {
            if (conversationDialog === 'new') {
              await chat.create(input)
            } else {
              await chat.update(conversationDialog.id, input)
            }
            setConversationDialog(null)
          }}
        />
      )}
      {deleteConversation && (
        <DeleteConversationDialog
          conversation={deleteConversation}
          onClose={() => setDeleteConversation(null)}
          onDelete={async () => {
            await chat.remove(deleteConversation.id)
            setDeleteConversation(null)
          }}
        />
      )}
    </div>
  )
}
