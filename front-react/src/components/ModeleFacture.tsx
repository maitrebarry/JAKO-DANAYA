import { useEffect, useState } from 'react';
import Swal from 'sweetalert2';
import { useUser } from '../contexts/UserContext';
import { API, API_BASE } from '../config/api';
import classique from '../assets/factures/classique.png';
import moderne from '../assets/factures/moderne.png';
import elegant from '../assets/factures/elegant.png';
import simple from '../assets/factures/simple.png';

const MODELES = [
  { code: 'CLASSIQUE', nom: 'Classique', detail: 'Bleu, avec cadres', image: classique },
  { code: 'MODERNE', nom: 'Moderne', detail: 'Vert, grand titre', image: moderne },
  { code: 'ELEGANT', nom: 'Élégant', detail: 'Noir et doré', image: elegant },
  { code: 'SIMPLE', nom: 'Simple', detail: 'Noir et blanc, peu d\'encre', image: simple },
];
const FORMATS = [
  { code: 'A4', detail: 'grande feuille' },
  { code: 'A5', detail: 'demi-feuille' },
];
const TAILLE_MAX = 10 * 1024 * 1024;

/** Sur beaucoup de téléphones, un PDF ne s'affiche pas dans la page : on propose de l'ouvrir. */
const PDF_DANS_LA_PAGE = navigator.pdfViewerEnabled !== false;

const entetes = () => ({ Authorization: `Bearer ${localStorage.getItem('smb_token')}` });
const lireErreur = async (r: Response, defaut: string) => {
  const d = await r.json().catch(() => null);
  return d?.error || d?.message || defaut;
};

