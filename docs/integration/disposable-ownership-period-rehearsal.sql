-- UNALLOCATED DESIGN REHEARSAL ONLY. Never run against a shared database.
-- Uses an independent synthetic schema; not a migration or an application
-- transfer implementation. No extension, production table or identity writes.
\set ON_ERROR_STOP on
\pset pager off
BEGIN;
SET LOCAL statement_timeout='30s';
SET LOCAL lock_timeout='5s';
SET LOCAL search_path=pg_catalog;
SET LOCAL timezone='UTC';
DO $guard$
BEGIN
    IF current_database()<>'richcomes_context' OR current_user<>'postgres'
       OR inet_server_addr() IS NOT NULL
       OR to_regnamespace('richcomes_ownership_rehearsal') IS NOT NULL
       OR (SELECT count(*) FROM public.flyway_schema_history)<>33
       OR EXISTS (SELECT 1 FROM generate_series(1,33) g(v)
                  WHERE NOT EXISTS (SELECT 1 FROM public.flyway_schema_history f
                                    WHERE f.version=g.v::text AND f.success))
    THEN RAISE EXCEPTION 'STOP: fresh disposable socket and V1-V33 required'; END IF;
END
$guard$;
CREATE SCHEMA richcomes_ownership_rehearsal;
SET LOCAL search_path=pg_catalog,richcomes_ownership_rehearsal;
CREATE TABLE customers (
    id bigint PRIMARY KEY CHECK(id>0), active boolean NOT NULL
);
CREATE TABLE actors (
    id bigint PRIMARY KEY CHECK(id>0)
);
CREATE TABLE vehicles (
    id bigint PRIMARY KEY CHECK(id>0),
    customer_id bigint NOT NULL REFERENCES customers(id) ON DELETE RESTRICT,
    active boolean NOT NULL
);
CREATE TABLE periods (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    vehicle_id bigint NOT NULL REFERENCES vehicles(id) ON DELETE RESTRICT,
    customer_id bigint NOT NULL REFERENCES customers(id) ON DELETE RESTRICT,
    starts_at timestamptz NOT NULL CHECK(isfinite(starts_at)),
    ends_at timestamptz,
    actor_id bigint NOT NULL REFERENCES actors(id) ON DELETE RESTRICT,
    reason text NOT NULL CHECK(btrim(reason)<>''),
    CHECK(ends_at IS NULL OR (isfinite(ends_at) AND ends_at>starts_at)),
    UNIQUE(id,vehicle_id,customer_id),
    -- Built-in range GiST operators only; no btree_gist installation.
    -- A closed singleton numeric range represents exact bigint vehicle ID.
    EXCLUDE USING gist (
        (numrange(vehicle_id::numeric,vehicle_id::numeric,'[]')) WITH &&,
        (tstzrange(starts_at,ends_at,'[)')) WITH &&
    )
);
CREATE UNIQUE INDEX one_open_period ON periods(vehicle_id) WHERE ends_at IS NULL;
CREATE TABLE workshop_snapshots (
    id bigint PRIMARY KEY,
    period_id bigint NOT NULL,
    vehicle_id bigint NOT NULL,
    customer_id bigint NOT NULL,
    completed_at timestamptz NOT NULL,
    FOREIGN KEY(period_id,vehicle_id,customer_id)
        REFERENCES periods(id,vehicle_id,customer_id) ON DELETE RESTRICT
);
CREATE TABLE transfer_audits (
    vehicle_id bigint NOT NULL REFERENCES vehicles(id),
    previous_customer bigint NOT NULL REFERENCES customers(id),
    next_customer bigint NOT NULL REFERENCES customers(id),
    actor_id bigint NOT NULL REFERENCES actors(id),
    transferred_at timestamptz NOT NULL,
    reason text NOT NULL CHECK(btrim(reason)<>''),
    CHECK(previous_customer<>next_customer)
);
INSERT INTO customers VALUES(1,true),(2,true),(3,false);
INSERT INTO actors VALUES(42);
INSERT INTO vehicles VALUES(10,1,true),(11,1,true),(12,1,true);
INSERT INTO periods(vehicle_id,customer_id,starts_at,actor_id,reason)
VALUES(10,1,'2026-01-01 00:00+00',42,'Synthetic known ownership'),
      (11,1,'2026-01-01 00:00+00',42,'Separate vehicle');
INSERT INTO workshop_snapshots
SELECT 100,id,vehicle_id,customer_id,'2026-01-15 00:00+00'
FROM periods WHERE vehicle_id=10;

