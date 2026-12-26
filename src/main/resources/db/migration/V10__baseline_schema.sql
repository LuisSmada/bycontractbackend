-- Schéma de référence : amène toute base (vide, ou déjà créée par Hibernate ddl-auto=update) au schéma des entités,
-- pour pouvoir passer HIBERNATE_DDL_AUTO=validate.
-- Idempotent et non destructif : ne supprime et ne modifie aucune donnée ni contrainte existante ; ne fait que créer
-- ce qui manque (tables, colonnes, clés, index). Les colonnes ajoutées à une table existante sont facultatives (NOT NULL
-- impossible à poser sur des lignes existantes), comme le faisait Hibernate.

-- Tables et colonnes
CREATE TABLE IF NOT EXISTS public.amendments (
    id uuid NOT NULL,
    applied_at timestamp(6) without time zone,
    applied_changes jsonb,
    body jsonb,
    contract_id uuid NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    deadline_id uuid,
    effective_date date,
    modified_at timestamp(6) without time zone NOT NULL,
    new_auto_renew boolean,
    new_expiration_date date,
    new_notice_period_days integer,
    new_renewal_period_months integer,
    new_value numeric(19,2),
    number integer NOT NULL,
    owner_id uuid NOT NULL,
    plain_text text,
    signed_at date,
    signed_pdf_key character varying(255),
    status character varying(30) NOT NULL,
    summary character varying(1000),
    title character varying(300) NOT NULL,
    CONSTRAINT amendments_status_check CHECK (((status)::text = ANY ((ARRAY['DRAFT'::character varying, 'AWAITING_SIGNATURE'::character varying, 'SIGNED'::character varying, 'APPLIED'::character varying])::text[])))
);
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'amendments' AND column_name = 'id') THEN
        ALTER TABLE public.amendments ADD COLUMN id uuid;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'amendments' AND column_name = 'applied_at') THEN
        ALTER TABLE public.amendments ADD COLUMN applied_at timestamp(6) without time zone;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'amendments' AND column_name = 'applied_changes') THEN
        ALTER TABLE public.amendments ADD COLUMN applied_changes jsonb;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'amendments' AND column_name = 'body') THEN
        ALTER TABLE public.amendments ADD COLUMN body jsonb;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'amendments' AND column_name = 'contract_id') THEN
        ALTER TABLE public.amendments ADD COLUMN contract_id uuid;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'amendments' AND column_name = 'created_at') THEN
        ALTER TABLE public.amendments ADD COLUMN created_at timestamp(6) without time zone;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'amendments' AND column_name = 'deadline_id') THEN
        ALTER TABLE public.amendments ADD COLUMN deadline_id uuid;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'amendments' AND column_name = 'effective_date') THEN
        ALTER TABLE public.amendments ADD COLUMN effective_date date;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'amendments' AND column_name = 'modified_at') THEN
        ALTER TABLE public.amendments ADD COLUMN modified_at timestamp(6) without time zone;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'amendments' AND column_name = 'new_auto_renew') THEN
        ALTER TABLE public.amendments ADD COLUMN new_auto_renew boolean;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'amendments' AND column_name = 'new_expiration_date') THEN
        ALTER TABLE public.amendments ADD COLUMN new_expiration_date date;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'amendments' AND column_name = 'new_notice_period_days') THEN
        ALTER TABLE public.amendments ADD COLUMN new_notice_period_days integer;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'amendments' AND column_name = 'new_renewal_period_months') THEN
        ALTER TABLE public.amendments ADD COLUMN new_renewal_period_months integer;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'amendments' AND column_name = 'new_value') THEN
        ALTER TABLE public.amendments ADD COLUMN new_value numeric(19,2);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'amendments' AND column_name = 'number') THEN
        ALTER TABLE public.amendments ADD COLUMN number integer;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'amendments' AND column_name = 'owner_id') THEN
        ALTER TABLE public.amendments ADD COLUMN owner_id uuid;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'amendments' AND column_name = 'plain_text') THEN
        ALTER TABLE public.amendments ADD COLUMN plain_text text;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'amendments' AND column_name = 'signed_at') THEN
        ALTER TABLE public.amendments ADD COLUMN signed_at date;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'amendments' AND column_name = 'signed_pdf_key') THEN
        ALTER TABLE public.amendments ADD COLUMN signed_pdf_key character varying(255);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'amendments' AND column_name = 'status') THEN
        ALTER TABLE public.amendments ADD COLUMN status character varying(30);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'amendments' AND column_name = 'summary') THEN
        ALTER TABLE public.amendments ADD COLUMN summary character varying(1000);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'amendments' AND column_name = 'title') THEN
        ALTER TABLE public.amendments ADD COLUMN title character varying(300);
    END IF;
END $$;

CREATE TABLE IF NOT EXISTS public.companies (
    id uuid NOT NULL,
    address character varying(255),
    created_at timestamp(6) without time zone,
    modified_at timestamp(6) without time zone,
    name character varying(255),
    siret character varying(255),
    id_creator uuid NOT NULL
);
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'companies' AND column_name = 'id') THEN
        ALTER TABLE public.companies ADD COLUMN id uuid;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'companies' AND column_name = 'address') THEN
        ALTER TABLE public.companies ADD COLUMN address character varying(255);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'companies' AND column_name = 'created_at') THEN
        ALTER TABLE public.companies ADD COLUMN created_at timestamp(6) without time zone;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'companies' AND column_name = 'modified_at') THEN
        ALTER TABLE public.companies ADD COLUMN modified_at timestamp(6) without time zone;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'companies' AND column_name = 'name') THEN
        ALTER TABLE public.companies ADD COLUMN name character varying(255);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'companies' AND column_name = 'siret') THEN
        ALTER TABLE public.companies ADD COLUMN siret character varying(255);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'companies' AND column_name = 'id_creator') THEN
        ALTER TABLE public.companies ADD COLUMN id_creator uuid;
    END IF;
END $$;

CREATE TABLE IF NOT EXISTS public.contract_contents (
    id_contract uuid NOT NULL,
    body jsonb NOT NULL,
    modified_at timestamp(6) without time zone,
    plain_text text,
    signed_pdf_key character varying(255)
);
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'contract_contents' AND column_name = 'id_contract') THEN
        ALTER TABLE public.contract_contents ADD COLUMN id_contract uuid;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'contract_contents' AND column_name = 'body') THEN
        ALTER TABLE public.contract_contents ADD COLUMN body jsonb;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'contract_contents' AND column_name = 'modified_at') THEN
        ALTER TABLE public.contract_contents ADD COLUMN modified_at timestamp(6) without time zone;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'contract_contents' AND column_name = 'plain_text') THEN
        ALTER TABLE public.contract_contents ADD COLUMN plain_text text;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'contract_contents' AND column_name = 'signed_pdf_key') THEN
        ALTER TABLE public.contract_contents ADD COLUMN signed_pdf_key character varying(255);
    END IF;
END $$;

