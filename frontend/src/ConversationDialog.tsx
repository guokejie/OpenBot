import { useEffect, useRef, useState } from 'react'
import type { FormEvent } from 'react'
import { errorMessage } from './apiRequest'
import type { ConversationSummary, NewConversation } from './useChatThread'

interface Props {
  conversation?: ConversationSummary | null
  recentWorkspaces: string[]
  onClose: () => void
  onSave: (input: NewConversation) => Promise<void>
}

export default function ConversationDialog({
  conversation = null,
  recentWorkspaces,
  onClose,
  onSave,
}: Props) {
  const dialogRef = useRef<HTMLDialogElement>(null)
  const titleRef = useRef<HTMLInputElement>(null)
  const editing = Boolean(conversation)
  const [title, setTitle] = useState(conversation?.title ?? '')
  const [privateWorkspace, setPrivateWorkspace] = useState(!conversation?.workspacePath)
  const [workspace, setWorkspace] = useState(conversation?.workspacePath ?? '')
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    const dialog = dialogRef.current
    if (dialog && !dialog.open) {
      dialog.showModal()
      window.requestAnimationFrame(() => titleRef.current?.focus())
    }
  }, [])

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (!privateWorkspace && !workspace.trim()) {
      setError('请输入工作目录的绝对路径')
      return
    }
    setSaving(true)
    setError(null)
    try {
      await onSave({
        title: title.trim(),
        workspacePath: privateWorkspace ? '' : workspace.trim(),
      })
      dialogRef.current?.close()
    } catch (cause) {
      setError(errorMessage(cause))
    } finally {
      setSaving(false)
    }
  }

  return (
    <dialog
      ref={dialogRef}
      aria-labelledby="conversation-dialog-title"
      onClose={onClose}
      onClick={(event) => {
        if (event.target === event.currentTarget && !saving) event.currentTarget.close()
      }}
      className="m-auto w-[calc(100%-1.5rem)] max-h-[calc(100dvh-1.5rem)] max-w-[540px] overflow-hidden rounded-[15px] border border-[#d9d9d1] bg-[#fffefa] p-0 text-[#292b25] shadow-[0_24px_70px_#17181166] backdrop:bg-[#1f201b]/45"
    >
      <form onSubmit={submit}>
        <header className="flex items-start justify-between border-b border-[#ebeae3] px-5 py-4">
          <div>
            <h2 id="conversation-dialog-title" className="text-[18px] font-semibold tracking-tight">
              {editing ? '编辑对话' : '新建对话'}
            </h2>
            <p className="mt-1 text-[12px] leading-5 text-[#686b62]">
              每个对话拥有独立的 Agent 会话和工作目录。
            </p>
          </div>
          <button
            type="button"
            aria-label="关闭"
            disabled={saving}
            onClick={() => dialogRef.current?.close()}
            className="grid size-8 place-items-center rounded-lg text-xl leading-none text-[#5c5f55] hover:bg-[#ecece5] disabled:opacity-50"
          >
            ×
          </button>
        </header>

        <div className="space-y-4 px-5 py-4">
          <label className="block">
            <span className="text-[12px] font-medium text-[#4e5148]">对话名称</span>
            <input
              ref={titleRef}
              value={title}
              onChange={(event) => setTitle(event.target.value)}
              maxLength={80}
              placeholder={editing ? '对话名称' : '新对话'}
              disabled={saving}
              className="mt-1.5 w-full rounded-lg border border-[#deded5] bg-white px-3 py-2 text-[13px] outline-none focus:border-[#a6a6a0] disabled:opacity-60"
            />
          </label>

          <fieldset>
            <legend className="text-[12px] font-medium text-[#4e5148]">工作目录</legend>
            <div className="mt-1.5 overflow-hidden rounded-xl border border-[#deded5] bg-[#fffefa]">
              <button
                type="button"
                aria-pressed={privateWorkspace}
                onClick={() => setPrivateWorkspace(true)}
                className="flex w-full items-start gap-3 border-b border-[#ecebe5] px-3.5 py-3 text-left hover:bg-[#f7f7f3]"
              >
                <span className={`mt-1 grid size-4 shrink-0 place-items-center rounded-full border ${privateWorkspace ? 'border-[#444641]' : 'border-[#b8b8b1]'}`}>
                  {privateWorkspace && <span className="size-2 rounded-full bg-[#444641]" />}
                </span>
                <span>
                  <span className="block text-[13px] font-medium">Bot 私有工作区</span>
                  <span className="mt-0.5 block text-[11px] leading-4 text-[#6d7066]">适合新任务和临时文件，不与本地项目混用。</span>
                </span>
              </button>
              <button
                type="button"
                aria-pressed={!privateWorkspace}
                onClick={() => setPrivateWorkspace(false)}
                className="flex w-full items-start gap-3 px-3.5 py-3 text-left hover:bg-[#f7f7f3]"
              >
                <span className={`mt-1 grid size-4 shrink-0 place-items-center rounded-full border ${!privateWorkspace ? 'border-[#444641]' : 'border-[#b8b8b1]'}`}>
                  {!privateWorkspace && <span className="size-2 rounded-full bg-[#444641]" />}
                </span>
                <span className="min-w-0">
                  <span className="block text-[13px] font-medium">已有的本地项目</span>
                  <span className="mt-0.5 block text-[11px] leading-4 text-[#6d7066]">输入后端所在电脑上的绝对路径。</span>
                </span>
              </button>
            </div>
          </fieldset>

          {!privateWorkspace && (
            <div>
              <label className="block">
                <span className="text-[12px] font-medium text-[#4e5148]">项目路径</span>
                <input
                  value={workspace}
                  onChange={(event) => setWorkspace(event.target.value)}
                  placeholder="/Users/你的名字/projects/example"
                  disabled={saving}
                  className="mt-1.5 w-full rounded-lg border border-[#deded5] bg-white px-3 py-2 font-mono text-[12px] outline-none focus:border-[#a6a6a0] disabled:opacity-60"
                />
              </label>
              {recentWorkspaces.length > 0 && (
                <div className="mt-2">
                  <p className="text-[11px] text-[#777a70]">最近使用</p>
                  <div className="mt-1.5 flex flex-wrap gap-1.5">
                    {recentWorkspaces.slice(0, 6).map((path) => (
                      <button
                        key={path}
                        type="button"
                        onClick={() => setWorkspace(path)}
                        title={path}
                        className="max-w-full truncate rounded-full border border-[#deded5] bg-[#f7f7f3] px-2.5 py-1 font-mono text-[10px] text-[#62655b] hover:bg-[#efefeb]"
                      >
                        {path}
                      </button>
                    ))}
                  </div>
                </div>
              )}
            </div>
          )}

          {error && <p role="alert" className="rounded-lg border border-[#ead4cf] bg-[#fff7f4] px-3 py-2 text-[12px] text-[#8d3e35]">{error}</p>}
        </div>

        <footer className="flex justify-end gap-2 border-t border-[#ebeae3] px-5 py-4">
          <button type="button" disabled={saving} onClick={() => dialogRef.current?.close()} className="rounded-lg border border-[#d9d9d0] px-4 py-2 text-[12px] font-medium text-[#4f5249] hover:bg-[#f1f0eb] disabled:opacity-50">
            取消
          </button>
          <button type="submit" disabled={saving} className="rounded-lg bg-[#444641] px-4 py-2 text-[12px] font-medium text-white hover:bg-[#30322c] disabled:cursor-wait disabled:opacity-50">
            {saving ? '保存中…' : editing ? '保存' : '创建对话'}
          </button>
        </footer>
      </form>
    </dialog>
  )
}
