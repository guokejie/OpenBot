import { useEffect, useRef, useState } from 'react'
import AiProviderSettings from './AiProviderSettings'
import BotSettingsPanel from './BotSettingsPanel'
import type { Bot } from './useBots'
import type { ConnectorStatus } from './useConnectors'

export type BackendHealth = 'pending' | 'online' | 'offline'

type SettingsPage = 'overview' | 'bot' | 'ai' | 'connectors' | 'appearance'

interface Props {
  health: BackendHealth
  activeBot: Bot | null
  initialPage?: SettingsPage
  connectorCount: number
  connectorLoading: boolean
  connectorError: string | null
  connectorToolProviders: string[]
  connectorConnectedProviders: string[]
  connectorStatus: ConnectorStatus
  sidebarOpen: boolean
  onToggleSidebar: () => void
  onRefreshConnectors: () => void
  onEnsureConnectorSession: () => Promise<ConnectorStatus>
  onOpenConnectors: () => void
  onBotUpdated: (bot: Bot) => void
  onClose: () => void
}

const pages: Array<{ id: SettingsPage; label: string; mark: string }> = [
  { id: 'overview', label: '概览', mark: '◫' },
  { id: 'bot', label: 'Bot', mark: '◎' },
  { id: 'ai', label: 'AI', mark: '✦' },
  { id: 'connectors', label: '连接器', mark: '⌘' },
  { id: 'appearance', label: '外观', mark: '◐' },
]

const healthText: Record<BackendHealth, string> = {
  pending: '正在连接',
  online: '运行中',
  offline: '未连接',
}

function SettingRow({
  title,
  description,
  children,
}: {
  title: string
  description?: string
  children?: React.ReactNode
}) {
  return (
    <div className="flex items-center gap-4 border-b border-[#ecebe5] px-4 py-3.5 last:border-b-0">
      <div className="min-w-0 flex-1">
        <p className="text-[13px] font-medium leading-5 text-[#30322c]">{title}</p>
        {description && <p className="mt-0.5 text-[12px] leading-[18px] text-[#6d7066]">{description}</p>}
      </div>
      {children}
    </div>
  )
}

function Switch({
  checked,
  onChange,
  label,
}: {
  checked: boolean
  onChange: () => void
  label: string
}) {
  return (
    <button
      type="button"
      role="switch"
      aria-checked={checked}
      aria-label={label}
      onClick={onChange}
      className={`relative h-6 w-10 shrink-0 rounded-full transition-colors ${checked ? 'bg-[#4b4e48]' : 'bg-[#d5d5ce]'}`}
    >
      <span
        aria-hidden="true"
        className={`absolute top-0.5 size-5 rounded-full bg-white shadow-sm transition-transform ${checked ? 'translate-x-[18px]' : 'translate-x-0.5'}`}
      />
    </button>
  )
}

