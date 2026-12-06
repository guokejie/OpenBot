import { useEffect, useRef, useState } from 'react'
import type { AiAuth, AiProvider } from './AiProviderSettings'

interface Props {
  provider: AiProvider
  auth: AiAuth | null
  onClose: () => void
  onCheck: () => Promise<AiProvider | null>
  onStartAuth: () => Promise<AiAuth | null>
  onPollAuth: () => Promise<AiAuth | null>
  onCancelAuth: () => Promise<AiAuth | null>
}

const STEPS = ['安装 CLI', '启动登录', '浏览器授权', '完成检查'] as const

const providerDetails = {
  codex: {
    docs: 'https://github.com/openai/codex',
    command: 'codex login --device-auth',
  },
  kimi: {
    docs: 'https://code.kimi.com',
    command: 'kimi login',
  },
}

export default function AiSetupWizard({
  provider,
  auth,
  onClose,
  onCheck,
  onStartAuth,
  onPollAuth,
  onCancelAuth,
}: Props) {
  const dialogRef = useRef<HTMLDialogElement>(null)
  const [step, setStep] = useState(0)
  const [busy, setBusy] = useState(false)
  const [notice, setNotice] = useState<string | null>(null)
  const [copied, setCopied] = useState(false)
  const details = providerDetails[provider.id]

  useEffect(() => {
    const dialog = dialogRef.current
    if (dialog && !dialog.open) dialog.showModal()
  }, [])

  useEffect(() => {
    if (auth?.phase === 'waiting') setStep(2)
    if (auth?.phase === 'succeeded' || provider.state === 'ready') setStep(3)
  }, [auth?.phase, provider.state])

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
      setBusy(true)
      try {
        const updated = await onCheck()
        if (updated?.installed) {
          setStep(1)
        } else {
          setNotice(`还没有检测到 ${provider.name} CLI。安装完成后，请点击“继续”重新检查。`)
        }
      } finally {
        setBusy(false)
      }
      return
    }

    if (step === 1) {
      setBusy(true)
      try {
        const started = await onStartAuth()
        if (started?.phase === 'succeeded') {
          setStep(3)
        } else if (!started) {
          setNotice('无法启动登录命令，请检查后端是否运行。')
        } else if (started.phase === 'failed' || started.phase === 'expired') {
          setNotice(started.message ?? '登录没有完成，请重试。')
        } else {
          setStep(2)
        }
      } finally {
        setBusy(false)
      }
      return
    }

    if (step === 2) {
      if (auth?.phase === 'failed' || auth?.phase === 'expired' || auth?.phase === 'cancelled') {
        setStep(1)
        return
      }
      setBusy(true)
      try {
        const updated = await onPollAuth()
        if (updated?.phase === 'succeeded') {
          setStep(3)
        } else if (updated?.phase === 'waiting') {
          setNotice('仍在等待浏览器确认，请完成授权后再检查。')
        } else if (updated) {
          setNotice(updated.message ?? '登录没有完成，请重试。')
        } else {
          setNotice('暂时无法读取登录状态，请稍后再试。')
        }
      } finally {
        setBusy(false)
      }
    }
  }

  async function copyCode() {
    if (!auth?.userCode) return
    try {
      await navigator.clipboard.writeText(auth.userCode)
      setCopied(true)
      window.setTimeout(() => setCopied(false), 1_800)
    } catch {
      setCopied(false)
    }
  }

  async function cancelWaiting() {
    setBusy(true)
    try {
      await onCancelAuth()
      setStep(1)
      setNotice('已取消本次登录，可以重新开始。')
    } finally {
      setBusy(false)
    }
  }

  return (
    <dialog
      ref={dialogRef}
      aria-labelledby="ai-setup-title"
      onClose={onClose}
      onClick={(event) => {
        if (event.target === event.currentTarget) close()
      }}
      className="m-auto w-[calc(100%-1.5rem)] max-w-[620px] overflow-hidden rounded-[15px] border border-[#d9d9d1] bg-[#fffefa] p-0 text-[#292b25] shadow-[0_24px_70px_#17181166] backdrop:bg-[#1f201b]/45"
    >
      <div data-ai-setup-wizard={provider.id} className="relative">
        <button
          type="button"
          aria-label="关闭 AI 配置向导"
          onClick={close}
          className="absolute top-3.5 right-3.5 grid size-8 place-items-center rounded-lg text-xl leading-none text-[#5c5f55] hover:bg-[#ecece5]"
        >
          <span aria-hidden="true">×</span>
        </button>

        <header className="px-5 pt-6 pb-4 sm:px-7">
          <h2 id="ai-setup-title" className="pr-10 text-[19px] font-semibold tracking-tight">连接 {provider.name}</h2>
          <p className="mt-2 text-[13px] leading-5 text-[#62655b]">
            按照下面的步骤完成安装和登录。OpenBot 只保存登录状态检测结果，不会读取你的密码。
          </p>
        </header>

        <div className="px-5 sm:px-7">
          <div className="flex gap-1.5" aria-hidden="true">
            {STEPS.map((label, index) => (
              <span
                key={label}
                className={`h-1 flex-1 rounded-full ${index <= step ? 'bg-[#30322c]' : 'bg-[#e2e1da]'}`}
              />
            ))}
          </div>
          <p className="mt-3 text-[12px] text-[#6f7168]">第 {step + 1} 步，共 {STEPS.length} 步 · {STEPS[step]}</p>
        </div>

        <div className="min-h-[260px] px-5 py-5 sm:px-7">
          {step === 0 && (
            <section aria-labelledby="ai-install-title">
              <h3 id="ai-install-title" className="text-[15px] font-semibold">
                {provider.installed ? `确认 ${provider.name} CLI` : `安装 ${provider.name} CLI`}
              </h3>
              <p className="mt-2 text-[13px] leading-6 text-[#5f6258]">
                {provider.installed
                  ? `OpenBot 已检测到 ${provider.name} CLI。你可以查看官方安装说明，或者直接点击“继续”进入登录步骤。`
                  : `打开 ${provider.name} 的官方安装页面，按照页面说明安装。安装完成后回到这里，点击“继续”让 OpenBot 重新检测。`}
              </p>
              <a
                href={details.docs}
                target="_blank"
                rel="noopener noreferrer"
                className="mt-4 inline-flex rounded-lg bg-[#46552c] px-4 py-2 text-[12px] font-medium text-white hover:bg-[#394523]"
              >
                打开 {provider.name} 安装页面
              </a>
              <div className="mt-4 rounded-xl border border-[#e3e2db] bg-[#f7f6f1] px-4 py-3 text-[12px] leading-5 text-[#686b62]">
                当前检测结果：{provider.installed ? (
                  <span className="font-medium text-[#476342]">已经安装{provider.version ? `，版本 ${provider.version}` : ''}</span>
                ) : (
                  <span className="font-medium text-[#8a6841]">还没有找到命令</span>
                )}
              </div>
            </section>
          )}

          {step === 1 && (
            <section aria-labelledby="ai-login-title">
              <h3 id="ai-login-title" className="text-[15px] font-semibold">启动 {provider.name} 登录</h3>
              <p className="mt-2 text-[13px] leading-6 text-[#5f6258]">
                点击“继续”后，OpenBot 会在运行后端的那台电脑上启动下面的登录命令。随后会显示一次性验证码和授权页面。
              </p>
              <code className="mt-4 block rounded-xl border border-[#e2e1d9] bg-[#f7f6f1] px-4 py-3 font-mono text-[12px] text-[#41463b]">
                {details.command}
              </code>
              {!provider.installed && (
                <p role="alert" className="mt-3 text-[12px] leading-5 text-[#8d3e35]">
                  还没有检测到 CLI，请先返回上一步安装。
                </p>
              )}
            </section>
          )}

          {step === 2 && (
            <section aria-labelledby="ai-authorize-title">
              <h3 id="ai-authorize-title" className="text-[15px] font-semibold">在浏览器中完成授权</h3>
              <p className="mt-2 text-[13px] leading-6 text-[#5f6258]">
                打开 {provider.name} 的授权页面，确认登录的是正确账号，然后输入下方验证码。
              </p>

              {auth?.verificationUrl ? (
                <a
                  href={auth.verificationUrl}
                  target="_blank"
                  rel="noopener noreferrer"
                  className="mt-4 inline-flex rounded-lg bg-[#46552c] px-4 py-2 text-[12px] font-medium text-white hover:bg-[#394523]"
                >
                  打开 {provider.name} 授权页面
                </a>
              ) : (
                <p role="status" className="mt-4 rounded-lg bg-[#f5f4ef] px-3 py-2 text-[12px] text-[#686b62]">
                  正在等待 CLI 返回授权页面和验证码…
                </p>
              )}

              {auth?.userCode && (
                <div className="mt-4 flex items-center gap-2 rounded-xl border border-[#dfded7] bg-[#f9f8f4] px-4 py-3">
                  <span className="text-[12px] text-[#686b62]">验证码</span>
                  <code className="rounded bg-white px-2.5 py-1 font-mono text-[14px] font-semibold tracking-wider text-[#2f3429]">
                    {auth.userCode}
                  </code>
                  <button
                    type="button"
                    onClick={() => void copyCode()}
                    className="rounded-md border border-[#d9d9d0] bg-white px-2 py-1 text-[11px] hover:bg-[#ecece5]"
                  >
                    {copied ? '已复制' : '复制'}
                  </button>
                </div>
              )}

              {auth?.phase === 'waiting' && (
                <button
                  type="button"
                  disabled={busy}
                  onClick={() => void cancelWaiting()}
                  className="mt-3 text-[11px] text-[#777a70] underline underline-offset-2"
                >
                  取消本次登录
                </button>
              )}
            </section>
          )}

          {step === 3 && (
            <section aria-labelledby="ai-finished-title" className="flex min-h-[210px] flex-col items-start justify-center">
              <span aria-hidden="true" className="grid size-10 place-items-center rounded-full bg-[#e9f0e4] text-[18px] font-semibold text-[#46633d]">✓</span>
              <h3 id="ai-finished-title" className="mt-3 text-[16px] font-semibold">{provider.name} 已连接</h3>
              <p className="mt-2 text-[13px] leading-6 text-[#5f6258]">
                {provider.version ? `已检测到版本 ${provider.version}。` : 'CLI 已可用。'}
                当前读取到 {provider.models.length} 个模型，默认模型为 {provider.defaultModel || '未指定'}。
              </p>
            </section>
          )}

          {notice && (
            <p role="status" className="mt-4 rounded-lg border border-[#e7dfcc] bg-[#faf6ec] px-3 py-2 text-[12px] leading-5 text-[#6d5a35]">
              {notice}
            </p>
          )}

          {auth && step === 2 && auth.phase !== 'waiting' && (
            <p
              role="alert"
              className="mt-4 rounded-lg border border-[#ead4cf] bg-[#fff7f4] px-3 py-2 text-[12px] leading-5 text-[#8d3e35]"
            >
              {auth.message ?? '登录没有完成，请重新尝试。'}
            </p>
          )}
        </div>

        <footer className="flex items-center justify-between border-t border-[#ebeae3] px-5 py-4 sm:px-7">
          <button
            type="button"
            onClick={close}
            className="rounded-lg border border-[#d9d9d0] px-4 py-2 text-[12px] font-medium text-[#4f5249] hover:bg-[#f1f0eb]"
          >
            {step === 3 ? '关闭' : '稍后继续'}
          </button>
          <button
            type="button"
            disabled={busy || (step === 1 && !provider.installed)}
            onClick={() => void next()}
            className="rounded-lg bg-[#30322c] px-5 py-2 text-[12px] font-semibold text-white hover:bg-[#20221d] disabled:cursor-wait disabled:opacity-50"
          >
            {busy ? '处理中…' : step === 3 ? '完成' : step === 2 ? '检查状态' : '继续'}
          </button>
        </footer>
      </div>
    </dialog>
  )
}
