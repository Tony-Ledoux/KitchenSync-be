-- KitchenSync recipe-service: initieel schema (spec §3.4, Recipe-context).
-- MySQL 8.4: UUID = BINARY(16) (Hibernate-mapping), Instant = DATETIME(6).
--
-- recipe_ingredients verwijst per rij naar één product uit de (effectieve)
-- productcatalogus van inventory-service via product_ean13; de PK (recipe_id,
-- product_ean13) dwingt af dat een recept elk product maximaal één keer gebruikt
-- (domein-invariant, ook gevalideerd in Recipe zelf).
--
-- recipe_tags: genormaliseerde uppercase strings (domein-normalisatie, slice 4a);
-- filters/scoring vergelijken genormaliseerde waarden.

CREATE TABLE recipes (
    id                    BINARY(16)   PRIMARY KEY,
    name                  VARCHAR(255) NOT NULL,
    description           VARCHAR(1000),
    servings              INTEGER      NOT NULL,
    is_ai_generated       BOOLEAN      NOT NULL,
    scope                 VARCHAR(16)  NOT NULL,
    owner_household_id    BINARY(16)   NULL,
    submitted_by_user_id  BINARY(16)   NULL,
    submitted_at          DATETIME(6)  NULL,
    rejection_reason      VARCHAR(500) NULL,
    forked_from_recipe_id BINARY(16)   NULL
);

CREATE INDEX idx_recipes_owner ON recipes (owner_household_id);
CREATE INDEX idx_recipes_scope ON recipes (scope);

CREATE TABLE recipe_ingredients (
    recipe_id     BINARY(16)    NOT NULL,
    product_ean13 CHAR(13)      NOT NULL,
    quantity      DECIMAL(10,3) NOT NULL,
    unit          VARCHAR(32)   NOT NULL,
    PRIMARY KEY (recipe_id, product_ean13),
    CONSTRAINT fk_recipe_ingredients_recipe
        FOREIGN KEY (recipe_id) REFERENCES recipes (id)
);

CREATE TABLE recipe_tags (
    recipe_id BINARY(16)         NOT NULL,
    tag       VARCHAR(64)        NOT NULL,
    PRIMARY KEY (recipe_id, tag),
    CONSTRAINT fk_recipe_tags_recipe
        FOREIGN KEY (recipe_id) REFERENCES recipes (id)
);

-- Beoordelingen: score 1-5 + optionele comment (spec §3.4). Meerdere ratings per
-- recept toegestaan; het recept-detail toont gemiddelde + aantal (read-model).
CREATE TABLE ratings (
    id           BINARY(16)   PRIMARY KEY,
    recipe_id    BINARY(16)   NOT NULL,
    household_id BINARY(16)   NOT NULL,
    score        INTEGER      NOT NULL,
    comment      VARCHAR(500) NULL,
    CONSTRAINT fk_ratings_recipe
        FOREIGN KEY (recipe_id) REFERENCES recipes (id)
);

CREATE INDEX idx_ratings_recipe ON ratings (recipe_id);
