-- Unicité par utilisateur (tenant) : un email de tiers / un SIRET n'est unique que parmi
-- les données d'un même id_creator. Les index ne sont créés que si les tables existent
-- et ne contiennent aucun doublon, pour ne jamais bloquer un déploiement.
-- Le contrôle applicatif (services) reste la garantie principale.
DO $$
BEGIN
    IF to_regclass('public.particular_stakeholders') IS NOT NULL THEN
        IF EXISTS (
            SELECT 1 FROM particular_stakeholders
            GROUP BY id_creator, lower(email) HAVING COUNT(*) > 1
        ) THEN
            RAISE NOTICE 'Doublons d''emails de tiers détectés : index unique par utilisateur non créé';
        ELSE
            CREATE UNIQUE INDEX IF NOT EXISTS uq_particular_stakeholders_creator_email
                ON particular_stakeholders (id_creator, lower(email));
        END IF;
    END IF;

    IF to_regclass('public.companies') IS NOT NULL THEN
        IF EXISTS (
            SELECT 1 FROM companies
            WHERE siret IS NOT NULL AND siret <> ''
            GROUP BY id_creator, siret HAVING COUNT(*) > 1
        ) THEN
            RAISE NOTICE 'Doublons de SIRET détectés : index unique par utilisateur non créé';
        ELSE
            CREATE UNIQUE INDEX IF NOT EXISTS uq_companies_creator_siret
                ON companies (id_creator, siret) WHERE siret IS NOT NULL AND siret <> '';
        END IF;
    END IF;
END $$;