CREATE TABLE IF NOT EXISTS public.contracts (
    id uuid NOT NULL,
    archived boolean NOT NULL,
    auto_renew boolean,
    contract_status character varying(255) NOT NULL,
    contract_type character varying(255) NOT NULL,
    created_at timestamp(6) without time zone,
    currency character varying(3) DEFAULT 'EUR'::character varying NOT NULL,
    effective_date date,
    expiration_date date,
    modified_at timestamp(6) without time zone,
    name character varying(255),
    non_renewal_notified_at date,
    notice_period_days integer,
    renewal_period_months integer,
    signed_at date,
    termination_date date,
    termination_reason character varying(500),
    value numeric(12,2),
    version integer NOT NULL,
    id_author uuid NOT NULL,
    id_company uuid,
    id_particular_stakeholder uuid,
    id_template uuid,
    CONSTRAINT contracts_check CHECK ((((id_company IS NOT NULL) AND (id_particular_stakeholder IS NULL)) OR ((id_company IS NULL) AND (id_particular_stakeholder IS NOT NULL)))),
    CONSTRAINT contracts_contract_status_check CHECK (((contract_status)::text = ANY ((ARRAY['DRAFT'::character varying, 'AWAITING_SIGNATURE'::character varying, 'SIGNED'::character varying, 'ACTIVE'::character varying, 'EXPIRED'::character varying, 'TERMINATED'::character varying])::text[]))),
    CONSTRAINT contracts_contract_type_check CHECK (((contract_type)::text = ANY ((ARRAY['SERVICE'::character varying, 'MAINTENANCE'::character varying, 'SUBSCRIPTION'::character varying, 'TELECOM'::character varying, 'INSURANCE'::character varying, 'RENTAL'::character varying, 'LEASING'::character varying, 'SUPPLIER'::character varying, 'NDA'::character varying, 'FREELANCE_SUBCONTRACT'::character varying, 'BAIL'::character varying, 'BAIL_COMMERCIAL'::character varying, 'BAIL_PROFESSIONNEL'::character varying, 'CDI'::character varying, 'CDD'::character varying, 'AVENANT'::character varying, 'OTHER'::character varying])::text[]))),
    CONSTRAINT contracts_currency_check CHECK (((currency)::text = ANY ((ARRAY['EUR'::character varying, 'GBP'::character varying, 'USD'::character varying, 'CAD'::character varying, 'AUD'::character varying, 'CHF'::character varying])::text[])))
);
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'contracts' AND column_name = 'id') THEN
        ALTER TABLE public.contracts ADD COLUMN id uuid;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'contracts' AND column_name = 'archived') THEN
        ALTER TABLE public.contracts ADD COLUMN archived boolean;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'contracts' AND column_name = 'auto_renew') THEN
        ALTER TABLE public.contracts ADD COLUMN auto_renew boolean;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'contracts' AND column_name = 'contract_status') THEN
        ALTER TABLE public.contracts ADD COLUMN contract_status character varying(255);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'contracts' AND column_name = 'contract_type') THEN
        ALTER TABLE public.contracts ADD COLUMN contract_type character varying(255);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'contracts' AND column_name = 'created_at') THEN
        ALTER TABLE public.contracts ADD COLUMN created_at timestamp(6) without time zone;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'contracts' AND column_name = 'currency') THEN
        ALTER TABLE public.contracts ADD COLUMN currency character varying(3) DEFAULT 'EUR'::character varying;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'contracts' AND column_name = 'effective_date') THEN
        ALTER TABLE public.contracts ADD COLUMN effective_date date;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'contracts' AND column_name = 'expiration_date') THEN
        ALTER TABLE public.contracts ADD COLUMN expiration_date date;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'contracts' AND column_name = 'modified_at') THEN
        ALTER TABLE public.contracts ADD COLUMN modified_at timestamp(6) without time zone;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'contracts' AND column_name = 'name') THEN
        ALTER TABLE public.contracts ADD COLUMN name character varying(255);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'contracts' AND column_name = 'non_renewal_notified_at') THEN
        ALTER TABLE public.contracts ADD COLUMN non_renewal_notified_at date;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'contracts' AND column_name = 'notice_period_days') THEN
        ALTER TABLE public.contracts ADD COLUMN notice_period_days integer;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'contracts' AND column_name = 'renewal_period_months') THEN
        ALTER TABLE public.contracts ADD COLUMN renewal_period_months integer;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'contracts' AND column_name = 'signed_at') THEN
        ALTER TABLE public.contracts ADD COLUMN signed_at date;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'contracts' AND column_name = 'termination_date') THEN
        ALTER TABLE public.contracts ADD COLUMN termination_date date;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'contracts' AND column_name = 'termination_reason') THEN
        ALTER TABLE public.contracts ADD COLUMN termination_reason character varying(500);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'contracts' AND column_name = 'value') THEN
        ALTER TABLE public.contracts ADD COLUMN value numeric(12,2);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'contracts' AND column_name = 'version') THEN
        ALTER TABLE public.contracts ADD COLUMN version integer;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'contracts' AND column_name = 'id_author') THEN
        ALTER TABLE public.contracts ADD COLUMN id_author uuid;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'contracts' AND column_name = 'id_company') THEN
        ALTER TABLE public.contracts ADD COLUMN id_company uuid;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'contracts' AND column_name = 'id_particular_stakeholder') THEN
        ALTER TABLE public.contracts ADD COLUMN id_particular_stakeholder uuid;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'contracts' AND column_name = 'id_template') THEN
        ALTER TABLE public.contracts ADD COLUMN id_template uuid;
    END IF;
END $$;

CREATE TABLE IF NOT EXISTS public.deadline_events (
    id uuid NOT NULL,
    actor_id uuid,
    occurred_at timestamp(6) without time zone NOT NULL,
    deadline_id uuid NOT NULL,
    detail character varying(500),
    type character varying(30) NOT NULL,
    CONSTRAINT deadline_events_type_check CHECK (((type)::text = ANY ((ARRAY['CREATED'::character varying, 'REMINDER_SENT'::character varying, 'LETTER_CREATED'::character varying, 'LETTER_SIGNED'::character varying, 'LETTER_SENT'::character varying, 'AMENDMENT_CREATED'::character varying, 'AMENDMENT_APPLIED'::character varying, 'CLOSED'::character varying, 'REOPENED'::character varying, 'RECALCULATED'::character varying, 'AUTO_RENEWED'::character varying])::text[])))
);
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'deadline_events' AND column_name = 'id') THEN
        ALTER TABLE public.deadline_events ADD COLUMN id uuid;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'deadline_events' AND column_name = 'actor_id') THEN
        ALTER TABLE public.deadline_events ADD COLUMN actor_id uuid;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'deadline_events' AND column_name = 'occurred_at') THEN
        ALTER TABLE public.deadline_events ADD COLUMN occurred_at timestamp(6) without time zone;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'deadline_events' AND column_name = 'deadline_id') THEN
        ALTER TABLE public.deadline_events ADD COLUMN deadline_id uuid;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'deadline_events' AND column_name = 'detail') THEN
        ALTER TABLE public.deadline_events ADD COLUMN detail character varying(500);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'deadline_events' AND column_name = 'type') THEN
        ALTER TABLE public.deadline_events ADD COLUMN type character varying(30);
    END IF;
END $$;

