import { useEffect, useState } from 'react'
import { apiRequest, errorMessage } from './apiRequest'

interface JournalEntry {
  id: string
  path: string
  action: string
  actor: string
  before: string | null
  after: string | null
  createdAt: number
}

export default function MemoryJournal({ botId, onReverted }: { botId: string; onReverted: () => void }) {
  const base = `/api/bots/${encodeURIComponent(botId)}/memory/journal`
  const [entries, setEntries] = useState<JournalEntry[]>([])
  const [open, setOpen] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')

  useEffect(() => {
    setEntries([])
    setOpen(false)
  }, [botId])

  async function load() {
    setBusy(true)
    setError('')
    try {
      setEntries(await apiRequest<JournalEntry[]>(base))
    } catch (cause) {
      setError(errorMessage(cause))
    } finally {
      setBusy(false)
    }
  }

  async function toggle() {
    const next = !open
    setOpen(next)
    if (next) await load()
  }

  async function revert(id: string) {
    setBusy(true)
    setError('')
    try {
      await apiRequest(base + `/${encodeURIComponent(id)}/revert`, 'POST')
      await load()
      onReverted()
    } catch (cause) {
      setError(errorMessage(cause))
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="mt-3 border-t border-[#d8d8d5] pt-3">
      <button type="button" onClick={() => void toggle()} className="flex w-full items-center justify-between text-left text-[11px] font-medium text-[#55584f]">
        <span>变更历史</span>
        <span className="text-[10px] text-[#85877e]">{open ? '收起' : '查看'}</span>
      </button>
      {open && (
        <div className="mt-2 space-y-1.5">
          {busy && <p className="text-[10px] text-[#777a70]">正在读取…</p>}
          {error && <p role="alert" className="text-[10px] text-[#8d3e35]">{error}</p>}
          {!busy && entries.length === 0 && <p className="text-[10px] text-[#777a70]">还没有记忆变更。</p>}
          {entries.slice().reverse().map((entry) => (
            <div key={entry.id} className="flex items-center gap-2 rounded-lg bg-[#f3f3ef] px-2.5 py-2 text-[10px]">
              <span className="min-w-0 flex-1 truncate text-[#55584f]" title={entry.path}>{entry.path}</span>
              <span className="shrink-0 text-[#85877e]">{entry.actor} · {entry.action}</span>
              <button type="button" disabled={busy} onClick={() => void revert(entry.id)} className="shrink-0 text-[#46552c] underline underline-offset-2 disabled:opacity-50">恢复</button>
            </div>
          ))}
        </div>
      )}
    </div>
  )
}
