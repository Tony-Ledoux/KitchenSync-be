-- KitchenSync shopping-list-service: initieel schema (spec §3.6, Shopping List-context).
-- PostgreSQL 18: UUID = uuid, date = date, timestamps = timestamptz.
--
-- shopping_lists: één lijst per huishouden per week-start (uniek). De
-- generated_from_menu_id verwijst naar de menu-context (UBB: lijst "kent" menu's niet
-- zelf; de bron is een loss reference voor audit — cross-service, geen echte FK).
--
-- list_items: source MENU|RECIPE|MANUAL; checked_off/checked_by/checked_at = afvink-state
-- (SSE-broadcast bij mutatie, spec §4.6). product_ean13 nullable (handmatige items
-- hebben geen productreferentie).

CREATE TABLE shopping_lists (
    id                     UUID PRIMARY KEY,
    household_id           UUID        NOT NULL,
    week_start             DATE        NOT NULL,
    status                 VARCHAR(16) NOT NULL,
    generated_from_menu_id UUID        NULL,
    created_at             TIMESTAMPTZ NOT NULL
);

CREATE UNIQUE INDEX idx_shopping_lists_household_week
    ON shopping_lists (household_id, week_start);

CREATE TABLE list_items (
    id            UUID PRIMARY KEY,
    list_id       UUID        NOT NULL,
    name          VARCHAR(255) NOT NULL,
    quantity      NUMERIC(10,3) NOT NULL,
    unit          VARCHAR(32)  NULL,
    source        VARCHAR(16)  NOT NULL,
    product_ean13 VARCHAR(13)  NULL,
    checked_off   BOOLEAN      NOT NULL DEFAULT FALSE,
    checked_by    UUID         NULL,
    checked_at    TIMESTAMPTZ  NULL,
    CONSTRAINT fk_list_items_list FOREIGN KEY (list_id) REFERENCES shopping_lists (id) ON DELETE CASCADE
);

CREATE INDEX idx_list_items_list ON list_items (list_id);
