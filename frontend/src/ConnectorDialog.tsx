import { useEffect, useRef, useState } from 'react'
import ConnectorCatalogGrid from './ConnectorCatalogGrid'
import ConnectorSetupGuide from './ConnectorSetupGuide'
import { APPS_PREVIEW_COUNT, catalogSections, connectorMatches, SECTION_PREVIEW_COUNT } from './connectorCatalog'
import { apiRequest, errorMessage } from './apiRequest'
import { loadConnectorCatalog } from './useConnectors'
import type { ConnectorCard, ConnectorState } from './useConnectors'

const connectorMarks: Record<string, { mark: string; color: string; icon?: string }> = {
  'slack': { mark: '✣', color: '#7b3175' },
  'discord': { mark: 'DC', color: '#5865f2' },
  'lark': { mark: 'L', color: '#176dc7', icon: '/icons/feishu.png' },
  'resend': { mark: 'R', color: '#242520' },
  'gmail': { mark: 'M', color: '#c53d33', icon: '/icons/gmail.svg' },
  'linear': { mark: '◒', color: '#252526' },
  'jira': { mark: '◆', color: '#1460c8' },
  'asana': { mark: '⠿', color: '#cf5260' },
  'trello': { mark: '▣', color: '#2465b5' },
  'calendar': { mark: '31', color: '#2568d5' },
  'notion': { mark: 'N', color: '#222321' },
  'plaud': { mark: '∧', color: '#292a24' },
  'drive': { mark: '▲', color: '#168552' },
  'github': { mark: 'GH', color: '#24292f', icon: '/icons/github.svg' },
  'gitlab': { mark: 'GL', color: '#c95120' },
  'aws': { mark: 'aws', color: '#775315' },
  'google-cloud': { mark: '☁', color: '#306cc0' },
}

type Props = {
  connectors: ConnectorState
  onClose: () => void
  offsetForSidebar: boolean
}

interface GithubRepository {
  id: string
  fullName: string
  description: string
  privateRepository: boolean
  language: string
  defaultBranch: string
  htmlUrl: string
  updatedAt: string
}

const buttonStyle = 'shrink-0 rounded-lg border border-[#e1e1d8] px-3 py-1.5 text-xs font-medium text-[#41443a] hover:bg-[#eeefe9]'
const guideLink = 'break-all font-medium text-[#46552c] underline decoration-[#b8bea9] underline-offset-2 hover:text-[#2f3d1f]'
const githubDeviceUrl = 'https://github.com/login/device'
const githubFineGrainedTokenUrl = 'https://github.com/settings/personal-access-tokens/new'
const githubClassicTokenUrl = 'https://github.com/settings/tokens/new'
const githubApplicationsUrl = 'https://github.com/settings/applications'
const githubDevelopersUrl = 'https://github.com/settings/developers'

function ConnectorMark({ connector }: { connector: ConnectorCard }) {
  const mark = connectorMarks[connector.slug]
  const label = mark?.mark ?? connector.label.charAt(0).toUpperCase()
  return (
    <span
      aria-hidden="true"
      className="grid size-9 shrink-0 place-items-center rounded-[9px] border border-[#e9e8e0] bg-[#fffefa] text-sm leading-none font-bold"
      style={{ color: mark?.color ?? '#41443a' }}
    >
      {mark?.icon
        ? <img src={mark.icon} alt="" className="size-[21px] object-contain" />
        : label}
    </span>
  )
}

