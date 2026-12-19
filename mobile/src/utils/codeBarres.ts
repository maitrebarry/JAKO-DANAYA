/** Clé de comparaison de deux codes : les zéros de tête varient d'un lecteur à l'autre. */
export function cleCodeBarres(code?: string | null): string {
  return String(code ?? '').replace(/\s+/g, '').toUpperCase().replace(/^0+/, '');
}

/** Le produit correspond-il à la recherche (nom ou code-barres) ? */
export function codeContient(codeBarres: string | null | undefined, recherche: string): boolean {
  const cle = cleCodeBarres(recherche);
  return !!codeBarres && !!cle && cleCodeBarres(codeBarres).includes(cle);
}
