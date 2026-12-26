-- Visite guidée mémorisée par compte (état, date, dernière étape), requêtable pour mesurer l'activation.
-- Les comptes déjà existants sont marqués COMPLETED à leur date de création : sans cela, ils reverraient tous la visite.
-- Les comptes créés ensuite reçoivent PENDING à l'inscription ; une valeur absente est lue comme PENDING.
-- Les colonnes sont ajoutées ici car Flyway s'exécute avant Hibernate. Sans effet sur une base vide.
DO $$
BEGIN
    IF to_regclass('public.users') IS NOT NULL THEN
        ALTER TABLE public.users ADD COLUMN IF NOT EXISTS onboarding_tour_status varchar(20);
        ALTER TABLE public.users ADD COLUMN IF NOT EXISTS onboarding_tour_at timestamp(6) without time zone;
        ALTER TABLE public.users ADD COLUMN IF NOT EXISTS onboarding_tour_last_step integer;

        UPDATE public.users
           SET onboarding_tour_status = 'COMPLETED', onboarding_tour_at = created_at
         WHERE onboarding_tour_status IS NULL;

        CREATE INDEX IF NOT EXISTS idx_users_onboarding_tour ON public.users (created_at, onboarding_tour_status);
    END IF;
END $$;