export default function ConnectorDialog({ connectors, onClose, offsetForSidebar }: Props) {
  const dialogRef = useRef<HTMLDialogElement>(null)
  const detailHeadingRef = useRef<HTMLHeadingElement>(null)
  const searchRef = useRef<HTMLInputElement>(null)
  const [scrollElement, setScrollElement] = useState<HTMLDivElement | null>(null)
  const [query, setQuery] = useState('')
  const [manage, setManage] = useState(false)
  const [category, setCategory] = useState<string | null>(null)
  const [showAll, setShowAll] = useState(false)
  const [selected, setSelected] = useState<ConnectorCard | null>(null)
  const [catalog, setCatalog] = useState<ConnectorCard[] | null>(null)
  const [catalogError, setCatalogError] = useState(false)
  const [guideFor, setGuideFor] = useState<ConnectorCard | null>(null)
  const [githubRepositories, setGithubRepositories] = useState<GithubRepository[] | null>(null)
  const [repositoriesLoading, setRepositoriesLoading] = useState(false)
  const [repositoriesError, setRepositoriesError] = useState<string | null>(null)
  const [tokenFormOpen, setTokenFormOpen] = useState(false)
  const [tokenDraft, setTokenDraft] = useState('')
  const [codeCopied, setCodeCopied] = useState(false)
  const [checkingConnections, setCheckingConnections] = useState(false)
  const words = query.trim().toLowerCase().split(/\s+/).filter(Boolean)
  const searching = words.length > 0
  const { accounts, availableProviders, github, pending, busy, error, loading, authorize, disconnect, refresh, stopWaiting } = connectors

  useEffect(() => {
    const dialog = dialogRef.current
    if (dialog && !dialog.open) {
      dialog.showModal()
    }
  }, [])

  useEffect(() => {
    if (selected) {
      detailHeadingRef.current?.focus()
    }
  }, [selected])

  useEffect(() => {
    if (manage && !loading) {
      void refresh('connected')
    }
  }, [manage, loading, refresh])

  useEffect(() => {
    const request = new AbortController()
    void loadConnectorCatalog(request.signal)
      .then(({ cards }) => {
        if (!request.signal.aborted) {
          setCatalog(cards)
        }
      })
      .catch(() => {
        if (!request.signal.aborted) {
          setCatalogError(true)
        }
      })
    return () => request.abort()
  }, [])

  useEffect(() => {
    setGithubRepositories(null)
    setRepositoriesError(null)
    setTokenFormOpen(false)
    setTokenDraft('')
    setCodeCopied(false)
  }, [selected?.slug, github.state?.status])

  const cards = catalog ?? []
  const connectedSlugs = new Set(accounts.map((account) => account.provider))
  const home = !manage && !searching && category === null
  const sections = home ? catalogSections(cards, connectedSlugs) : null
  const results = cards.filter((card) => {
    if (searching) {
      return connectorMatches(card, words)
    }
    if (manage) {
      return connectedSlugs.has(card.slug)
    }
    return category === null || card.categories.includes(category)
  })
  const available = sections?.available ?? results
  const showPreview = home && !showAll && available.length > APPS_PREVIEW_COUNT
  const displayed = showPreview ? available.slice(0, APPS_PREVIEW_COUNT) : available
  const listTitle = searching ? '搜索结果' : manage ? '已连接' : (category ?? '全部应用')

  function closeDetails() {
    setSelected(null)
    requestAnimationFrame(() => searchRef.current?.focus())
  }

  function navigate(nextManage: boolean, nextCategory: string | null = null) {
    setManage(nextManage)
    setCategory(nextCategory)
    setShowAll(false)
    setQuery('')
    setSelected(null)
  }

  function renderCard(connector: ConnectorCard) {
    const hasAccount = connectedSlugs.has(connector.slug)
    const connected = accounts.some((account) => account.provider === connector.slug && account.status === 'ACTIVE')
    const action = hasAccount ? '管理' : '连接'

    return (
      <div className="-mx-1 flex h-14 items-center gap-2 rounded-lg px-1.5 hover:bg-[#efefe9] sm:gap-3">
        <ConnectorMark connector={connector} />
        <div className="min-w-0 flex-1">
          <h4 className="truncate text-[13px] font-medium" title={connector.label}>{connector.label}</h4>
          {connected ? (
            <p className="mt-0.5 flex items-center gap-1.5 text-xs text-[#62655b]">
              <span aria-hidden="true" className="size-1.5 shrink-0 rounded-full bg-[#3c7854]" />
              已连接
            </p>
          ) : (
            <p className="mt-0.5 truncate text-xs text-[#62655b]" title={connector.blurb}>{connector.blurb}</p>
          )}
        </div>
        <button
          type="button"
          aria-label={`${action} ${connector.label}`}
          onClick={() => {
            setSelected(connector)
            if (!hasAccount && (connector.slug === 'github' || connector.slug === 'gmail')) {
              setGuideFor(connector)
              return
            }
            if (!hasAccount && availableProviders.includes(connector.slug)) {
              void authorize(connector.slug)
            }
          }}
          className={`${buttonStyle} min-w-[62px] bg-[#f9f8f5] sm:min-w-[76px]`}
        >
          {action}
        </button>
      </div>
    )
  }

  const selectedAccounts = accounts.filter((account) => account.provider === selected?.slug)
  const pendingForSelected = pending && pending.provider === selected?.slug ? pending : null
  const githubPending = github.state?.status === 'pending' ? github.state : null
  const githubSelected = selected?.slug === 'github'
  const githubConnected = github.state?.status === 'connected'
  const githubOutcome = githubSelected && github.state?.status === 'denied' ? '你在 GitHub 拒绝了授权。'
    : githubSelected && github.state?.status === 'expired' ? '设备码已过期，请重新连接。' : null

  async function loadRepositories() {
    if (repositoriesLoading) {
      return
    }
    setRepositoriesLoading(true)
    setRepositoriesError(null)
    try {
      setGithubRepositories(await apiRequest<GithubRepository[]>('/api/github/sign-in/repositories', 'GET'))
    } catch (cause) {
      setRepositoriesError(errorMessage(cause))
    } finally {
      setRepositoriesLoading(false)
    }
  }

  function submitToken() {
    const token = tokenDraft.trim()
    setTokenDraft('')
    if (token) {
      void github.saveToken(token)
    }
  }

  async function copyGithubCode() {
    const code = githubPending?.userCode
    if (!code) {
      return
    }
    try {
      await navigator.clipboard.writeText(code)
      setCodeCopied(true)
      window.setTimeout(() => setCodeCopied(false), 1800)
    } catch {
      setCodeCopied(false)
    }
  }

  async function openGithubDevicePage() {
    window.open(githubPending?.verificationUrl ?? githubDeviceUrl, '_blank', 'noopener,noreferrer')
    await copyGithubCode()
  }

  async function checkConnections() {
    setCheckingConnections(true)
    try {
      await refresh()
    } finally {
      setCheckingConnections(false)
    }
  }

  return (
    <dialog
      ref={dialogRef}
      id="connector-dialog"
      aria-labelledby="connector-title"
      aria-describedby="connector-description"
      onClose={onClose}
      onClick={(event) => {
        if (event.target === event.currentTarget) {
          event.currentTarget.close()
        }
      }}
      className={`m-auto max-h-[90dvh] w-[calc(100%-1.5rem)] max-w-[920px] overflow-hidden rounded-[13px] border border-[#deded5] bg-[#f9f8f5] p-0 text-[#292b25] shadow-[0_20px_56px_#17181155] backdrop:bg-[#1f201b]/50 ${offsetForSidebar ? '2xl:translate-x-[98px]' : ''}`}
    >
      <div className="relative flex max-h-[calc(90dvh-2px)] flex-col">
        <button
          type="button"
          aria-label="关闭连接器"
          onClick={() => dialogRef.current?.close()}
          className="absolute top-3 right-3 z-10 grid size-8 place-items-center rounded-md text-xl leading-none text-[#5c5f55] hover:bg-[#ecece5] sm:top-3.5 sm:right-4"
        >
          <span aria-hidden="true">×</span>
        </button>

        <header className="shrink-0 px-4 pt-12 pb-2 sm:px-6 sm:pt-14">
          <div className="flex flex-wrap items-start justify-between gap-x-3 gap-y-2">
            <div className="min-w-0 flex-1">
              <h2 id="connector-title" className="text-2xl font-semibold tracking-tight">
                {manage ? '管理连接' : '连接器'}
              </h2>
              <p id="connector-description" className="mt-1 text-[13px] leading-5 text-[#62655b]">
                {manage ? '查看和管理当前会话中的连接。' : '将 OpenBot 连接到你的代码、数据、云服务和日常工具。'}
              </p>
            </div>
            <button type="button" onClick={() => navigate(!manage)} className={`${buttonStyle} bg-[#fffefa] py-2 sm:px-3.5`}>
              {manage ? '浏览连接器' : '管理连接'}
            </button>
          </div>

          {!selected && (
            <label className="mt-4 flex h-9 items-center gap-2 rounded-md border border-[#e7e6de] px-2.5 focus-within:border-[#9da68e] sm:mt-5">
              <span aria-hidden="true" className="connector-search-icon shrink-0" />
              <input
                ref={searchRef}
                type="search"
                aria-label="搜索连接器"
                placeholder="搜索连接器"
                value={query}
                onChange={(event) => {
                  setQuery(event.target.value)
                  if (scrollElement) {
                    scrollElement.scrollTop = 0
                  }
                }}
                className="min-w-0 flex-1 bg-transparent text-[13px] outline-none placeholder:text-[#696c60]"
              />
            </label>
          )}
          {error && (
            <p role="alert" className="mt-3 text-sm text-[#9b332a]">{error}</p>
          )}
          {githubPending && !githubSelected && (
            <p role="status" className="mt-3 text-sm text-[#62655b]">
              正在等待 GitHub 授权。
              <button
                type="button"
                onClick={() => setSelected(cards.find((card) => card.slug === 'github') ?? null)}
                className="ml-1 underline"
              >
                查看设备码
              </button>
            </p>
          )}
          {pending && !pendingForSelected && (
            <p role="status" className="mt-3 text-sm text-[#62655b]">
              正在等待授权。<a href={pending.url} target="_blank" rel="noopener noreferrer" className="underline">打开授权页</a>
              <button type="button" onClick={stopWaiting} className="ml-3 underline">停止等待</button>
            </p>
          )}
        </header>

        <div ref={setScrollElement} key={selected ? `detail:${selected.slug}` : manage ? 'management' : `catalog:${category ?? ''}`} className="min-h-0 overflow-y-auto overscroll-contain px-4 pt-4 pb-5 [scrollbar-gutter:stable] sm:px-6 sm:pt-8 sm:pb-6">
          {manage && !selected && !searching && (
            <details className="mb-4 rounded-xl border border-[#e7e6de] bg-[#fffefa] px-4 py-3 text-[13px]">
              <summary className="cursor-pointer font-medium">连接诊断</summary>
              <dl className="mt-3 space-y-2 text-[12px] text-[#62655b]">
                <div className="flex flex-wrap items-center gap-x-3">
                  <dt>本机 Composio 身份</dt>
                  <dd className="break-all font-mono">{connectors.status.composioUserId || '未创建'}</dd>
                </div>
                <div className="flex flex-wrap items-center gap-x-3">
                  <dt>Composio 会话</dt>
                  <dd>{connectors.status.sessionReady ? '已就绪' : connectors.status.configured ? '尚未创建' : '未配置'}</dd>
                </div>
              </dl>
              <div className="mt-3 flex flex-wrap gap-2">
                <button
                  type="button"
                  disabled={!connectors.status.configured || busy}
                  onClick={() => void connectors.ensureSession().catch(() => undefined)}
                  className={`${buttonStyle} disabled:opacity-50`}
                >
                  {connectors.status.sessionReady ? '检查会话' : '创建会话'}
                </button>
                <button
                  type="button"
                  disabled={loading || checkingConnections}
                  onClick={() => void checkConnections()}
                  className={`${buttonStyle} disabled:opacity-50`}
                >
                  {checkingConnections ? '检查中…' : '重新检查连接'}
                </button>
              </div>
            </details>
          )}
          {selected ? (
            <section aria-labelledby="connector-detail-title" className="rounded-xl border border-[#e7e6de] bg-[#fffefa] p-4 sm:p-5">
              <div className="flex items-start gap-3">
                <ConnectorMark connector={selected} />
                <div>
                  <h3 ref={detailHeadingRef} tabIndex={-1} id="connector-detail-title" className="text-base font-semibold">{selected.label}</h3>
                  <p className="mt-1 text-[13px] leading-5 text-[#62655b]">{selected.blurb}</p>
                </div>
              </div>
              {githubSelected && (
                <div
                  className="mt-4 rounded-xl border border-[#dfe2d6] bg-[#f3f4ed] p-3.5 text-[13px] leading-5 text-[#4f5348] sm:p-4"
                  aria-live="polite"
                >
                  <div className="flex items-center justify-between gap-3">
                    <p className="font-semibold text-[#292b25]">连接步骤</p>
                    <span className={`rounded-full px-2 py-0.5 text-[11px] font-medium ${
                      githubConnected ? 'bg-[#e1ead9] text-[#3c613a]' : githubPending ? 'bg-[#e9e5d4] text-[#715d28]' : 'bg-[#e6e7df] text-[#5b5f53]'
                    }`}>
                      {githubConnected ? '已完成' : githubPending ? '等待授权' : '尚未连接'}
                    </span>
                  </div>
                  {githubConnected ? (
                    <ol className="mt-2 list-decimal space-y-1.5 pl-5">
                      <li>GitHub 账号已经连接，当前账号可以访问下方仓库。</li>
                      <li>点击“查看仓库”读取最近更新的仓库；点击仓库名称会直接打开 GitHub。</li>
                      <li>如需调整授权范围，可打开 <a href={githubApplicationsUrl} target="_blank" rel="noopener noreferrer" className={guideLink}>{githubApplicationsUrl}</a>。</li>
                    </ol>
                  ) : githubPending ? (
                    <ol className="mt-2 list-decimal space-y-1.5 pl-5">
                      <li>
                        先打开 GitHub 设备授权页：
                        <a href={githubPending.verificationUrl ?? githubDeviceUrl} target="_blank" rel="noopener noreferrer" className={`ml-1 ${guideLink}`}>
                          {githubPending.verificationUrl ?? githubDeviceUrl}
                        </a>
                      </li>
                      <li>登录 GitHub，在 GitHub 页面的“Enter code”输入框中填写下方设备码。设备码不要填到 OpenBot 里。</li>
                      <li>确认授权后返回这里，页面会自动更新为已连接，不需要再次点击连接。</li>
                    </ol>
                  ) : (
                    <ol className="mt-2 list-decimal space-y-1.5 pl-5">
                      <li>点击底部“连接”，OpenBot 会生成一个 GitHub 一次性设备码。</li>
                      <li>
                        打开 GitHub 设备授权页：
                        <a href={githubDeviceUrl} target="_blank" rel="noopener noreferrer" className={`ml-1 ${guideLink}`}>{githubDeviceUrl}</a>
                      </li>
                      <li>登录 GitHub、输入设备码并确认授权，完成后回到这里。</li>
                    </ol>
                  )}
                  {!githubConnected && (
                    <p className="mt-2.5 border-t border-[#dfe2d6] pt-2.5 text-xs leading-5 text-[#62655b]">
                      设备码不可用时，也可以创建个人访问令牌：
                      <a href={githubFineGrainedTokenUrl} target="_blank" rel="noopener noreferrer" className={`ml-1 ${guideLink}`}>{githubFineGrainedTokenUrl}</a>
                      <span className="mx-1">或</span>
                      <a href={githubClassicTokenUrl} target="_blank" rel="noopener noreferrer" className={guideLink}>{githubClassicTokenUrl}</a>
                    </p>
                  )}
                </div>
              )}
              {selectedAccounts.length > 0 && (
                <ul className="mt-4 divide-y divide-[#e7e6de]">
                  {selectedAccounts.map((account) => (
                    <li key={account.id} className="flex items-center justify-between gap-2 py-2">
                      <p className="min-w-0 text-sm">
                        {account.alias ? `${account.alias} · ` : ''}{account.status === 'ACTIVE' ? '已连接' : '需要重新连接'}
                      </p>
                      <button
                        type="button"
                        disabled={busy}
                        onClick={() => void disconnect(selected.slug, account.id)}
                        className={`${buttonStyle} text-[#9b332a] disabled:opacity-50`}
                      >
                        断开
                      </button>
                    </li>
                  ))}
                </ul>
              )}
              {githubSelected && githubConnected && (
                <div className="mt-4 border-t border-[#e7e6de] pt-4">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <div>
                      <p className="text-sm font-medium">GitHub 仓库</p>
                      <p className="mt-0.5 text-xs text-[#62655b]">读取当前账号最近更新的仓库。</p>
                    </div>
                    <button
                      type="button"
                      disabled={repositoriesLoading}
                      onClick={() => void loadRepositories()}
                      className={`${buttonStyle} bg-[#fffefa] disabled:opacity-50`}
                    >
                      {repositoriesLoading ? '读取中…' : githubRepositories ? '刷新' : '查看仓库'}
                    </button>
                  </div>
                  {repositoriesError && <p role="alert" className="mt-3 text-sm text-[#9b332a]">{repositoriesError}</p>}
                  {githubRepositories && (
                    githubRepositories.length > 0 ? (
                      <ul className="mt-3 divide-y divide-[#e7e6de] rounded-lg border border-[#e7e6de]">
                        {githubRepositories.map((repository) => (
                          <li key={repository.id} className="px-3 py-2.5">
                            <a
                              href={repository.htmlUrl}
                              target="_blank"
                              rel="noopener noreferrer"
                              className="break-all text-sm font-medium text-[#46552c] hover:underline"
                            >
                              {repository.fullName}
                            </a>
                            <p className="mt-0.5 flex flex-wrap items-center gap-x-2 text-xs text-[#62655b]">
                              {repository.privateRepository && <span className="rounded bg-[#ecece5] px-1.5 py-0.5">私有</span>}
                              {repository.language && <span>{repository.language}</span>}
                              {repository.defaultBranch && <span>默认分支 {repository.defaultBranch}</span>}
                            </p>
                            {repository.description && <p className="mt-1 line-clamp-2 text-xs leading-5 text-[#62655b]">{repository.description}</p>}
                          </li>
                        ))}
                      </ul>
                    ) : <p className="mt-3 text-sm text-[#62655b]">这个账号目前没有可访问的仓库。</p>
                  )}
                </div>
              )}
              {githubSelected && githubPending && (
                <div className="mt-4 rounded-lg border border-[#e7e6de] p-3 text-[13px] leading-5 text-[#62655b]">
                  <p className="font-medium text-[#292b25]">你的 GitHub 设备码</p>
                  <p className="mt-1 text-xs leading-5 text-[#826126]">
                    这个码要填写在 GitHub 打开后的设备授权页面，不是填写在 OpenBot 中。
                  </p>
                  <div className="my-2 flex flex-wrap items-center gap-2">
                    <p className="font-mono text-lg font-semibold tracking-widest text-[#292b25] select-all">{githubPending.userCode}</p>
                    <button type="button" onClick={() => void copyGithubCode()} className={`${buttonStyle} bg-[#fffefa] px-2.5`}>
                      {codeCopied ? '已复制' : '复制设备码'}
                    </button>
                  </div>
                  <button type="button" onClick={() => void openGithubDevicePage()} className={guideLink}>
                    复制设备码并打开 GitHub 授权页
                  </button>
                  <button type="button" disabled={github.busy} onClick={() => void github.change('cancel')} className="ml-3 text-[#9b332a] underline disabled:opacity-50">
                    取消授权
                  </button>
                </div>
              )}
              {githubSelected && !githubConnected && !githubPending && (
                <div className="mt-4 border-t border-[#e7e6de] pt-4">
                  {!github.state?.deviceFlowConfigured && (
                    <p className="mb-2 text-xs leading-5 text-[#62655b]">
                      设备码登录尚未配置，可使用个人访问令牌连接。
                    </p>
                  )}
                  {!tokenFormOpen ? (
                    <div>
                      <button type="button" onClick={() => setTokenFormOpen(true)} className="text-xs text-[#5e694a] hover:underline">
                        使用个人访问令牌连接
                      </button>
                      <p className="mt-2 flex flex-wrap gap-x-2 gap-y-1 text-xs text-[#62655b]">
                        <span>创建地址：</span>
                        <a href={githubFineGrainedTokenUrl} target="_blank" rel="noopener noreferrer" className={guideLink}>{githubFineGrainedTokenUrl}</a>
                        <span>或</span>
                        <a href={githubClassicTokenUrl} target="_blank" rel="noopener noreferrer" className={guideLink}>{githubClassicTokenUrl}</a>
                      </p>
                    </div>
                  ) : (
                    <form
                      className="flex flex-col gap-2"
                      onSubmit={(event) => {
                        event.preventDefault()
                        submitToken()
                      }}
                    >
                      <label className="text-xs text-[#62655b]" htmlFor="github-token">
                        令牌只发送到后端，不会保存在浏览器。
                      </label>
                      <p className="text-xs leading-5 text-[#62655b]">
                        第 1 步：打开
                        <a href={githubFineGrainedTokenUrl} target="_blank" rel="noopener noreferrer" className={`mx-1 ${guideLink}`}>{githubFineGrainedTokenUrl}</a>
                        或
                        <a href={githubClassicTokenUrl} target="_blank" rel="noopener noreferrer" className={`mx-1 ${guideLink}`}>{githubClassicTokenUrl}</a>
                        页面。第 2 步：授予目标仓库读取权限后生成 Token。第 3 步：粘贴到下方并点击连接。
                      </p>
                      <div className="flex gap-2">
                        <input
                          id="github-token"
                          type="password"
                          autoComplete="off"
                          spellCheck={false}
                          value={tokenDraft}
                          disabled={github.busy}
                          onChange={(event) => setTokenDraft(event.target.value)}
                          placeholder="github_pat_… 或 ghp_…"
                          className="min-w-0 flex-1 rounded-md border border-[#deded5] bg-[#fffefa] px-2.5 py-1.5 text-xs outline-none focus:border-[#9da68e]"
                        />
                        <button type="submit" disabled={github.busy || !tokenDraft.trim()} className={`${buttonStyle} bg-[#fffefa] disabled:opacity-50`}>
                          {github.busy ? '验证中…' : '连接'}
                        </button>
                      </div>
                    </form>
                  )}
                </div>
              )}
              {githubSelected && (github.error || githubOutcome) && (
                <div role="alert" className="mt-4 rounded-lg border border-[#e5ceca] bg-[#fbf3f1] p-3 text-sm text-[#8f352d]">
                  <p>{github.error || githubOutcome}</p>
                  {github.error?.includes('Device Flow') && (
                    <div className="mt-2 text-xs leading-5">
                      <p>
                        打开 <a href={githubDevelopersUrl} target="_blank" rel="noopener noreferrer" className="break-all font-medium underline">{githubDevelopersUrl}</a>，
                        进入该 OAuth App 的 Settings，勾选 “Enable Device Flow” 并保存，然后重启后端。
                      </p>
                      <p className="mt-1">
                        也可以立即使用 Personal access token：
                        <a href={githubFineGrainedTokenUrl} target="_blank" rel="noopener noreferrer" className="ml-1 break-all font-medium underline">{githubFineGrainedTokenUrl}</a>
                      </p>
                    </div>
                  )}
                </div>
              )}
              {pendingForSelected && (
                <p role="status" className="mt-4 text-sm text-[#62655b]">
                  正在等待你完成授权。
                  <a href={pendingForSelected.url} target="_blank" rel="noopener noreferrer" className="underline">打开授权页</a>
                  <button type="button" onClick={stopWaiting} className="ml-3 underline">停止等待</button>
                </p>
              )}
              {selectedAccounts.length === 0 && !availableProviders.includes(selected.slug) && (
                <p className="mt-4 text-sm text-[#62655b]">{loading ? '正在加载连接状态…' : '此连接器尚未配置。'}</p>
              )}
              <div className="mt-5 flex flex-wrap justify-end gap-2">
                <button type="button" onClick={closeDetails} className={buttonStyle}>返回列表</button>
                {selectedAccounts.length === 0 && (availableProviders.includes(selected.slug) || selected.slug === 'gmail') && (
                  <button
                    type="button"
                    disabled={busy || Boolean(pending) || Boolean(githubPending)}
                    onClick={() => {
                      if (selected.slug === 'github' || selected.slug === 'gmail') {
                        setGuideFor(selected)
                      } else {
                        void authorize(selected.slug)
                      }
                    }}
                    className="rounded-lg bg-[#46552c] px-3 py-1.5 text-xs font-medium text-white hover:bg-[#394523] disabled:opacity-50"
                  >
                    {pendingForSelected || (githubSelected && githubPending)
                      ? '等待授权'
                      : selected.slug === 'github' || selected.slug === 'gmail' ? '查看连接步骤' : '连接'}
                  </button>
                )}
              </div>
            </section>
          ) : catalogError ? (
            <p role="alert" className="py-10 text-center text-sm text-[#9b332a]">连接器目录加载失败，请关闭后重试。</p>
          ) : catalog === null ? (
            <p role="status" className="py-10 text-center text-sm text-[#62655b]">正在加载连接器目录…</p>
          ) : (
            <div className="space-y-6 sm:space-y-8">
              {sections && sections.connected.length > 0 && (
                <section>
                  <div className="flex items-center justify-between border-b border-[#e9e8df] pb-2">
                    <h3 className="text-[13px] font-medium">已连接</h3>
                    {sections.connected.length > SECTION_PREVIEW_COUNT && (
                      <button type="button" onClick={() => navigate(true)} className="text-xs text-[#5e694a] hover:underline">查看全部</button>
                    )}
                  </div>
                  <ConnectorCatalogGrid cards={sections.connected.slice(0, SECTION_PREVIEW_COUNT)} scrollElement={scrollElement} renderCard={renderCard} />
                </section>
              )}
              {sections?.featured.map(([title, items]) => (
                <section key={title}>
                  <div className="flex items-center justify-between border-b border-[#e9e8df] pb-2">
                    <h3 className="text-[13px] font-medium">{title}</h3>
                    {items.length > SECTION_PREVIEW_COUNT && (
                      <button
                        type="button"
                        aria-label={`查看全部${title}连接器`}
                        onClick={() => navigate(false, title)}
                        className="text-xs text-[#5e694a] hover:underline"
                      >
                        查看全部
                      </button>
                    )}
                  </div>
                  <ConnectorCatalogGrid cards={items.slice(0, SECTION_PREVIEW_COUNT)} scrollElement={scrollElement} renderCard={renderCard} />
                </section>
              ))}
              <section>
                <div className="flex items-center justify-between border-b border-[#e9e8df] pb-2">
                  <h3 className="text-[13px] font-medium">{listTitle}</h3>
                  {category && !searching && (
                    <button type="button" onClick={() => navigate(false)} className="text-xs text-[#5e694a] hover:underline">返回全部分类</button>
                  )}
                </div>
                {displayed.length > 0 ? (
                  <ConnectorCatalogGrid
                    key={searching ? `search:${words.join(' ')}` : 'listing'}
                    cards={displayed}
                    scrollElement={scrollElement}
                    renderCard={renderCard}
                  />
                ) : (
                  <p role="status" className="py-10 text-center text-sm text-[#62655b]">
                    {searching ? '没有匹配的连接器。' : manage ? '当前没有连接。' : '目录暂无连接器。'}
                  </p>
                )}
                {showPreview && (
                  <div className="flex justify-center pt-4">
                    <button type="button" onClick={() => setShowAll(true)} className={`${buttonStyle} bg-[#fffefa]`}>
                      显示全部（{available.length.toLocaleString('zh-CN')}）
                    </button>
                  </div>
                )}
              </section>
            </div>
          )}
        </div>
      </div>
      {guideFor && (
        <ConnectorSetupGuide
          connector={guideFor}
          connectors={connectors}
          onClose={() => setGuideFor(null)}
        />
      )}
    </dialog>
  )
}
