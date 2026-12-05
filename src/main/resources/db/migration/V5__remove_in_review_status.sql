-- Suppression du statut IN_REVIEW : les contrats « en relecture » redeviennent des brouillons.
-- ddl-auto=update ne modifie jamais une contrainte CHECK existante (générée par Hibernate pour l'enum).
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
              AND pg_get_constraintdef(oid) ILIKE '%contract_status%'
        LOOP
            EXECUTE format('ALTER TABLE public.contracts DROP CONSTRAINT %I', constraint_name);
        END LOOP;

        UPDATE public.contracts SET contract_status = 'DRAFT' WHERE contract_status = 'IN_REVIEW';

        ALTER TABLE public.contracts ADD CONSTRAINT contracts_contract_status_check
            CHECK (contract_status IN ('DRAFT', 'AWAITING_SIGNATURE', 'SIGNED', 'ACTIVE', 'EXPIRED', 'TERMINATED'));
    END IF;
END $$;
