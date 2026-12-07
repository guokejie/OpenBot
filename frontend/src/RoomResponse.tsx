import { useEffect, useRef, useState } from 'react'
import BotAvatar from './BotAvatar'
import MarkdownMessage from './MarkdownMessage'
import QuestionCard, { readQuestions } from './QuestionCard'
import TurnDiagnosticsDialog from './TurnDiagnosticsDialog'
import TurnReceiptCard from './TurnReceiptCard'
import WorkspaceDialog from './WorkspaceDialog'
import { apiRequest, errorMessage } from './apiRequest'
import { attachmentUrl, type AgentEvent, type ChatThread } from './useChatThread'
import type { RoomStep } from './projectRooms'

const status = {
  queued: '排队中', running: '执行中', completed: '已完成', failed: '失败', cancelled: '已停止',
}
const eventValue = (value: unknown) => typeof value === 'string' ? value : ''

export default function RoomResponse({ step, crowned }: { step: RoomStep; crowned: boolean }) {
  const { botId, threadId, turnId } = step
  const [thread, setThread] = useState<ChatThread | null>(null)
  const [events, setEvents] = useState<AgentEvent[]>([])
  const [streamAnswer, setStreamAnswer] = useState('')
  const [showDetails, setShowDetails] = useState(false)
  const [error, setError] = useState('')
  const [reload, setReload] = useState(0)
  const [diagnostics, setDiagnostics] = useState(false)
  const [workspace, setWorkspace] = useState(false)
  const active = step.status === 'running'
  const wasActive = useRef(false)
  const turnPath = `/api/bots/${encodeURIComponent(botId)}/threads/${encodeURIComponent(threadId)}`

  useEffect(() => {
    if (active) wasActive.current = true
    if (!turnId || !step.detailAvailable || (!wasActive.current && !showDetails)) return
    let source: EventSource | undefined
    const controller = new AbortController()
    setError('')
    void apiRequest<ChatThread>(turnPath, 'GET', controller.signal).then((view) => {
      if (controller.signal.aborted) return
      setThread(view)
      setEvents(view.events)
      setStreamAnswer(view.activeTurn?.answerText ?? '')
      if (!active || view.activeTurn?.id !== turnId) return
      let cursor = view.eventCursor
      source = new EventSource(`${turnPath}/events?after=${cursor}`)
      source.addEventListener('agent', (message) => {
        if (controller.signal.aborted) return
        const event = JSON.parse((message as MessageEvent<string>).data) as AgentEvent
        if (event.turnId !== turnId || event.id <= cursor) return
        cursor = event.id
        if (event.type === 'assistant.delta') {
          setStreamAnswer((text) => text + eventValue(event.data.delta))
        } else {
          setEvents((current) => [...current, event])
        }
      })
    }).catch((cause) => {
      if (!controller.signal.aborted) setError(errorMessage(cause))
    })
    return () => {
      controller.abort()
      source?.close()
    }
  }, [turnId, active, showDetails, step.detailAvailable, turnPath, reload])

  const answer = active && streamAnswer.length > step.answer.length ? streamAnswer : step.answer
  const receipt = thread?.receipts.find((item) => item.id === turnId)
  const files = thread?.messages.filter((message) => message.role === 'assistant').flatMap((message) =>
    (message.attachments ?? []).map((file) => ({ ...file, messageId: message.id })),
  ) ?? []
  const resolutions = new Map(events.filter((event) => event.type === 'question.resolved').map((event) =>
    [eventValue(event.data.requestId), event.data.answers as Record<string, string>],
  ))
  const finishedTools = new Map(events.filter((event) => event.type === 'tool.completed').map((event) =>
    [event.data.itemId, event.data.ok],
  ))

  return (
    <div className="flex items-start gap-2.5">
      <BotAvatar bot={step} crowned={crowned} className="mt-0.5 size-7 text-[13px]" />
      <div className="min-w-0 flex-1">
        <div className="mb-1 flex flex-wrap items-center gap-2 text-[11px]">
          <span className="font-medium text-[#4f5249]">{step.botName}</span>
          <span className={step.status === 'failed' ? 'text-[#8d3e35]' : 'text-[#74776d]'}>{status[step.status]}</span>
        </div>
        {answer && (
          <div className="rounded-[15px] rounded-tl-[5px] bg-[#EFEFEC] px-3 py-2 text-[13px] leading-[1.55]">
            <MarkdownMessage text={answer} streaming={active} />
          </div>
        )}
        {step.error && <p role="status" className="mt-1 text-[12px] text-[#8d3e35]">{step.error}</p>}
        {error && (
          <p role="alert" className="mt-1 text-[12px] text-[#8d3e35]">
            {error} <button onClick={() => setReload((value) => value + 1)} className="underline">重试</button>
          </p>
        )}
        <ul className="mt-1.5 space-y-1.5 empty:hidden">
          {events.filter((event) => event.type === 'question.requested').map((event) => {
            const requestId = eventValue(event.data.requestId)
            const questions = readQuestions(event.data.questions)
            if (!requestId || !questions.length) return null
            return <QuestionCard key={event.id} requestId={requestId} questions={questions} live={active}
              resolved={resolutions.get(requestId)}
              onAnswer={async (answers) => {
                await apiRequest(`${turnPath}/turns/${encodeURIComponent(turnId ?? '')}/answer`, 'POST', undefined,
                  JSON.stringify({ requestId, answers }))
              }} />
          })}
          {active && events.filter((event) => event.type === 'tool.started').slice(-4).map((event) => {
            const result = finishedTools.get(event.data.itemId)
            return <li key={event.id} className="truncate rounded-lg border border-[#deded7] px-2.5 py-1 text-[11px] text-[#686b62]">
              {eventValue(event.data.summary) || eventValue(event.data.tool) || 'Agent 工具'} · {result === undefined ? '执行中' : result ? '完成' : '失败'}
            </li>
          })}
          {files.map((file) => (
            <li key={file.id}>
              <a href={attachmentUrl(botId, threadId, file.messageId, file.id)} download={file.name}
                className="inline-block max-w-full truncate rounded-lg border border-[#deded7] bg-[#fffefa] px-2.5 py-1.5 text-[12px] hover:bg-[#eeede7]">
                ↓ {file.name}
              </a>
            </li>
          ))}
          {receipt && !active && <TurnReceiptCard receipt={receipt} hidePrompt onDiagnostics={() => setDiagnostics(true)} onOpenWorkspace={() => setWorkspace(true)} />}
        </ul>
        {!active && step.detailAvailable && !thread && (
          <button type="button" onClick={() => setShowDetails(true)} disabled={showDetails}
            className="mt-1.5 text-[11px] text-[#465f3b] underline underline-offset-2 disabled:opacity-50">
            {showDetails ? '正在读取回执…' : '查看回执与文件'}
          </button>
        )}
      </div>
      {diagnostics && turnId && <TurnDiagnosticsDialog botId={botId} threadId={threadId} turnId={turnId} onClose={() => setDiagnostics(false)} />}
      {workspace && <WorkspaceDialog botId={botId} threadId={threadId} onClose={() => setWorkspace(false)} />}
    </div>
  )
}
