import React, { useState } from 'react';

interface Produit { id: number; nom: string; depot?: string }

interface Props {
  produits: Produit[];
  /** Commande fournisseur seulement : propose un bouton « Ajouter » par produit. */
  onAjouter?: (id: number) => void;
}

/** Produits en rupture : simple information, repliée tant qu'on ne l'ouvre pas. */
const ProduitsEnRupture: React.FC<Props> = ({ produits, onAjouter }) => {
  const [ouvert, setOuvert] = useState(false);
  if (produits.length === 0) return null;
  return (
    <div className="mt-3">
      <button
        type="button"
        className="btn btn-link btn-sm p-0 text-muted text-decoration-none"
        aria-expanded={ouvert}
        onClick={() => setOuvert(o => !o)}
      >
        <i className={`bx ${ouvert ? 'bx-chevron-down' : 'bx-chevron-right'}`}></i>{' '}
        Produits en rupture de stock ({produits.length})
      </button>
      {ouvert && (
        <ul className="list-unstyled small mt-2 mb-0" style={{ maxHeight: 220, overflowY: 'auto' }}>
          {produits.map(p => (
            <li key={p.id} className="d-flex justify-content-between align-items-center gap-2 py-1 px-2 border-bottom">
              <span>{p.nom}{p.depot ? <span className="text-muted"> — {p.depot}</span> : null}</span>
              {onAjouter && (
                <button type="button" className="btn btn-outline-primary btn-sm" onClick={() => onAjouter(p.id)}>Ajouter</button>
              )}
            </li>
          ))}
        </ul>
      )}
    </div>
  );
};

export default ProduitsEnRupture;
