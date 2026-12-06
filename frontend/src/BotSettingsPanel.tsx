import { useCallback, useEffect, useState } from 'react'
import BotAvatar from './BotAvatar'
import BotConnectedAppsSettings from './BotConnectedAppsSettings'
import BotSoulSettings from './BotSoulSettings'
import BotMemorySettings from './BotMemorySettings'
import { apiRequest, errorMessage } from './apiRequest'
import type { AiProvider } from './AiProviderSettings'
import type { Bot } from './useBots'

interface AiProviderList {
  providers: AiProvider[]
  checkedAt: string
}

interface Props {
  bot: Bot
  onBotUpdated: (bot: Bot) => void
  onOpenAiSettings: () => void
  toolProviders: string[]
  connectedProviders: string[]
  connectorLoading: boolean
  onOpenConnectors: () => void
}

const providerNames: Record<string, string> = {
  codex: 'Codex',
}

export default function BotSettingsPanel({
  bot,
  onBotUpdated,
  onOpenAiSettings,
  toolProviders,
  connectedProviders,
  connectorLoading,
  onOpenConnectors,
}: Props) {
  const [providers, setProviders] = useState<AiProvider[]>([])
  const [providerId, setProviderId] = useState(bot.aiProviderId ?? '')
  const [model, setModel] = useState(bot.aiModel ?? '')
  const [loading, setLoading] = useState(true)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [saved, setSaved] = useState(false)

  const loadProviders = useCallback(async () => {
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
  }, [])

  useEffect(() => {
    void loadProviders()
  }, [loadProviders])

  useEffect(() => {
    setProviderId(bot.aiProviderId ?? '')
    setModel(bot.aiModel ?? '')
    setSaved(false)
  }, [bot.id, bot.aiProviderId, bot.aiModel])

  const selectedProvider = providers.find((provider) => provider.id === providerId)
  const chatProviders = providers.filter((provider) => provider.id === 'codex')
  const readyProviders = chatProviders.filter((provider) => provider.state === 'ready')

  function chooseProvider(nextId: string) {
    setProviderId(nextId)
    const provider = providers.find((candidate) => candidate.id === nextId)
    setModel(provider?.state === 'ready' ? provider.defaultModel : '')
    setSaved(false)
  }

  async function save() {
    if (!providerId || !model) {
      setError('请选择可用的 AI 提供方和模型')
      return
    }
    if (providerId !== 'codex') {
      setError('当前 Bot 对话仅支持 Codex')
      return
    }
    setSaving(true)
    setError(null)
    setSaved(false)
    try {
      const updated = await apiRequest<Bot>(
        `/api/bots/${encodeURIComponent(bot.id)}`,
        'PATCH',
        undefined,
        JSON.stringify({ aiProviderId: providerId, aiModel: model }),
      )
      onBotUpdated(updated)
      setSaved(true)
    } catch (cause) {
      setError(errorMessage(cause))
    } finally {
      setSaving(false)
    }
  }

  async function clearBinding() {
    setSaving(true)
    setError(null)
    setSaved(false)
    try {
      const updated = await apiRequest<Bot>(
        `/api/bots/${encodeURIComponent(bot.id)}`,
        'PATCH',
        undefined,
        JSON.stringify({ aiProviderId: null, aiModel: null }),
      )
      onBotUpdated(updated)
      setProviderId('')
      setModel('')
      setSaved(true)
    } catch (cause) {
      setError(errorMessage(cause))
    } finally {
      setSaving(false)
    }
  }

  return (
    <div className="mx-auto max-w-[590px]">
      <h3 className="text-[18px] font-semibold tracking-tight">Bot 设置</h3>
      <p className="mt-1 text-[13px] leading-5 text-[#686b62]">管理 {bot.name} 的长期指令、AI 模型与连接应用。</p>

      <div className="mt-5 flex items-center gap-3 rounded-xl border border-[#dfded7] bg-[#fffefa] p-4">
        <BotAvatar bot={bot} className="size-10 text-[18px]" />
        <div className="min-w-0 flex-1">
          <p className="truncate text-[14px] font-semibold">{bot.name}</p>
          <p className="mt-0.5 truncate text-[12px] text-[#696c63]">
            {bot.soul.trim().split('\n')[0] || bot.description || '还没有 Bot 指令'}
          </p>
        </div>
      </div>

      <BotSoulSettings bot={bot} onBotUpdated={onBotUpdated} />
      <BotMemorySettings key={bot.id} botId={bot.id} />

      <section className="mt-5 rounded-xl border border-[#dfded7] bg-[#fffefa]">
        <div className="border-b border-[#ecebe5] px-4 py-3.5">
          <h4 className="text-[13px] font-semibold">AI 与模型</h4>
          <p className="mt-0.5 text-[12px] leading-5 text-[#696c63]">只有已经安装并登录的 AI 提供方才能被选择。</p>
        </div>

        {loading ? (
          <p role="status" className="px-4 py-5 text-[12px] text-[#696c63]">正在读取 AI 提供方…</p>
        ) : (
          <div className="space-y-4 px-4 py-4">
            {(bot.aiProviderId || bot.aiModel) && bot.aiProviderId !== 'codex' && (
              <div className="rounded-lg border border-[#e7dfcc] bg-[#faf6ec] px-3 py-2.5 text-[12px] leading-5 text-[#6d5a35]">
                当前 Bot 绑定的提供方暂不支持对话，请切换为 Codex。
              </div>
            )}
            {readyProviders.length === 0 && (
              <div className="rounded-lg border border-[#e7dfcc] bg-[#faf6ec] px-3 py-2.5 text-[12px] leading-5 text-[#6d5a35]">
                目前没有可用的 Codex。请先完成安装和登录。
                <button type="button" onClick={onOpenAiSettings} className="ml-1 font-medium underline underline-offset-2">
                  去配置 AI
                </button>
              </div>
            )}

            <label className="block">
              <span className="text-[12px] font-medium text-[#4e5148]">AI 提供方</span>
              <select
                value={providerId}
                onChange={(event) => chooseProvider(event.target.value)}
                className="mt-1.5 w-full rounded-lg border border-[#deded5] bg-white px-3 py-2 text-[13px] outline-none focus:border-[#9da68e]"
              >
                <option value="">未选择</option>
                {chatProviders.map((provider) => (
                  <option key={provider.id} value={provider.id} disabled={provider.state !== 'ready'}>
                    {providerNames[provider.id] ?? provider.name}
                    {provider.state === 'ready' ? '' : `（${provider.state === 'needs-sign-in' ? '未登录' : provider.state === 'not-installed' ? '未安装' : '需要处理'}）`}
                  </option>
                ))}
              </select>
            </label>

            <label className="block">
              <span className="text-[12px] font-medium text-[#4e5148]">模型</span>
              <select
                value={model}
                disabled={!selectedProvider || selectedProvider.state !== 'ready'}
                onChange={(event) => {
                  setModel(event.target.value)
                  setSaved(false)
                }}
                className="mt-1.5 w-full rounded-lg border border-[#deded5] bg-white px-3 py-2 text-[13px] outline-none focus:border-[#9da68e] disabled:bg-[#f2f1ed] disabled:text-[#909188]"
              >
                <option value="">未选择</option>
                {selectedProvider?.models.map((option) => (
                  <option key={option.id} value={option.id}>{option.label}</option>
                ))}
              </select>
            </label>

            {selectedProvider && (
              <p className="text-[12px] text-[#696c63]">
                {selectedProvider.name}
                {selectedProvider.version ? ` · v${selectedProvider.version}` : ''}
                {' · '}
                {selectedProvider.models.length} 个模型
              </p>
            )}
          </div>
        )}
      </section>

      <BotConnectedAppsSettings
        bot={bot}
        toolProviders={toolProviders}
        connectedProviders={connectedProviders}
        loading={connectorLoading}
        onBotUpdated={onBotUpdated}
        onOpenConnectors={onOpenConnectors}
      />

      {error && <p role="alert" className="mt-3 rounded-lg border border-[#ead4cf] bg-[#fff7f4] px-3 py-2 text-[12px] text-[#8d3e35]">{error}</p>}
      {saved && <p role="status" className="mt-3 text-[12px] text-[#4f6b43]">Bot 的模型设置已保存。</p>}

      <div className="mt-4 flex flex-wrap justify-end gap-2">
        {(bot.aiProviderId || bot.aiModel) && (
          <button
            type="button"
            disabled={saving}
            onClick={() => void clearBinding()}
            className="rounded-lg px-3 py-2 text-[12px] text-[#8d3e35] hover:bg-[#fff0eb] disabled:opacity-50"
          >
            解除绑定
          </button>
        )}
        <button
          type="button"
          disabled={saving || loading || !providerId || !model || providerId !== 'codex'}
          onClick={() => void save()}
          className="rounded-lg border border-[#d2d2cb] bg-[#EFEFEC] px-4 py-2 text-[12px] font-medium text-[#3f423c] hover:bg-[#e6e6e2] disabled:cursor-wait disabled:opacity-50"
        >
          {saving ? '保存中…' : '保存模型设置'}
        </button>
      </div>
    </div>
  )
}
