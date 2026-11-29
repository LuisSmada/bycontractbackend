-- Refonte des statuts de contrat + champs archived / notice_period_days.
-- Le script est idempotent et sans effet sur une base vide : dans ce cas Hibernate crée le schéma ensuite.
-- ddl-auto=update ne modifie jamais les contraintes CHECK existantes (générées par Hibernate pour les enums),
-- il faut donc les supprimer ici sinon les nouveaux statuts (IN_REVIEW, AWAITING_SIGNATURE) seraient refusés.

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

        UPDATE public.contracts SET contract_status = 'AWAITING_SIGNATURE' WHERE contract_status = 'PENDING';
        -- Le risque est désormais calculé côté front
        UPDATE public.contracts SET contract_status = 'ACTIVE' WHERE contract_status = 'RISKED';

        ALTER TABLE public.contracts ADD CONSTRAINT contracts_contract_status_check
            CHECK (contract_status IN ('DRAFT', 'IN_REVIEW', 'AWAITING_SIGNATURE', 'SIGNED', 'ACTIVE', 'EXPIRED', 'TERMINATED'));

        ALTER TABLE public.contracts ADD COLUMN IF NOT EXISTS archived boolean NOT NULL DEFAULT false;
        ALTER TABLE public.contracts ADD COLUMN IF NOT EXISTS notice_period_days integer;
    END IF;

    IF to_regclass('public.templates') IS NOT NULL THEN
        FOR constraint_name IN
            SELECT conname FROM pg_constraint
            WHERE conrelid = 'public.templates'::regclass
              AND contype = 'c'
              AND pg_get_constraintdef(oid) ILIKE '%template_status%'
        LOOP
            EXECUTE format('ALTER TABLE public.templates DROP CONSTRAINT %I', constraint_name);
        END LOOP;

        -- Anciens modèles archivés stockés avec des statuts de contrat
        UPDATE public.templates SET template_status = 'ARCHIVED' WHERE template_status IN ('EXPIRED', 'TERMINATED');

        -- NOT VALID : n'impose la règle qu'aux nouvelles écritures, sans bloquer le démarrage sur d'éventuelles anciennes valeurs
        ALTER TABLE public.templates ADD CONSTRAINT templates_template_status_check
            CHECK (template_status IN ('DRAFT', 'ACTIVE', 'ARCHIVED')) NOT VALID;
    END IF;
END $$;
