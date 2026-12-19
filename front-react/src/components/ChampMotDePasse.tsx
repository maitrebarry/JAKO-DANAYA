import React, { useState } from 'react';

type Props = Omit<React.InputHTMLAttributes<HTMLInputElement>, 'type'>;

/** Champ de mot de passe avec un œil pour afficher ou masquer la saisie. */
const ChampMotDePasse: React.FC<Props> = ({ className = 'form-control', ...props }) => {
  const [visible, setVisible] = useState(false);
  const libelle = visible ? 'Masquer le mot de passe' : 'Afficher le mot de passe';
  return (
    <div className="input-group">
      <input {...props} type={visible ? 'text' : 'password'} className={className} />
      <button
        type="button"
        className="input-group-text"
        onClick={() => setVisible(v => !v)}
        aria-label={libelle}
        title={libelle}
      >
        <i className={`bi ${visible ? 'bi-eye-slash' : 'bi-eye'}`}></i>
      </button>
    </div>
  );
};

export default ChampMotDePasse;
