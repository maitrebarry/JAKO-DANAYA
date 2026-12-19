import { API_BASE } from './api';

/**
 * Un superadmin n'a pas de boutique à lui : le serveur a besoin de savoir dans laquelle il travaille
 * (celle choisie en haut de l'écran). Renvoie null pour tous les autres utilisateurs.
 */
export function enTeteBoutique(): Record<string, string> | null {
  try {
    const data = JSON.parse(localStorage.getItem('smb_user_data') || 'null');
    const roles: string[] = Array.isArray(data?.roles) ? data.roles.map((r: unknown) => String(r).replace(/^ROLE_/i, '').toUpperCase()) : [];
    const id = data?.currentBoutique?.id;
    return roles.includes('SUPERADMIN') && id ? { 'X-Boutique-Id': String(id) } : null;
  } catch {
    return null;
  }
}

/** Ajoute la boutique choisie à toutes les demandes envoyées au serveur de l'application. */
export function installerBoutiqueChoisie() {
  const original = window.fetch.bind(window);
  window.fetch = (input: RequestInfo | URL, init?: RequestInit) => {
    const url = input instanceof Request ? input.url : String(input);
    const entete = url.startsWith(`${API_BASE}/`) ? enTeteBoutique() : null;
    if (!entete) return original(input, init);
    const headers = new Headers(init?.headers ?? (input instanceof Request ? input.headers : undefined));
    Object.entries(entete).forEach(([nom, valeur]) => headers.set(nom, valeur));
    return original(input, { ...init, headers });
  };
}
