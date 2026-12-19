import React from 'react';

interface PaginationProps {
  page: number;
  parPage: number;
  total: number;
  libelle: string;
  onChange: (page: number) => void;
}

/** Découpe une liste ; la page est ramenée dans les limites si la liste a raccourci. */
export function decouper<T>(liste: T[], page: number, parPage: number): { page: number; visibles: T[] } {
  const totalPages = Math.max(1, Math.ceil(liste.length / parPage));
  const courante = Math.min(Math.max(1, page), totalPages);
  return { page: courante, visibles: liste.slice((courante - 1) * parPage, courante * parPage) };
}

const Pagination: React.FC<PaginationProps> = ({ page, parPage, total, libelle, onChange }) => {
  if (total <= parPage) return null;
  const totalPages = Math.ceil(total / parPage);
  const bouton = (texte: string, cible: number, inactif: boolean) => (
    <button type="button" className="btn btn-sm btn-outline-secondary" disabled={inactif} onClick={() => onChange(cible)}>{texte}</button>
  );
  return (
    <div className="d-flex flex-wrap justify-content-between align-items-center gap-2 my-2">
      <div className="text-muted">{libelle} {(page - 1) * parPage + 1} à {Math.min(page * parPage, total)} sur {total}</div>
      <div className="d-flex align-items-center gap-2">
        {bouton('Début', 1, page <= 1)}
        {bouton('Préc', page - 1, page <= 1)}
        <span>Page {page} / {totalPages}</span>
        {bouton('Suiv', page + 1, page >= totalPages)}
        {bouton('Fin', totalPages, page >= totalPages)}
      </div>
    </div>
  );
};

export default Pagination;
