-- Utilisateur qui a enregistré le document (vide pour les anciens).
-- Ajoutées automatiquement par Hibernate (ddl-auto=update) ; à passer à la main sinon.
ALTER TABLE reception ADD COLUMN IF NOT EXISTS cree_par BIGINT;
ALTER TABLE livraison ADD COLUMN IF NOT EXISTS cree_par BIGINT;
ALTER TABLE paiement ADD COLUMN IF NOT EXISTS cree_par BIGINT;
ALTER TABLE paiement_client ADD COLUMN IF NOT EXISTS cree_par BIGINT;
