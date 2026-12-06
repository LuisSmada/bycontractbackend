-- Fin de contrat : motif de la résiliation, et archivage des contrats déjà terminés (EXPIRED, TERMINATED).
-- La colonne est ajoutée ici car Flyway s'exécute avant Hibernate. Sans effet sur une base vide : Hibernate crée alors le schéma.
DO $$
BEGIN
    IF to_regclass('public.contracts') IS NOT NULL THEN
        ALTER TABLE public.contracts ADD COLUMN IF NOT EXISTS termination_reason varchar(500);

        UPDATE public.contracts SET archived = true WHERE contract_status IN ('EXPIRED', 'TERMINATED') AND archived = false;
    END IF;
END $$;
