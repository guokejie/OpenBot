import { useEffect, useRef, useState, type FormEvent } from 'react'
import BotAvatar from './BotAvatar'
import RoomResponse from './RoomResponse'
import RoomMembersAvatar from './RoomMembersAvatar'
import { apiRequest, errorMessage } from './apiRequest'
import { roomUrl, type ProjectRoom, type RoomRequest, type RoomSnapshot } from './projectRooms'
import type { Bot } from './useBots'

interface Props {
  id: string
  bots: Bot[]
  sidebarOpen: boolean
  onToggleSidebar: () => void
  onEdit: (room: ProjectRoom) => void
}

const time = new Intl.DateTimeFormat('zh-CN', { dateStyle: 'short', timeStyle: 'short' })

function MentionAvatar({ bot, small = false }: { bot: Bot; small?: boolean }) {
  return (
    <span aria-hidden="true" className={`relative shrink-0 ${small ? 'size-6' : 'size-7'}`}>
      <span className="block size-full overflow-hidden rounded-full bg-white ring-1 ring-[#deddd8]">
        <BotAvatar bot={bot} className="size-full text-sm" />
      </span>
      <span className={`absolute -right-1 -bottom-1 grid place-items-center rounded-full border-2 border-white bg-[#e9e9e6] font-bold leading-none text-[#3e3f3a] shadow-sm ${small ? 'size-3.5 text-[7px]' : 'size-4 text-[8px]'}`}>
        @
      </span>
    </span>
  )
}

function mergeRequests(previous: RoomRequest[], incoming: RoomRequest[]) {
  const requests = new Map(previous.map((item) => [item.id, item]))
  incoming.forEach((item) => requests.set(item.id, item))
  return [...requests.values()].sort((left, right) => left.sequence - right.sequence)
}

