-- Code-barres lu par le scanner à la vente (unicité par boutique contrôlée par l'application).
ALTER TABLE tbl_product ADD COLUMN IF NOT EXISTS code_barres VARCHAR(64);
