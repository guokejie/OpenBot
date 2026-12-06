import { useEffect, useRef, useState } from 'react'
import type { ConnectorCard, ConnectorState } from './useConnectors'

interface Props {
  connector: ConnectorCard
  connectors: ConnectorState
  onClose: () => void
}

type GithubMethod = 'device' | 'token'

const githubDeviceUrl = 'https://github.com/login/device'
const githubFineGrainedTokenUrl = 'https://github.com/settings/personal-access-tokens/new'
const githubClassicTokenUrl = 'https://github.com/settings/tokens/new'
const googlePermissionsUrl = 'https://myaccount.google.com/permissions'

export default function ConnectorSetupGuide({ connector, connectors, onClose }: Props) {
  const dialogRef = useRef<HTMLDialogElement>(null)
  const [step, setStep] = useState(0)
  const [githubMethod, setGithubMethod] = useState<GithubMethod>(
    connectors.github.state?.deviceFlowConfigured === false ? 'token' : 'device',
  )
  const [tokenDraft, setTokenDraft] = useState('')
  const [busy, setBusy] = useState(false)
  const [notice, setNotice] = useState<string | null>(null)
  const [copied, setCopied] = useState(false)
  const github = connector.slug === 'github'
  const gmail = connector.slug === 'gmail'
  const connected = connectors.accounts.some((account) => account.provider === connector.slug && account.status === 'ACTIVE')
  const githubPending = github && connectors.github.state?.status === 'pending' ? connectors.github.state : null
  const pending = connectors.pending?.provider === connector.slug ? connectors.pending : null
  const titles = ['选择连接方式', '准备授权', '在浏览器中确认', '完成连接']

  useEffect(() => {
    const dialog = dialogRef.current
    if (dialog && !dialog.open) dialog.showModal()
  }, [])

  useEffect(() => {
    if (connected) {
      setStep(3)
    } else if (githubPending || pending) {
      setStep(2)
    }
  }, [connected, githubPending, pending])

  useEffect(() => {
    if (github && connectors.github.state?.deviceFlowConfigured === false) {
      setGithubMethod('token')
    }
  }, [github, connectors.github.state?.deviceFlowConfigured])

  function close() {
    dialogRef.current?.close()
  }

  async function next() {
    setNotice(null)
    if (step === 3) {
      close()
      return
    }

    if (step === 0) {
      if (gmail && !connectors.availableProviders.includes('gmail')) {
        setNotice('这个 OpenBot 后端还没有配置 Gmail 授权，请先完成后端的 Composio 配置。')
        return
      }
      setStep(1)
      return
    }

    if (step === 1) {
      setBusy(true)
      try {
        if (github && githubMethod === 'token') {
          if (!tokenDraft.trim()) {
            setNotice('请先粘贴 GitHub 个人访问令牌。')
            return
          }
          await connectors.github.saveToken(tokenDraft.trim())
          setTokenDraft('')
          setNotice('正在验证令牌。验证成功后会自动进入完成步骤。')
        } else {
          await connectors.authorize(connector.slug)
          setStep(2)
        }
      } finally {
        setBusy(false)
      }
      return
    }

    if (step === 2) {
      setBusy(true)
      try {
        if (github) {
          const updated = await connectors.github.pollNow()
          if (updated?.status === 'pending') {
            setNotice('仍在等待 GitHub 授权，请完成浏览器中的确认后再次检查。')
          } else if (updated?.status === 'expired') {
            setNotice('设备码已过期，请返回上一步重新获取。')
          } else if (updated?.status === 'denied') {
            setNotice('GitHub 授权已被拒绝，请重新尝试。')
          } else if (updated?.status !== 'connected') {
            setNotice('暂时无法确认 GitHub 连接状态，请稍后再试。')
          }
        } else {
          await connectors.refresh()
          setNotice('仍在等待浏览器授权。完成后返回这里再次检查。')
        }
      } finally {
        setBusy(false)
      }
    }
  }

  async function copyCode() {
    if (!githubPending?.userCode) return
    try {
      await navigator.clipboard.writeText(githubPending.userCode)
      setCopied(true)
      window.setTimeout(() => setCopied(false), 1_800)
    } catch {
      setCopied(false)
    }
  }

  return (
    <dialog
      ref={dialogRef}
      aria-labelledby="connector-guide-title"
      onClose={onClose}
      onClick={(event) => {
        if (event.target === event.currentTarget) close()
      }}
      className="m-auto w-[calc(100%-1.5rem)] max-w-[650px] overflow-hidden rounded-[15px] border border-[#d9d9d1] bg-[#fffefa] p-0 text-[#292b25] shadow-[0_24px_70px_#17181166] backdrop:bg-[#1f201b]/45"
    >
      <div data-connector-setup-guide={connector.slug} className="relative">
        <button
          type="button"
          aria-label={`关闭 ${connector.label} 配置向导`}
          onClick={close}
          className="absolute top-3.5 right-3.5 grid size-8 place-items-center rounded-lg text-xl leading-none text-[#5c5f55] hover:bg-[#ecece5]"
        >
          <span aria-hidden="true">×</span>
        </button>

        <header className="px-5 pt-6 pb-4 sm:px-7">
          <h2 id="connector-guide-title" className="pr-10 text-[19px] font-semibold tracking-tight">连接 {connector.label}</h2>
          <p className="mt-2 text-[13px] leading-5 text-[#62655b]">
            {github
              ? 'OpenBot 将使用你的 GitHub 账号读取和操作你有权访问的仓库。'
              : 'OpenBot 将通过 Google 授权连接你的 Gmail。密码和验证码只填写在 Google 自己的页面。'}
          </p>
        </header>

        <div className="px-5 sm:px-7">
          <div className="flex gap-1.5" aria-hidden="true">
            {titles.map((title, index) => (
              <span key={title} className={`h-1 flex-1 rounded-full ${index <= step ? 'bg-[#30322c]' : 'bg-[#e2e1da]'}`} />
            ))}
          </div>
          <p className="mt-3 text-[12px] text-[#6f7168]">第 {step + 1} 步，共 {titles.length} 步 · {titles[step]}</p>
        </div>

        <div className="min-h-[290px] px-5 py-5 sm:px-7">
          {step === 0 && github && (
            <section aria-labelledby="github-method-title">
              <h3 id="github-method-title" className="text-[15px] font-semibold">选择 GitHub 连接方式</h3>
              <p className="mt-2 text-[13px] leading-6 text-[#5f6258]">
                推荐使用设备码登录。若组织的 OAuth App 没有启用 Device Flow，也可以使用个人访问令牌。
              </p>
              <div className="mt-4 grid gap-2 sm:grid-cols-2">
                <button
                  type="button"
                  aria-pressed={githubMethod === 'device'}
                  disabled={connectors.github.state?.deviceFlowConfigured === false}
                  onClick={() => setGithubMethod('device')}
                  className="rounded-xl border border-[#dcdcd4] bg-[#f9f8f4] p-3 text-left hover:border-[#aeb6a1] aria-pressed:border-[#46552c] aria-pressed:ring-1 aria-pressed:ring-[#46552c] disabled:cursor-not-allowed disabled:opacity-45"
                >
                  <span className="block text-[13px] font-semibold">GitHub 设备码</span>
                  <span className="mt-1 block text-[12px] leading-5 text-[#686b62]">推荐。生成一次性设备码，在 GitHub 页面确认。</span>
                </button>
                <button
                  type="button"
                  aria-pressed={githubMethod === 'token'}
                  onClick={() => setGithubMethod('token')}
                  className="rounded-xl border border-[#dcdcd4] bg-[#f9f8f4] p-3 text-left hover:border-[#aeb6a1] aria-pressed:border-[#46552c] aria-pressed:ring-1 aria-pressed:ring-[#46552c]"
                >
                  <span className="block text-[13px] font-semibold">个人访问令牌</span>
                  <span className="mt-1 block text-[12px] leading-5 text-[#686b62]">适合不方便完成设备码登录的组织账号。</span>
                </button>
              </div>
              <div className="mt-4 flex flex-wrap gap-2 text-[12px]">
                <a href={githubDeviceUrl} target="_blank" rel="noopener noreferrer" className="font-medium text-[#46552c] underline underline-offset-2">
                  打开 GitHub 设备授权页
                </a>
                <span className="text-[#b4b4ad]">·</span>
                <a href={githubFineGrainedTokenUrl} target="_blank" rel="noopener noreferrer" className="font-medium text-[#46552c] underline underline-offset-2">
                  创建细粒度令牌
                </a>
              </div>
            </section>
          )}

          {step === 0 && gmail && (
            <section aria-labelledby="gmail-account-title">
              <h3 id="gmail-account-title" className="text-[15px] font-semibold">准备 Google 账号</h3>
              <p className="mt-2 text-[13px] leading-6 text-[#5f6258]">
                下一步会打开 Google 的授权页面。请确认浏览器当前登录的是要连接给 OpenBot 使用的邮箱账号。
              </p>
              <div className="mt-4 rounded-xl border border-[#e3e2db] bg-[#f7f6f1] px-4 py-3 text-[12px] leading-5 text-[#686b62]">
                如果需要切换账号，可以先打开 Google 授权管理页面查看当前账号。
              </div>
              <a
                href={googlePermissionsUrl}
                target="_blank"
                rel="noopener noreferrer"
                className="mt-4 inline-flex rounded-lg bg-[#46552c] px-4 py-2 text-[12px] font-medium text-white hover:bg-[#394523]"
              >
                打开 Google 授权管理
              </a>
              {!connectors.availableProviders.includes('gmail') && (
                <p role="alert" className="mt-4 rounded-lg border border-[#e7dfcc] bg-[#faf6ec] px-3 py-2 text-[12px] leading-5 text-[#6d5a35]">
                  当前后端还没有配置 Gmail 的 Composio Auth Config，暂时无法发起授权。
                </p>
              )}
            </section>
          )}

          {step === 1 && (
            <section aria-labelledby="connector-start-title">
              <h3 id="connector-start-title" className="text-[15px] font-semibold">
                {github && githubMethod === 'token' ? '创建并粘贴 GitHub 令牌' : `开始 ${connector.label} 授权`}
              </h3>
              {github && githubMethod === 'token' ? (
                <>
                  <ol className="mt-3 list-decimal space-y-2 pl-5 text-[12px] leading-5 text-[#5f6258]">
                    <li>
                      打开 GitHub 的
                      <a href={githubFineGrainedTokenUrl} target="_blank" rel="noopener noreferrer" className="mx-1 font-medium text-[#46552c] underline underline-offset-2">细粒度令牌页面</a>
                      或
                      <a href={githubClassicTokenUrl} target="_blank" rel="noopener noreferrer" className="mx-1 font-medium text-[#46552c] underline underline-offset-2">经典令牌页面</a>。
                    </li>
                    <li>授予目标仓库读取权限，并生成 Token。</li>
                    <li>把 Token 粘贴到下方。OpenBot 只会把它发送到后端。</li>
                  </ol>
                  <label htmlFor="connector-github-token" className="mt-4 block text-[12px] font-medium text-[#4e5148]">GitHub 个人访问令牌</label>
                  <input
                    id="connector-github-token"
                    type="password"
                    autoComplete="off"
                    spellCheck={false}
                    value={tokenDraft}
                    onChange={(event) => setTokenDraft(event.target.value)}
                    placeholder="github_pat_… 或 ghp_…"
                    className="mt-1.5 w-full rounded-lg border border-[#deded5] bg-white px-3 py-2 text-[12px] outline-none focus:border-[#9da68e]"
                  />
                </>
              ) : (
                <>
                  <p className="mt-2 text-[13px] leading-6 text-[#5f6258]">
                    {github
                      ? '点击“继续”后，OpenBot 会向 GitHub 申请一次性设备码。不要在这里输入 GitHub 密码。'
                      : '点击“继续”后，OpenBot 会创建一次授权会话，并在新窗口打开 Google 的授权页面。'}
                  </p>
                  <div className="mt-4 rounded-xl border border-[#e3e2db] bg-[#f7f6f1] px-4 py-3 text-[12px] leading-5 text-[#686b62]">
                    {github
                      ? '下一步将显示设备码和 GitHub 授权页面链接。'
                      : '下一步将显示 Google 授权页面。请在该页面选择账号并确认权限。'}
                  </div>
                </>
              )}
            </section>
          )}

          {step === 2 && (
            <section aria-labelledby="connector-authorize-title">
              <h3 id="connector-authorize-title" className="text-[15px] font-semibold">在浏览器中确认授权</h3>
              {github ? (
                <>
                  <p className="mt-2 text-[13px] leading-6 text-[#5f6258]">
                    打开 GitHub 设备授权页，输入下方设备码并确认授权。
                  </p>
                  <a
                    href={githubPending?.verificationUrl ?? githubDeviceUrl}
                    target="_blank"
                    rel="noopener noreferrer"
                    className="mt-4 inline-flex rounded-lg bg-[#46552c] px-4 py-2 text-[12px] font-medium text-white hover:bg-[#394523]"
                  >
                    打开 GitHub 授权页面
                  </a>
                  {githubPending?.userCode ? (
                    <div className="mt-4 flex flex-wrap items-center gap-2 rounded-xl border border-[#dfded7] bg-[#f9f8f4] px-4 py-3">
                      <span className="text-[12px] text-[#686b62]">设备码</span>
                      <code className="rounded bg-white px-2.5 py-1 font-mono text-[14px] font-semibold tracking-wider text-[#2f3429]">{githubPending.userCode}</code>
                      <button type="button" onClick={() => void copyCode()} className="rounded-md border border-[#d9d9d0] bg-white px-2 py-1 text-[11px] hover:bg-[#ecece5]">
                        {copied ? '已复制' : '复制'}
                      </button>
                    </div>
                  ) : (
                    <p role="status" className="mt-4 rounded-lg bg-[#f5f4ef] px-3 py-2 text-[12px] text-[#686b62]">正在等待 GitHub 返回设备码…</p>
                  )}
                </>
              ) : (
                <>
                  <p className="mt-2 text-[13px] leading-6 text-[#5f6258]">
                    在新窗口中登录 Google，选择要连接的邮箱账号，并确认 OpenBot 请求的 Gmail 权限。
                  </p>
                  {pending?.url && (
                    <a
                      href={pending.url}
                      target="_blank"
                      rel="noopener noreferrer"
                      className="mt-4 inline-flex rounded-lg bg-[#46552c] px-4 py-2 text-[12px] font-medium text-white hover:bg-[#394523]"
                    >
                      打开 Google 授权页面
                    </a>
                  )}
                  {!pending?.url && <p role="status" className="mt-4 rounded-lg bg-[#f5f4ef] px-3 py-2 text-[12px] text-[#686b62]">正在等待后端创建授权页面…</p>}
                </>
              )}
              <p className="mt-3 text-[12px] leading-5 text-[#777a70]">
                授权完成后约几秒内会自动更新。如果没有继续，请等待片刻后点击“检查状态”。
              </p>
            </section>
          )}

          {step === 3 && (
            <section aria-labelledby="connector-complete-title" className="flex min-h-[230px] flex-col items-start justify-center">
              <span aria-hidden="true" className="grid size-10 place-items-center rounded-full bg-[#e9f0e4] text-[18px] font-semibold text-[#46633d]">✓</span>
              <h3 id="connector-complete-title" className="mt-3 text-[16px] font-semibold">{connector.label} 已连接</h3>
              <p className="mt-2 text-[13px] leading-6 text-[#5f6258]">
                {github ? '现在可以关闭向导、查看仓库，或返回列表继续连接其他服务。' : '现在可以在 OpenBot 中使用这个 Gmail 账号读取和发送邮件。'}
              </p>
            </section>
          )}

          {(connectors.error || connectors.github.error || notice) && (
            <p role="alert" className="mt-4 rounded-lg border border-[#ead4cf] bg-[#fff7f4] px-3 py-2 text-[12px] leading-5 text-[#8d3e35]">
              {notice ?? (github ? connectors.github.error : connectors.error)}
            </p>
          )}
        </div>

        <footer className="flex items-center justify-between border-t border-[#ebeae3] px-5 py-4 sm:px-7">
          <button type="button" onClick={close} className="rounded-lg border border-[#d9d9d0] px-4 py-2 text-[12px] font-medium text-[#4f5249] hover:bg-[#f1f0eb]">
            {step === 3 ? '关闭' : '稍后继续'}
          </button>
          <button
            type="button"
            disabled={busy || (step === 1 && github && githubMethod === 'token' && !tokenDraft.trim())}
            onClick={() => void next()}
            className="rounded-lg bg-[#30322c] px-5 py-2 text-[12px] font-semibold text-white hover:bg-[#20221d] disabled:cursor-wait disabled:opacity-50"
          >
            {busy
              ? '处理中…'
              : step === 3
                ? '完成'
                : step === 2
                  ? '检查状态'
                  : step === 1 && github && githubMethod === 'token'
                    ? '验证并连接'
                    : '继续'}
          </button>
        </footer>
      </div>
    </dialog>
  )
}