-- Proposed internal transaction pattern, not a global lock-order proof.
-- Actor 42 is synthetic; authentication/authorization is not simulated here.
CREATE FUNCTION transfer(p_vehicle bigint,p_expected bigint,p_next bigint,
                         p_actor bigint,p_at timestamptz,p_reason text)
RETURNS void LANGUAGE plpgsql
SET search_path=pg_catalog,richcomes_ownership_rehearsal
AS $transfer$
DECLARE v vehicles%ROWTYPE;
DECLARE old_period periods%ROWTYPE;
BEGIN
    IF p_expected IS NULL OR p_next IS NULL OR p_expected=p_next
       OR p_at IS NULL OR NOT isfinite(p_at) OR p_reason IS NULL OR btrim(p_reason)=''
    THEN RAISE EXCEPTION 'INVALID_REQUEST' USING ERRCODE='P0001'; END IF;
    PERFORM id FROM customers WHERE id IN(p_expected,p_next) ORDER BY id FOR UPDATE;
    IF (SELECT count(*) FROM customers WHERE id IN(p_expected,p_next) AND active)<>2
    THEN RAISE EXCEPTION 'CUSTOMER_INELIGIBLE' USING ERRCODE='P0001'; END IF;
    SELECT * INTO v FROM vehicles WHERE id=p_vehicle FOR UPDATE;
    IF NOT FOUND OR NOT v.active OR v.customer_id<>p_expected
    THEN RAISE EXCEPTION 'STALE_OR_INELIGIBLE_VEHICLE' USING ERRCODE='P0001'; END IF;
    SELECT * INTO old_period FROM periods
      WHERE vehicle_id=p_vehicle AND ends_at IS NULL FOR UPDATE;
    IF NOT FOUND OR old_period.customer_id<>p_expected OR p_at<=old_period.starts_at
       OR EXISTS (SELECT 1 FROM workshop_snapshots w WHERE w.period_id=old_period.id
                  AND w.completed_at>=p_at)
    THEN RAISE EXCEPTION 'OWNERSHIP_RECONCILIATION_REQUIRED' USING ERRCODE='P0001'; END IF;
    UPDATE periods SET ends_at=p_at WHERE id=old_period.id;
    INSERT INTO periods(vehicle_id,customer_id,starts_at,actor_id,reason)
      VALUES(p_vehicle,p_next,p_at,p_actor,p_reason);
    UPDATE vehicles SET customer_id=p_next WHERE id=p_vehicle;
    INSERT INTO transfer_audits VALUES(p_vehicle,p_expected,p_next,p_actor,p_at,p_reason);
END
$transfer$;

-- Current-period-only example: deny rows with missing/ambiguous provenance.
CREATE VIEW current_period_history AS
SELECT w.id,w.vehicle_id,w.customer_id,w.period_id
FROM workshop_snapshots w JOIN periods p
  ON (w.period_id,w.vehicle_id,w.customer_id)=(p.id,p.vehicle_id,p.customer_id)
JOIN vehicles v ON v.id=p.vehicle_id AND v.customer_id=p.customer_id
WHERE p.ends_at IS NULL AND w.completed_at <@ tstzrange(p.starts_at,p.ends_at,'[)');

