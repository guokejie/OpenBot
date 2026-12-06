import { useEffect, useState } from 'react'
import { apiRequest, errorMessage } from './apiRequest'

export interface MemoryTopicSummary {
  name: string
  title: string
  description: string
  revision: string
  updatedAt: number
}

interface MemoryTopic extends MemoryTopicSummary {
  text: string
}

interface Props {
  botId: string
  topics: MemoryTopicSummary[]
  onChanged: () => void
}

const emptyTopic = { name: '', title: '', text: '', revision: '' }

export default function BotMemoryTopics({ botId, topics, onChanged }: Props) {
  const base = `/api/bots/${encodeURIComponent(botId)}/memory/topics`
  const [draft, setDraft] = useState<MemoryTopic | typeof emptyTopic | null>(null)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [confirmDelete, setConfirmDelete] = useState(false)

  useEffect(() => {
    setDraft(null)
    setConfirmDelete(false)
  }, [botId])

  async function open(name: string) {
    setBusy(true)
    setError('')
    setConfirmDelete(false)
    try {
      setDraft(await apiRequest<MemoryTopic>(`${base}/${encodeURIComponent(name)}`))
    } catch (cause) {
      setError(errorMessage(cause))
    } finally {
      setBusy(false)
    }
  }

  async function save() {
    if (!draft || !draft.name.trim() || !draft.title.trim() || busy) return
    setBusy(true)
    setError('')
    try {
      const saved = await apiRequest<MemoryTopic>(`${base}/${encodeURIComponent(draft.name.trim())}`, 'PUT', undefined, JSON.stringify({
        title: draft.title.trim(),
        text: draft.text,
        revision: draft.revision || undefined,
      }))
      setDraft(saved)
      onChanged()
    } catch (cause) {
      setError(errorMessage(cause))
    } finally {
      setBusy(false)
    }
  }

  async function remove() {
    if (!draft || !draft.revision || busy) return
    if (!confirmDelete) {
      setConfirmDelete(true)
      return
    }
    setBusy(true)
    setError('')
    try {
      await apiRequest<boolean>(`${base}/${encodeURIComponent(draft.name)}`, 'DELETE')
      setDraft(null)
      setConfirmDelete(false)
      onChanged()
    } catch (cause) {
      setError(errorMessage(cause))
    } finally {
      setBusy(false)
    }
  }

  return (
    <section className="mt-4 rounded-xl border border-[#d8d8d5] bg-[#f3f3f0] p-3.5">
      <div className="flex items-center justify-between gap-3">
        <div>
          <h5 className="text-[12px] font-semibold text-[#30322c]">主题记忆</h5>
          <p className="mt-0.5 text-[11px] leading-5 text-[#696c63]">把项目、客户和长期资料放在独立主题中，按需读取。</p>
        </div>
        <button
          type="button"
          onClick={() => {
            setDraft({ ...emptyTopic })
            setError('')
            setConfirmDelete(false)
          }}
          className="shrink-0 rounded-lg border border-[#d5d5cd] bg-white px-2.5 py-1.5 text-[11px] font-medium text-[#41443a] hover:bg-[#f7f7f3]"
        >
          新建主题
        </button>
      </div>

      {topics.length > 0 && (
        <div className="mt-3 flex flex-wrap gap-1.5">
          {topics.map((topic) => (
            <button
              type="button"
              key={topic.name}
              onClick={() => void open(topic.name)}
              className={`max-w-full rounded-lg border px-2.5 py-1.5 text-left ${draft?.name === topic.name ? 'border-[#899476] bg-white' : 'border-[#d9d9d2] bg-[#e9e9e5] hover:bg-white'}`}
            >
              <span className="block truncate text-[11px] font-medium text-[#3f423a]">{topic.title}</span>
              <span className="mt-0.5 block truncate font-mono text-[9px] text-[#7b7e74]">{topic.name}</span>
            </button>
          ))}
        </div>
      )}

      {topics.length === 0 && !draft && <p className="mt-3 text-[11px] text-[#777a70]">还没有主题记忆。</p>}

      {draft && (
        <div className="mt-3 space-y-2 rounded-xl border border-[#deded7] bg-white p-3">
          <div className="grid gap-2 sm:grid-cols-2">
            <label className="block">
              <span className="text-[10px] font-medium text-[#61645b]">名称</span>
              <input
                aria-label="主题名称"
                value={draft.name}
                disabled={Boolean(draft.revision)}
                onChange={(event) => setDraft({ ...draft, name: event.target.value.toLowerCase().replace(/[^a-z0-9-]/g, '-') })}
                placeholder="project-openbot"
                className="mt-1 h-8 w-full rounded-md border border-[#d9d9d2] px-2 font-mono text-[11px] outline-none focus:border-[#899476] disabled:bg-[#efefeb]"
              />
            </label>
            <label className="block">
              <span className="text-[10px] font-medium text-[#61645b]">标题</span>
              <input
                aria-label="主题标题"
                value={draft.title}
                onChange={(event) => setDraft({ ...draft, title: event.target.value })}
                placeholder="OpenBot 项目"
                className="mt-1 h-8 w-full rounded-md border border-[#d9d9d2] px-2 text-[11px] outline-none focus:border-[#899476]"
              />
            </label>
          </div>
          <textarea
            aria-label="主题内容"
            value={draft.text}
            onChange={(event) => setDraft({ ...draft, text: event.target.value })}
            rows={7}
            placeholder="记录这个主题下长期有效的事实、决策和约定。"
            className="block w-full resize-y rounded-lg border border-[#d9d9d2] bg-[#fafaf7] px-2.5 py-2 text-[12px] leading-5 outline-none focus:border-[#899476]"
          />
          {error && <p role="alert" className="text-[10px] text-[#8d3e35]">{error}</p>}
          <div className="flex items-center justify-end gap-2">
            {draft.revision && (
              <button
                type="button"
                disabled={busy}
                onClick={() => void remove()}
                className={`rounded-lg px-2.5 py-1.5 text-[10px] font-medium ${confirmDelete ? 'bg-[#8d3e35] text-white' : 'text-[#8d3e35] hover:bg-[#fff0eb]'}`}
              >
                {confirmDelete ? '确认删除' : '删除'}
              </button>
            )}
            <button type="button" disabled={busy} onClick={() => setDraft(null)} className="px-2 py-1.5 text-[10px] text-[#686b62]">取消</button>
            <button
              type="button"
              disabled={busy || !draft.name.trim() || !draft.title.trim()}
              onClick={() => void save()}
              className="rounded-lg bg-[#444641] px-3 py-1.5 text-[10px] font-medium text-white disabled:opacity-50"
            >
              {busy ? '保存中…' : '保存主题'}
            </button>
          </div>
        </div>
      )}
    </section>
  )
}
