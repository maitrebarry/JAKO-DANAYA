import React from 'react';
import { useLocation, useNavigate } from 'react-router-dom';

interface Props {
  /** Page où mène la flèche, et son nom écrit en clair. */
  retour: string;
  libelleRetour: string;
  titre?: string;
  /** Actions propres à la page (Imprimer, Modifier...). */
  children?: React.ReactNode;
}

/**
 * En-tête commun : une seule flèche de retour, toujours au même endroit, qui dit où elle mène.
 * Une page ouverte depuis plusieurs listes revient à celle d'où l'on vient
 * (navigate(..., { state: { retour, libelleRetour } })).
 */
const EnTetePage: React.FC<Props> = ({ retour, libelleRetour, titre, children }) => {
  const navigate = useNavigate();
  const etat = useLocation().state as { retour?: string; libelleRetour?: string } | null;
  const origine = etat?.retour && etat.libelleRetour ? etat : null;
  return (
    <div className="d-flex flex-wrap align-items-center gap-2 mb-3 d-print-none">
      <button type="button" className="btn btn-outline-secondary" onClick={() => navigate(origine?.retour ?? retour)}>
        <i className="ri-arrow-left-line me-1"></i>{origine?.libelleRetour ?? libelleRetour}
      </button>
      {titre && <h5 className="mb-0 ms-1">{titre}</h5>}
      {children && <div className="ms-auto d-flex flex-wrap gap-2">{children}</div>}
    </div>
  );
};

export default EnTetePage;
