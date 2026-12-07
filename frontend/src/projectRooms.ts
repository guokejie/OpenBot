export interface ProjectRoom {
  id: string
  name: string
  memberIds: string[]
  defaultBotId: string
  workspacePath: string | null
  revision: number
  updatedAt: number
}

export interface RoomSettings {
  name: string
  memberIds: string[]
  defaultBotId: string
  workspacePath: string | null
}

export interface RoomStep {
  id: string
  botId: string
  botName: string
  avatar: string
  color: string
  threadId: string
  turnId: string | null
  status: 'queued' | 'running' | 'completed' | 'failed' | 'cancelled'
  answer: string
  error: string | null
  detailAvailable: boolean
}

export interface RoomRequest {
  id: string
  sequence: number
  text: string
  createdAt: number
  steps: RoomStep[]
}

export interface RoomSnapshot {
  room: ProjectRoom
  requests: RoomRequest[]
  before: number | null
}

export function roomUrl(id: string) {
  return `/api/rooms/${encodeURIComponent(id)}`
}
