import { useEffect, useRef, useState } from 'react'
import AiProviderSettings from './AiProviderSettings'
import SpendingSettings from './SpendingSettings'

export type BackendHealth = 'pending' | 'online' | 'offline'

type SettingsPage = 'overview' | 'ai' | 'spending' | 'appearance'

interface Props {
  health: BackendHealth
  initialPage?: SettingsPage
  sidebarOpen: boolean
  onToggleSidebar: () => void
  onClose: () => void
}

const pages: Array<{ id: SettingsPage; label: string; mark: string }> = [
  { id: 'overview', label: '概览', mark: '◫' },
  { id: 'ai', label: 'AI', mark: '✦' },
  { id: 'spending', label: '花费', mark: '＄' },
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
  initialPage = 'overview',
  sidebarOpen,
  onToggleSidebar,
  onClose,
}: Props) {
  const dialogRef = useRef<HTMLDialogElement>(null)
  const [page, setPage] = useState<SettingsPage>(initialPage)
  const address = typeof window === 'undefined' ? 'localhost' : window.location.host

  useEffect(() => {
    const dialog = dialogRef.current
    if (dialog && !dialog.open) {
      dialog.showModal()
    }
  }, [])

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
                  </div>
                </section>
              </div>
            )}

            {page === 'ai' && <AiProviderSettings />}
            {page === 'spending' && <SpendingSettings />}

            {page === 'appearance' && (
              <div className="mx-auto max-w-[590px]">
                <h3 className="text-[17px] font-semibold">外观</h3>
                <p className="mt-1 text-[13px] leading-5 text-[#686b62]">
                  调整 OpenBot 工作区的显示方式。
                </p>

                <div className="mt-5 overflow-hidden rounded-xl border border-[#dfded7] bg-[#fffefa]">
                  <SettingRow title="显示侧栏" description="隐藏后可以从聊天顶部重新显示。">
                    <Switch checked={sidebarOpen} onChange={onToggleSidebar} label="显示侧栏" />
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