CREATE TABLE IF NOT EXISTS public.deadline_reminder_log (
    deadline_id uuid NOT NULL,
    kind character varying(30) NOT NULL,
    sent_at timestamp(6) without time zone DEFAULT now() NOT NULL
);
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'deadline_reminder_log' AND column_name = 'deadline_id') THEN
        ALTER TABLE public.deadline_reminder_log ADD COLUMN deadline_id uuid;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'deadline_reminder_log' AND column_name = 'kind') THEN
        ALTER TABLE public.deadline_reminder_log ADD COLUMN kind character varying(30);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'deadline_reminder_log' AND column_name = 'sent_at') THEN
        ALTER TABLE public.deadline_reminder_log ADD COLUMN sent_at timestamp(6) without time zone DEFAULT now();
    END IF;
END $$;

CREATE TABLE IF NOT EXISTS public.deadlines (
    id uuid NOT NULL,
    contract_id uuid NOT NULL,
    owner_id uuid NOT NULL,
    title character varying(200) NOT NULL,
    type character varying(30) NOT NULL,
    source character varying(10) NOT NULL,
    due_date date NOT NULL,
    reminder_date date,
    status character varying(20) NOT NULL,
    completed_at timestamp(6) without time zone,
    completed_by uuid,
    completion_note character varying(500),
    assignee_id uuid,
    created_at timestamp(6) without time zone,
    modified_at timestamp(6) without time zone,
    outcome character varying(30),
    closed_by_letter_id uuid,
    CONSTRAINT ck_deadlines_reminder_before_due CHECK (((reminder_date IS NULL) OR (reminder_date <= due_date))),
    CONSTRAINT deadlines_source_check CHECK (((source)::text = ANY ((ARRAY['SYSTEM'::character varying, 'USER'::character varying])::text[]))),
    CONSTRAINT deadlines_status_check CHECK (((status)::text = ANY ((ARRAY['OPEN'::character varying, 'DONE'::character varying, 'DISMISSED'::character varying])::text[]))),
    CONSTRAINT deadlines_type_check CHECK (((type)::text = ANY ((ARRAY['EXPIRATION'::character varying, 'RENEWAL'::character varying, 'NOTICE_PERIOD'::character varying, 'CUSTOM'::character varying])::text[])))
);
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'deadlines' AND column_name = 'id') THEN
        ALTER TABLE public.deadlines ADD COLUMN id uuid;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'deadlines' AND column_name = 'contract_id') THEN
        ALTER TABLE public.deadlines ADD COLUMN contract_id uuid;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'deadlines' AND column_name = 'owner_id') THEN
        ALTER TABLE public.deadlines ADD COLUMN owner_id uuid;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'deadlines' AND column_name = 'title') THEN
        ALTER TABLE public.deadlines ADD COLUMN title character varying(200);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'deadlines' AND column_name = 'type') THEN
        ALTER TABLE public.deadlines ADD COLUMN type character varying(30);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'deadlines' AND column_name = 'source') THEN
        ALTER TABLE public.deadlines ADD COLUMN source character varying(10);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'deadlines' AND column_name = 'due_date') THEN
        ALTER TABLE public.deadlines ADD COLUMN due_date date;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'deadlines' AND column_name = 'reminder_date') THEN
        ALTER TABLE public.deadlines ADD COLUMN reminder_date date;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'deadlines' AND column_name = 'status') THEN
        ALTER TABLE public.deadlines ADD COLUMN status character varying(20);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'deadlines' AND column_name = 'completed_at') THEN
        ALTER TABLE public.deadlines ADD COLUMN completed_at timestamp(6) without time zone;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'deadlines' AND column_name = 'completed_by') THEN
        ALTER TABLE public.deadlines ADD COLUMN completed_by uuid;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'deadlines' AND column_name = 'completion_note') THEN
        ALTER TABLE public.deadlines ADD COLUMN completion_note character varying(500);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'deadlines' AND column_name = 'assignee_id') THEN
        ALTER TABLE public.deadlines ADD COLUMN assignee_id uuid;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'deadlines' AND column_name = 'created_at') THEN
        ALTER TABLE public.deadlines ADD COLUMN created_at timestamp(6) without time zone;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'deadlines' AND column_name = 'modified_at') THEN
        ALTER TABLE public.deadlines ADD COLUMN modified_at timestamp(6) without time zone;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'deadlines' AND column_name = 'outcome') THEN
        ALTER TABLE public.deadlines ADD COLUMN outcome character varying(30);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'deadlines' AND column_name = 'closed_by_letter_id') THEN
        ALTER TABLE public.deadlines ADD COLUMN closed_by_letter_id uuid;
    END IF;
END $$;

CREATE TABLE IF NOT EXISTS public.letters (
    id uuid NOT NULL,
    body jsonb,
    contract_id uuid NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    deadline_id uuid,
    end_date date,
    kind character varying(20) NOT NULL,
    letter_date date NOT NULL,
    modified_at timestamp(6) without time zone NOT NULL,
    notice_deadline date,
    owner_id uuid NOT NULL,
    plain_text text,
    sent_at date,
    sent_method character varying(30),
    signed_pdf_key character varying(255),
    status character varying(30) NOT NULL,
    title character varying(300) NOT NULL,
    CONSTRAINT letters_kind_check CHECK (((kind)::text = ANY ((ARRAY['NON_RENEWAL'::character varying, 'TERMINATION'::character varying])::text[]))),
    CONSTRAINT letters_sent_method_check CHECK (((sent_method)::text = ANY ((ARRAY['REGISTERED_LETTER'::character varying, 'REGISTERED_EMAIL'::character varying, 'EMAIL'::character varying, 'HAND_DELIVERED'::character varying])::text[]))),
    CONSTRAINT letters_status_check CHECK (((status)::text = ANY ((ARRAY['DRAFT'::character varying, 'AWAITING_SIGNATURE'::character varying, 'SIGNED'::character varying, 'SENT'::character varying])::text[])))
);
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'letters' AND column_name = 'id') THEN
        ALTER TABLE public.letters ADD COLUMN id uuid;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'letters' AND column_name = 'body') THEN
        ALTER TABLE public.letters ADD COLUMN body jsonb;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'letters' AND column_name = 'contract_id') THEN
        ALTER TABLE public.letters ADD COLUMN contract_id uuid;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'letters' AND column_name = 'created_at') THEN
        ALTER TABLE public.letters ADD COLUMN created_at timestamp(6) without time zone;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'letters' AND column_name = 'deadline_id') THEN
        ALTER TABLE public.letters ADD COLUMN deadline_id uuid;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'letters' AND column_name = 'end_date') THEN
        ALTER TABLE public.letters ADD COLUMN end_date date;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'letters' AND column_name = 'kind') THEN
        ALTER TABLE public.letters ADD COLUMN kind character varying(20);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'letters' AND column_name = 'letter_date') THEN
        ALTER TABLE public.letters ADD COLUMN letter_date date;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'letters' AND column_name = 'modified_at') THEN
        ALTER TABLE public.letters ADD COLUMN modified_at timestamp(6) without time zone;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'letters' AND column_name = 'notice_deadline') THEN
        ALTER TABLE public.letters ADD COLUMN notice_deadline date;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'letters' AND column_name = 'owner_id') THEN
        ALTER TABLE public.letters ADD COLUMN owner_id uuid;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'letters' AND column_name = 'plain_text') THEN
        ALTER TABLE public.letters ADD COLUMN plain_text text;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'letters' AND column_name = 'sent_at') THEN
        ALTER TABLE public.letters ADD COLUMN sent_at date;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'letters' AND column_name = 'sent_method') THEN
        ALTER TABLE public.letters ADD COLUMN sent_method character varying(30);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'letters' AND column_name = 'signed_pdf_key') THEN
        ALTER TABLE public.letters ADD COLUMN signed_pdf_key character varying(255);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'letters' AND column_name = 'status') THEN
        ALTER TABLE public.letters ADD COLUMN status character varying(30);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'letters' AND column_name = 'title') THEN
        ALTER TABLE public.letters ADD COLUMN title character varying(300);
    END IF;
