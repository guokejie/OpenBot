import { useEffect, useRef, useState } from 'react'
import { apiRequest, errorMessage } from './apiRequest'

interface InboxItem {
  id: string
  botId: string
  botName: string
  automationName: string
  threadId: string | null
  status: 'waiting' | 'failed'
  error: string | null
  occurredAt: number
}

interface Props {
  onClose: () => void
  onOpenRun: (botId: string, threadId: string) => void
}

const timestamp = new Intl.DateTimeFormat('zh-CN', { dateStyle: 'short', timeStyle: 'short' })
const inboxUrl = '/api/automation-inbox'

export default function AutomationInbox({ onClose, onOpenRun }: Props) {
  const dialogRef = useRef<HTMLDialogElement>(null)
  const [items, setItems] = useState<InboxItem[] | null>(null)
  const [error, setError] = useState('')
  const [dismissError, setDismissError] = useState('')
  const [dismissing, setDismissing] = useState<string | null>(null)
  const dismissed = useRef(new Set<string>())

  useEffect(() => {
    const dialog = dialogRef.current
    if (dialog && !dialog.open) dialog.showModal()
    const controller = new AbortController()
    let loading = false

    async function refresh() {
      if (loading) return
      loading = true
      try {
        const next = await apiRequest<InboxItem[]>(inboxUrl, 'GET', controller.signal)
        if (!controller.signal.aborted) {
          setItems(next.filter((item) => !dismissed.current.has(item.id)))
          setError('')
        }
      } catch (cause) {
        if (!controller.signal.aborted) setError(errorMessage(cause))
      } finally {
        loading = false
      }
    }

    void refresh()
    const timer = window.setInterval(refresh, 5_000)
    return () => {
      window.clearInterval(timer)
      controller.abort()
    }
  }, [])

  async function dismiss(id: string) {
    setDismissing(id)
    setDismissError('')
    try {
      await apiRequest<boolean>(`${inboxUrl}/${encodeURIComponent(id)}/dismiss`, 'POST')
      dismissed.current.add(id)
      setItems((current) => current?.filter((item) => item.id !== id) ?? null)
    } catch (cause) {
      setDismissError(errorMessage(cause))
    } finally {
      setDismissing(null)
    }
  }

  return (
    <dialog
      ref={dialogRef}
      aria-labelledby="automation-inbox-title"
      onClose={onClose}
      onClick={(event) => {
        if (event.target === event.currentTarget) event.currentTarget.close()
      }}
      className="m-auto w-[calc(100%-1.5rem)] max-w-[560px] overflow-hidden rounded-[15px] border border-[#d9d9d1] bg-[#fffefa] p-0 text-[#292b25] shadow-[0_24px_70px_#17181166] backdrop:bg-[#1f201b]/45"
    >
      <header className="flex items-center justify-between gap-3 border-b border-[#ebeae3] px-5 py-4">
        <h2 id="automation-inbox-title" className="text-[16px] font-semibold">自动化收件箱</h2>
        <button type="button" onClick={() => dialogRef.current?.close()} className="rounded-lg px-2.5 py-1 text-[12px] hover:bg-[#f1f0eb]">
          关闭
        </button>
      </header>
      <div className="max-h-[65vh] overflow-y-auto px-5 py-3 text-[13px]">
        {(error || dismissError) && <p role="alert" className="mb-2 text-[#8d3e35]">{dismissError || error}</p>}
        {!items && !error && <p role="status" className="py-5 text-[#686b62]">正在加载…</p>}
        {items?.length === 0 && <p className="py-5 text-[#686b62]">没有待处理或失败的自动化。</p>}
        {!!items?.length && (
          <ul className="divide-y divide-[#ebeae3]">
            {items.map((item) => {
              const threadId = item.threadId
              return (
                <li key={item.id} className="py-3">
                  <div className="flex flex-wrap items-center gap-x-2 gap-y-1">
                    <strong className="wrap-anywhere font-medium">{item.automationName}</strong>
                    <span className={item.status === 'waiting' ? 'text-[#76541e]' : 'text-[#8d3e35]'}>
                      {item.status === 'waiting' ? '等待处理' : '失败'}
                    </span>
                  </div>
                  <p className="mt-1 text-[11px] text-[#686b62]">{item.botName} · {timestamp.format(item.occurredAt)}</p>
                  {item.error && <p className="mt-1 whitespace-pre-wrap wrap-anywhere text-[#55584f]">{item.error}</p>}
                  <div className="mt-2 flex flex-wrap gap-3">
                    {threadId && (
                      <button type="button" onClick={() => onOpenRun(item.botId, threadId)} className="text-[12px] font-medium text-[#465f3b] underline underline-offset-2">
                        {item.status === 'waiting' ? '前往处理' : '查看本次运行'}
                      </button>
                    )}
                    {item.status === 'failed' && (
                      <button type="button" disabled={dismissing !== null} onClick={() => void dismiss(item.id)} className="text-[12px] text-[#686b62] hover:underline disabled:opacity-50">
                        {dismissing === item.id ? '正在移除…' : '从收件箱移除'}
                      </button>
                    )}
                  </div>
                </li>
              )
            })}
          </ul>
        )}
      </div>
    </dialog>
  )
}
