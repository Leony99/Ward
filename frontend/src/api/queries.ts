import { useMutation, useMutationState, useQuery, useQueryClient } from '@tanstack/react-query'
import type { Language } from '../i18n/language'
import { call } from './client'
import type {
  Channel,
  ChannelRequest,
  ChannelType,
  Dashboard,
  KeyCheck,
  Me,
  Project,
  ProjectRequest,
  ProviderInfo,
  ReportMode,
} from './types'

// The dashboard's queries. TanStack Query keeps the result and calls again by itself.

// The whole dashboard, refreshed every 30 s (Ward ticks every 5 min; each project runs on its own schedule)
export function useDashboard() {
  return useQuery({
    queryKey: ['dashboard'],
    queryFn: () => call<Dashboard>('GET', '/api/projects'),
    refetchInterval: 30_000,
  })
}

// The providers a project can be connected to (they only change with a new Ward version)
export function useProviders() {
  return useQuery({
    queryKey: ['providers'],
    queryFn: () => call<ProviderInfo[]>('GET', '/api/providers'),
    staleTime: Infinity,
  })
}

// Checks a provider key without saving it (the guide's "Check key")
export function useCheckKey() {
  return useMutation({
    mutationFn: ({ provider, credentials }: { provider: string; credentials: string }) =>
      call<KeyCheck>('POST', `/api/providers/${provider}/validate`, { credentials }),
  })
}

export function useMe() {
  return useQuery({ queryKey: ['me'], queryFn: () => call<Me>('GET', '/api/me'), staleTime: Infinity })
}

// Saves the screen language in the account (alerts are written in it)
export function useSaveLanguage() {
  const queries = useQueryClient()
  return useMutation({
    mutationFn: (locale: Language) => call<Me>('PUT', '/api/me/locale', { locale }),
    onSuccess: (me) => queries.setQueryData(['me'], me),
  })
}

// Create (no id) or edit (with id). Afterwards the dashboard is fetched again.
export function useSaveProject() {
  const queries = useQueryClient()
  return useMutation({
    mutationFn: ({ id, request }: { id?: string; request: ProjectRequest }) =>
      id ? call<Project>('PUT', `/api/projects/${id}`, request) : call<Project>('POST', '/api/projects', request),
    onSuccess: () => queries.invalidateQueries({ queryKey: ['dashboard'] }),
  })
}

// "Check now": the API answers when the project's checks are done (up to ~15 s); then the dashboard is fetched
// again. Errors go to onError with the project's id, because several cards can be checking at the same time.
export function useCheckProject(onError: (projectId: string, message: string) => void) {
  const queries = useQueryClient()
  return useMutation({
    mutationKey: ['check'],
    mutationFn: (projectId: string) => call<void>('POST', `/api/projects/${projectId}/check`),
    onError: (error, projectId) => onError(projectId, error.message),
    onSettled: () => queries.invalidateQueries({ queryKey: ['dashboard'] }),
  })
}

// The ids of the projects being checked right now
export function useCheckingProjects(): string[] {
  return useMutationState({
    filters: { mutationKey: ['check'], status: 'pending' },
    select: (mutation) => mutation.state.variables as string,
  })
}

// The order of the cards, after a drag. The dashboard changes right away; if the API refuses, it goes back and
// onError gets the message.
export function useSaveOrder(onError: (message: string) => void) {
  const queries = useQueryClient()
  return useMutation({
    mutationFn: (ids: string[]) => call<void>('PUT', '/api/projects/order', { ids }),
    onMutate: async (ids) => {
      await queries.cancelQueries({ queryKey: ['dashboard'] })
      const before = queries.getQueryData<Dashboard>(['dashboard'])
      if (before) {
        const byId = new Map(before.projects.map((p) => [p.id, p]))
        queries.setQueryData<Dashboard>(['dashboard'], {
          ...before,
          projects: ids.map((id) => byId.get(id)).filter((p) => p !== undefined),
        })
      }
      return { before }
    },
    onError: (error, _ids, context) => {
      if (context?.before) queries.setQueryData(['dashboard'], context.before)
      onError(error.message)
    },
    onSettled: () => queries.invalidateQueries({ queryKey: ['dashboard'] }),
  })
}

export function useDeleteProject() {
  const queries = useQueryClient()
  return useMutation({
    mutationFn: (id: string) => call<void>('DELETE', `/api/projects/${id}`),
    onSuccess: () => queries.invalidateQueries({ queryKey: ['dashboard'] }),
  })
}

// When the project's report goes out (chosen in the notifications modal). Afterwards the dashboard is fetched again.
export function useSaveReportMode(projectId: string) {
  const queries = useQueryClient()
  return useMutation({
    mutationFn: (reportMode: ReportMode) => call<Project>('PUT', `/api/projects/${projectId}/report-mode`, { reportMode }),
    onSuccess: () => queries.invalidateQueries({ queryKey: ['dashboard'] }),
  })
}

// A project's alert channels (e-mail, Discord, WhatsApp)
export function useChannels(projectId: string) {
  return useQuery({
    queryKey: ['channels', projectId],
    queryFn: () => call<Channel[]>('GET', `/api/projects/${projectId}/channels`),
  })
}

export function useSaveChannels(projectId: string) {
  const queries = useQueryClient()
  return useMutation({
    mutationFn: (requests: ChannelRequest[]) => call<Channel[]>('PUT', `/api/projects/${projectId}/channels`, requests),
    onSuccess: (channels) => queries.setQueryData(['channels', projectId], channels),
  })
}

// "Send test": sends a message through the channel, using what is already saved
export function useTestChannel(projectId: string) {
  return useMutation({
    mutationFn: (type: ChannelType) => call<void>('POST', `/api/projects/${projectId}/channels/${type}/test`),
  })
}
