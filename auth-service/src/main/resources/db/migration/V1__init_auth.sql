-- KitchenSync auth-service: initieel schema (spec §3.2, Identity & Household).
-- Bevat alle tabellen van de context, ook de latere fase-2-entiteiten (invites,
-- dependents, member_preferences) — het schema van een bounded context hoort
-- op één plek beschreven te zijn.
--
-- JSON-arrays (allergens/preferences/dislikes) worden als TEXT-opgeslagen
-- (JSON-string); de mapping naar List<String> gebeurt in adapter.out.

CREATE TABLE users (
    id            UUID PRIMARY KEY,
    email         VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    display_name  VARCHAR(255) NOT NULL,
    global_role   VARCHAR(16)  NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL
);

CREATE TABLE households (
    id                 UUID PRIMARY KEY,
    name               VARCHAR(255) NOT NULL,
    created_by_user_id UUID         NOT NULL REFERENCES users (id),
    created_at         TIMESTAMPTZ  NOT NULL
);

-- Lidmaatschap: een user kan in meerdere households (spec §3.2).
CREATE TABLE user_households (
    id           UUID PRIMARY KEY,
    user_id      UUID        NOT NULL REFERENCES users (id),
    household_id UUID        NOT NULL REFERENCES households (id),
    role         VARCHAR(16) NOT NULL,
    joined_at    TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_user_household UNIQUE (user_id, household_id)
);

-- Uitnodigingen: token = UUID-string, single-use, TTL 7d (PENDING|ACCEPTED|REVOKED).
CREATE TABLE invites (
    token        VARCHAR(64)  PRIMARY KEY,
    household_id UUID         NOT NULL REFERENCES households (id),
    email        VARCHAR(255) NOT NULL,
    role         VARCHAR(16)  NOT NULL,
    created_by   UUID         NOT NULL REFERENCES users (id),
    status       VARCHAR(16)  NOT NULL,
    expires_at   TIMESTAMPTZ  NOT NULL
);

CREATE INDEX idx_invites_household ON invites (household_id);

-- Dependent: kind zonder account, beheerd door leden (spec §3.1).
CREATE TABLE dependents (
    id                 UUID PRIMARY KEY,
    household_id       UUID         NOT NULL REFERENCES households (id),
    name               VARCHAR(255) NOT NULL,
    birth_year         INTEGER,
    allergens          TEXT         NOT NULL DEFAULT '[]',
    preferences        TEXT         NOT NULL DEFAULT '[]',
    notes              TEXT,
    managed_by_user_id UUID         NOT NULL REFERENCES users (id)
);

CREATE INDEX idx_dependents_household ON dependents (household_id);

-- Eigen dieet-profiel van een lid binnen een huishouden (spec §3.2).
CREATE TABLE member_preferences (
    user_id      UUID NOT NULL REFERENCES users (id),
    household_id UUID NOT NULL REFERENCES households (id),
    allergens    TEXT NOT NULL DEFAULT '[]',
    preferences  TEXT NOT NULL DEFAULT '[]',
    dislikes     TEXT NOT NULL DEFAULT '[]',
    PRIMARY KEY (user_id, household_id)
);