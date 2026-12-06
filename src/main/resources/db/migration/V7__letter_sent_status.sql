-- Nouveau statut de lettre SENT (envoi confirmé par l'utilisateur).
-- ddl-auto=update ne modifie jamais une contrainte CHECK existante (générée par Hibernate pour l'enum) : sans cette migration,
-- la base refuserait le statut SENT. Sans effet sur une base vide : Hibernate crée alors le schéma avec la liste à jour.
DO $$
DECLARE
    constraint_name text;
BEGIN
    IF to_regclass('public.letters') IS NOT NULL THEN
        FOR constraint_name IN
            SELECT conname FROM pg_constraint
            WHERE conrelid = 'public.letters'::regclass
              AND contype = 'c'
              AND pg_get_constraintdef(oid) ILIKE '%status%'
        LOOP
            EXECUTE format('ALTER TABLE public.letters DROP CONSTRAINT %I', constraint_name);
        END LOOP;

        ALTER TABLE public.letters ADD CONSTRAINT letters_status_check
            CHECK (status IN ('DRAFT', 'AWAITING_SIGNATURE', 'SIGNED', 'SENT'));
    END IF;
END $$;
