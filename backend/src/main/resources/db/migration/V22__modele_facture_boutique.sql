-- Modèle et format de facture choisis par la boutique (vide = classique, A4).
-- Ajoutées automatiquement par Hibernate (ddl-auto=update) ; à passer à la main sinon.
ALTER TABLE boutique ADD COLUMN IF NOT EXISTS modele_facture VARCHAR(20);
ALTER TABLE boutique ADD COLUMN IF NOT EXISTS format_facture VARCHAR(5);