END $$;

CREATE TABLE IF NOT EXISTS public.main_contact_companies (
    id_company uuid NOT NULL,
    created_at timestamp(6) without time zone,
    email character varying(255) NOT NULL,
    first_name character varying(255) NOT NULL,
    last_name character varying(255) NOT NULL,
    modified_at timestamp(6) without time zone,
    phone character varying(255)
);
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'main_contact_companies' AND column_name = 'id_company') THEN
        ALTER TABLE public.main_contact_companies ADD COLUMN id_company uuid;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'main_contact_companies' AND column_name = 'created_at') THEN
        ALTER TABLE public.main_contact_companies ADD COLUMN created_at timestamp(6) without time zone;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'main_contact_companies' AND column_name = 'email') THEN
        ALTER TABLE public.main_contact_companies ADD COLUMN email character varying(255);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'main_contact_companies' AND column_name = 'first_name') THEN
        ALTER TABLE public.main_contact_companies ADD COLUMN first_name character varying(255);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'main_contact_companies' AND column_name = 'last_name') THEN
        ALTER TABLE public.main_contact_companies ADD COLUMN last_name character varying(255);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'main_contact_companies' AND column_name = 'modified_at') THEN
        ALTER TABLE public.main_contact_companies ADD COLUMN modified_at timestamp(6) without time zone;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'main_contact_companies' AND column_name = 'phone') THEN
        ALTER TABLE public.main_contact_companies ADD COLUMN phone character varying(255);
    END IF;
END $$;

CREATE TABLE IF NOT EXISTS public.notifications (
    id uuid NOT NULL,
    user_id uuid NOT NULL,
    type character varying(30) NOT NULL,
    title character varying(200) NOT NULL,
    message character varying(1000) NOT NULL,
    contract_id uuid,
    deadline_id uuid,
    read_at timestamp(6) without time zone,
    created_at timestamp(6) without time zone NOT NULL
);
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'notifications' AND column_name = 'id') THEN
        ALTER TABLE public.notifications ADD COLUMN id uuid;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'notifications' AND column_name = 'user_id') THEN
        ALTER TABLE public.notifications ADD COLUMN user_id uuid;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'notifications' AND column_name = 'type') THEN
        ALTER TABLE public.notifications ADD COLUMN type character varying(30);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'notifications' AND column_name = 'title') THEN
        ALTER TABLE public.notifications ADD COLUMN title character varying(200);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'notifications' AND column_name = 'message') THEN
        ALTER TABLE public.notifications ADD COLUMN message character varying(1000);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'notifications' AND column_name = 'contract_id') THEN
        ALTER TABLE public.notifications ADD COLUMN contract_id uuid;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'notifications' AND column_name = 'deadline_id') THEN
        ALTER TABLE public.notifications ADD COLUMN deadline_id uuid;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'notifications' AND column_name = 'read_at') THEN
        ALTER TABLE public.notifications ADD COLUMN read_at timestamp(6) without time zone;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'notifications' AND column_name = 'created_at') THEN
        ALTER TABLE public.notifications ADD COLUMN created_at timestamp(6) without time zone;
    END IF;
END $$;

CREATE TABLE IF NOT EXISTS public.particular_stakeholders (
    id uuid NOT NULL,
    address character varying(255),
    created_at timestamp(6) without time zone,
    email character varying(255) NOT NULL,
    first_name character varying(255) NOT NULL,
    last_name character varying(255) NOT NULL,
    modified_at timestamp(6) without time zone,
    phone character varying(255),
    id_creator uuid NOT NULL
);
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'particular_stakeholders' AND column_name = 'id') THEN
        ALTER TABLE public.particular_stakeholders ADD COLUMN id uuid;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'particular_stakeholders' AND column_name = 'address') THEN
        ALTER TABLE public.particular_stakeholders ADD COLUMN address character varying(255);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'particular_stakeholders' AND column_name = 'created_at') THEN
        ALTER TABLE public.particular_stakeholders ADD COLUMN created_at timestamp(6) without time zone;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'particular_stakeholders' AND column_name = 'email') THEN
        ALTER TABLE public.particular_stakeholders ADD COLUMN email character varying(255);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'particular_stakeholders' AND column_name = 'first_name') THEN
        ALTER TABLE public.particular_stakeholders ADD COLUMN first_name character varying(255);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'particular_stakeholders' AND column_name = 'last_name') THEN
        ALTER TABLE public.particular_stakeholders ADD COLUMN last_name character varying(255);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'particular_stakeholders' AND column_name = 'modified_at') THEN
        ALTER TABLE public.particular_stakeholders ADD COLUMN modified_at timestamp(6) without time zone;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'particular_stakeholders' AND column_name = 'phone') THEN
        ALTER TABLE public.particular_stakeholders ADD COLUMN phone character varying(255);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'particular_stakeholders' AND column_name = 'id_creator') THEN
        ALTER TABLE public.particular_stakeholders ADD COLUMN id_creator uuid;
    END IF;
END $$;

CREATE TABLE IF NOT EXISTS public.password_reset_tokens (
    id uuid NOT NULL,
    expiry_date timestamp(6) without time zone NOT NULL,
    token character varying(255) NOT NULL,
    id_user uuid NOT NULL
);
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'password_reset_tokens' AND column_name = 'id') THEN
        ALTER TABLE public.password_reset_tokens ADD COLUMN id uuid;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'password_reset_tokens' AND column_name = 'expiry_date') THEN
        ALTER TABLE public.password_reset_tokens ADD COLUMN expiry_date timestamp(6) without time zone;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'password_reset_tokens' AND column_name = 'token') THEN
        ALTER TABLE public.password_reset_tokens ADD COLUMN token character varying(255);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'password_reset_tokens' AND column_name = 'id_user') THEN
        ALTER TABLE public.password_reset_tokens ADD COLUMN id_user uuid;
    END IF;
END $$;

