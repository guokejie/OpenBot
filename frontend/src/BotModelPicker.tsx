import { useEffect, useRef, useState } from 'react'
import { apiRequest, errorMessage } from './apiRequest'
import type { AiProvider } from './AiProviderSettings'
import type { Bot } from './useBots'

interface AiProviderList {
  providers: AiProvider[]
  checkedAt: string
}

interface Props {
  bot: Bot
  thread: { modelId: string | null; running: boolean } | null
  onThreadModelChange: (modelId: string | null) => Promise<void>
  onBotUpdated: (bot: Bot) => void
  onOpenAiSettings: () => void
}

const providerNames: Record<string, string> = {
  codex: 'Codex',
  kimi: 'Kimi',
}

const providerIcons: Record<string, string> = {
  codex: '/icons/openai.svg',
  kimi: '/icons/kimi.svg',
}

export default function BotModelPicker({ bot, thread, onThreadModelChange, onBotUpdated, onOpenAiSettings }: Props) {
  const rootRef = useRef<HTMLDivElement>(null)
  const [open, setOpen] = useState(false)
  const [scope, setScope] = useState<'thread' | 'bot'>('thread')
  const [providers, setProviders] = useState<AiProvider[]>([])
  const [loading, setLoading] = useState(false)
  const [saving, setSaving] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const override = thread?.modelId ?? null
  const editingThread = scope === 'thread' && thread !== null
  const locked = editingThread && thread.running
  const effectiveModel = override ?? bot.aiModel
  const effectiveProvider = override ? 'codex' : bot.aiProviderId
  const label = effectiveModel && effectiveProvider === 'codex'
    ? `Codex · ${effectiveModel}`
    : effectiveProvider && effectiveModel
      ? `${providerNames[effectiveProvider] ?? effectiveProvider} · 当前不可用`
      : '未配置 AI'
  const ready = providers.filter((provider) => provider.id === 'codex' && provider.state === 'ready')

  useEffect(() => {
    if (!open) return
    const closeOutside = (event: PointerEvent) => {
      if (event.target instanceof Node && !rootRef.current?.contains(event.target)) setOpen(false)
    }
    const closeEscape = (event: KeyboardEvent) => {
      if (event.key === 'Escape') setOpen(false)
    }
    document.addEventListener('pointerdown', closeOutside)
    document.addEventListener('keydown', closeEscape)
    return () => {
      document.removeEventListener('pointerdown', closeOutside)
      document.removeEventListener('keydown', closeEscape)
    }
  }, [open])

  async function show() {
    const next = !open
    if (next) setScope(thread ? 'thread' : 'bot')
    setOpen(next)
    if (!next || providers.length) return
    setLoading(true)
    setError(null)
    try {
      const result = await apiRequest<AiProviderList>('/api/ai/providers')
      setProviders(result.providers)
    } catch (cause) {
      setError(errorMessage(cause))
    } finally {
      setLoading(false)
    }
  }

  async function pick(model: string | null) {
    setSaving(model ?? 'default')
    setError(null)
    try {
      if (editingThread) {
        await onThreadModelChange(model)
      } else {
        const updated = await apiRequest<Bot>(
          `/api/bots/${encodeURIComponent(bot.id)}`,
          'PATCH',
          undefined,
          JSON.stringify({ aiProviderId: 'codex', aiModel: model }),
        )
        onBotUpdated(updated)
      }
      setOpen(false)
    } catch (cause) {
      setError(errorMessage(cause))
    } finally {
      setSaving(null)
    }
  }

  return (
    <div ref={rootRef} className="relative min-w-0">
      <button
        type="button"
        aria-haspopup="menu"
        aria-expanded={open}
        aria-label={`当前模型：${label}。点击更换模型`}
        onClick={() => void show()}
        className="flex max-w-[320px] min-w-0 items-center gap-1.5 rounded-full bg-[#EFEFEC] px-2 py-1 text-[10px] text-[#5c5f55] hover:bg-[#e7e7e2]"
      >
        <span aria-hidden="true" className={`size-1.5 shrink-0 rounded-full ${effectiveProvider ? 'bg-[#58713b]' : 'bg-[#999b91]'}`} />
        <span className="truncate" title={override ? `${label} · 当前会话` : `${label} · Bot 默认`}>{label}</span>
        <span aria-hidden="true" className="shrink-0 text-[9px] text-[#898b82]">⌄</span>
      </button>

      {open && (
        <div
          role="menu"
          aria-label="选择 Bot 模型"
          className="absolute top-full left-0 z-50 mt-1.5 w-[310px] max-w-[calc(100vw-2rem)] overflow-hidden rounded-xl border border-[#deded7] bg-[#fffefa] p-1.5 text-[#292b25] shadow-[0_12px_34px_#24251c30]"
        >
          <div className="px-2 py-1.5">
            <p className="text-[12px] font-semibold">选择模型</p>
            {thread && (
              <div role="group" aria-label="模型应用范围" className="mt-1.5 flex gap-1 rounded-lg bg-[#eeede7] p-0.5">
                <button type="button" aria-pressed={editingThread} onClick={() => setScope('thread')} disabled={saving !== null} className="flex-1 rounded-md py-1 text-[11px] aria-pressed:bg-white">当前会话</button>
                <button type="button" aria-pressed={!editingThread} onClick={() => setScope('bot')} disabled={saving !== null} className="flex-1 rounded-md py-1 text-[11px] aria-pressed:bg-white">Bot 默认</button>
              </div>
            )}
            {locked && <p className="mt-1.5 text-[11px] text-[#73766c]">当前任务结束后可切换会话模型。</p>}
            {!editingThread && override && <p className="mt-1.5 text-[11px] text-[#73766c]">当前会话已单独指定模型。</p>}
          </div>
          {loading && <p role="status" className="px-2 py-3 text-[12px] text-[#73766c]">正在读取模型…</p>}
          {error && <p role="alert" className="mx-1 my-1 rounded-lg bg-[#fff0eb] px-2 py-1.5 text-[11px] text-[#8d3e35]">{error}</p>}
          {!loading && ready.length === 0 && (
            <div className="mx-1 mb-1 rounded-lg bg-[#f5f4ef] px-2.5 py-2 text-[11px] leading-5 text-[#686b62]">
              还没有已就绪的 Codex。
              <button
                type="button"
                onClick={() => {
                  setOpen(false)
                  onOpenAiSettings()
                }}
                className="ml-1 font-medium text-[#4f5249] underline underline-offset-2"
              >
                去配置 AI
              </button>
            </div>
          )}
          {editingThread && (
            <button type="button" role="menuitemradio" aria-checked={!override} disabled={locked || saving !== null}
              onClick={() => void pick(null)} className="flex w-full items-center justify-between rounded-lg px-2 py-1.5 text-left text-[12px] hover:bg-[#efefe9] disabled:opacity-55">
              跟随 Bot 默认 {(!override || saving === 'default') && <span>{saving === 'default' ? '保存中…' : '✓'}</span>}
            </button>
          )}
          {!loading && ready.map((provider) => (
            <section key={provider.id} className="border-t border-[#ecebe5] px-1 py-1.5 first:border-t-0">
              <div className="flex items-center gap-2 px-1.5 py-1">
                <img src={providerIcons[provider.id]} alt="" className="size-4 object-contain" />
                <span className="text-[11px] font-semibold text-[#52564d]">{providerNames[provider.id] ?? provider.name}</span>
                <span className="ml-auto text-[10px] text-[#85877e]">{provider.models.length} 个模型</span>
              </div>
              <div className="max-h-[240px] overflow-y-auto">
                {provider.models.map((model) => {
                  const current = editingThread ? override === model.id : bot.aiModel === model.id && bot.aiProviderId === provider.id
                  const savingThis = saving === model.id
                  return (
                    <button
                      key={model.id}
                      type="button"
                      role="menuitemradio"
                      aria-checked={current}
                      disabled={locked || saving !== null}
                      onClick={() => void pick(model.id)}
                      className="flex w-full items-center gap-2 rounded-lg px-2 py-1.5 text-left text-[12px] hover:bg-[#efefe9] disabled:opacity-55"
                    >
                      <span className="min-w-0 flex-1 truncate">{model.label}</span>
                      {savingThis && <span className="text-[10px] text-[#777a70]">保存中…</span>}
                      {current && <span aria-hidden="true" className="text-[12px] text-[#4f5249]">✓</span>}
                    </button>
                  )
                })}
              </div>
            </section>
          ))}
          <button
            type="button"
            onClick={() => {
              setOpen(false)
              onOpenAiSettings()
            }}
            className="mt-1 flex w-full items-center justify-between border-t border-[#ecebe5] px-2.5 py-2 text-[11px] text-[#62655b] hover:bg-[#efefe9]"
          >
            管理 AI 账户
            <span aria-hidden="true">›</span>
          </button>
        </div>
      )}
    </div>
  )
}
