// The resources a provider's key reaches, by product, to tick the ones the project uses (a Cloudflare account holds
// several sites; Ward only checks the ticked ones). chosen: the ticked names by product key.
export type Resources = Record<string, string[]>

// what is ticked, without the products left empty
export function tickedOnly(chosen: Resources): Resources {
  return Object.fromEntries(Object.entries(chosen).filter(([, names]) => names.length > 0))
}

export function nothingTicked(chosen: Resources) {
  return Object.keys(tickedOnly(chosen)).length === 0
}

// "Workers: shop-loja · R2: fotos"
export function resourcesText(chosen: Resources, productName: (key: string) => string) {
  return Object.entries(tickedOnly(chosen))
    .map(([product, names]) => `${productName(product)}: ${names.join(', ')}`)
    .join(' · ')
}
