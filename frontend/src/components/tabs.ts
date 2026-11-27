// The ids that tie a provider tab (ProviderTabs) to the panel the page shows for it: the panel is named by its tab

export function tabId(idBase: string, key: string) {
  return `${idBase}-tab-${key}`
}

export function panelProps(idBase: string, key: string) {
  return { role: 'tabpanel', id: `${idBase}-panel`, 'aria-labelledby': tabId(idBase, key) } as const
}
