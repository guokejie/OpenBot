import { useEffect, useRef, useState } from 'react'
import { errorMessage } from './apiRequest'
import type { ProjectRoom } from './projectRooms'

interface Props {
  room: ProjectRoom
  onClose: () => void
  onDelete: () => Promise<void>
}

export default function DeleteRoomDialog({ room, onClose, onDelete }: Props) {
  const dialogRef = useRef<HTMLDialogElement>(null)
  const [deleting, setDeleting] = useState(false)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    const dialog = dialogRef.current
    if (dialog && !dialog.open) dialog.showModal()
  }, [])

  async function remove() {
    setDeleting(true)
    setError(null)
    try {
      await onDelete()
      dialogRef.current?.close()
    } catch (cause) {
      setError(errorMessage(cause))
    } finally {
      setDeleting(false)
    }
  }

  return (
    <dialog
      ref={dialogRef}
      aria-labelledby="delete-room-title"
      onClose={onClose}
      onClick={(event) => {
        if (event.target === event.currentTarget && !deleting) event.currentTarget.close()
      }}
      className="m-auto w-[calc(100%-1.5rem)] max-w-[430px] overflow-hidden rounded-[15px] border border-[#d9d9d1] bg-[#fffefa] p-0 text-[#292b25] shadow-[0_24px_70px_#17181166] backdrop:bg-[#1f201b]/45"
    >
      <div className="px-5 py-5">
        <h2 id="delete-room-title" className="text-[17px] font-semibold">删除群聊“{room.name}”？</h2>
        <p className="mt-2 text-[13px] leading-6 text-[#686b62]">
          群聊、全部消息和群内成员在该群里的会话记录都会被永久删除，无法恢复。群里的 Bot 本身以及工作目录中的文件不会被删除。
        </p>
        {error && <p role="alert" className="mt-3 rounded-lg border border-[#ead4cf] bg-[#fff7f4] px-3 py-2 text-[12px] leading-5 text-[#8d3e35]">{error}</p>}
      </div>
      <footer className="flex justify-end gap-2 border-t border-[#ebeae3] px-5 py-4">
        <button
          type="button"
          disabled={deleting}
          onClick={() => dialogRef.current?.close()}
          className="rounded-lg border border-[#d9d9d0] px-4 py-2 text-[12px] font-medium text-[#4f5249] hover:bg-[#f1f0eb] disabled:opacity-50"
        >
          取消
        </button>
        <button
          type="button"
          disabled={deleting}
          onClick={() => void remove()}
          className="rounded-lg bg-[#9b332a] px-4 py-2 text-[12px] font-medium text-white hover:bg-[#842a23] disabled:cursor-wait disabled:opacity-50"
        >
          {deleting ? '删除中…' : '删除群聊'}
        </button>
      </footer>
    </dialog>
  )
}