CREATE TABLE IF NOT EXISTS public.pending_registrations (
    id uuid NOT NULL,
    attempts integer NOT NULL,
    created_at timestamp(6) without time zone,
    email character varying(255) NOT NULL,
    expires_at timestamp(6) without time zone NOT NULL,
    first_name character varying(255) NOT NULL,
    last_name character varying(255) NOT NULL,
    last_sent_at timestamp(6) without time zone NOT NULL,
    otp_hash character varying(255) NOT NULL,
    passwd_hash character varying(255) NOT NULL,
    terms_accepted_at timestamp(6) without time zone,
    terms_version character varying(30)
);
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'pending_registrations' AND column_name = 'id') THEN
        ALTER TABLE public.pending_registrations ADD COLUMN id uuid;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'pending_registrations' AND column_name = 'attempts') THEN
        ALTER TABLE public.pending_registrations ADD COLUMN attempts integer;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'pending_registrations' AND column_name = 'created_at') THEN
        ALTER TABLE public.pending_registrations ADD COLUMN created_at timestamp(6) without time zone;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'pending_registrations' AND column_name = 'email') THEN
        ALTER TABLE public.pending_registrations ADD COLUMN email character varying(255);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'pending_registrations' AND column_name = 'expires_at') THEN
        ALTER TABLE public.pending_registrations ADD COLUMN expires_at timestamp(6) without time zone;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'pending_registrations' AND column_name = 'first_name') THEN
        ALTER TABLE public.pending_registrations ADD COLUMN first_name character varying(255);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'pending_registrations' AND column_name = 'last_name') THEN
        ALTER TABLE public.pending_registrations ADD COLUMN last_name character varying(255);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'pending_registrations' AND column_name = 'last_sent_at') THEN
        ALTER TABLE public.pending_registrations ADD COLUMN last_sent_at timestamp(6) without time zone;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'pending_registrations' AND column_name = 'otp_hash') THEN
        ALTER TABLE public.pending_registrations ADD COLUMN otp_hash character varying(255);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'pending_registrations' AND column_name = 'passwd_hash') THEN
        ALTER TABLE public.pending_registrations ADD COLUMN passwd_hash character varying(255);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'pending_registrations' AND column_name = 'terms_accepted_at') THEN
        ALTER TABLE public.pending_registrations ADD COLUMN terms_accepted_at timestamp(6) without time zone;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'pending_registrations' AND column_name = 'terms_version') THEN
        ALTER TABLE public.pending_registrations ADD COLUMN terms_version character varying(30);
    END IF;
END $$;

CREATE TABLE IF NOT EXISTS public.privacy_audit_log (
    id uuid NOT NULL,
    action character varying(30) NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    user_ref uuid NOT NULL,
    CONSTRAINT privacy_audit_log_action_check CHECK (((action)::text = ANY ((ARRAY['TERMS_ACCEPTED'::character varying, 'DATA_EXPORTED'::character varying, 'PASSWORD_CHANGED'::character varying, 'PASSWORD_RESET'::character varying, 'ACCOUNT_DELETED'::character varying])::text[])))
);
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'privacy_audit_log' AND column_name = 'id') THEN
        ALTER TABLE public.privacy_audit_log ADD COLUMN id uuid;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'privacy_audit_log' AND column_name = 'action') THEN
        ALTER TABLE public.privacy_audit_log ADD COLUMN action character varying(30);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'privacy_audit_log' AND column_name = 'created_at') THEN
        ALTER TABLE public.privacy_audit_log ADD COLUMN created_at timestamp(6) without time zone;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'privacy_audit_log' AND column_name = 'user_ref') THEN
        ALTER TABLE public.privacy_audit_log ADD COLUMN user_ref uuid;
    END IF;
END $$;

CREATE TABLE IF NOT EXISTS public.shedlock (
    name character varying(64) NOT NULL,
    lock_until timestamp(3) without time zone NOT NULL,
    locked_at timestamp(3) without time zone NOT NULL,
    locked_by character varying(255) NOT NULL
);
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'shedlock' AND column_name = 'name') THEN
        ALTER TABLE public.shedlock ADD COLUMN name character varying(64);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'shedlock' AND column_name = 'lock_until') THEN
        ALTER TABLE public.shedlock ADD COLUMN lock_until timestamp(3) without time zone;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'shedlock' AND column_name = 'locked_at') THEN
        ALTER TABLE public.shedlock ADD COLUMN locked_at timestamp(3) without time zone;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'shedlock' AND column_name = 'locked_by') THEN
        ALTER TABLE public.shedlock ADD COLUMN locked_by character varying(255);
    END IF;
END $$;

CREATE TABLE IF NOT EXISTS public.signature_requests (
    id uuid NOT NULL,
    audit_log_key character varying(255),
    completed_at timestamp(6) without time zone,
    created_at timestamp(6) without time zone,
    decline_reason character varying(1000),
    document_hash character varying(255),
    expires_at timestamp(6) without time zone,
    external_id character varying(255) NOT NULL,
    id_amendment uuid,
    id_contract uuid NOT NULL,
    id_letter uuid,
    signed_document_hash character varying(255),
    signed_document_key character varying(255),
    signers jsonb NOT NULL,
    status character varying(255) NOT NULL,
    version integer NOT NULL,
    CONSTRAINT signature_requests_status_check CHECK (((status)::text = ANY ((ARRAY['PENDING'::character varying, 'COMPLETED'::character varying, 'DECLINED'::character varying, 'EXPIRED'::character varying, 'CANCELED'::character varying])::text[])))
);
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'signature_requests' AND column_name = 'id') THEN
        ALTER TABLE public.signature_requests ADD COLUMN id uuid;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'signature_requests' AND column_name = 'audit_log_key') THEN
        ALTER TABLE public.signature_requests ADD COLUMN audit_log_key character varying(255);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'signature_requests' AND column_name = 'completed_at') THEN
        ALTER TABLE public.signature_requests ADD COLUMN completed_at timestamp(6) without time zone;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'signature_requests' AND column_name = 'created_at') THEN
        ALTER TABLE public.signature_requests ADD COLUMN created_at timestamp(6) without time zone;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'signature_requests' AND column_name = 'decline_reason') THEN
        ALTER TABLE public.signature_requests ADD COLUMN decline_reason character varying(1000);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'signature_requests' AND column_name = 'document_hash') THEN
        ALTER TABLE public.signature_requests ADD COLUMN document_hash character varying(255);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'signature_requests' AND column_name = 'expires_at') THEN
        ALTER TABLE public.signature_requests ADD COLUMN expires_at timestamp(6) without time zone;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'signature_requests' AND column_name = 'external_id') THEN
        ALTER TABLE public.signature_requests ADD COLUMN external_id character varying(255);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'signature_requests' AND column_name = 'id_amendment') THEN
        ALTER TABLE public.signature_requests ADD COLUMN id_amendment uuid;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'signature_requests' AND column_name = 'id_contract') THEN
        ALTER TABLE public.signature_requests ADD COLUMN id_contract uuid;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'signature_requests' AND column_name = 'id_letter') THEN
        ALTER TABLE public.signature_requests ADD COLUMN id_letter uuid;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'signature_requests' AND column_name = 'signed_document_hash') THEN
        ALTER TABLE public.signature_requests ADD COLUMN signed_document_hash character varying(255);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'signature_requests' AND column_name = 'signed_document_key') THEN
        ALTER TABLE public.signature_requests ADD COLUMN signed_document_key character varying(255);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'signature_requests' AND column_name = 'signers') THEN
        ALTER TABLE public.signature_requests ADD COLUMN signers jsonb;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'signature_requests' AND column_name = 'status') THEN
        ALTER TABLE public.signature_requests ADD COLUMN status character varying(255);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'signature_requests' AND column_name = 'version') THEN
        ALTER TABLE public.signature_requests ADD COLUMN version integer;
    END IF;
