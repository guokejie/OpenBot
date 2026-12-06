import { useEffect, useRef, useState } from 'react'
import type { ConversationPatch, ConversationSummary } from './useChatThread'

interface Props {
  conversations: ConversationSummary[]
  activeId: string | null
  onSelect: (id: string) => void
  onNew: () => void
  onEdit: (conversation: ConversationSummary) => void
  onUpdate: (id: string, patch: ConversationPatch) => Promise<void>
  onDelete: (conversation: ConversationSummary) => void
}

function workspaceLabel(path: string | null): string {
  if (!path) return 'Bot 私有工作区'
  return path.split(/[\\/]/).filter(Boolean).at(-1) ?? path
}

export default function ConversationSwitcher({
  conversations,
  activeId,
  onSelect,
  onNew,
  onEdit,
  onUpdate,
  onDelete,
}: Props) {
  const [open, setOpen] = useState(false)
  const [showArchived, setShowArchived] = useState(false)
  const root = useRef<HTMLDivElement>(null)
  const active = conversations.find((conversation) => conversation.id === activeId)
  const visible = conversations.filter((conversation) => showArchived || !conversation.archived)

  useEffect(() => {
    if (!open) return
    function outside(event: PointerEvent) {
      if (!(event.target instanceof Node) || !root.current?.contains(event.target)) setOpen(false)
    }
    function escape(event: globalThis.KeyboardEvent) {
      if (event.key === 'Escape') setOpen(false)
    }
    document.addEventListener('pointerdown', outside)
    document.addEventListener('keydown', escape)
    return () => {
      document.removeEventListener('pointerdown', outside)
      document.removeEventListener('keydown', escape)
    }
  }, [open])

  return (
    <div ref={root} className="relative min-w-0">
      <button
        type="button"
        title={active?.workspacePath ?? 'Bot 私有工作区'}
        aria-haspopup="menu"
        aria-expanded={open}
        onClick={() => setOpen((current) => !current)}
        className="flex h-7 max-w-[120px] min-w-0 items-center gap-1.5 rounded-full border border-[#deded8] bg-[#EFEFEC] px-2.5 text-[10px] text-[#5c5f55] hover:bg-[#e7e7e2] sm:max-w-[240px]"
      >
        <span className="truncate font-medium">{active?.title ?? '选择对话'}</span>
        <span className="shrink-0 text-[9px] text-[#898b82]">⌄</span>
      </button>

      {open && (
        <div role="menu" aria-label="对话列表" className="absolute top-full left-0 z-50 mt-1.5 w-[340px] max-w-[calc(100vw-2rem)] overflow-hidden rounded-xl border border-[#deded7] bg-[#fffefa] p-1.5 text-[#292b25] shadow-[0_12px_34px_#24251c30]">
          <div className="flex items-center justify-between px-2 py-1">
            <p className="text-[11px] font-semibold">对话</p>
            <label className="flex items-center gap-1.5 text-[10px] text-[#73766c]">
              <input type="checkbox" checked={showArchived} onChange={(event) => setShowArchived(event.target.checked)} />
              显示归档
            </label>
          </div>
          <div className="max-h-[360px] overflow-y-auto">
            {visible.map((conversation) => (
              <div key={conversation.id} className={`group flex items-center gap-1 rounded-lg px-1 py-1 ${conversation.id === activeId ? 'bg-[#EFEFEC]' : 'hover:bg-[#f5f5f1]'}`}>
                <button
                  type="button"
                  role="menuitem"
                  onClick={() => {
                    setOpen(false)
                    onSelect(conversation.id)
                  }}
                  className="min-w-0 flex-1 rounded-md px-1.5 py-1 text-left"
                >
                  <span className="flex items-center gap-1.5">
                    <span className={`size-1.5 shrink-0 rounded-full ${conversation.activeTurnStatus === 'running' ? 'animate-pulse bg-[#8b9480]' : 'bg-[#c0c0ba]'}`} />
                    <span className="truncate text-[12px] font-medium">{conversation.title}</span>
                    {conversation.archived && <span className="rounded bg-[#ecece7] px-1 text-[9px] text-[#777a70]">归档</span>}
                  </span>
                  <span className="mt-0.5 block truncate pl-3 text-[10px] text-[#777a70]">
                    {workspaceLabel(conversation.workspacePath)}
                  </span>
                </button>
                <button type="button" aria-label="编辑对话" title="编辑" onClick={() => { setOpen(false); onEdit(conversation) }} className="grid size-7 shrink-0 place-items-center rounded-md text-[12px] text-[#73766c] hover:bg-[#e8e8e3]">✎</button>
                <button
                  type="button"
                  aria-label={conversation.archived ? '取消归档' : '归档对话'}
                  title={conversation.archived ? '取消归档' : '归档'}
                  onClick={() => void onUpdate(conversation.id, { archived: !conversation.archived })}
                  className="grid size-7 shrink-0 place-items-center rounded-md text-[11px] text-[#73766c] hover:bg-[#e8e8e3]"
                >
                  {conversation.archived ? '↥' : '▣'}
                </button>
                <button type="button" aria-label="删除对话" title="删除" onClick={() => { setOpen(false); onDelete(conversation) }} className="grid size-7 shrink-0 place-items-center rounded-md text-[13px] text-[#9b332a] hover:bg-[#fff0eb]">×</button>
              </div>
            ))}
            {visible.length === 0 && <p className="px-3 py-5 text-center text-[11px] text-[#777a70]">没有对话</p>}
          </div>
          <button
            type="button"
            onClick={() => {
              setOpen(false)
              onNew()
            }}
            className="mt-1 flex w-full items-center gap-2 rounded-lg border-t border-[#ecebe5] px-2.5 py-2 text-left text-[12px] font-medium hover:bg-[#efefeb]"
          >
            <span aria-hidden="true" className="text-[15px]">＋</span>
            新建对话
          </button>
        </div>
      )}
    </div>
  )
}
