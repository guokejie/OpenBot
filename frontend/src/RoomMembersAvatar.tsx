import BotAvatar from './BotAvatar'
import type { ProjectRoom } from './projectRooms'
import type { Bot } from './useBots'

export default function RoomMembersAvatar({ room, bots }: { room: ProjectRoom; bots: Bot[] }) {
  const members = room.memberIds.flatMap((id) => {
    const bot = bots.find((candidate) => candidate.id === id)
    return bot ? [bot] : []
  })

  if (!members.length) {
    return <span aria-hidden="true" className="grid size-8 shrink-0 place-items-center rounded-full bg-[#dfe5d8] text-[12px] font-semibold text-[#586749]">#</span>
  }

  if (members.length === 1) {
    return (
      <span aria-hidden="true" className="size-8 shrink-0 overflow-hidden rounded-full">
        <BotAvatar bot={members[0]} className="size-8 text-base" />
      </span>
    )
  }

  const layouts = members.length === 2
    ? [
        { left: 0, top: 0, size: 26, zIndex: 2 },
        { left: 14, top: 14, size: 22, zIndex: 1 },
      ]
    : members.length === 3
      ? [
          { left: 9, top: 0, size: 22, zIndex: 3 },
          { left: 0, top: 15, size: 20, zIndex: 2 },
          { left: 20, top: 16, size: 20, zIndex: 1 },
        ]
      : [
          { left: 0, top: 0, size: 21, zIndex: 4 },
          { left: 19, top: 1, size: 21, zIndex: 3 },
          { left: 1, top: 19, size: 21, zIndex: 2 },
          { left: 20, top: 18, size: 20, zIndex: 1 },
        ]

  return (
    <span aria-hidden="true" className="relative size-10 shrink-0">
      {members.slice(0, 4).map((bot, index) => {
        const layout = layouts[index]
        return (
          <span
            key={bot.id}
            className="absolute overflow-hidden rounded-full bg-white ring-2 ring-[#e9e9e7] shadow-[0_1px_2px_#24251c22]"
            style={{
              left: layout.left,
              top: layout.top,
              width: layout.size,
              height: layout.size,
              zIndex: layout.zIndex,
            }}
          >
            <BotAvatar bot={bot} className="size-full text-xs" />
          </span>
        )
      })}
    </span>
  )
}