DO $assert$
DECLARE first_id bigint;
DECLARE second_id bigint;
DECLARE third_id bigint;
BEGIN
    SELECT id INTO STRICT first_id FROM periods WHERE vehicle_id=10;
    -- Missing actor FK must abort every transfer effect, after old-period close.
    BEGIN
        PERFORM transfer(10,1,2,-1,'2026-02-01 00:00+00','Invalid synthetic actor');
        RAISE EXCEPTION 'Missing actor accepted';
    EXCEPTION WHEN foreign_key_violation THEN NULL;
    END;
    -- Force actual audit INSERT failure after both period and vehicle writes.
    ALTER TABLE transfer_audits ADD CONSTRAINT reject_test_audit CHECK(reason<>'reject-audit');
    BEGIN
        PERFORM transfer(10,1,2,42,'2026-02-01 00:00+00','reject-audit');
        RAISE EXCEPTION 'Audit failure was not propagated';
    EXCEPTION WHEN check_violation THEN
        IF SQLERRM NOT LIKE '%reject_test_audit%' THEN RAISE; END IF;
    END;
    IF (SELECT customer_id FROM vehicles WHERE id=10)<>1
       OR (SELECT count(*) FROM periods WHERE vehicle_id=10)<>1
       OR (SELECT ends_at FROM periods WHERE id=first_id) IS NOT NULL
       OR EXISTS (SELECT 1 FROM transfer_audits)
    THEN RAISE EXCEPTION 'Transfer rollback failed'; END IF;
    PERFORM transfer(10,1,2,42,'2026-02-01 00:00+00','Synthetic A to B');
    SELECT id INTO STRICT second_id FROM periods WHERE vehicle_id=10 AND ends_at IS NULL;
    IF EXISTS (SELECT 1 FROM current_period_history WHERE id=100)
    THEN RAISE EXCEPTION 'Previous owner history visible'; END IF;
    INSERT INTO workshop_snapshots VALUES(101,second_id,10,2,'2026-02-01 00:00+00');
    IF NOT EXISTS (SELECT 1 FROM current_period_history WHERE id=101)
    THEN RAISE EXCEPTION 'Exact new boundary not visible'; END IF;
    BEGIN
        PERFORM transfer(10,1,2,42,'2026-02-02 00:00+00','Stale request');
        RAISE EXCEPTION 'Stale request accepted' USING ERRCODE='XX000';
    EXCEPTION WHEN raise_exception THEN
        IF SQLERRM<>'STALE_OR_INELIGIBLE_VEHICLE' THEN RAISE; END IF;
    END;
    BEGIN
        PERFORM transfer(10,2,3,42,'2026-02-02 00:00+00','Inactive target');
        RAISE EXCEPTION 'Inactive target accepted' USING ERRCODE='XX000';
    EXCEPTION WHEN raise_exception THEN
        IF SQLERRM<>'CUSTOMER_INELIGIBLE' THEN RAISE; END IF;
    END;
    BEGIN
        PERFORM transfer(12,1,2,42,'2026-02-02 00:00+00','Unknown legacy period');
        RAISE EXCEPTION 'Unknown legacy period accepted' USING ERRCODE='XX000';
    EXCEPTION WHEN raise_exception THEN
        IF SQLERRM<>'OWNERSHIP_RECONCILIATION_REQUIRED' THEN RAISE; END IF;
    END;
    BEGIN
        INSERT INTO periods(vehicle_id,customer_id,starts_at,ends_at,actor_id,reason)
          VALUES(10,1,'2026-01-20 00:00+00','2026-02-02 00:00+00',42,'Overlap');
        RAISE EXCEPTION 'Overlapping period accepted';
    EXCEPTION WHEN exclusion_violation THEN NULL;
    END;
    BEGIN
        INSERT INTO workshop_snapshots VALUES(102,second_id,10,1,'2026-02-02 00:00+00');
        RAISE EXCEPTION 'Wrong historical owner accepted';
    EXCEPTION WHEN foreign_key_violation THEN NULL;
    END;
    PERFORM transfer(10,2,1,42,'2026-03-01 00:00+00','Synthetic B to A');
    SELECT id INTO STRICT third_id FROM periods WHERE vehicle_id=10 AND ends_at IS NULL;
    INSERT INTO workshop_snapshots VALUES(103,third_id,10,1,'2026-03-01 00:00+00');
    IF (SELECT array_agg(id ORDER BY id) FROM current_period_history WHERE vehicle_id=10)
          IS DISTINCT FROM ARRAY[103::bigint]
       OR (SELECT customer_id FROM vehicles WHERE id=10)<>1
       OR (SELECT count(*) FROM periods WHERE vehicle_id=10)<>3
       OR (SELECT count(*) FROM transfer_audits WHERE vehicle_id=10)<>2
       OR (SELECT period_id FROM workshop_snapshots WHERE id=100)<>first_id
       OR (SELECT period_id FROM workshop_snapshots WHERE id=101)<>second_id
       OR (SELECT ends_at FROM periods WHERE id=first_id)
          IS DISTINCT FROM (SELECT starts_at FROM periods WHERE id=second_id)
       OR (SELECT ends_at FROM periods WHERE id=second_id)
          IS DISTINCT FROM (SELECT starts_at FROM periods WHERE id=third_id)
    THEN RAISE EXCEPTION 'A-B-A provenance, history privacy or audit mismatch'; END IF;
    RAISE NOTICE 'PASS: ownership nonoverlap, stale/unknown rejection, boundary privacy, A-B-A and audit rollback';
END
$assert$;
ROLLBACK;
SELECT 1 / CASE WHEN to_regnamespace('richcomes_ownership_rehearsal') IS NULL
    THEN 1 ELSE 0 END AS ownership_rollback_verified;
\echo PASS: synthetic ownership rehearsal completely rolled back
