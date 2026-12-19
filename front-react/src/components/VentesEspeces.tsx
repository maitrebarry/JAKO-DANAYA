import React, { useEffect, useState } from 'react';
import EnTetePage from './EnTetePage';
import { useNavigate } from 'react-router-dom';
import Swal from 'sweetalert2';
import { useUser } from '../contexts/UserContext';
import useHasPermission from '../contexts/useHasPermission';
import { formatServerDate } from '../utils/date';
import { API, withApi } from '../config/api';
import { useFormatMoney } from '../utils/currency';
import Pagination, { decouper } from './Pagination';

interface Item {
  id: number;
  type?: string | null; // "PAIEMENT" | "VENTE" | ...
  date: string | null;
  dateIso?: string | null;
  reference?: string | null;
  referenceCommandeId?: number | null;
  referenceCommande?: string | null;
  client?: string | null;
  fournisseur?: string | null;
  responsable?: string | null;
  montant?: number | null;
  lignes?: string[];
}

// Afficher toutes les ventes d'un coup bloquait le navigateur sur les longues listes.
const PAR_PAGE = 50;

const VentesEspeces: React.FC = () => {
  const { currentBoutique, logout } = useUser();
  const fmt = useFormatMoney();
  const [items, setItems] = useState<Item[]>([]);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  const [page, setPage] = useState(1);
  const navigate = useNavigate();

  const canAnnulerPaiement = useHasPermission('PAIEMENT_ANNULATION') || useHasPermission('PAIEMENT_SUPPRESSION');

  useEffect(() => {
    console.debug('VentesEspeces: currentBoutique=', currentBoutique);
    setPage(1);
    if (currentBoutique) fetchEspeces();
  }, [currentBoutique]);

  const fetchEspeces = async () => {
    setLoading(true);
    try {
      const token = localStorage.getItem('smb_token');
      const endpoint = `historique/ventes/especes/boutique/${currentBoutique?.id}?lignes=false`;
      console.debug('fetchEspeces: token present?', !!token, 'endpoint=', endpoint);
      const headers: Record<string, string> = token ? { Authorization: `Bearer ${token}` } : {};
      const res = await fetch(withApi(endpoint), { headers });

      if (res.status === 401) {
        const txt = await res.text().catch(() => null);
        console.debug('fetchEspeces: 401 body=', txt);
        const result = await Swal.fire({
          icon: 'warning',
          title: 'Session expirée ?',
          html: `<div>Le serveur a répondu 401 (non autorisé). Détails: <pre style="white-space:pre-wrap">${txt || ''}</pre></div>`,
          showCancelButton: true,
          confirmButtonText: 'Se reconnecter',
          cancelButtonText: 'Rester ici'
        });
        if (result.isConfirmed) {
          logout();
          throw new Error('Authentification requise (401)');
        } else {
          setError('Session invalide (401) — reconnectez-vous si nécessaire.');
          return;
        }
      }

      if (!res.ok) {
        const txt = await res.text().catch(() => null);
        console.debug('fetchEspeces: non-ok status', res.status, txt);
        throw new Error(`Erreur ${res.status}: ${(txt && txt.toString()) || ''}`);
      }

      const data = await res.json();
      setItems(data || []);
    } catch (err: any) {
      setError(err.message || 'Erreur');
    } finally { setLoading(false); }
  };

  const generatePdfForItem = async (it: Item) => {
    try {
      Swal.fire({ title: 'Génération PDF...', didOpen: () => Swal.showLoading() });
      const token = localStorage.getItem('smb_token');
      let url = '';
      if (it.type === 'VENTE') {
        url = withApi(`ventes/${it.id}/pdf`);
      } else {
        // default to paiement client
        url = `${API}/paiements-clients/${it.id}/pdf`;
      }
      const res = await fetch(url, { headers: token ? { Authorization: `Bearer ${token}` } : {} });
      if (res.status === 401) {
        const txt = await res.text().catch(() => null);
        Swal.close();
        const result = await Swal.fire({ icon: 'warning', title: 'Session expirée ?', html: `<div>Le serveur a répondu 401 (non autorisé). Détails: <pre style="white-space:pre-wrap">${txt || ''}</pre></div>`, showCancelButton: true, confirmButtonText: 'Se reconnecter', cancelButtonText: 'Rester ici' });
        if (result.isConfirmed) { logout(); throw new Error('Authentification requise (401)'); }
        throw new Error('Authentification requise (401)');
      }
      if (!res.ok) {
        const txt = await res.text().catch(() => null);
        throw new Error(`Erreur ${res.status}: ${txt || res.statusText}`);
      }
      const blob = await res.blob();
      const blobUrl = URL.createObjectURL(blob);
      window.open(blobUrl);
      Swal.close();
    } catch (err: any) {
      Swal.close();
      Swal.fire('Erreur', err.message || 'Erreur génération PDF', 'error');
    }
  };

  const handleDeletePaiement = async (id: number) => {
    const result = await Swal.fire({ title: 'Confirmer l\'annulation', text: 'Voulez-vous annuler ce paiement ?', icon: 'warning', showCancelButton: true, confirmButtonText: 'Oui, annuler', cancelButtonText: 'Annuler' });
    if (!result.isConfirmed) return;
    try {
      const token = localStorage.getItem('smb_token');
      const res = await fetch(`${API}/paiements-clients/${id}/cancel`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: `Bearer ${token}` } : {}) },
        body: JSON.stringify({ reason: 'Annulation via ventes en espèces' })
      });
      if (!res.ok) {
        const txt = await res.text().catch(() => null);
        let msg = 'Impossible d\'annuler le paiement';
        try { const j = txt ? JSON.parse(txt) : null; if (j && j.error) msg += ': ' + j.error; } catch(e){}
        throw new Error(msg);
      }
      Swal.fire('Succès', 'Paiement annulé', 'success');
      fetchEspeces();
      try { window.dispatchEvent(new CustomEvent('paiement:cancelled', { detail: { paiementId: id } })); } catch (e) {}
    } catch (e) {
      Swal.fire('Erreur', 'Impossible d\'annuler le paiement', 'error');
    }
  };

  const handleDeleteVente = async (id: number) => {
    const result = await Swal.fire({ title: 'Confirmer la suppression', text: 'Voulez-vous supprimer cette vente ?', icon: 'warning', showCancelButton: true, confirmButtonText: 'Oui, supprimer', cancelButtonText: 'Annuler' });
    if (!result.isConfirmed) return;
    try {
      const token = localStorage.getItem('smb_token');
      const res = await fetch(`${API}/ventes/${id}`, {
        method: 'DELETE',
        headers: { ...(token ? { Authorization: `Bearer ${token}` } : {}) }
      });
      if (!res.ok) {
        const txt = await res.text().catch(() => null);
        throw new Error('Impossible de supprimer la vente: ' + (txt || res.status));
      }
      Swal.fire('Succès', 'Vente supprimée', 'success');
      fetchEspeces();
    } catch (e: any) {
      Swal.fire('Erreur', e.message || 'Impossible de supprimer la vente', 'error');
    }
  };

  const handleDeleteItem = (it: Item) => {
    if (it.type === 'VENTE') return handleDeleteVente(it.id);
    return handleDeletePaiement(it.id);
  };

  // Render body content to avoid complex nested JSX expressions
  const renderBody = () => {
    if (loading) return <p>Chargement...</p>;
    if (error) return <p className="text-danger">{error}</p>;
    if (!currentBoutique) return <p className="text-muted">Aucune boutique sélectionnée.</p>;

    const { page: pageCourante, visibles } = decouper(items, page, PAR_PAGE);

    return (
      <>
      <div className="table-responsive">
        <table className="table table-striped table-bordered">
          <thead>
            <tr>
              <th>Date</th>
              <th>Client</th>
              <th>Responsable</th>
              <th>Montant</th>
              <th>Action</th>
            </tr>
          </thead>
          <tbody>
            {visibles.map(it => (
              <React.Fragment key={it.id}>
                <tr>
                  <td>{formatServerDate((it as any).dateIso || it.date || '')}</td>
                  <td>{it.client ?? it.fournisseur}</td>
                  <td>{it.responsable ?? '-'}</td>
                  <td>{it.montant != null ? fmt(it.montant) : '-'}</td>
                  <td>
                    {(it.type === 'VENTE' || it.referenceCommandeId) && (
                      <button className="btn btn-sm btn-outline-primary me-1" onClick={() => {
                        if (it.type === 'VENTE') navigate(`/ventes/espece/appercu/${it.id}`);
                        else navigate(`/commandes-clients/appercu/${it.referenceCommandeId}`, { state: { retour: '/ventes/especes', libelleRetour: 'Liste des ventes' } });
                      }}><i className="ri-eye-line"></i> Voir</button>
                    )}
                    <button className="btn btn-sm btn-outline-success me-1" onClick={() => generatePdfForItem(it)}><i className="ri-printer-line"></i> Imprimer</button>
                    {canAnnulerPaiement && <button className="btn btn-sm btn-outline-danger" onClick={() => handleDeleteItem(it)}><i className="ri-delete-bin-line"></i> Supprimer</button>}
                  </td>
                </tr>
              </React.Fragment>
            ))}
          </tbody>
        </table>
      </div>
      <Pagination page={pageCourante} parPage={PAR_PAGE} total={items.length} libelle="Ventes" onChange={setPage} />
      </>
    );
  };

  return (
    <div className="container-fluid">
      <EnTetePage retour="/dashboard" libelleRetour="Accueil" />

      <div className="card">
        <div className="card-body">
          <div className="d-flex mb-3 justify-content-between align-items-end">
            <div>
              <h5>Liste Ventes en Espèces</h5>
            </div>
            <div>
              {/* Optionally add filters or export buttons here */}
            </div>
          </div>

          {renderBody()}
        </div>
      </div>
    </div>
  );
};

export default VentesEspeces;