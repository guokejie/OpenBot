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
            <p className="mt-0.5 text-[11px] text-[#686b62]">查看 Agent 原始事件、工具参数和输出</p>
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
              <pre className="overflow-auto rounded-xl border border-[#deded7] bg-[#272922] p-4 font-mono text-[11px] leading-5 text-[#e7e8df]">
                {JSON.stringify(data, null, 2)}
              </pre>
            </div>
          )}
        </div>
      </div>
    </dialog>
  )
}
