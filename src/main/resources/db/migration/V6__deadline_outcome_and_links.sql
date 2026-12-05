-- Résultat des échéances clôturées et lien lettre/avenant -> échéance.
-- Les colonnes sont ajoutées ici car Flyway s'exécute avant Hibernate : sans cela la reprise des données ne trouverait pas
-- la colonne. Sans effet sur une base vide : Hibernate crée alors le schéma.
DO $$
BEGIN
    IF to_regclass('public.deadlines') IS NOT NULL THEN
        ALTER TABLE public.deadlines ADD COLUMN IF NOT EXISTS outcome varchar(30);

        -- Clôturées par le serveur : reconduction tacite (DONE) ou contrat terminé (DISMISSED)
        UPDATE public.deadlines SET outcome = 'AUTO_RENEWED' WHERE status = 'DONE' AND completed_by IS NULL AND outcome IS NULL;
        UPDATE public.deadlines SET outcome = 'CONTRACT_ENDED' WHERE status = 'DISMISSED' AND outcome IS NULL;
        -- Clôturées par un utilisateur avant l'introduction du résultat
        UPDATE public.deadlines SET outcome = 'OTHER' WHERE status = 'DONE' AND completed_by IS NOT NULL AND outcome IS NULL;
    END IF;

    IF to_regclass('public.letters') IS NOT NULL THEN
        ALTER TABLE public.letters ADD COLUMN IF NOT EXISTS deadline_id uuid;
    END IF;

    IF to_regclass('public.amendments') IS NOT NULL THEN
        ALTER TABLE public.amendments ADD COLUMN IF NOT EXISTS deadline_id uuid;
    END IF;
END $$;