export default function SettingsDialog({
  health,
  activeBot,
  initialPage = 'overview',
  connectorCount,
  connectorLoading,
  connectorError,
  connectorToolProviders,
  connectorConnectedProviders,
  connectorStatus,
  sidebarOpen,
  onToggleSidebar,
  onRefreshConnectors,
  onEnsureConnectorSession,
  onOpenConnectors,
  onBotUpdated,
  onClose,
}: Props) {
  const dialogRef = useRef<HTMLDialogElement>(null)
  const [page, setPage] = useState<SettingsPage>(initialPage)
  const [sessionChecking, setSessionChecking] = useState(false)
  const [sessionError, setSessionError] = useState<string | null>(null)
  const address = typeof window === 'undefined' ? 'localhost' : window.location.host

  useEffect(() => {
    const dialog = dialogRef.current
    if (dialog && !dialog.open) {
      dialog.showModal()
    }
  }, [])

  function openConnectors() {
    dialogRef.current?.close()
    window.requestAnimationFrame(onOpenConnectors)
  }

  async function ensureConnectorSession() {
    if (sessionChecking) return
    setSessionChecking(true)
    setSessionError(null)
    try {
      await onEnsureConnectorSession()
    } catch (cause) {
      setSessionError(cause instanceof Error ? cause.message : String(cause))
    } finally {
      setSessionChecking(false)
    }
  }

  return (
    <dialog
      ref={dialogRef}
      aria-labelledby="settings-title"
      onClose={onClose}
      onClick={(event) => {
        if (event.target === event.currentTarget) {
          event.currentTarget.close()
        }
      }}
      className="m-auto h-[min(680px,calc(100dvh-1.5rem))] w-[calc(100%-1.5rem)] max-w-[860px] overflow-hidden rounded-[14px] border border-[#deded5] bg-[#f9f8f5] p-0 text-[#292b25] shadow-[0_24px_64px_#17181152] backdrop:bg-[#1f201b]/45"
    >
      <div className="flex h-full min-h-0 flex-col">
        <header className="flex shrink-0 items-center justify-between border-b border-[#e5e4dd] px-4 py-3.5 sm:px-5">
          <div>
            <h2 id="settings-title" className="text-[18px] font-semibold tracking-tight">设置</h2>
            <p className="mt-0.5 text-[12px] text-[#686b62]">管理这个 OpenBot 工作区</p>
          </div>
          <button
            type="button"
            aria-label="关闭设置"
            onClick={() => dialogRef.current?.close()}
            className="grid size-8 place-items-center rounded-lg text-xl leading-none text-[#5c5f55] hover:bg-[#ecece5]"
          >
            <span aria-hidden="true">×</span>
          </button>
        </header>

        <div className="grid min-h-0 flex-1 grid-cols-1 md:grid-cols-[180px_minmax(0,1fr)]">
          <nav aria-label="设置分类" className="overflow-x-auto border-b border-[#d8d8d5] bg-[#e9e9e7] p-2 md:overflow-visible md:border-r md:border-b-0">
            <div className="flex gap-1 md:flex-col">
              {pages.map((item) => (
                <button
                  key={item.id}
                  type="button"
                  aria-current={page === item.id ? 'page' : undefined}
                  onClick={() => setPage(item.id)}
                  className="flex min-w-max items-center gap-2 rounded-lg px-3 py-2 text-left text-[13px] text-[#55584f] transition-colors hover:bg-[#e1e1df] aria-[current=page]:bg-[#d9d9d6] aria-[current=page]:font-medium aria-[current=page]:text-[#2d3226] md:min-w-0"
                >
                  <span aria-hidden="true" className="w-4 text-center text-[15px] text-[#6e7364]">{item.mark}</span>
                  {item.label}
                </button>
              ))}
            </div>
          </nav>

          <main className="min-h-0 overflow-y-auto overscroll-contain px-4 py-5 sm:px-6 sm:py-6">
            {page === 'overview' && (
              <div className="mx-auto max-w-[590px]">
                <section aria-labelledby="settings-overview-title">
                  <div className="flex items-center gap-3">
                    <span className={`size-2.5 shrink-0 rounded-full ${health === 'online' ? 'bg-[#4f7c4f]' : health === 'offline' ? 'bg-[#a45b50]' : 'bg-[#9a9b91]'}`} />
                    <div className="min-w-0">
                      <h3 id="settings-overview-title" className="truncate text-[17px] font-semibold">{address || 'OpenBot'}</h3>
                      <p className="mt-0.5 text-[12px] text-[#686b62]">
                        {healthText[health]} · OpenBot 0.1.0
                      </p>
                    </div>
                  </div>

                  <div className="mt-5 rounded-xl border border-[#dfded7] bg-[#fffefa] px-4 py-3.5">
                    <p className="text-[13px] leading-5">
                      这是你的本地 OpenBot 工作区。Bot 对话、连接器和界面设置都从这里管理。
                    </p>
                  </div>
                </section>

                <section aria-labelledby="settings-status-title" className="mt-6">
                  <h3 id="settings-status-title" className="mb-2 text-[13px] font-semibold">状态</h3>
                  <div className="overflow-hidden rounded-xl border border-[#dfded7] bg-[#fffefa]">
                    <SettingRow title="后端服务" description={health === 'online' ? 'API 已连接，可以正常使用。' : health === 'pending' ? '正在检查后端连接。' : '当前无法连接后端，请确认服务已启动。'}>
                      <span className="flex items-center gap-1.5 text-[12px] text-[#60645a]">
                        <span aria-hidden="true" className={`size-1.5 rounded-full ${health === 'online' ? 'bg-[#4f7c4f]' : health === 'offline' ? 'bg-[#a45b50]' : 'bg-[#9a9b91]'}`} />
                        {healthText[health]}
                      </span>
                    </SettingRow>
                    <SettingRow title="连接器" description={connectorCount > 0 ? `${connectorCount} 个账号已连接。` : '还没有连接账号。'}>
                      <button
                        type="button"
                        onClick={openConnectors}
                        className="shrink-0 rounded-lg border border-[#d9d9d0] bg-[#f6f5f0] px-3 py-1.5 text-[12px] font-medium hover:bg-[#ecece5]"
                      >
                        管理
                      </button>
                    </SettingRow>
                  </div>
                </section>

                <section aria-labelledby="settings-sidebar-title" className="mt-6">
                  <h3 id="settings-sidebar-title" className="mb-2 text-[13px] font-semibold">在侧栏中</h3>
                  <div className="overflow-hidden rounded-xl border border-[#dfded7] bg-[#fffefa]">
                    <SettingRow title="显示 Bot 列表" description="隐藏后可以从聊天顶部重新显示。">
                      <Switch checked={sidebarOpen} onChange={onToggleSidebar} label="显示 Bot 列表" />
                    </SettingRow>
                  </div>
                </section>
              </div>
            )}

            {page === 'bot' && (
              activeBot
                ? (
                    <BotSettingsPanel
                      bot={activeBot}
                      onBotUpdated={onBotUpdated}
                      onOpenAiSettings={() => setPage('ai')}
                      toolProviders={connectorToolProviders}
                      connectedProviders={connectorConnectedProviders}
                      connectorLoading={connectorLoading}
                      onOpenConnectors={openConnectors}
                    />
                  )
                : <p role="status" className="text-[13px] text-[#686b62]">请先选择一个 Bot。</p>
            )}

            {page === 'ai' && (
              <AiProviderSettings />
            )}

            {page === 'connectors' && (
              <div className="mx-auto max-w-[590px]">
                <h3 className="text-[17px] font-semibold">连接器</h3>
                <p className="mt-1 text-[13px] leading-5 text-[#686b62]">
                  管理这台设备上的 GitHub、Gmail 和其他已连接服务。
                </p>

                <div className="mt-5 overflow-hidden rounded-xl border border-[#dfded7] bg-[#fffefa]">
                  <SettingRow
                    title="本机身份"
                    description={connectorStatus.configured ? '重启或更换浏览器后仍使用同一个 Composio 用户。' : '配置 Composio API Key 后会创建本机身份。'}
                  >
                    <span className="max-w-[190px] truncate rounded-md bg-[#EFEFEC] px-2 py-1 font-mono text-[10px] text-[#60635b]" title={connectorStatus.composioUserId}>
                      {connectorStatus.composioUserId || '未创建'}
                    </span>
                  </SettingRow>
                  <SettingRow
                    title="连接会话"
                    description={connectorStatus.sessionReady ? '已保存可复用的 Composio Session。' : '首次使用时创建；失效后会用同一用户重建。'}
                  >
                    <button
                      type="button"
                      disabled={!connectorStatus.configured || sessionChecking}
                      onClick={() => void ensureConnectorSession()}
                      className="shrink-0 rounded-lg border border-[#d9d9d0] bg-[#EFEFEC] px-3 py-1.5 text-[12px] font-medium hover:bg-[#e6e6e2] disabled:cursor-not-allowed disabled:opacity-50"
                    >
                      {sessionChecking ? '准备中…' : connectorStatus.sessionReady ? '检查会话' : '创建会话'}
                    </button>
                  </SettingRow>
                  <SettingRow title="已连接账号" description={connectorCount > 0 ? `${connectorCount} 个账号可用于 OpenBot。` : '还没有连接账号。'}>
                    <span className="rounded-full bg-[#EFEFEC] px-2 py-1 text-[11px] font-medium text-[#55584f]">{connectorCount}</span>
                  </SettingRow>
                  <SettingRow title="检查连接状态" description="重新读取本机身份下的已连接账号。">
                    <button
                      type="button"
                      disabled={connectorLoading}
                      onClick={onRefreshConnectors}
                      className="shrink-0 rounded-lg border border-[#d9d9d0] bg-[#f6f5f0] px-3 py-1.5 text-[12px] font-medium hover:bg-[#ecece5] disabled:cursor-wait disabled:opacity-60"
                    >
                      {connectorLoading ? '检查中…' : '重新检查'}
                    </button>
                  </SettingRow>
                </div>

                {connectorError && (
                  <p role="alert" className="mt-3 rounded-lg border border-[#ead4cf] bg-[#fff7f4] px-3 py-2 text-[12px] leading-5 text-[#8d3e35]">
                    {connectorError}
                  </p>
                )}
                {sessionError && (
                  <p role="alert" className="mt-3 rounded-lg border border-[#ead4cf] bg-[#fff7f4] px-3 py-2 text-[12px] leading-5 text-[#8d3e35]">
                    {sessionError}
                  </p>
                )}

                <button
                  type="button"
                  onClick={openConnectors}
                  className="mt-5 w-full rounded-xl border border-[#d2d2cb] bg-[#EFEFEC] px-4 py-2.5 text-[13px] font-medium text-[#3f423c] hover:bg-[#e6e6e2]"
                >
                  管理连接器
                </button>
              </div>
            )}

            {page === 'appearance' && (
              <div className="mx-auto max-w-[590px]">
                <h3 className="text-[17px] font-semibold">外观</h3>
                <p className="mt-1 text-[13px] leading-5 text-[#686b62]">
                  调整 OpenBot 工作区的显示方式。
                </p>

                <div className="mt-5 overflow-hidden rounded-xl border border-[#dfded7] bg-[#fffefa]">
                  <SettingRow title="Bot 列表" description="在左侧显示 Bot 列表和账户入口。">
                    <Switch checked={sidebarOpen} onChange={onToggleSidebar} label="在左侧显示 Bot 列表" />
                  </SettingRow>
                  <SettingRow title="界面大小" description="当前使用适合桌面和手机的自动布局。" />
                </div>

                <div className="mt-5 flex items-center gap-3 rounded-xl border border-[#dfded7] bg-[#fffefa] p-4">
                  <span aria-hidden="true" className="grid size-10 shrink-0 place-items-center rounded-full border border-[#d2d2cb] bg-[#EFEFEC] text-[11px] font-semibold text-[#4f5249]">
                    KE
                  </span>
                  <div>
                    <p className="text-[13px] font-medium">你的账号</p>
                    <p className="mt-0.5 text-[12px] text-[#686b62]">本地 OpenBot 工作区</p>
                  </div>
                </div>
              </div>
            )}
          </main>
        </div>
      </div>
    </dialog>
  )
}
