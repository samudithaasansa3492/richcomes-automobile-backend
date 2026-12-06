-- UNALLOCATED CATALOGUE DESIGN REHEARSAL. NOT A FLYWAY MIGRATION.
-- Only the freshly created, disposable local PostgreSQL container owned by
-- validate-spring-context-isolated.sh. No shared or hosted database access.
-- Legacy price stays intact and NOT NULL; no automatic pricing classification.
\set ON_ERROR_STOP on
\pset pager off
BEGIN;
SET LOCAL statement_timeout='30s';
SET LOCAL lock_timeout='5s';
SET LOCAL search_path=pg_catalog;

DO $guard$
BEGIN
    IF current_database()<>'richcomes_context' OR current_user<>'postgres'
       OR inet_server_addr() IS NOT NULL
       OR (SELECT count(*) FROM public.flyway_schema_history)<>33
       OR EXISTS (SELECT 1 FROM generate_series(1,33) g(v)
                  WHERE NOT EXISTS (SELECT 1 FROM public.flyway_schema_history f
                                    WHERE f.version=g.v::text AND f.success))
    THEN RAISE EXCEPTION 'STOP: disposable socket and exact V1-V33 required'; END IF;
    IF EXISTS (SELECT 1 FROM garage.service_items WHERE id<=0)
       OR EXISTS (SELECT 1 FROM garage.service_categories WHERE id<=0)
    THEN RAISE EXCEPTION 'STOP: invalid legacy catalogue identifiers'; END IF;
END
$guard$;

LOCK TABLE garage.service_categories, garage.service_items IN ACCESS EXCLUSIVE MODE;
SELECT count(*) AS original_items FROM garage.service_items \gset
SELECT count(*) AS original_categories FROM garage.service_categories \gset
CREATE TEMP TABLE catalogue_ids ON COMMIT DROP AS
SELECT (SELECT coalesce(max(id),0)::bigint+1 FROM garage.service_categories) AS category_id,
       (SELECT coalesce(max(id),0)::bigint+1 FROM garage.service_items) AS item_id;
DO $guard$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_temp.catalogue_ids WHERE category_id>2147483647
                OR item_id>2147483643) THEN RAISE EXCEPTION 'STOP: fixture ID capacity'; END IF;
END
$guard$;
INSERT INTO garage.service_categories(id,name,description)
SELECT category_id,'Synthetic pricing rehearsal','Preserve category' FROM pg_temp.catalogue_ids;
INSERT INTO garage.service_items(id,name,price,category_id)
SELECT i.item_id+v.n,v.name,v.price,i.category_id FROM pg_temp.catalogue_ids i
CROSS JOIN (VALUES (0,'Unclassified legacy',77.77::numeric),
                   (1,'Synthetic fixed',125.50::numeric),
                   (2,'Synthetic hourly',200.00::numeric),
                   (3,'Synthetic free',0.00::numeric)) v(n,name,price);
CREATE TEMP TABLE legacy_catalogue_snapshot ON COMMIT DROP AS
SELECT id,name,price,category_id FROM garage.service_items;

-- Proposed code canonicalization and staged pricing contract. Existing
-- unclassified rows cannot be activated until a reviewed classification.
ALTER TABLE garage.service_items
    ADD COLUMN service_code VARCHAR(32),
    ADD COLUMN pricing_type VARCHAR(8),
    ADD COLUMN fixed_price NUMERIC(19,2),
    ADD COLUMN default_labour_rate NUMERIC(19,2),
    ADD COLUMN is_active BOOLEAN;
UPDATE garage.service_items SET service_code='SVC-'||id::text;
ALTER TABLE garage.service_items ALTER COLUMN service_code SET NOT NULL;
ALTER TABLE garage.service_items
    ADD CONSTRAINT rehearsal_catalogue_code_unique UNIQUE(service_code),
    ADD CONSTRAINT rehearsal_catalogue_code_canonical
        CHECK(service_code ~ '^[A-Z0-9][A-Z0-9-]{0,31}$'),
    ADD CONSTRAINT rehearsal_catalogue_price_mode CHECK (
        CASE
          WHEN pricing_type IS NULL THEN fixed_price IS NULL AND default_labour_rate IS NULL
                                           AND is_active IS NOT TRUE
          WHEN pricing_type='FIXED' THEN fixed_price IS NOT NULL AND fixed_price>0 AND fixed_price<>'NaN'::numeric
                                           AND default_labour_rate IS NULL
          WHEN pricing_type='HOURLY' THEN default_labour_rate IS NOT NULL AND default_labour_rate>0 AND default_labour_rate<>'NaN'::numeric
                                           AND fixed_price IS NULL
          WHEN pricing_type='FREE' THEN fixed_price IS NULL AND default_labour_rate IS NULL
          ELSE false
        END);

