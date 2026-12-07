import { useId, useRef, useState, type KeyboardEvent } from 'react'

interface Props {
  onCreateBot: () => void
  onCreateRoom: () => void
}

const itemStyle = 'flex w-full items-center gap-2.5 rounded-md px-2.5 py-2 text-left text-[12px] hover:bg-[#efefe9] focus-visible:bg-[#efefe9] focus-visible:outline-none'

export default function CreateChatMenu({ onCreateBot, onCreateRoom }: Props) {
  const id = useId()
  const trigger = useRef<HTMLButtonElement>(null)
  const menu = useRef<HTMLDivElement>(null)
  const [open, setOpen] = useState(false)

  function syncMenu(visible: boolean) {
    setOpen(visible)
    const panel = menu.current
    const anchor = trigger.current?.getBoundingClientRect()
    if (!visible || !panel || !anchor) return

    const below = anchor.bottom + 5
    panel.style.left = `${Math.max(8, anchor.right - panel.offsetWidth)}px`
    panel.style.top = `${below + panel.offsetHeight <= window.innerHeight - 8
      ? below
      : Math.max(8, anchor.top - panel.offsetHeight - 5)}px`
    panel.querySelector('button')?.focus({ preventScroll: true })
  }

  function select(action: () => void) {
    menu.current?.hidePopover()
    action()
  }

  function moveFocus(event: KeyboardEvent<HTMLDivElement>) {
    if (event.key !== 'ArrowDown' && event.key !== 'ArrowUp') return
    event.preventDefault()
    const items = Array.from(event.currentTarget.querySelectorAll('button'))
    const index = items.findIndex((item) => item === document.activeElement)
    const direction = event.key === 'ArrowDown' ? 1 : -1
    items[(index + direction + items.length) % items.length]?.focus()
  }

  return (
    <>
      <button ref={trigger} type="button" aria-label="新建" title="新建" aria-haspopup="menu"
        aria-expanded={open} aria-controls={id} popoverTarget={id}
        className="grid size-6 place-items-center rounded-md text-[#666960] hover:bg-[#e5e5e1] hover:text-[#31342d]">
        <svg viewBox="0 0 20 20" className="size-3.5" fill="none" stroke="currentColor" strokeWidth="1.7" aria-hidden="true">
          <path d="M10 4v12M4 10h12" strokeLinecap="round" />
        </svg>
      </button>
      <div ref={menu} id={id} popover="auto" role="menu" aria-label="新建 Bot 或群聊"
        onToggle={(event) => syncMenu(event.newState === 'open')} onKeyDown={moveFocus}
        className="fixed inset-auto m-0 w-40 rounded-lg border border-[#e5e3dd] bg-[#f9f8f5] p-1 text-[#292b25] shadow-[0_6px_18px_#24251c22]">
        <button type="button" role="menuitem" onClick={() => select(onCreateBot)} className={itemStyle}>
          <svg viewBox="0 0 20 20" className="size-4 shrink-0 text-[#686b62]" fill="none" stroke="currentColor" strokeWidth="1.35" aria-hidden="true">
            <rect x="3.5" y="6.5" width="13" height="9" rx="2" />
            <path d="M10 6.5V4m0 0h2M7.5 10v1.5m5-1.5v1.5" strokeLinecap="round" />
          </svg>
          新 Bot
        </button>
        <button type="button" role="menuitem" onClick={() => select(onCreateRoom)} className={itemStyle}>
          <svg viewBox="0 0 20 20" className="size-4 shrink-0 text-[#686b62]" fill="none" stroke="currentColor" strokeWidth="1.35" aria-hidden="true">
            <circle cx="8" cy="7" r="2.5" />
            <path d="M3 16v-1a4 4 0 0 1 4-4h2a4 4 0 0 1 4 4v1m.5-11a2.25 2.25 0 0 1 0 4.5m1 2a3.5 3.5 0 0 1 2.5 3.4V16" strokeLinecap="round" />
          </svg>
          新建群聊
        </button>
      </div>
    </>
  )
}
