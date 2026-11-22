import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import type { Language } from '../i18n/language'
import { call } from './client'
import type { Channel, ChannelRequest, ChannelType, Dashboard, Me, Project, ProjectRequest, ReportMode } from './types'

// The dashboard's queries. TanStack Query keeps the result and calls again by itself.

// The whole dashboard, refreshed every 30 s (Ward ticks every 5 min; each project runs on its own schedule)
export function useDashboard() {
  return useQuery({
    queryKey: ['dashboard'],
    queryFn: () => call<Dashboard>('GET', '/api/projects'),
    refetchInterval: 30_000,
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