DO $assert$
DECLARE f record;
BEGIN
    SELECT * INTO STRICT f FROM pg_temp.catalogue_ids;
    IF EXISTS (SELECT 1 FROM garage.service_items
               WHERE service_code IS DISTINCT FROM 'SVC-'||id::text
                  OR pricing_type IS NOT NULL OR fixed_price IS NOT NULL
                  OR default_labour_rate IS NOT NULL OR is_active IS NOT NULL)
    THEN RAISE EXCEPTION 'Backfill or unknown-state preservation failed'; END IF;

    -- Explicit fixture-only classifications, NOT a legacy data conversion.
    UPDATE garage.service_items SET pricing_type='FIXED', fixed_price=125.50,is_active=true
      WHERE id=f.item_id+1;
    UPDATE garage.service_items SET pricing_type='HOURLY', default_labour_rate=200.00,is_active=true
      WHERE id=f.item_id+2;
    UPDATE garage.service_items SET pricing_type='FREE',is_active=true WHERE id=f.item_id+3;
    BEGIN
        UPDATE garage.service_items SET is_active=true WHERE id=f.item_id;
        RAISE EXCEPTION 'Unclassified active service accepted';
    EXCEPTION WHEN check_violation THEN NULL;
    END;
    BEGIN
        UPDATE garage.service_items SET service_code='SVC-'||(f.item_id+1)::text WHERE id=f.item_id;
        RAISE EXCEPTION 'Duplicate service code accepted';
    EXCEPTION WHEN unique_violation THEN NULL;
    END;
    BEGIN
        UPDATE garage.service_items SET service_code='svc-invalid' WHERE id=f.item_id;
        RAISE EXCEPTION 'Noncanonical service code accepted';
    EXCEPTION WHEN check_violation THEN NULL;
    END;
    BEGIN
        UPDATE garage.service_items SET fixed_price=NULL WHERE id=f.item_id+1;
        RAISE EXCEPTION 'Missing FIXED price accepted';
    EXCEPTION WHEN check_violation THEN NULL;
    END;
    BEGIN
        UPDATE garage.service_items SET fixed_price=0 WHERE id=f.item_id+1;
        RAISE EXCEPTION 'Zero FIXED price accepted';
    EXCEPTION WHEN check_violation THEN NULL;
    END;
    BEGIN
        UPDATE garage.service_items SET default_labour_rate=-1 WHERE id=f.item_id+2;
        RAISE EXCEPTION 'Negative HOURLY rate accepted';
    EXCEPTION WHEN check_violation THEN NULL;
    END;
    BEGIN
        UPDATE garage.service_items SET fixed_price=1 WHERE id=f.item_id+2;
        RAISE EXCEPTION 'Contradictory HOURLY fixed price accepted';
    EXCEPTION WHEN check_violation THEN NULL;
    END;
    BEGIN
        UPDATE garage.service_items SET default_labour_rate=1 WHERE id=f.item_id+3;
        RAISE EXCEPTION 'Nonzero FREE rate accepted';
    EXCEPTION WHEN check_violation THEN NULL;
    END;
    BEGIN
        UPDATE garage.service_items SET pricing_type='OTHER' WHERE id=f.item_id;
        RAISE EXCEPTION 'Unknown price mode accepted';
    EXCEPTION WHEN check_violation THEN NULL;
    END;
    BEGIN
        UPDATE garage.service_items SET fixed_price='NaN'::numeric WHERE id=f.item_id+1;
        RAISE EXCEPTION 'Nonfinite FIXED price accepted';
    EXCEPTION WHEN check_violation THEN NULL;
    END;
    BEGIN
        UPDATE garage.service_items SET default_labour_rate='NaN'::numeric WHERE id=f.item_id+2;
        RAISE EXCEPTION 'Nonfinite HOURLY rate accepted';
    EXCEPTION WHEN check_violation THEN NULL;
    END;
    -- Original NOT NULL price still blocks otherwise-valid application inserts.
    -- This is deliberately a demonstrated release blocker, not a fake default.
    BEGIN
        INSERT INTO garage.service_items(id,name,category_id,service_code,pricing_type,fixed_price,is_active)
        VALUES(f.item_id+4,'Synthetic missing legacy price',f.category_id,'SVC-REHEARSAL-NEW','FIXED',10,true);
        RAISE EXCEPTION 'Legacy required price unexpectedly bypassed';
    EXCEPTION WHEN not_null_violation THEN NULL;
    END;
    IF EXISTS (
        (SELECT id,name,price,category_id FROM garage.service_items
         EXCEPT SELECT id,name,price,category_id FROM pg_temp.legacy_catalogue_snapshot)
        UNION ALL
        (SELECT id,name,price,category_id FROM pg_temp.legacy_catalogue_snapshot
         EXCEPT SELECT id,name,price,category_id FROM garage.service_items)
    ) THEN RAISE EXCEPTION 'Legacy catalogue data changed'; END IF;
    IF (SELECT count(*) FROM garage.service_items
        WHERE id BETWEEN f.item_id+1 AND f.item_id+3 AND is_active)=3
    THEN RAISE NOTICE 'PASS: canonical codes, staged FIXED/HOURLY/FREE rules, legacy preservation and unresolved price NOT NULL blocker';
    ELSE RAISE EXCEPTION 'Valid synthetic modes not preserved'; END IF;
END
$assert$;

ROLLBACK;
SELECT 1 / CASE WHEN
    (SELECT count(*) FROM garage.service_items)=:original_items
    AND (SELECT count(*) FROM garage.service_categories)=:original_categories
    AND NOT EXISTS (SELECT 1 FROM information_schema.columns
        WHERE table_schema='garage' AND table_name='service_items'
          AND column_name IN ('service_code','pricing_type','fixed_price','default_labour_rate','is_active'))
    AND EXISTS (SELECT 1 FROM information_schema.columns
        WHERE table_schema='garage' AND table_name='service_items'
          AND column_name='price' AND is_nullable='NO')
    THEN 1 ELSE 0 END AS catalogue_rollback_verified;
\echo PASS: catalogue rehearsal restored exact legacy schema and fixture counts
