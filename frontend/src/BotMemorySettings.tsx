import { useEffect, useState } from 'react'
import { apiRequest, errorMessage } from './apiRequest'

interface BotMemory {
  enabled: boolean
  text: string
  revision: string
  maxBytes: number
  maxLines: number
}

export default function BotMemorySettings({ botId }: { botId: string }) {
  const url = `/api/bots/${encodeURIComponent(botId)}/memory`
  const [memory, setMemory] = useState<BotMemory | null>(null)
  const [draft, setDraft] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [saved, setSaved] = useState(false)

  useEffect(() => {
    const controller = new AbortController()
    void apiRequest<BotMemory>(url, 'GET', controller.signal).then((value) => {
      setMemory(value)
      setDraft(value.text)
    }).catch((cause) => {
      if (!controller.signal.aborted) setError(errorMessage(cause))
    })
    return () => controller.abort()
  }, [url])

  const bytes = new TextEncoder().encode(draft).length
  const lines = draft ? draft.replace(/\n$/, '').split('\n').length : 0
  const overLimit = memory !== null && (bytes > memory.maxBytes || lines > memory.maxLines)

  async function save() {
    if (!memory || busy || overLimit || draft === memory.text) return
    setBusy(true)
    setError('')
    setSaved(false)
    try {
      const value = await apiRequest<BotMemory>(url, 'PUT', undefined, JSON.stringify({
        text: draft,
        revision: memory.revision,
      }))
      setMemory(value)
      setDraft(value.text)
      setSaved(true)
    } catch (cause) {
      setError(errorMessage(cause))
    } finally {
      setBusy(false)
    }
  }

  async function toggle() {
    if (!memory || busy) return
    setBusy(true)
    setError('')
    try {
      const value = await apiRequest<BotMemory>(url, 'PATCH', undefined, JSON.stringify({ enabled: !memory.enabled }))
      setMemory({ ...memory, enabled: value.enabled })
    } catch (cause) {
      setError(errorMessage(cause))
    } finally {
      setBusy(false)
    }
  }

  async function reload() {
    setBusy(true)
    setError('')
    setSaved(false)
    try {
      const value = await apiRequest<BotMemory>(url)
      setMemory(value)
      setDraft(value.text)
    } catch (cause) {
      setError(errorMessage(cause))
    } finally {
      setBusy(false)
    }
  }

  return (
    <section className="mt-5 rounded-xl border border-[#D8D8D5] bg-[#E9E9E7] p-4">
      <div className="flex items-start justify-between gap-3">
        <div>
          <h4 className="text-[13px] font-semibold text-[#30302E]">Bot 记忆</h4>
          <p className="mt-0.5 text-[12px] leading-5 text-[#595957]">在这个 Bot 的会话之间保留偏好和事实。</p>
        </div>
        {memory && (
          <label className="flex cursor-pointer items-center gap-1.5 text-[12px] text-[#41413F]">
            <input
              type="checkbox"
              checked={memory.enabled}
              disabled={busy}
              onChange={() => void toggle()}
              className="accent-[#444442]"
            />
            使用记忆
          </label>
        )}
      </div>

      {memory && (
        <>
          <textarea
            aria-label="长期记忆"
            value={draft}
            onChange={(event) => {
              setDraft(event.target.value)
              setSaved(false)
            }}
            disabled={busy}
            placeholder="例如：销售周报默认按实收金额统计。"
            className="mt-3 block min-h-28 w-full resize-y rounded-lg border border-[#D4D4D1] bg-[#F4F4F3] px-3 py-2 text-[13px] leading-6 text-[#30302E] outline-none placeholder:text-[#767674] focus:border-[#777775] disabled:opacity-60"
          />
          <div className="mt-2 flex flex-wrap items-center justify-between gap-2">
            <span className={`text-[11px] ${overLimit ? 'text-[#8d3e35]' : 'text-[#595957]'}`}>
              {overLimit
                ? '请将记忆缩短到 24 KB、200 行以内。'
                : `${lines} / ${memory.maxLines} 行 · ${(bytes / 1024).toFixed(1)} / ${memory.maxBytes / 1024} KB`}
            </span>
            <div className="flex items-center gap-2">
              {draft && (
                <button
                  type="button"
                  disabled={busy}
                  onClick={() => {
                    setDraft('')
                    setSaved(false)
                  }}
                  className="px-2 py-1.5 text-[12px] text-[#595957] hover:text-[#30302E] disabled:opacity-50"
                >
                  清空草稿
                </button>
              )}
              <button
                type="button"
                disabled={busy || overLimit || draft === memory.text}
                onClick={() => void save()}
                className="rounded-md bg-[#444442] px-3 py-1.5 text-[12px] font-medium text-white hover:bg-[#333331] disabled:opacity-50"
              >
                保存记忆
              </button>
            </div>
          </div>
        </>
      )}

      {!memory && !error && <p role="status" className="mt-3 text-[12px] text-[#595957]">正在读取记忆…</p>}
      {error && (
        <div className="mt-3 flex flex-wrap items-center gap-2 text-[12px]">
          <p role="alert" className="text-[#8d3e35]">{error}</p>
          <button type="button" disabled={busy} onClick={() => void reload()} className="text-[#41413F] underline">
            重新加载
          </button>
        </div>
      )}
      {saved && <p role="status" className="mt-2 text-[11px] text-[#595957]">记忆已保存。</p>}
    </section>
  )
}