END $$;

CREATE TABLE IF NOT EXISTS public.support_messages (
    id uuid NOT NULL,
    category character varying(20) NOT NULL,
    created_at timestamp(6) without time zone NOT NULL,
    email_attempts integer NOT NULL,
    emailed_at timestamp(6) without time zone,
    message character varying(2000) NOT NULL,
    next_attempt_at timestamp(6) without time zone,
    page_path character varying(200),
    status character varying(20) NOT NULL,
    user_id uuid NOT NULL,
    CONSTRAINT support_messages_category_check CHECK (((category)::text = ANY ((ARRAY['QUESTION'::character varying, 'BUG'::character varying, 'BILLING'::character varying, 'FEATURE'::character varying])::text[]))),
    CONSTRAINT support_messages_status_check CHECK (((status)::text = ANY ((ARRAY['RECEIVED'::character varying, 'EMAILED'::character varying, 'EMAIL_FAILED'::character varying])::text[])))
);
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'support_messages' AND column_name = 'id') THEN
        ALTER TABLE public.support_messages ADD COLUMN id uuid;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'support_messages' AND column_name = 'category') THEN
        ALTER TABLE public.support_messages ADD COLUMN category character varying(20);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'support_messages' AND column_name = 'created_at') THEN
        ALTER TABLE public.support_messages ADD COLUMN created_at timestamp(6) without time zone;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'support_messages' AND column_name = 'email_attempts') THEN
        ALTER TABLE public.support_messages ADD COLUMN email_attempts integer;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'support_messages' AND column_name = 'emailed_at') THEN
        ALTER TABLE public.support_messages ADD COLUMN emailed_at timestamp(6) without time zone;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'support_messages' AND column_name = 'message') THEN
        ALTER TABLE public.support_messages ADD COLUMN message character varying(2000);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'support_messages' AND column_name = 'next_attempt_at') THEN
        ALTER TABLE public.support_messages ADD COLUMN next_attempt_at timestamp(6) without time zone;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'support_messages' AND column_name = 'page_path') THEN
        ALTER TABLE public.support_messages ADD COLUMN page_path character varying(200);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'support_messages' AND column_name = 'status') THEN
        ALTER TABLE public.support_messages ADD COLUMN status character varying(20);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'support_messages' AND column_name = 'user_id') THEN
        ALTER TABLE public.support_messages ADD COLUMN user_id uuid;
    END IF;
END $$;

CREATE TABLE IF NOT EXISTS public.templates (
    id uuid NOT NULL,
    body jsonb NOT NULL,
    contract_type character varying(40),
    created_at timestamp(6) without time zone,
    modified_at timestamp(6) without time zone,
    name character varying(255),
    shared boolean,
    template_status character varying(255) NOT NULL,
    variables jsonb,
    variables_definition jsonb,
    id_author uuid,
    CONSTRAINT templates_template_status_check CHECK (((template_status)::text = ANY ((ARRAY['ACTIVE'::character varying, 'DRAFT'::character varying, 'ARCHIVED'::character varying])::text[])))
);
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'templates' AND column_name = 'id') THEN
        ALTER TABLE public.templates ADD COLUMN id uuid;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'templates' AND column_name = 'body') THEN
        ALTER TABLE public.templates ADD COLUMN body jsonb;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'templates' AND column_name = 'contract_type') THEN
        ALTER TABLE public.templates ADD COLUMN contract_type character varying(40);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'templates' AND column_name = 'created_at') THEN
        ALTER TABLE public.templates ADD COLUMN created_at timestamp(6) without time zone;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'templates' AND column_name = 'modified_at') THEN
        ALTER TABLE public.templates ADD COLUMN modified_at timestamp(6) without time zone;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'templates' AND column_name = 'name') THEN
        ALTER TABLE public.templates ADD COLUMN name character varying(255);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'templates' AND column_name = 'shared') THEN
        ALTER TABLE public.templates ADD COLUMN shared boolean;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'templates' AND column_name = 'template_status') THEN
        ALTER TABLE public.templates ADD COLUMN template_status character varying(255);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'templates' AND column_name = 'variables') THEN
        ALTER TABLE public.templates ADD COLUMN variables jsonb;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'templates' AND column_name = 'variables_definition') THEN
        ALTER TABLE public.templates ADD COLUMN variables_definition jsonb;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'templates' AND column_name = 'id_author') THEN
        ALTER TABLE public.templates ADD COLUMN id_author uuid;
    END IF;
END $$;

CREATE TABLE IF NOT EXISTS public.users (
    id uuid NOT NULL,
    calendar_token_hash character varying(64),
    card_brand character varying(255),
    card_last_4 character varying(255),
    created_at timestamp(6) without time zone,
    current_period_end bigint,
    email character varying(255) NOT NULL,
    email_notifications boolean,
    first_name character varying(255) NOT NULL,
    last_name character varying(255) NOT NULL,
    modified_at timestamp(6) without time zone,
    passwd character varying(255) NOT NULL,
    plan_name character varying(255),
    plan_price double precision,
    reminder_offsets character varying(60),
    stripe_id_customer character varying(255),
    stripe_id_subscription character varying(255),
    stripe_subscription_status character varying(255),
    terms_accepted_at timestamp(6) without time zone,
    terms_version character varying(30),
    trial_end_date timestamp(6) without time zone,
    role character varying(255) NOT NULL,
    weekly_digest boolean,
    CONSTRAINT users_role_check CHECK (((role)::text = ANY ((ARRAY['USER'::character varying, 'ADMIN'::character varying, 'SUPER_ADMIN'::character varying])::text[])))
);
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'users' AND column_name = 'id') THEN
        ALTER TABLE public.users ADD COLUMN id uuid;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'users' AND column_name = 'calendar_token_hash') THEN
        ALTER TABLE public.users ADD COLUMN calendar_token_hash character varying(64);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'users' AND column_name = 'card_brand') THEN
        ALTER TABLE public.users ADD COLUMN card_brand character varying(255);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'users' AND column_name = 'card_last_4') THEN
        ALTER TABLE public.users ADD COLUMN card_last_4 character varying(255);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'users' AND column_name = 'created_at') THEN
        ALTER TABLE public.users ADD COLUMN created_at timestamp(6) without time zone;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'users' AND column_name = 'current_period_end') THEN
        ALTER TABLE public.users ADD COLUMN current_period_end bigint;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'users' AND column_name = 'email') THEN
        ALTER TABLE public.users ADD COLUMN email character varying(255);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'users' AND column_name = 'email_notifications') THEN
        ALTER TABLE public.users ADD COLUMN email_notifications boolean;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'users' AND column_name = 'first_name') THEN
        ALTER TABLE public.users ADD COLUMN first_name character varying(255);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'users' AND column_name = 'last_name') THEN
        ALTER TABLE public.users ADD COLUMN last_name character varying(255);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'users' AND column_name = 'modified_at') THEN
        ALTER TABLE public.users ADD COLUMN modified_at timestamp(6) without time zone;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'users' AND column_name = 'passwd') THEN
        ALTER TABLE public.users ADD COLUMN passwd character varying(255);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'users' AND column_name = 'plan_name') THEN
        ALTER TABLE public.users ADD COLUMN plan_name character varying(255);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'users' AND column_name = 'plan_price') THEN
        ALTER TABLE public.users ADD COLUMN plan_price double precision;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'users' AND column_name = 'reminder_offsets') THEN
        ALTER TABLE public.users ADD COLUMN reminder_offsets character varying(60);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'users' AND column_name = 'stripe_id_customer') THEN
        ALTER TABLE public.users ADD COLUMN stripe_id_customer character varying(255);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'users' AND column_name = 'stripe_id_subscription') THEN
        ALTER TABLE public.users ADD COLUMN stripe_id_subscription character varying(255);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'users' AND column_name = 'stripe_subscription_status') THEN
        ALTER TABLE public.users ADD COLUMN stripe_subscription_status character varying(255);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'users' AND column_name = 'terms_accepted_at') THEN
        ALTER TABLE public.users ADD COLUMN terms_accepted_at timestamp(6) without time zone;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'users' AND column_name = 'terms_version') THEN
        ALTER TABLE public.users ADD COLUMN terms_version character varying(30);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'users' AND column_name = 'trial_end_date') THEN
        ALTER TABLE public.users ADD COLUMN trial_end_date timestamp(6) without time zone;
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'users' AND column_name = 'role') THEN
        ALTER TABLE public.users ADD COLUMN role character varying(255);
    END IF;
    IF NOT EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = 'users' AND column_name = 'weekly_digest') THEN
        ALTER TABLE public.users ADD COLUMN weekly_digest boolean;
    END IF;
