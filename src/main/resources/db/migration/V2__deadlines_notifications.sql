-- Échéances, notifications, journal des rappels, verrou des tâches planifiées + durée de reconduction.
-- Idempotent. Sur une base vide, les clés étrangères vers contracts/users sont ajoutées seulement si ces tables existent déjà
-- (Hibernate les crée après Flyway) ; la suppression en cascade est de toute façon aussi assurée par le code.

DO $$
BEGIN
    IF to_regclass('public.contracts') IS NOT NULL THEN
        ALTER TABLE public.contracts ADD COLUMN IF NOT EXISTS renewal_period_months integer;
        ALTER TABLE public.contracts ADD COLUMN IF NOT EXISTS signed_at date;
    END IF;
END $$;

CREATE TABLE IF NOT EXISTS public.deadlines (
    id               uuid PRIMARY KEY,
    contract_id      uuid         NOT NULL,
    owner_id         uuid         NOT NULL,
    title            varchar(200) NOT NULL,
    type             varchar(30)  NOT NULL CHECK (type IN ('EXPIRATION', 'RENEWAL', 'NOTICE_PERIOD', 'CUSTOM')),
    source           varchar(10)  NOT NULL CHECK (source IN ('SYSTEM', 'USER')),
    due_date         date         NOT NULL,
    reminder_date    date,
    status           varchar(20)  NOT NULL CHECK (status IN ('OPEN', 'DONE', 'DISMISSED')),
    completed_at     timestamp(6),
    completed_by     uuid,
    completion_note  varchar(500),
    assignee_id      uuid,
    created_at       timestamp(6),
    modified_at      timestamp(6),
    CONSTRAINT ck_deadlines_reminder_before_due CHECK (reminder_date IS NULL OR reminder_date <= due_date)
);

CREATE INDEX IF NOT EXISTS idx_deadlines_contract ON public.deadlines (contract_id);
CREATE INDEX IF NOT EXISTS idx_deadlines_owner_status_due ON public.deadlines (owner_id, status, due_date);
-- Au plus une échéance système ouverte par contrat et par type
CREATE UNIQUE INDEX IF NOT EXISTS uq_deadlines_open_system ON public.deadlines (contract_id, type)
    WHERE status = 'OPEN' AND source = 'SYSTEM';

CREATE TABLE IF NOT EXISTS public.notifications (
    id           uuid PRIMARY KEY,
    user_id      uuid          NOT NULL,
    type         varchar(30)   NOT NULL,
    title        varchar(200)  NOT NULL,
    message      varchar(1000) NOT NULL,
    contract_id  uuid,
    deadline_id  uuid,
    read_at      timestamp(6),
    created_at   timestamp(6)  NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_notifications_user_created ON public.notifications (user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_notifications_user_unread ON public.notifications (user_id) WHERE read_at IS NULL;

-- Un rappel de chaque sorte au plus par échéance
CREATE TABLE IF NOT EXISTS public.deadline_reminder_log (
    deadline_id  uuid        NOT NULL,
    kind         varchar(30) NOT NULL,
    sent_at      timestamp(6) NOT NULL DEFAULT now(),
    PRIMARY KEY (deadline_id, kind)
);

CREATE TABLE IF NOT EXISTS public.shedlock (
    name        varchar(64)  NOT NULL PRIMARY KEY,
    lock_until  timestamp(3) NOT NULL,
    locked_at   timestamp(3) NOT NULL,
    locked_by   varchar(255) NOT NULL
);

DO $$
BEGIN
    IF to_regclass('public.contracts') IS NOT NULL AND NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_deadlines_contract') THEN
        ALTER TABLE public.deadlines ADD CONSTRAINT fk_deadlines_contract
            FOREIGN KEY (contract_id) REFERENCES public.contracts (id) ON DELETE CASCADE;
    END IF;

    IF to_regclass('public.users') IS NOT NULL THEN
        IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_deadlines_owner') THEN
            ALTER TABLE public.deadlines ADD CONSTRAINT fk_deadlines_owner
                FOREIGN KEY (owner_id) REFERENCES public.users (id) ON DELETE CASCADE;
        END IF;
        IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_notifications_user') THEN
            ALTER TABLE public.notifications ADD CONSTRAINT fk_notifications_user
                FOREIGN KEY (user_id) REFERENCES public.users (id) ON DELETE CASCADE;
        END IF;
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_reminder_log_deadline') THEN
        ALTER TABLE public.deadline_reminder_log ADD CONSTRAINT fk_reminder_log_deadline
            FOREIGN KEY (deadline_id) REFERENCES public.deadlines (id) ON DELETE CASCADE;
    END IF;
END $$;
