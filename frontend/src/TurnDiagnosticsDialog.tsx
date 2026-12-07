import { useEffect, useRef, useState } from 'react'
import { apiRequest, errorMessage } from './apiRequest'
import type { AgentEvent, TurnReceipt } from './useChatThread'

interface Diagnostics {
  receipt: TurnReceipt
  events: AgentEvent[]
}

interface Props {
  botId: string
  threadId: string
  turnId: string
  onClose: () => void
}

function ToolTimeline({ receipt, events }: Diagnostics) {
  const completed = new Map(events.filter((event) => event.type === 'tool.completed')
    .map((event) => [event.data.itemId, event]))
  const tools = events.filter((event) => event.type === 'tool.started')
  if (!tools.length) return null
  const end = Math.max(receipt.updatedAt, events[events.length - 1]?.createdAt ?? 0, receipt.createdAt + 1)
  const base = end - receipt.createdAt
  const elapsed = (ms: number) => ms < 1000 ? `${ms} ms` : `${(ms / 1000).toFixed(1)} 秒`

  return (
    <section aria-labelledby="tool-timeline-title" className="rounded-xl border border-[#deded7] bg-[#fffefa] p-3">
      <div className="mb-2 flex items-center justify-between gap-2 text-[12px]">
        <h3 id="tool-timeline-title" className="font-semibold">工具时间线</h3>
        <span className="text-[#686b62]">{elapsed(base)}</span>
      </div>
      <ul className="space-y-2">
        {tools.map((event) => {
          const finish = completed.get(event.data.itemId)
          const start = Math.max(0, event.createdAt - receipt.createdAt)
          const duration = Math.max(0, (finish?.createdAt ?? end) - event.createdAt)
          const name = typeof event.data.tool === 'string' ? event.data.tool : 'Agent 工具'
          const status = finish ? finish.data.ok === false ? '失败' : '已完成'
            : receipt.status === 'running' ? '运行中' : '已中断'
          return (
            <li key={event.id} className="grid grid-cols-[minmax(0,1.2fr)_minmax(0,1fr)_auto] items-center gap-2 text-[11px]">
              <span className="truncate" title={name}>{name}</span>
              <span aria-hidden="true" className="relative h-2 rounded-full bg-[#eeede7]">
                <span className={`absolute h-full min-w-px rounded-full ${finish?.data.ok === false ? 'bg-[#a66558]' : 'bg-[#7b8a68]'}`}
                  style={{ left: `${start / base * 100}%`, width: `${duration / base * 100}%` }} />
              </span>
              <span className="whitespace-nowrap text-[#686b62]">
                <span className="sr-only">开始于 {elapsed(start)}，{status}，耗时 </span>{elapsed(duration)}
              </span>
            </li>
          )
        })}
      </ul>
    </section>
  )
}

export default function TurnDiagnosticsDialog({ botId, threadId, turnId, onClose }: Props) {
  const dialogRef = useRef<HTMLDialogElement>(null)
  const [data, setData] = useState<Diagnostics | null>(null)
  const [error, setError] = useState('')

  useEffect(() => {
    const dialog = dialogRef.current
    if (dialog && !dialog.open) dialog.showModal()
    const controller = new AbortController()
    void apiRequest<Diagnostics>(
      `/api/bots/${encodeURIComponent(botId)}/threads/${encodeURIComponent(threadId)}/turns/${encodeURIComponent(turnId)}/diagnostics`,
      'GET',
      controller.signal,
    ).then(setData).catch((cause) => {
      if (!controller.signal.aborted) setError(errorMessage(cause))
    })
    return () => controller.abort()
  }, [botId, threadId, turnId])

  return (
    <dialog
      ref={dialogRef}
      aria-labelledby="turn-diagnostics-title"
      onClose={onClose}
      onClick={(event) => {
        if (event.target === event.currentTarget) event.currentTarget.close()
      }}
      className="m-auto max-h-[calc(100dvh-1.5rem)] w-[calc(100%-1.5rem)] max-w-[880px] overflow-hidden rounded-2xl border border-[#deded7] bg-[#f9f8f5] p-0 text-[#292b25] shadow-[0_24px_70px_#17181155] backdrop:bg-[#1f201b]/45"
    >
      <div className="flex max-h-[calc(100dvh-1.5rem)] flex-col">
        <header className="flex shrink-0 items-center justify-between border-b border-[#e5e4dd] px-5 py-4">
          <div>
            <h2 id="turn-diagnostics-title" className="text-[17px] font-semibold">回合诊断</h2>
            <p className="mt-0.5 text-[11px] text-[#686b62]">查看工具时间线和 Agent 原始事件</p>
          </div>
          <button type="button" aria-label="关闭回合诊断" onClick={() => dialogRef.current?.close()} className="grid size-8 place-items-center rounded-lg text-xl text-[#5c5f55] hover:bg-[#ecece5]">×</button>
        </header>
        <div className="min-h-0 flex-1 overflow-y-auto p-4">
          {error && <p role="alert" className="rounded-lg border border-[#ead4cf] bg-[#fff7f4] px-3 py-2 text-[12px] text-[#8d3e35]">{error}</p>}
          {!data && !error && <p role="status" className="text-[12px] text-[#73766c]">正在读取回合事件…</p>}
          {data && (
            <div className="space-y-3">
              <div className="grid grid-cols-2 gap-2 text-[11px] sm:grid-cols-4">
                <span className="rounded-lg bg-[#efefe9] px-3 py-2">状态：{data.receipt.status}</span>
                <span className="rounded-lg bg-[#efefe9] px-3 py-2">工具：{data.receipt.toolCount}</span>
                <span className="rounded-lg bg-[#efefe9] px-3 py-2">文件：{data.receipt.files.length}</span>
                <span className="rounded-lg bg-[#efefe9] px-3 py-2">事件：{data.events.length}</span>
              </div>
              <ToolTimeline receipt={data.receipt} events={data.events} />
              <details className="rounded-xl border border-[#deded7] bg-[#fffefa]">
                <summary className="cursor-pointer px-3 py-2.5 text-[12px] font-medium">原始事件</summary>
                <pre className="overflow-auto rounded-b-xl bg-[#272922] p-4 font-mono text-[11px] leading-5 text-[#e7e8df]">
                  {JSON.stringify(data, null, 2)}
                </pre>
              </details>
            </div>
          )}
        </div>
      </div>
    </dialog>
  )
}
