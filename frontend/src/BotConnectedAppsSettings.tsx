import { useEffect, useState } from 'react'
import { apiRequest, errorMessage } from './apiRequest'
import type { Bot } from './useBots'

interface Props {
  bot: Bot
  toolProviders: string[]
  connectedProviders: string[]
  loading: boolean
  onBotUpdated: (bot: Bot) => void
  onOpenConnectors: () => void
}

const appNames: Record<string, string> = {
  gmail: 'Gmail',
  github: 'GitHub',
}

function AppSwitch({
  checked,
  disabled,
  label,
  onChange,
}: {
  checked: boolean
  disabled?: boolean
  label: string
  onChange: () => void
}) {
  return (
    <button
      type="button"
      role="switch"
      aria-checked={checked}
      aria-label={label}
      disabled={disabled}
      onClick={onChange}
      className={`relative h-6 w-10 shrink-0 rounded-full transition-colors disabled:cursor-not-allowed disabled:opacity-50 ${
        checked ? 'bg-[#4b4e48]' : 'bg-[#d5d5ce]'
      }`}
    >
      <span
        aria-hidden="true"
        className={`absolute top-0.5 size-5 rounded-full bg-white shadow-sm transition-transform ${
          checked ? 'translate-x-[18px]' : 'translate-x-0.5'
        }`}
      />
    </button>
  )
}

export default function BotConnectedAppsSettings({
  bot,
  toolProviders,
  connectedProviders,
  loading,
  onBotUpdated,
  onOpenConnectors,
}: Props) {
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [saved, setSaved] = useState(false)

  useEffect(() => {
    setError(null)
    setSaved(false)
  }, [bot.id])

  const apps = [...new Set(toolProviders)].filter((provider) => provider === 'gmail' || provider === 'github')
  const connected = new Set(connectedProviders)

  async function update(patch: Pick<Bot, 'connectedAppsEnabled'> | Pick<Bot, 'connectorScopes'>) {
    if (saving) return
    setSaving(true)
    setError(null)
    setSaved(false)
    try {
      const updated = await apiRequest<Bot>(
        `/api/bots/${encodeURIComponent(bot.id)}`,
        'PATCH',
        undefined,
        JSON.stringify(patch),
      )
      onBotUpdated(updated)
      setSaved(true)
    } catch (cause) {
      setError(errorMessage(cause))
    } finally {
      setSaving(false)
    }
  }

  function setScope(provider: string, scope: 'read' | 'write' | null) {
    const next = { ...bot.connectorScopes }
    if (scope === null) {
      delete next[provider]
    } else {
      next[provider] = scope
    }
    void update({ connectorScopes: next })
  }

  return (
    <section className="mt-5 rounded-xl border border-[#dfded7] bg-[#EFEFEC]">
      <div className="flex items-center gap-4 border-b border-[#d8d8d2] px-4 py-3.5">
        <div className="min-w-0 flex-1">
          <h4 className="text-[13px] font-semibold">连接的应用</h4>
          <p className="mt-0.5 text-[12px] leading-5 text-[#696c63]">
            控制 {bot.name} 在对话中可以使用哪些已连接账号。默认关闭。
          </p>
        </div>
        <AppSwitch
          checked={bot.connectedAppsEnabled}
          disabled={saving}
          label={`允许 ${bot.name} 使用连接的应用`}
          onChange={() => void update({ connectedAppsEnabled: !bot.connectedAppsEnabled })}
        />
      </div>

      {bot.connectedAppsEnabled && (
        <div className="space-y-3 px-4 py-3.5">
          {loading ? (
            <p role="status" className="text-[12px] text-[#696c63]">正在检查已连接账号…</p>
          ) : apps.length === 0 ? (
            <div className="rounded-lg border border-[#deded7] bg-[#f6f6f3] px-3 py-3">
              <p className="text-[12px] leading-5 text-[#60635b]">
                尚未配置 Composio 应用，或后端没有可用的 Auth Config。
              </p>
              <button
                type="button"
                onClick={onOpenConnectors}
                className="mt-2 rounded-lg border border-[#d2d2cb] bg-[#EFEFEC] px-3 py-1.5 text-[12px] font-medium hover:bg-[#e6e6e2]"
              >
                打开连接器
              </button>
            </div>
          ) : (
            apps.map((provider) => {
              const scope = bot.connectorScopes[provider]
              const isConnected = connected.has(provider)
              return (
                <div key={provider} className="rounded-lg border border-[#deded7] bg-[#f6f6f3] p-3">
                  <div className="flex items-center gap-3">
                    <span aria-hidden="true" className="grid size-8 shrink-0 place-items-center rounded-lg bg-[#e4e4df] text-[12px] font-semibold text-[#4d5049]">
                      {appNames[provider]?.slice(0, 1) ?? provider.slice(0, 1).toUpperCase()}
                    </span>
                    <div className="min-w-0 flex-1">
                      <p className="text-[12px] font-medium">{appNames[provider] ?? provider}</p>
                      <p className={`mt-0.5 text-[11px] ${isConnected ? 'text-[#526447]' : 'text-[#7b6b45]'}`}>
                        {isConnected ? '账号已连接' : '尚未连接账号'}
                      </p>
                    </div>
                    {!isConnected && (
                      <button
                        type="button"
                        onClick={onOpenConnectors}
                        className="rounded-lg border border-[#d2d2cb] px-2.5 py-1.5 text-[11px] font-medium hover:bg-[#e8e8e4]"
                      >
                        连接
                      </button>
                    )}
                  </div>
                  <div className="mt-3 grid grid-cols-3 rounded-lg border border-[#d6d6cf] bg-[#e8e8e4] p-0.5" aria-label={`${appNames[provider] ?? provider}权限`}>
                    {([
                      ['关闭', null],
                      ['只读', 'read'],
                      ['读写', 'write'],
                    ] as const).map(([label, value]) => (
                      <button
                        key={label}
                        type="button"
                        disabled={saving || (!isConnected && value !== null)}
                        aria-pressed={scope === value || (value === null && !scope)}
                        onClick={() => setScope(provider, value)}
                        className="rounded-[7px] px-2 py-1.5 text-[11px] font-medium text-[#666960] transition-colors hover:text-[#2e302b] disabled:cursor-not-allowed disabled:opacity-45 aria-pressed:bg-[#EFEFEC] aria-pressed:text-[#2e302b] aria-pressed:shadow-sm"
                      >
                        {label}
                      </button>
                    ))}
                  </div>
                  <p className="mt-2 text-[11px] leading-4 text-[#787b71]">
                    {scope === 'read'
                      ? '只允许搜索和读取；写操作会被运行时拒绝。'
                      : scope === 'write'
                        ? '可以使用写操作；每次写入仍会请求你确认。'
                        : '这个 Bot 不会看到该应用的任何工具。'}
                  </p>
                </div>
              )
            })
          )}

          {apps.some((provider) => connected.has(provider)) && (
            <button
              type="button"
              onClick={onOpenConnectors}
              className="text-[11px] font-medium text-[#5c6057] underline underline-offset-2 hover:text-[#2f322c]"
            >
              管理已连接账号
            </button>
          )}
        </div>
      )}

      {error && <p role="alert" className="mx-4 mb-3 rounded-lg border border-[#ead4cf] bg-[#fff7f4] px-3 py-2 text-[12px] text-[#8d3e35]">{error}</p>}
      {saved && <p role="status" className="mx-4 pb-3 text-[11px] text-[#526447]">应用权限已保存。</p>}
    </section>
  )
}
