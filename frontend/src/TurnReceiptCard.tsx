import { useEffect, useState } from 'react'
import type { TurnFileChange, TurnReceipt } from './useChatThread'

interface Props {
  receipt: TurnReceipt
  hidePrompt?: boolean
  onRetry?: (turnId: string, acknowledgeActivity: boolean) => Promise<void>
  onDiagnostics: (turnId: string) => void
  onOpenWorkspace: () => void
}

const statusLabels: Record<TurnReceipt['status'], string> = {
  running: '执行中',
  completed: '完成',
  failed: '失败',
  cancelled: '已停止',
}

const failureLabels: Record<string, string> = {
  authentication: '认证',
  quota: '额度',
  timeout: '超时',
  process: '进程',
  interrupted: '服务重启',
  tool: '工具',
  unknown: '未知',
}

function duration(ms: number) {
  if (ms < 1000) return '<1 秒'
  if (ms < 60_000) return `${Math.round(ms / 1000)} 秒`
  return `${Math.floor(ms / 60_000)} 分 ${Math.round(ms % 60_000 / 1000)} 秒`
}

function fileKind(kind: string) {
  if (kind === 'add' || kind === 'added' || kind === 'create') return '新增'
  if (kind === 'delete' || kind === 'deleted' || kind === 'remove') return '删除'
  return '修改'
}

function Diff({ file }: { file: TurnFileChange }) {
  const lines = file.diff ? file.diff.split('\n').slice(0, 800) : ['（未提供文本 Diff）']
  return (
    <div className="overflow-hidden rounded-lg border border-[#deded7] bg-[#fffefa]">
      <div className="flex items-center gap-2 border-b border-[#ecebe5] px-3 py-2">
        <span className="min-w-0 flex-1 truncate font-mono text-[11px] text-[#3f423a]" title={file.path}>{file.path}</span>
        <span className="shrink-0 text-[10px] font-medium text-[#58713b]">+{file.additions}</span>
        <span className="shrink-0 text-[10px] font-medium text-[#a45b50]">−{file.deletions}</span>
      </div>
      <pre className="max-h-[360px] overflow-auto bg-[#f8f8f5] py-2 font-mono text-[11px] leading-5">
        {lines.map((line, index) => {
          const tone = line.startsWith('+') && !line.startsWith('+++')
            ? 'bg-[#edf4e8] text-[#38552c]'
            : line.startsWith('-') && !line.startsWith('---')
              ? 'bg-[#f9ece9] text-[#7d4037]'
              : line.startsWith('@@')
                ? 'bg-[#edf1f6] text-[#496179]'
                : 'text-[#55584f]'
          return (
            <span key={index} className={`block min-w-max px-3 ${tone}`}>
              <span className="mr-3 inline-block w-7 select-none text-right text-[#9a9c93]">{index + 1}</span>
              {line || ' '}
            </span>
          )
        })}
        {file.diff.split('\n').length > 800 && (
          <span className="block px-3 py-2 text-[#777a70]">Diff 过长，仅显示前 800 行。</span>
        )}
      </pre>
    </div>
  )
}

