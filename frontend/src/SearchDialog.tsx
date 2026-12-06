import { useEffect, useRef, useState } from 'react'
import { apiRequest, errorMessage } from './apiRequest'

export interface SearchHit {
  type: 'message' | 'memory' | 'skill' | 'event'
  botId: string
  botName: string
  threadId: string | null
  threadTitle: string | null
  messageId: string | null
  title: string
  snippet: string
  createdAt: number
}

interface Props {
  onOpenHit: (hit: SearchHit) => void
  onClose: () => void
}

export default function SearchDialog({ onOpenHit, onClose }: Props) {
  const dialogRef = useRef<HTMLDialogElement>(null)
  const inputRef = useRef<HTMLInputElement>(null)
  const [query, setQuery] = useState('')
  const [hits, setHits] = useState<SearchHit[]>([])
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState('')

  useEffect(() => {
    const dialog = dialogRef.current
    if (dialog && !dialog.open) {
      dialog.showModal()
      window.requestAnimationFrame(() => inputRef.current?.focus())
    }
  }, [])

  useEffect(() => {
    const value = query.trim()
    if (!value) {
      setHits([])
      setLoading(false)
      setError('')
      return
    }
    const controller = new AbortController()
    const timer = window.setTimeout(() => {
      setLoading(true)
      setError('')
      void apiRequest<SearchHit[]>(`/api/search?q=${encodeURIComponent(value)}`, 'GET', controller.signal)
        .then((results) => {
          if (!controller.signal.aborted) setHits(results)
        })
        .catch((cause) => {
          if (!controller.signal.aborted) setError(errorMessage(cause))
        })
        .finally(() => {
          if (!controller.signal.aborted) setLoading(false)
        })
    }, 220)
    return () => {
      window.clearTimeout(timer)
      controller.abort()
    }
  }, [query])

  return (
    <dialog
      ref={dialogRef}
      aria-labelledby="search-title"
      onClose={onClose}
      onClick={(event) => {
        if (event.target === event.currentTarget) event.currentTarget.close()
      }}
      className="m-auto max-h-[min(720px,calc(100dvh-1.5rem))] w-[calc(100%-1.5rem)] max-w-[720px] overflow-hidden rounded-2xl border border-[#deded7] bg-[#f9f8f5] p-0 text-[#292b25] shadow-[0_24px_70px_#17181155] backdrop:bg-[#1f201b]/45"
    >
      <div className="flex max-h-[min(720px,calc(100dvh-1.5rem))] flex-col">
        <header className="flex shrink-0 items-center gap-3 border-b border-[#e5e4dd] px-4 py-3">
          <svg aria-hidden="true" viewBox="0 0 20 20" className="size-4 shrink-0 text-[#62655b]" fill="none" stroke="currentColor" strokeWidth="1.7">
            <circle cx="8.5" cy="8.5" r="5.2" />
            <path d="m12.4 12.4 3.7 3.7" strokeLinecap="round" />
          </svg>
          <input
            ref={inputRef}
            aria-label="搜索消息、文件与 Bot 记忆"
            value={query}
            onChange={(event) => setQuery(event.target.value)}
            placeholder="搜索消息、文件与 Bot 记忆"
            className="min-w-0 flex-1 bg-transparent text-[14px] outline-none placeholder:text-[#8a8c83]"
          />
          <kbd className="rounded border border-[#deded7] bg-[#efefe9] px-1.5 py-0.5 text-[9px] text-[#777a70]">Esc</kbd>
        </header>

        <div className="min-h-0 flex-1 overflow-y-auto p-2">
          {!query.trim() && (
            <div className="px-3 py-12 text-center text-[12px] leading-6 text-[#777a70]">
              输入关键词，查找历史消息、附件文件名和 Bot 长期记忆。
            </div>
          )}
          {loading && <p role="status" className="px-3 py-5 text-[12px] text-[#73766c]">正在搜索…</p>}
          {error && <p role="alert" className="mx-1 rounded-lg border border-[#ead4cf] bg-[#fff7f4] px-3 py-2 text-[12px] text-[#8d3e35]">{error}</p>}
          {!loading && query.trim() && !error && hits.length === 0 && (
            <p className="px-3 py-8 text-center text-[12px] text-[#777a70]">没有找到匹配内容。</p>
          )}
          <ul className="space-y-1">
            {hits.map((hit, index) => (
              <li key={`${hit.type}-${hit.botId}-${hit.threadId}-${hit.messageId}-${hit.createdAt}-${index}`}>
                <button
                  type="button"
                  onClick={() => onOpenHit(hit)}
                  className="w-full rounded-xl px-3 py-2.5 text-left hover:bg-[#efefe9] focus-visible:bg-[#efefe9]"
                >
                  <span className="flex items-center gap-2">
                    <span className="rounded-full bg-[#e7ebdf] px-1.5 py-0.5 text-[9px] font-medium text-[#52643b]">
                      {hit.type === 'memory' ? '记忆' : hit.type === 'skill' ? 'Skill' : hit.type === 'event' ? '事件' : '消息'}
                    </span>
                    <span className="truncate text-[11px] font-semibold text-[#3f423a]">{hit.botName || hit.botId}</span>
                    {hit.threadTitle && <span className="truncate text-[10px] text-[#777a70]">/ {hit.threadTitle}</span>}
                    <span className="ml-auto shrink-0 text-[9px] text-[#96988f]">{hit.title}</span>
                  </span>
                  <span className="mt-1 block line-clamp-2 text-[12px] leading-5 text-[#5f6259]">{hit.snippet}</span>
                </button>
              </li>
            ))}
          </ul>
        </div>
      </div>
    </dialog>
  )
}