/** Choix du modèle, du format et du logo des factures, avec l'aperçu réel avant d'enregistrer. */
const ModeleFacture = () => {
  const { currentBoutique } = useUser();
  const boutiqueId = currentBoutique?.id;
  const [enregistre, setEnregistre] = useState<{ modele: string; format: string; logo: string } | null>(null);
  const [modele, setModele] = useState('CLASSIQUE');
  const [format, setFormat] = useState('A4');
  const [nouveauLogo, setNouveauLogo] = useState<{ fichier: File; url: string } | null>(null);
  const [apercu, setApercu] = useState<string | null>(null);
  const [erreur, setErreur] = useState('');
  const [envoi, setEnvoi] = useState(false);

  useEffect(() => {
    let actif = true;
    setEnregistre(null);
    setNouveauLogo(null);
    setErreur('');
    (async () => {
      try {
        const r = await fetch(`${API}/modele-facture`, { headers: entetes() });
        if (!r.ok) throw new Error(r.status === 403 ? "Seul l'administrateur de la boutique peut choisir le modèle de facture." : await lireErreur(r, 'Impossible de charger le modèle de facture.'));
        const d = await r.json();
        if (!actif) return;
        setEnregistre(d);
        setModele(d.modele);
        setFormat(d.format);
      } catch (e: any) {
        if (actif) setErreur(e.message || 'Impossible de charger le modèle de facture.');
      }
    })();
    return () => { actif = false; };
  }, [boutiqueId]);

  useEffect(() => () => { if (nouveauLogo) URL.revokeObjectURL(nouveauLogo.url); }, [nouveauLogo]);

  // Aperçu fabriqué par le serveur : c'est exactement la facture qui sera imprimée.
  useEffect(() => {
    if (!enregistre) return;
    const arret = new AbortController();
    let url: string | null = null;
    setApercu(null);
    (async () => {
      try {
        const corps = new FormData();
        corps.append('modele', modele);
        corps.append('format', format);
        if (nouveauLogo) corps.append('logo', nouveauLogo.fichier);
        const r = await fetch(`${API}/modele-facture/apercu`, { method: 'POST', headers: entetes(), body: corps, signal: arret.signal });
        if (!r.ok) throw new Error(await lireErreur(r, "Impossible d'afficher l'aperçu."));
        const contenu = await r.blob();
        if (arret.signal.aborted) return;
        url = URL.createObjectURL(new Blob([contenu], { type: 'application/pdf' }));
        setErreur('');
        setApercu(url);
      } catch (e: any) {
        if (!arret.signal.aborted) setErreur(e.message || "Impossible d'afficher l'aperçu.");
      }
    })();
    return () => { arret.abort(); if (url) URL.revokeObjectURL(url); };
  }, [enregistre, modele, format, nouveauLogo]);

  const choisirLogo = (fichier?: File) => {
    if (!fichier) return;
    if (!['image/png', 'image/jpeg'].includes(fichier.type)) { Swal.fire('Image non acceptée', 'Choisissez une image PNG ou JPEG.', 'warning'); return; }
    if (fichier.size > TAILLE_MAX) { Swal.fire('Image trop lourde', 'Choisissez une image de moins de 10 Mo.', 'warning'); return; }
    setNouveauLogo({ fichier, url: URL.createObjectURL(fichier) });
  };

  const enregistrer = async () => {
    if (envoi) return;
    setEnvoi(true);
    try {
      if (nouveauLogo) {
        const corps = new FormData();
        corps.append('logo', nouveauLogo.fichier);
        const r = await fetch(`${API}/modele-facture/logo`, { method: 'POST', headers: entetes(), body: corps });
        if (!r.ok) throw new Error(await lireErreur(r, "Le logo n'a pas été enregistré."));
      }
      const r = await fetch(`${API}/modele-facture`, {
        method: 'PUT',
        headers: { ...entetes(), 'Content-Type': 'application/json' },
        body: JSON.stringify({ modele, format }),
      });
      if (!r.ok) throw new Error(await lireErreur(r, "Le modèle n'a pas été enregistré."));
      setEnregistre(await r.json());
      setNouveauLogo(null);
      Swal.fire({ icon: 'success', title: 'Enregistré', text: 'Toutes vos factures utilisent maintenant ce modèle.', timer: 2500, showConfirmButton: false });
    } catch (e: any) {
      Swal.fire('Erreur', e.message || "L'enregistrement a échoué.", 'error');
    } finally {
      setEnvoi(false);
    }
  };

  const change = !!enregistre && (modele !== enregistre.modele || format !== enregistre.format || !!nouveauLogo);
  const logo = nouveauLogo?.url ?? (enregistre?.logo ? `${API_BASE}${enregistre.logo}` : null);

  return (
    <div className="card">
      <div className="card-header d-flex justify-content-between align-items-center bg-primary text-white">
        <h6 className="mb-0">Modèle de facture</h6>
      </div>
      <div className="card-body">
        {erreur && <div className="alert alert-warning">{erreur}</div>}
        {!enregistre && !erreur && <div className="text-muted">Chargement...</div>}
        {enregistre && (
          <div className="row g-4">
            <div className="col-12 col-xl-6">
              <h6>1. Choisissez le modèle</h6>
              <div className="row g-2 mb-4">
                {MODELES.map(m => (
                  <div className="col-6" key={m.code}>
                    <button
                      type="button"
                      aria-pressed={modele === m.code}
                      onClick={() => setModele(m.code)}
                      className={`w-100 h-100 p-2 text-start bg-white border border-2 rounded ${modele === m.code ? 'border-primary shadow-sm' : ''}`}
                    >
                      <img src={m.image} alt="" className="w-100 border rounded mb-2" />
                      <div className="d-flex justify-content-between align-items-center gap-1">
                        <strong className="text-dark">{m.nom}</strong>
                        {enregistre.modele === m.code && <span className="badge bg-success">Actuel</span>}
                      </div>
                      <small className="text-muted">{m.detail}</small>
                    </button>
                  </div>
                ))}
              </div>

              <h6>2. Choisissez le format</h6>
              <div className="d-flex gap-2 mb-4">
                {FORMATS.map(f => (
                  <button
                    key={f.code}
                    type="button"
                    aria-pressed={format === f.code}
                    className={`btn flex-fill ${format === f.code ? 'btn-primary' : 'btn-outline-secondary'}`}
                    onClick={() => setFormat(f.code)}
                  >
                    {f.code} ({f.detail})
                  </button>
                ))}
              </div>

              <h6>3. Votre logo</h6>
              <div className="border rounded p-2 mb-2 bg-white text-center">
                {logo
                  ? <img src={logo} alt="Logo de la boutique" style={{ maxWidth: '100%', maxHeight: 140 }} />
                  : <span className="text-muted">Aucun logo : le nom de la boutique est affiché à la place.</span>}
              </div>
              <div className="d-flex flex-wrap gap-2">
                <label className="btn btn-outline-primary mb-0">
                  {logo ? 'Changer le logo' : 'Ajouter un logo'}
                  <input type="file" accept="image/png,image/jpeg" className="d-none" onChange={e => { choisirLogo(e.target.files?.[0]); e.target.value = ''; }} />
                </label>
                {nouveauLogo && <button type="button" className="btn btn-outline-secondary" onClick={() => setNouveauLogo(null)}>Garder l'ancien logo</button>}
              </div>
              <small className="text-muted d-block mt-2">Une image large (comme une enseigne) remplit mieux le haut de la facture. Une image carrée sera coupée en haut et en bas.</small>
            </div>

            <div className="col-12 col-xl-6">
              <div className="d-flex justify-content-between align-items-center mb-2">
                <h6 className="mb-0">Aperçu de votre facture</h6>
                {apercu && PDF_DANS_LA_PAGE && <a href={apercu} target="_blank" rel="noreferrer">Voir en grand</a>}
              </div>
              <div className="border rounded bg-light d-flex align-items-center justify-content-center" style={{ height: PDF_DANS_LA_PAGE ? 620 : 140 }}>
                {apercu && !PDF_DANS_LA_PAGE
                  ? <a className="btn btn-primary" href={apercu} target="_blank" rel="noreferrer">Ouvrir l'aperçu</a>
                  : apercu
                  ? <iframe title="Aperçu de la facture" src={`${apercu}#toolbar=0&navpanes=0&view=FitH`} className="w-100 h-100 border-0 rounded" />
                  : <span className="text-muted">{erreur ? 'Aperçu indisponible' : "Préparation de l'aperçu..."}</span>}
              </div>
            </div>

            <div className="col-12 d-flex justify-content-end align-items-center gap-3">
              {change && <span className="text-muted">Pas encore enregistré</span>}
              <button type="button" className="btn btn-primary" disabled={!change || envoi} onClick={enregistrer}>
                {envoi ? 'Enregistrement...' : 'Enregistrer'}
              </button>
            </div>
          </div>
        )}
      </div>
    </div>
  );
};

export default ModeleFacture;
