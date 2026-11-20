// The shapes Ward's API returns and receives (they mirror the backend DTOs).

export type ComponentStatus = 'UP' | 'DOWN' | 'UNMONITORED' | 'CHECKING'

export interface Component {
  id: string
  name: string
  providerLabel: string | null
  url: string | null
  position: number
  status: ComponentStatus
  httpStatus: number | null
  latencyMs: number | null
  error: string | null
  checkedAt: string | null
}

export interface Project {
  id: string
  name: string
  description: string | null
  components: Component[]
}

// GET /api/projects
export interface Dashboard {
  lastCheckAt: string | null
  projects: Project[]
}

// POST and PUT /api/projects. Null id = new component; the list order is the order of the boxes.
export interface ComponentRequest {
  id: string | null
  name: string
  providerLabel: string | null
  url: string | null
}

export interface ProjectRequest {
  name: string
  description: string | null
  components: ComponentRequest[]
}

export type ChannelType = 'EMAIL' | 'DISCORD' | 'WHATSAPP'

// GET /api/projects/{id}/channels
export interface Channel {
  type: ChannelType
  active: boolean
  maskedTarget: string | null
  available: boolean
}

// PUT /api/projects/{id}/channels. Null target = keep what is already saved.
export interface ChannelRequest {
  type: ChannelType
  active: boolean
  target: string | null
}

// GET /api/me. locale: the language saved in the account ("en" or "pt-BR"); null = not chosen yet.
export interface Me {
  id: string
  email: string
  name: string | null
  avatarUrl: string | null
  locale: string | null
}