END $$;

-- Clés primaires et contraintes d'unicité
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE contype = 'p' AND conrelid = 'public.amendments'::regclass) THEN
        ALTER TABLE ONLY public.amendments ADD CONSTRAINT amendments_pkey PRIMARY KEY (id);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE contype = 'p' AND conrelid = 'public.companies'::regclass) THEN
        ALTER TABLE ONLY public.companies ADD CONSTRAINT companies_pkey PRIMARY KEY (id);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE contype = 'p' AND conrelid = 'public.contract_contents'::regclass) THEN
        ALTER TABLE ONLY public.contract_contents ADD CONSTRAINT contract_contents_pkey PRIMARY KEY (id_contract);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE contype = 'p' AND conrelid = 'public.contracts'::regclass) THEN
        ALTER TABLE ONLY public.contracts ADD CONSTRAINT contracts_pkey PRIMARY KEY (id);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE contype = 'p' AND conrelid = 'public.deadline_events'::regclass) THEN
        ALTER TABLE ONLY public.deadline_events ADD CONSTRAINT deadline_events_pkey PRIMARY KEY (id);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE contype = 'p' AND conrelid = 'public.deadline_reminder_log'::regclass) THEN
        ALTER TABLE ONLY public.deadline_reminder_log ADD CONSTRAINT deadline_reminder_log_pkey PRIMARY KEY (deadline_id, kind);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE contype = 'p' AND conrelid = 'public.deadlines'::regclass) THEN
        ALTER TABLE ONLY public.deadlines ADD CONSTRAINT deadlines_pkey PRIMARY KEY (id);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'idx_signature_requests_external' AND conrelid = 'public.signature_requests'::regclass) THEN
        ALTER TABLE ONLY public.signature_requests ADD CONSTRAINT idx_signature_requests_external UNIQUE (external_id);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE contype = 'p' AND conrelid = 'public.letters'::regclass) THEN
        ALTER TABLE ONLY public.letters ADD CONSTRAINT letters_pkey PRIMARY KEY (id);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE contype = 'p' AND conrelid = 'public.main_contact_companies'::regclass) THEN
        ALTER TABLE ONLY public.main_contact_companies ADD CONSTRAINT main_contact_companies_pkey PRIMARY KEY (id_company);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE contype = 'p' AND conrelid = 'public.notifications'::regclass) THEN
        ALTER TABLE ONLY public.notifications ADD CONSTRAINT notifications_pkey PRIMARY KEY (id);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE contype = 'p' AND conrelid = 'public.particular_stakeholders'::regclass) THEN
        ALTER TABLE ONLY public.particular_stakeholders ADD CONSTRAINT particular_stakeholders_pkey PRIMARY KEY (id);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE contype = 'p' AND conrelid = 'public.password_reset_tokens'::regclass) THEN
        ALTER TABLE ONLY public.password_reset_tokens ADD CONSTRAINT password_reset_tokens_pkey PRIMARY KEY (id);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE contype = 'p' AND conrelid = 'public.pending_registrations'::regclass) THEN
        ALTER TABLE ONLY public.pending_registrations ADD CONSTRAINT pending_registrations_pkey PRIMARY KEY (id);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE contype = 'p' AND conrelid = 'public.privacy_audit_log'::regclass) THEN
        ALTER TABLE ONLY public.privacy_audit_log ADD CONSTRAINT privacy_audit_log_pkey PRIMARY KEY (id);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE contype = 'p' AND conrelid = 'public.shedlock'::regclass) THEN
        ALTER TABLE ONLY public.shedlock ADD CONSTRAINT shedlock_pkey PRIMARY KEY (name);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE contype = 'p' AND conrelid = 'public.signature_requests'::regclass) THEN
        ALTER TABLE ONLY public.signature_requests ADD CONSTRAINT signature_requests_pkey PRIMARY KEY (id);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE contype = 'p' AND conrelid = 'public.support_messages'::regclass) THEN
        ALTER TABLE ONLY public.support_messages ADD CONSTRAINT support_messages_pkey PRIMARY KEY (id);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE contype = 'p' AND conrelid = 'public.templates'::regclass) THEN
        ALTER TABLE ONLY public.templates ADD CONSTRAINT templates_pkey PRIMARY KEY (id);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'uk6dotkott2kjsp8vw4d0m25fb7' AND conrelid = 'public.users'::regclass) THEN
        ALTER TABLE ONLY public.users ADD CONSTRAINT uk6dotkott2kjsp8vw4d0m25fb7 UNIQUE (email);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'uk71lqwbwtklmljk3qlsugr1mig' AND conrelid = 'public.password_reset_tokens'::regclass) THEN
        ALTER TABLE ONLY public.password_reset_tokens ADD CONSTRAINT uk71lqwbwtklmljk3qlsugr1mig UNIQUE (token);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'uk7ff8wqb85sc2cy9rkxmebhrfv' AND conrelid = 'public.pending_registrations'::regclass) THEN
        ALTER TABLE ONLY public.pending_registrations ADD CONSTRAINT uk7ff8wqb85sc2cy9rkxmebhrfv UNIQUE (email);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ukb67q3255ftuc8qgxrrl3ktk08' AND conrelid = 'public.users'::regclass) THEN
        ALTER TABLE ONLY public.users ADD CONSTRAINT ukb67q3255ftuc8qgxrrl3ktk08 UNIQUE (calendar_token_hash);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ukc3p75wuneb8a0yy8utmqm4thf' AND conrelid = 'public.users'::regclass) THEN
        ALTER TABLE ONLY public.users ADD CONSTRAINT ukc3p75wuneb8a0yy8utmqm4thf UNIQUE (stripe_id_subscription);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ukhfg37wjs1d7tmlves0uplkoji' AND conrelid = 'public.users'::regclass) THEN
        ALTER TABLE ONLY public.users ADD CONSTRAINT ukhfg37wjs1d7tmlves0uplkoji UNIQUE (stripe_id_customer);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'ukm3dsprs8nha01irdp65igk65j' AND conrelid = 'public.password_reset_tokens'::regclass) THEN
        ALTER TABLE ONLY public.password_reset_tokens ADD CONSTRAINT ukm3dsprs8nha01irdp65igk65j UNIQUE (id_user);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'uq_amendments_contract_number' AND conrelid = 'public.amendments'::regclass) THEN
        ALTER TABLE ONLY public.amendments ADD CONSTRAINT uq_amendments_contract_number UNIQUE (contract_id, number);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE contype = 'p' AND conrelid = 'public.users'::regclass) THEN
        ALTER TABLE ONLY public.users ADD CONSTRAINT users_pkey PRIMARY KEY (id);
    END IF;