export default function ProjectRoomView({ id, bots, sidebarOpen, onToggleSidebar, onEdit }: Props) {
  const [room, setRoom] = useState<ProjectRoom | null>(null)
  const [requests, setRequests] = useState<RoomRequest[]>([])
  const [before, setBefore] = useState<number | null | undefined>(undefined)
  const [loadingOlder, setLoadingOlder] = useState(false)
  const [draft, setDraft] = useState('')
  const [targets, setTargets] = useState<string[]>([])
  const [showTargets, setShowTargets] = useState(false)
  const [sending, setSending] = useState(false)
  const [stopping, setStopping] = useState<string | null>(null)
  const [error, setError] = useState('')
  const [loadError, setLoadError] = useState('')
  const scroll = useRef<HTMLDivElement>(null)
  const composer = useRef<HTMLTextAreaElement>(null)
  const mentionAnchor = useRef<{ start: number; end: number } | null>(null)
  const keepAtEnd = useRef(true)
  const generation = useRef(0)
  const draftRequest = useRef<{ id: string; fingerprint: string } | null>(null)
  const members = (room?.memberIds ?? []).flatMap((id) => {
    const bot = bots.find((candidate) => candidate.id === id)
    return bot ? [bot] : []
  })
  const defaultBot = members.find((bot) => bot.id === room?.defaultBotId) ?? members[0]
  const selected = targets.filter((target) => members.some((member) => member.id === target))

  useEffect(() => {
    const controller = new AbortController()
    let refreshing = false
    async function refresh() {
      if (refreshing) return
      refreshing = true
      const requestedGeneration = generation.current
      try {
        const snapshot = await apiRequest<RoomSnapshot>(roomUrl(id), 'GET', controller.signal)
        if (controller.signal.aborted || generation.current !== requestedGeneration) return
        setRoom(snapshot.room)
        setRequests((current) => mergeRequests(current, snapshot.requests))
        setBefore((current) => current === undefined ? snapshot.before : current)
        setLoadError('')
      } catch (cause) {
        if (!controller.signal.aborted) setLoadError(errorMessage(cause))
      } finally {
        refreshing = false
      }
    }
    void refresh()
    const interval = window.setInterval(() => void refresh(), 850)
    return () => {
      controller.abort()
      window.clearInterval(interval)
    }
  }, [id])

  useEffect(() => {
    if (keepAtEnd.current && scroll.current) scroll.current.scrollTop = scroll.current.scrollHeight
  }, [requests])

  function apply(snapshot: RoomSnapshot) {
    generation.current++
    setRoom(snapshot.room)
    setRequests((current) => mergeRequests(current, snapshot.requests))
  }

  function updateDraft(value: string, cursor: number) {
    setDraft(value)
    const beforeCursor = value.slice(0, cursor)
    const mention = beforeCursor.match(/(^|\s)@[^\s@]*$/)
    if (!mention) {
      mentionAnchor.current = null
      setShowTargets(false)
      return
    }
    const start = beforeCursor.lastIndexOf('@')
    mentionAnchor.current = { start, end: cursor }
    setShowTargets(true)
  }

  function addMention(bot: Bot) {
    const anchor = mentionAnchor.current
    if (!anchor) return
    const token = `@${bot.name} `
    const before = draft.slice(0, anchor.start)
    const after = draft.slice(anchor.end)
    const nextDraft = `${before}${token}${after}`
    const cursor = before.length + token.length
    setDraft(nextDraft)
    setTargets((current) => current.includes(bot.id) ? current : [...current, bot.id])
    setShowTargets(false)
    mentionAnchor.current = null
    window.requestAnimationFrame(() => {
      composer.current?.focus()
      composer.current?.setSelectionRange(cursor, cursor)
    })
  }

  function removeMention(bot: Bot) {
    setTargets((current) => current.filter((target) => target !== bot.id))
    setDraft((current) => current.split(`@${bot.name}`).join('').replace(/[ \t]{2,}/g, ' ').trimStart())
  }

  async function send(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!room || !draft.trim() || !members.length || sending) return
    setSending(true)
    setError('')
    const text = draft.trim()
    const fingerprint = JSON.stringify([text, selected])
    if (draftRequest.current?.fingerprint !== fingerprint) {
      draftRequest.current = { id: Array.from(crypto.getRandomValues(new Uint32Array(4))).join('-'), fingerprint }
    }
    try {
      const snapshot = await apiRequest<RoomSnapshot>(`${roomUrl(id)}/messages`, 'POST', undefined,
        JSON.stringify({ clientId: draftRequest.current.id, text, targetBotIds: selected }))
      keepAtEnd.current = true
      apply(snapshot)
      setDraft('')
      setTargets([])
      setShowTargets(false)
      draftRequest.current = null
    } catch (cause) {
      setError(errorMessage(cause))
    } finally {
      setSending(false)
    }
  }

  async function stop(requestId: string) {
    if (stopping) return
    setStopping(requestId)
    setError('')
    try {
      apply(await apiRequest<RoomSnapshot>(`${roomUrl(id)}/messages/${encodeURIComponent(requestId)}/stop`, 'POST'))
    } catch (cause) {
      setError(errorMessage(cause))
    } finally {
      setStopping(null)
    }
  }

  async function loadEarlier() {
    if (before == null || loadingOlder) return
    setLoadingOlder(true)
    setError('')
    try {
      const snapshot = await apiRequest<RoomSnapshot>(`${roomUrl(id)}?before=${before}`)
      keepAtEnd.current = false
      setBefore(snapshot.before)
      setRequests((current) => mergeRequests(snapshot.requests, current))
    } catch (cause) {
      setError(errorMessage(cause))
    } finally {
      setLoadingOlder(false)
    }
  }

  return (
    <main className="flex min-h-0 min-w-0 flex-1 flex-col overflow-hidden bg-[#f9f8f6] md:rounded-[13px] md:border md:border-[#deded7]">
      <header className="flex h-12 shrink-0 items-center gap-2 border-b border-[#e8e6df] px-3 md:px-4">
        {room
          ? <RoomMembersAvatar room={room} bots={bots} />
          : <span aria-hidden="true" className="grid size-8 shrink-0 place-items-center rounded-full bg-[#dfe5d8] text-[12px] font-semibold text-[#586749]">#</span>}
        <div className="min-w-0 flex-1">
          <h1 className="truncate text-[13px] font-semibold">{room?.name ?? '项目群聊'}</h1>
          {room && <p className="truncate text-[10px] text-[#686b62]" title={room.workspacePath ?? '各 Bot 私有工作区'}>
            {members.length} 个 Bot{defaultBot ? ` · 默认 ${defaultBot.name}` : ''} · {room.workspacePath ?? '各 Bot 私有工作区'}
          </p>}
        </div>
        {room && <button type="button" onClick={() => onEdit(room)} className="shrink-0 rounded-lg border border-[#dfded7] px-2.5 py-1 text-[12px] hover:bg-[#eeede7]">群设置</button>}
        <button type="button" aria-label={sidebarOpen ? '隐藏侧栏' : '显示侧栏'} aria-expanded={sidebarOpen} onClick={onToggleSidebar}
          className="grid size-8 shrink-0 place-items-center rounded-lg text-[#5c5f55] hover:bg-[#eeeee8]">
          <span aria-hidden="true" className="panel-icon" />
        </button>
      </header>

      <div ref={scroll} onScroll={(event) => {
        const element = event.currentTarget
        keepAtEnd.current = element.scrollHeight - element.scrollTop - element.clientHeight < 80
      }} className="min-h-0 flex-1 overflow-y-auto overscroll-contain px-3 md:px-6">
        <div role="log" aria-label={room?.name ?? '群聊消息'} className="mx-auto max-w-[680px] space-y-5 py-4">
          {before != null && (
            <div className="text-center">
              <button type="button" onClick={() => void loadEarlier()} disabled={loadingOlder}
                className="rounded-lg px-3 py-1.5 text-[12px] text-[#465f3b] hover:bg-[#eeede7] disabled:opacity-50">
                {loadingOlder ? '正在加载…' : '加载更早的消息'}
              </button>
            </div>
          )}
          {loadError && <p role="status" className="text-center text-[12px] text-[#8d3e35]">群聊同步失败 · {loadError}</p>}
          {!room && !loadError && <p className="text-center text-[12px] text-[#686b62]">正在加载群聊…</p>}
          {room && !requests.length && (
            <div className="py-12 text-center">
              <p className="text-[14px] font-medium text-[#4e5148]">开始群聊</p>
              <p className="mt-1 text-[12px] text-[#686b62]">使用 @ 点名成员，或直接发送给默认应答 Bot。</p>
            </div>
          )}
          {requests.map((request) => (
            <section key={request.id} className="space-y-3">
              <div className="flex flex-col items-end gap-1">
                <div className="flex flex-wrap items-center justify-end gap-2 text-[11px] text-[#686b62]">
                  <time dateTime={new Date(request.createdAt).toISOString()}>{time.format(request.createdAt)}</time>
                  {request.steps.some((step) => step.status === 'running' || step.status === 'queued') && (
                    <button type="button" onClick={() => void stop(request.id)} disabled={stopping !== null}
                      className="text-[#8d3e35] underline underline-offset-2 disabled:opacity-50">
                      {stopping === request.id ? '正在停止…' : '停止本条任务'}
                    </button>
                  )}
                </div>
                <div className="max-w-[86%] rounded-[15px] rounded-tr-[5px] bg-[#e8ecdf] px-3 py-2 text-[13px] leading-[1.55]">
                  <div className="whitespace-pre-wrap wrap-anywhere">{request.text}</div>
                </div>
              </div>
              {request.steps.map((step) => <RoomResponse key={step.id} step={step} crowned={bots.some((bot) => bot.id === step.botId && bot.coordinator)} />)}
            </section>
          ))}
        </div>
      </div>

      <form onSubmit={(event) => void send(event)} className="relative mx-auto w-full max-w-[720px] shrink-0 px-3 pb-3 pt-2 md:px-5">
        {error && <p role="alert" className="mb-2 rounded-lg bg-[#fff1ec] px-3 py-2 text-[12px] text-[#8d3e35]">{error}</p>}
        {showTargets && (
          <div
            role="listbox"
            aria-label="选择要 @ 的 Bot"
            aria-multiselectable="true"
            className="absolute bottom-[calc(100%+8px)] left-3 z-30 w-[min(278px,calc(100vw-2rem))] rounded-xl border border-[#e2e1dc] bg-white p-2 text-[#292b25] shadow-[0_14px_38px_#24251c2b] md:left-5"
          >
            <div className="flex items-center justify-between px-1.5 pb-1.5 pt-0.5">
              <p className="text-[11px] font-medium text-[#777872]">Bot 与任务</p>
              {!!selected.length && <span className="text-[10px] text-[#969791]">已选 {selected.length}</span>}
            </div>
            <div className="space-y-0.5">
              {members.map((bot) => {
                const isSelected = selected.includes(bot.id)
                return (
                  <button
                    type="button"
                    role="option"
                    key={bot.id}
                    aria-selected={isSelected}
                    disabled={sending}
                    onClick={() => addMention(bot)}
                    className={`flex w-full items-center gap-2 rounded-lg px-1.5 py-1.5 text-left transition-colors disabled:opacity-50 ${
                      isSelected ? 'bg-[#f0f0ee]' : 'hover:bg-[#f5f5f2]'
                    }`}
                  >
                    <MentionAvatar bot={bot} />
                    <span className="min-w-0 flex-1 truncate text-[13px] font-medium">{bot.name}</span>
                    {isSelected && (
                      <svg viewBox="0 0 16 16" className="size-3.5 shrink-0 text-[#586749]" fill="none" stroke="currentColor" strokeWidth="1.7" aria-hidden="true">
                        <path d="m3.2 8.2 3 3 6.6-6.4" strokeLinecap="round" strokeLinejoin="round" />
                      </svg>
                    )}
                  </button>
                )
              })}
            </div>
          </div>
        )}
        <div className="rounded-xl border border-[#deded5] bg-[#fffefa]">
          <textarea ref={composer} aria-label="群聊消息" rows={2} maxLength={7000} value={draft} readOnly={sending}
            onChange={(event) => updateDraft(event.target.value, event.target.selectionStart ?? event.target.value.length)}
            placeholder={room ? '发送群消息，输入 @ 点名 Bot' : '正在加载群聊'}
            onKeyDown={(event) => {
              if (event.key === 'Escape' && showTargets) {
                event.preventDefault()
                setShowTargets(false)
                mentionAnchor.current = null
                return
              }
              if (event.key === 'Enter' && !event.shiftKey && !event.nativeEvent.isComposing && event.keyCode !== 229) {
                event.preventDefault()
                event.currentTarget.form?.requestSubmit()
              }
            }}
            className="block w-full resize-none bg-transparent px-3 pt-2.5 text-[13px] outline-none" />
          {!!selected.length && (
            <div className="flex flex-wrap gap-1.5 px-3 pb-1" aria-label="已点名成员">
              {selected.flatMap((target) => {
                const bot = members.find((member) => member.id === target)
                return bot ? [
                  <span key={bot.id} className="inline-flex min-w-0 items-center gap-1.5 rounded-md bg-[#f0f1ed] py-0.5 pr-2 pl-0.5 text-[11px] text-[#4f514a]">
                    <MentionAvatar bot={bot} small />
                    <span className="truncate">@{bot.name}</span>
                    <button type="button" aria-label={`移除 @${bot.name}`} onClick={() => removeMention(bot)}
                      className="grid size-4 shrink-0 place-items-center rounded text-[#7c7e76] hover:bg-[#e1e3dc] hover:text-[#3e403a]">×</button>
                  </span>,
                ] : []
              })}
            </div>
          )}
          <div className="flex flex-wrap items-center gap-x-2 gap-y-1 px-3 pb-2">
            <button type="submit" disabled={!room || !members.length || !draft.trim() || sending}
              className="ml-auto shrink-0 rounded-lg bg-[#46552c] px-3 py-1.5 text-[12px] font-medium text-white disabled:opacity-45">
              {sending ? '发送中…' : '发送'}
            </button>
          </div>
        </div>
      </form>
    </main>
  )
}
