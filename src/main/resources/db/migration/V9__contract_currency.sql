-- Devise du contrat : les contrats existants passent en EUR.
-- La colonne est ajoutée ici car Flyway s'exécute avant Hibernate. Sans effet sur une base vide : Hibernate crée alors le schéma.
DO $$
BEGIN
    IF to_regclass('public.contracts') IS NOT NULL THEN
        ALTER TABLE public.contracts ADD COLUMN IF NOT EXISTS currency varchar(3) NOT NULL DEFAULT 'EUR';
    END IF;
END $$;
