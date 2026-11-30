-- Nouveaux types de contrat (prestation, maintenance, abonnements, fournisseurs, baux, travail...).
-- ddl-auto=update ne modifie jamais une contrainte CHECK existante (générée par Hibernate pour
-- l'enum) : sans cette migration, les nouveaux types seraient refusés par la base.
-- Sans effet sur une base vide : Hibernate crée alors le schéma avec la liste à jour.
DO $$
DECLARE
    constraint_name text;
BEGIN
    IF to_regclass('public.contracts') IS NOT NULL THEN
        FOR constraint_name IN
            SELECT conname FROM pg_constraint
            WHERE conrelid = 'public.contracts'::regclass
              AND contype = 'c'
              AND pg_get_constraintdef(oid) ILIKE '%contract_type%'
        LOOP
            EXECUTE format('ALTER TABLE public.contracts DROP CONSTRAINT %I', constraint_name);
        END LOOP;

        ALTER TABLE public.contracts ADD CONSTRAINT contracts_contract_type_check
            CHECK (contract_type IN (
                'SERVICE', 'MAINTENANCE',
                'SUBSCRIPTION', 'TELECOM', 'INSURANCE', 'RENTAL', 'LEASING', 'SUPPLIER',
                'NDA', 'FREELANCE_SUBCONTRACT',
                'BAIL', 'BAIL_COMMERCIAL', 'BAIL_PROFESSIONNEL',
                'CDI', 'CDD', 'AVENANT',
                'OTHER'));
    END IF;
END $$;
