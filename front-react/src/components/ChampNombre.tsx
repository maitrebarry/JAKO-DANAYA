import React, { useState } from 'react';

/**
 * Champ nombre qu'on peut vider pour retaper une autre valeur.
 * Sans cela, une valeur ramenée à 0 (ou 1) dès que le champ est vide réapparaît aussitôt et refuse de s'effacer.
 * En quittant le champ, la valeur réellement retenue est de nouveau affichée.
 */
const ChampNombre: React.FC<Omit<React.InputHTMLAttributes<HTMLInputElement>, 'type'>> = ({ value, onChange, onBlur, ...reste }) => {
  const [vide, setVide] = useState(false);
  return (
    <input
      {...reste}
      type="number"
      value={vide ? '' : value}
      onChange={(e) => { setVide(e.target.value === ''); onChange?.(e); }}
      onBlur={(e) => { setVide(false); onBlur?.(e); }}
    />
  );
};

export default ChampNombre;