END $$;

-- Index
CREATE INDEX IF NOT EXISTS idx_amendments_contract ON public.amendments USING btree (contract_id);
CREATE INDEX IF NOT EXISTS idx_amendments_deadline ON public.amendments USING btree (deadline_id);
CREATE INDEX IF NOT EXISTS idx_amendments_owner ON public.amendments USING btree (owner_id);
CREATE INDEX IF NOT EXISTS idx_deadline_events_deadline ON public.deadline_events USING btree (deadline_id, occurred_at);
CREATE INDEX IF NOT EXISTS idx_deadlines_contract ON public.deadlines USING btree (contract_id);
CREATE INDEX IF NOT EXISTS idx_deadlines_owner_status_due ON public.deadlines USING btree (owner_id, status, due_date);
CREATE INDEX IF NOT EXISTS idx_letters_contract ON public.letters USING btree (contract_id);
CREATE INDEX IF NOT EXISTS idx_letters_deadline ON public.letters USING btree (deadline_id);
CREATE INDEX IF NOT EXISTS idx_letters_owner ON public.letters USING btree (owner_id);
CREATE INDEX IF NOT EXISTS idx_notifications_user_created ON public.notifications USING btree (user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_notifications_user_unread ON public.notifications USING btree (user_id) WHERE (read_at IS NULL);
CREATE INDEX IF NOT EXISTS idx_privacy_audit_created ON public.privacy_audit_log USING btree (created_at);
CREATE INDEX IF NOT EXISTS idx_privacy_audit_user ON public.privacy_audit_log USING btree (user_ref);
CREATE INDEX IF NOT EXISTS idx_signature_requests_amendment ON public.signature_requests USING btree (id_amendment);
CREATE INDEX IF NOT EXISTS idx_signature_requests_contract ON public.signature_requests USING btree (id_contract);
CREATE INDEX IF NOT EXISTS idx_signature_requests_letter ON public.signature_requests USING btree (id_letter);
CREATE INDEX IF NOT EXISTS idx_support_messages_next_attempt ON public.support_messages USING btree (status, next_attempt_at);
CREATE INDEX IF NOT EXISTS idx_support_messages_user_created ON public.support_messages USING btree (user_id, created_at);
CREATE UNIQUE INDEX IF NOT EXISTS uq_deadlines_open_system ON public.deadlines USING btree (contract_id, type) WHERE (((status)::text = 'OPEN'::text) AND ((source)::text = 'SYSTEM'::text));

-- Clés étrangères
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk1g0kq6h4nd505itw7natv34ai' AND conrelid = 'public.contracts'::regclass) THEN
        ALTER TABLE ONLY public.contracts ADD CONSTRAINT fk1g0kq6h4nd505itw7natv34ai FOREIGN KEY (id_company) REFERENCES public.companies(id);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk259qwskusoshvhfmbs56f54ah' AND conrelid = 'public.main_contact_companies'::regclass) THEN
        ALTER TABLE ONLY public.main_contact_companies ADD CONSTRAINT fk259qwskusoshvhfmbs56f54ah FOREIGN KEY (id_company) REFERENCES public.companies(id);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk4mdaijfk8rl7ghis99526ovfv' AND conrelid = 'public.contracts'::regclass) THEN
        ALTER TABLE ONLY public.contracts ADD CONSTRAINT fk4mdaijfk8rl7ghis99526ovfv FOREIGN KEY (id_author) REFERENCES public.users(id);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk5wqsag8st99lmj358ohyhar52' AND conrelid = 'public.companies'::regclass) THEN
        ALTER TABLE ONLY public.companies ADD CONSTRAINT fk5wqsag8st99lmj358ohyhar52 FOREIGN KEY (id_creator) REFERENCES public.users(id);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk8jr7g03f7kc1lvqfjvr46axvc' AND conrelid = 'public.particular_stakeholders'::regclass) THEN
        ALTER TABLE ONLY public.particular_stakeholders ADD CONSTRAINT fk8jr7g03f7kc1lvqfjvr46axvc FOREIGN KEY (id_creator) REFERENCES public.users(id);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk8nlopvmkfobwq9vie4cj32fp1' AND conrelid = 'public.contract_contents'::regclass) THEN
        ALTER TABLE ONLY public.contract_contents ADD CONSTRAINT fk8nlopvmkfobwq9vie4cj32fp1 FOREIGN KEY (id_contract) REFERENCES public.contracts(id);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_reminder_log_deadline' AND conrelid = 'public.deadline_reminder_log'::regclass) THEN
        ALTER TABLE ONLY public.deadline_reminder_log ADD CONSTRAINT fk_reminder_log_deadline FOREIGN KEY (deadline_id) REFERENCES public.deadlines(id) ON DELETE CASCADE;
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fkdnfitgbvx46r0naiyd1dp8pug' AND conrelid = 'public.templates'::regclass) THEN
        ALTER TABLE ONLY public.templates ADD CONSTRAINT fkdnfitgbvx46r0naiyd1dp8pug FOREIGN KEY (id_author) REFERENCES public.users(id);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fkoh7q878fleue8d61hhsa5itwv' AND conrelid = 'public.contracts'::regclass) THEN
        ALTER TABLE ONLY public.contracts ADD CONSTRAINT fkoh7q878fleue8d61hhsa5itwv FOREIGN KEY (id_template) REFERENCES public.templates(id);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fkohetl22t9fu60fnyou6iwnee8' AND conrelid = 'public.password_reset_tokens'::regclass) THEN
        ALTER TABLE ONLY public.password_reset_tokens ADD CONSTRAINT fkohetl22t9fu60fnyou6iwnee8 FOREIGN KEY (id_user) REFERENCES public.users(id);
    END IF;
END $$;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fksjyn2674byywbc5avfkbbx2dc' AND conrelid = 'public.contracts'::regclass) THEN
        ALTER TABLE ONLY public.contracts ADD CONSTRAINT fksjyn2674byywbc5avfkbbx2dc FOREIGN KEY (id_particular_stakeholder) REFERENCES public.particular_stakeholders(id);
    END IF;
END $$;
