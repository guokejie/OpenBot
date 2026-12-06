import { useEffect, useRef, useState } from 'react'
import { apiRequest, errorMessage } from './apiRequest'

interface WorkspaceEntry {
  name: string
  path: string
  directory: boolean
  size: number
  modifiedAt: number
}

interface WorkspaceDirectory {
  path: string
  entries: WorkspaceEntry[]
}

interface WorkspaceFile {
  path: string
  content: string
  binary: boolean
  truncated: boolean
  size: number
}

interface Props {
  botId: string
  threadId: string
  onClose: () => void
}

function formatSize(bytes: number) {
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`
}

export default function WorkspaceDialog({ botId, threadId, onClose }: Props) {
  const dialogRef = useRef<HTMLDialogElement>(null)
  const [directory, setDirectory] = useState<WorkspaceDirectory | null>(null)
  const [file, setFile] = useState<WorkspaceFile | null>(null)
  const [loading, setLoading] = useState(true)
  const [fileLoading, setFileLoading] = useState(false)
  const [error, setError] = useState('')
  const base = `/api/bots/${encodeURIComponent(botId)}/threads/${encodeURIComponent(threadId)}/workspace`

  useEffect(() => {
    const dialog = dialogRef.current
    if (dialog && !dialog.open) dialog.showModal()
    void openDirectory('')
  }, [])

  async function openDirectory(path: string) {
    setLoading(true)
    setError('')
    setFile(null)
    try {
      setDirectory(await apiRequest<WorkspaceDirectory>(`${base}?path=${encodeURIComponent(path)}`))
    } catch (cause) {
      setError(errorMessage(cause))
    } finally {
      setLoading(false)
    }
  }

  async function openFile(path: string) {
    setFileLoading(true)
    setError('')
    try {
      setFile(await apiRequest<WorkspaceFile>(`${base}/file?path=${encodeURIComponent(path)}`))
    } catch (cause) {
      setError(errorMessage(cause))
    } finally {
      setFileLoading(false)
    }
  }

  const segments = (directory?.path ?? '').split('/').filter(Boolean)
  const parentPath = segments.slice(0, -1).join('/')

  return (
    <dialog
      ref={dialogRef}
      aria-labelledby="workspace-title"
      onClose={onClose}
      onClick={(event) => {
        if (event.target === event.currentTarget) event.currentTarget.close()
      }}
      className="m-auto h-[min(760px,calc(100dvh-1.5rem))] w-[calc(100%-1.5rem)] max-w-[1040px] overflow-hidden rounded-2xl border border-[#deded7] bg-[#f9f8f5] p-0 text-[#292b25] shadow-[0_24px_70px_#17181155] backdrop:bg-[#1f201b]/45"
    >
      <div className="flex h-full min-h-0 flex-col">
        <header className="flex shrink-0 items-center justify-between border-b border-[#e5e4dd] px-5 py-4">
          <div className="min-w-0">
            <h2 id="workspace-title" className="text-[17px] font-semibold">工作区</h2>
            <p className="mt-0.5 truncate text-[11px] text-[#686b62]">只读浏览当前会话的本地文件</p>
          </div>
          <button type="button" aria-label="关闭工作区" onClick={() => dialogRef.current?.close()} className="grid size-8 shrink-0 place-items-center rounded-lg text-xl text-[#5c5f55] hover:bg-[#ecece5]">×</button>
        </header>

        <div className="flex min-h-0 flex-1 flex-col md:grid md:grid-cols-[300px_minmax(0,1fr)]">
          <aside className="flex min-h-0 flex-col border-b border-[#deded7] bg-[#f0f0ec] md:border-r md:border-b-0">
            <div className="flex shrink-0 items-center gap-1 overflow-x-auto px-3 py-2 text-[10px]">
              <button type="button" onClick={() => void openDirectory('')} className="shrink-0 rounded px-1.5 py-1 font-medium text-[#46552c] hover:bg-[#e3e3dd]">工作区</button>
              {segments.map((segment, index) => (
                <span key={`${segment}-${index}`} className="flex shrink-0 items-center gap-1">
                  <span className="text-[#9a9c93]">/</span>
                  <button
                    type="button"
                    onClick={() => void openDirectory(segments.slice(0, index + 1).join('/'))}
                    className="max-w-[120px] truncate rounded px-1.5 py-1 text-[#55584f] hover:bg-[#e3e3dd]"
                  >
                    {segment}
                  </button>
                </span>
              ))}
            </div>
            <div className="min-h-0 flex-1 overflow-y-auto px-2 pb-2">
              {directory?.path && (
                <button type="button" onClick={() => void openDirectory(parentPath)} className="mb-1 flex w-full items-center gap-2 rounded-lg px-2 py-1.5 text-left text-[11px] text-[#686b62] hover:bg-[#e5e5df]">
                  <span aria-hidden="true">↑</span>
                  上一级
                </button>
              )}
              {loading && <p role="status" className="px-2 py-4 text-[11px] text-[#777a70]">正在读取目录…</p>}
              {!loading && directory?.entries.length === 0 && <p className="px-2 py-4 text-[11px] text-[#777a70]">这个目录是空的。</p>}
              <ul className="space-y-0.5">
                {directory?.entries.map((entry) => (
                  <li key={entry.path}>
                    <button
                      type="button"
                      onClick={() => entry.directory ? void openDirectory(entry.path) : void openFile(entry.path)}
                      className={`flex w-full items-center gap-2 rounded-lg px-2 py-1.5 text-left text-[11px] hover:bg-[#e5e5df] ${file?.path === entry.path ? 'bg-[#e1e3da]' : ''}`}
                    >
                      <span aria-hidden="true" className={`grid size-4 shrink-0 place-items-center rounded text-[10px] ${entry.directory ? 'bg-[#e8ecdf] text-[#52643b]' : 'bg-[#e8e8e3] text-[#777a70]'}`}>
                        {entry.directory ? '▸' : '·'}
                      </span>
                      <span className="min-w-0 flex-1 truncate font-mono" title={entry.path}>{entry.name}</span>
                      {!entry.directory && <span className="shrink-0 text-[9px] text-[#96988f]">{formatSize(entry.size)}</span>}
                    </button>
                  </li>
                ))}
              </ul>
            </div>
          </aside>

          <main className="min-h-0 flex-1 overflow-hidden">
            {error && <p role="alert" className="m-4 rounded-lg border border-[#ead4cf] bg-[#fff7f4] px-3 py-2 text-[12px] text-[#8d3e35]">{error}</p>}
            {fileLoading && <p role="status" className="p-5 text-[12px] text-[#777a70]">正在打开文件…</p>}
            {!file && !fileLoading && !error && (
              <div className="grid h-full place-items-center p-8 text-center">
                <div>
                  <p className="text-[13px] font-medium text-[#4e5148]">选择一个文件查看内容</p>
                  <p className="mt-1 text-[11px] text-[#85877e]">文本文件最多预览 256 KB，二进制文件不会直接渲染。</p>
                </div>
              </div>
            )}
            {file && (
              <div className="flex h-full min-h-0 flex-col">
                <div className="flex shrink-0 items-center gap-2 border-b border-[#ecebe5] px-4 py-2.5">
                  <span className="min-w-0 flex-1 truncate font-mono text-[11px] text-[#3f423a]" title={file.path}>{file.path}</span>
                  <span className="shrink-0 text-[10px] text-[#85877e]">{formatSize(file.size)}</span>
                </div>
                {file.binary ? (
                  <p className="p-5 text-[12px] text-[#686b62]">这是一个二进制文件，OpenBot 暂不在这里预览。</p>
                ) : (
                  <pre className="min-h-0 flex-1 overflow-auto bg-[#fffefa] p-4 font-mono text-[11px] leading-5 text-[#3f423a]">{file.content}</pre>
                )}
                {file.truncated && <p className="shrink-0 border-t border-[#ecebe5] px-4 py-2 text-[10px] text-[#8d6b3b]">文件较大，仅显示前 256 KB。</p>}
              </div>
            )}
          </main>
        </div>
      </div>
    </dialog>
  )
}
