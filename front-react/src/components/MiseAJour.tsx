import React, { useCallback, useEffect, useRef, useState } from 'react';
import { useLocation } from 'react-router-dom';
import { API } from '../config/api';

declare const __VERSION__: string;
const VERSION = typeof __VERSION__ === 'string' ? __VERSION__ : '';

const INTERVALLE = 30_000;
const CLE_TENTATIVE = 'smb_maj_tentee';
const DELAI_NOUVELLE_TENTATIVE = 5 * 60_000;
/** À émettre quand un travail est enregistré et que l'écran est redevenu vide, sans changer de page. */
export const TRAVAIL_TERMINE = 'smb:travail-termine';

/** Évite de recharger en boucle si l'ancienne page est encore servie quelques instants. */
const tenteeRecemment = (version: string) => {
  const [v, quand] = (sessionStorage.getItem(CLE_TENTATIVE) || '').split('|');
  return v === version && Date.now() - Number(quand) < DELAI_NOUVELLE_TENTATIVE;
};

const versionEnLigne = async (): Promise<string | null> => {
  try {
    const r = await fetch(`/version.json?t=${Date.now()}`, { cache: 'no-store' });
    return r.ok ? (await r.json()).version || null : null;
  } catch {
    return null; // hors ligne, ou déploiement en cours
  }
};

/** Le serveur redémarre aussi pendant un déploiement : on attend qu'il réponde, sinon l'écran serait vide. */
const serveurPret = async () => {
  try {
    const token = localStorage.getItem('smb_token');
    const r = await fetch(`${API}/auth/me`, { cache: 'no-store', headers: token ? { Authorization: `Bearer ${token}` } : {} });
    return r.status < 500;
  } catch {
    return false;
  }
};

/**
 * Après un déploiement, passe tout seul à la nouvelle version, sans faire perdre un travail en cours :
 * - page où rien n'a été touché : tout de suite ;
 * - sinon (panier, formulaire...) : au prochain changement de page, ou au clic sur « Mettre à jour ».
 */
const MiseAJour: React.FC<{ version?: string; recharger?: () => void }> = ({
  version = VERSION,
  recharger = () => window.location.reload(),
}) => {
  const { pathname, search } = useLocation();
  const [prete, setPrete] = useState<string | null>(null);
  const [touchee, setTouchee] = useState(false);
  const enCours = useRef(false);

  // Nouvelle page : rien n'y a encore été saisi.
  useEffect(() => { setTouchee(false); }, [pathname, search]);

  useEffect(() => {
    const toucher = (e: Event) => {
      // Menu, barre du haut et messages : aucun travail à perdre.
      if (e.target instanceof Element && e.target.closest('.sidenav-menu, .app-topbar, .swal2-container, [data-maj]')) return;
      setTouchee(true);
    };
    const evenements = ['input', 'change', 'keydown', 'click'];
    evenements.forEach(n => document.addEventListener(n, toucher, true));
    const terminer = () => setTouchee(false);
    window.addEventListener(TRAVAIL_TERMINE, terminer);
    return () => {
      evenements.forEach(n => document.removeEventListener(n, toucher, true));
      window.removeEventListener(TRAVAIL_TERMINE, terminer);
    };
  }, []);

  useEffect(() => {
    if (!version) return; // développement
    let actif = true;
    const verifier = async () => {
      if (document.hidden) return;
      const enLigne = await versionEnLigne();
      if (actif && enLigne && enLigne !== version && await serveurPret() && actif) setPrete(enLigne);
    };
    verifier();
    const id = window.setInterval(verifier, INTERVALLE);
    document.addEventListener('visibilitychange', verifier);
    return () => { actif = false; window.clearInterval(id); document.removeEventListener('visibilitychange', verifier); };
  }, [version]);

  const appliquer = useCallback(() => {
    if (enCours.current) return;
    enCours.current = true;
    if (prete) sessionStorage.setItem(CLE_TENTATIVE, `${prete}|${Date.now()}`);
    recharger();
  }, [prete, recharger]);

  useEffect(() => {
    if (!prete || touchee) return;
    const essayer = () => {
      if (!tenteeRecemment(prete) && !document.querySelector('.swal2-container, .modal.show')) appliquer();
    };
    const premier = window.setTimeout(essayer, 400);
    const id = window.setInterval(essayer, 1000);
    return () => { window.clearTimeout(premier); window.clearInterval(id); };
  }, [prete, touchee, pathname, search, appliquer]);

  if (!prete || !touchee) return null;
  return (
    <div
      data-maj
      role="status"
      className="bg-dark text-white rounded shadow d-flex align-items-center gap-2 px-3 py-2 d-print-none"
      style={{ position: 'fixed', bottom: 16, right: 16, zIndex: 1500, maxWidth: 'calc(100vw - 32px)' }}
    >
      <small>Nouvelle version prête. Terminez votre travail, elle s'installera toute seule.</small>
      <button type="button" className="btn btn-sm btn-light text-nowrap" onClick={appliquer}>Mettre à jour</button>
    </div>
  );
};

export default MiseAJour;