export default function TurnReceiptCard({ receipt, hidePrompt = false, onRetry, onDiagnostics, onOpenWorkspace }: Props) {
  const [open, setOpen] = useState(receipt.status !== 'completed')
  const [selectedPath, setSelectedPath] = useState(receipt.files[0]?.path ?? '')
  const [retrying, setRetrying] = useState(false)
  const [retryError, setRetryError] = useState('')
  const [acknowledgeActivity, setAcknowledgeActivity] = useState(false)
  const selected = receipt.files.find((file) => file.path === selectedPath) ?? receipt.files[0]
  const terminal = receipt.status === 'completed' || receipt.status === 'failed' || receipt.status === 'cancelled'
  const canRetry = Boolean(onRetry) && (receipt.status === 'failed' || receipt.status === 'cancelled')

  const requiresReview = canRetry && receipt.externalActivity.length > 0

  useEffect(() => {
    if (!receipt.files.some((file) => file.path === selectedPath)) {
      setSelectedPath(receipt.files[0]?.path ?? '')
    }
  }, [receipt.files, selectedPath])

  async function retry() {
    if (!onRetry || retrying || (requiresReview && !acknowledgeActivity)) return
    setRetrying(true)
    setRetryError('')
    try {
      await onRetry(receipt.id, acknowledgeActivity)
      setAcknowledgeActivity(false)
    } catch (cause) {
      setRetryError(cause instanceof Error ? cause.message : String(cause))
    } finally {
      setRetrying(false)
    }
  }

  return (
    <li id={`receipt-${receipt.id}`}>
      <section className={`overflow-hidden rounded-xl border ${receipt.status === 'failed' ? 'border-[#e3c9c2] bg-[#fffaf8]' : 'border-[#d9dcd2] bg-[#f3f5ee]'}`}>
        <button
          type="button"
          aria-expanded={open}
          onClick={() => setOpen((value) => !value)}
          className="flex w-full items-center gap-2 px-3 py-2 text-left hover:bg-black/[0.025]"
        >
          <span aria-hidden="true" className={`size-1.5 shrink-0 rounded-full ${receipt.status === 'completed' ? 'bg-[#58713b]' : receipt.status === 'failed' ? 'bg-[#a45b50]' : 'bg-[#85877e]'}`} />
          <span className="text-[11px] font-semibold text-[#3f423a]">本回合</span>
          <span className="text-[10px] text-[#686b62]">{statusLabels[receipt.status]}</span>
          <span className="text-[10px] text-[#85877e]">{duration(receipt.durationMs)}</span>
          <span className="text-[10px] text-[#85877e]">{receipt.toolCount} 个工具</span>
          {receipt.files.length > 0 && <span className="text-[10px] text-[#58713b]">{receipt.files.length} 个文件</span>}
          {receipt.failedToolCount > 0 && <span className="text-[10px] text-[#a45b50]">{receipt.failedToolCount} 个失败</span>}
          <span aria-hidden="true" className="ml-auto text-[10px] text-[#777a70]">{open ? '收起' : '展开'}</span>
        </button>

        {open && (
          <div className="space-y-3 border-t border-black/[0.06] px-3 py-3">
            {!hidePrompt && receipt.prompt && (
              <p className="line-clamp-3 whitespace-pre-wrap text-[11px] leading-5 text-[#5f6259]">
                <span className="font-medium text-[#3f423a]">原始任务：</span>{receipt.prompt}
              </p>
            )}

            {receipt.retryOf && (
              <a className="text-[11px] text-[#4f6b43] underline" href={`#receipt-${receipt.retryOf}`}>
                查看上次回合
              </a>
            )}
            {receipt.workspacePath ? (
              <p className="break-all text-[11px] text-[#686b62]">执行目录：{receipt.workspacePath}</p>
            ) : canRetry && (
              <p className="text-[11px] text-[#686b62]">旧回合没有保存执行目录，继续时使用当前会话目录。</p>
            )}

            {terminal && (
              <div className="flex flex-wrap items-center gap-2 text-[10px] text-[#686b62]">
                {receipt.usage ? (
                  <>
                    <span className="rounded-full bg-white/75 px-2 py-1">输入 {receipt.usage.inputTokens.toLocaleString()} tokens</span>
                    <span className="rounded-full bg-white/75 px-2 py-1">输出 {receipt.usage.outputTokens.toLocaleString()} tokens</span>
                    {receipt.usage.cachedInputTokens > 0 && <span className="rounded-full bg-white/75 px-2 py-1">缓存 {receipt.usage.cachedInputTokens.toLocaleString()}</span>}
                  </>
                ) : (
                  <span className="rounded-full bg-white/75 px-2 py-1">Token：Codex 未报告</span>
                )}
                {receipt.failureKind && <span className="rounded-full bg-[#f8eae6] px-2 py-1 text-[#8d3e35]">原因：{failureLabels[receipt.failureKind] ?? receipt.failureKind}</span>}
              </div>
            )}

            {receipt.error && (
              <p role="alert" className="rounded-lg border border-[#ead4cf] bg-white px-2.5 py-2 text-[11px] leading-5 text-[#8d3e35]">
                {receipt.error}
              </p>
            )}

            {receipt.files.length > 0 && (
              <div className="space-y-2">
                <p className="text-[11px] font-semibold text-[#3f423a]">文件变更</p>
                <div className="flex flex-wrap gap-1.5">
                  {receipt.files.map((file) => (
                    <button
                      type="button"
                      key={file.path}
                      onClick={() => setSelectedPath(file.path)}
                      className={`flex max-w-full items-center gap-1.5 rounded-lg border px-2 py-1 text-left text-[10px] ${selected?.path === file.path ? 'border-[#899476] bg-white text-[#30322c]' : 'border-[#dcded6] bg-white/60 text-[#686b62] hover:bg-white'}`}
                    >
                      <span className="shrink-0 font-medium">{fileKind(file.kind)}</span>
                      <span className="truncate font-mono" title={file.path}>{file.path}</span>
                    </button>
                  ))}
                </div>
                {selected && <Diff file={selected} />}
              </div>
            )}

            {receipt.artifacts.length > 0 && (
              <div>
                <p className="mb-1 text-[11px] font-semibold text-[#3f423a]">交付文件</p>
                <div className="flex flex-wrap gap-1.5">
                  {receipt.artifacts.map((artifact) => (
                    <span key={artifact.name} className="rounded-lg bg-white/75 px-2 py-1 text-[10px] text-[#55584f]">
                      {artifact.name} · {(artifact.size / 1024).toFixed(1)} KB
                    </span>
                  ))}
                </div>
              </div>
            )}

            {requiresReview && (
              <div className="rounded-lg border border-[#ddceb0] bg-[#fffaf0] p-2.5 text-[11px] text-[#554727]">
                <p className="font-medium">继续前请核对上次的外部操作</p>
                <ul className="my-1 list-disc space-y-0.5 pl-4">
                  {receipt.externalActivity.map((activity) => <li key={activity}>{activity}</li>)}
                </ul>
                <label className="flex items-center gap-2">
                  <input
                    type="checkbox"
                    checked={acknowledgeActivity}
                    onChange={(event) => setAcknowledgeActivity(event.target.checked)}
                  />
                  我已核对，可以继续
                </label>
              </div>
            )}
            {retryError && <p role="alert" className="text-[10px] text-[#8d3e35]">{retryError}</p>}
            <div className="flex flex-wrap items-center justify-end gap-2">
              <button
                type="button"
                onClick={onOpenWorkspace}
                className="mr-auto rounded-lg border border-[#d7d9d1] bg-white/70 px-2.5 py-1.5 text-[10px] font-medium text-[#4f5249] hover:bg-white"
              >
                打开当前工作区
              </button>
              <button
                type="button"
                onClick={() => onDiagnostics(receipt.id)}
                className="rounded-lg border border-[#d7d9d1] bg-white/70 px-2.5 py-1.5 text-[10px] font-medium text-[#4f5249] hover:bg-white"
              >
                查看诊断
              </button>
              {canRetry && (
                <button
                  type="button"
                  disabled={retrying || (requiresReview && !acknowledgeActivity)}
                  onClick={() => void retry()}
                  className="rounded-lg bg-[#444641] px-3 py-1.5 text-[10px] font-medium text-white hover:bg-[#30322c] disabled:opacity-50"
                >
                  {retrying ? '正在启动…' : receipt.failureKind === 'interrupted' ? '继续任务' : '重试本回合'}
                </button>
              )}
            </div>
          </div>
        )}
      </section>
    </li>
  )
}
