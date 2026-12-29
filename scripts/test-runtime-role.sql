-- Run against a disposable local PostgreSQL database with runtime grants already applied.
\set ON_ERROR_STOP on
BEGIN;
DO $guard$
BEGIN
 IF inet_server_addr() IS NOT NULL
    OR current_database() NOT IN ('richcomes_context', 'richcomes_runtime_restore') THEN
   RAISE EXCEPTION 'Use a disposable test database over its private Unix socket';
 END IF;
END
$guard$;
CREATE TABLE public.runtime_protected_probe (id integer);
SET LOCAL ROLE richcomes_runtime;
DO $test$
DECLARE n int; locked_id bigint; new_id uuid;
BEGIN
 SELECT count(*) INTO n FROM garage.roles WHERE code IN ('OWNER', 'CASHIER', 'ADMIN', 'CUSTOMER');
 IF n <> 4 THEN RAISE EXCEPTION 'Required seed roles not readable'; END IF;
 SELECT id INTO locked_id FROM garage.roles WHERE code='OWNER' FOR UPDATE;
 IF locked_id IS NULL THEN RAISE EXCEPTION 'OWNER lock unavailable'; END IF;
 IF NOT has_database_privilege(current_user, current_database(), 'CONNECT')
    OR has_database_privilege(current_user, current_database(), 'CREATE')
    OR (current_database() = 'richcomes_context'
      AND has_database_privilege(current_user, current_database(), 'TEMP'))
    OR has_schema_privilege(current_user, 'public', 'CREATE')
    OR EXISTS (SELECT 1 FROM pg_roles WHERE rolname = current_user
      AND (rolsuper OR rolcreatedb OR rolcreaterole OR rolbypassrls OR rolreplication)) THEN
   RAISE EXCEPTION 'Unexpected database or role privileges';
 END IF;
 BEGIN
   UPDATE garage.roles SET id=id WHERE id=locked_id;
   RAISE EXCEPTION 'Role edit unexpectedly allowed';
 EXCEPTION WHEN insufficient_privilege THEN NULL;
 END;
 BEGIN
   INSERT INTO garage.permissions(code,description) VALUES ('test:forbidden','Forbidden');
   RAISE EXCEPTION 'Permission insert unexpectedly allowed';
 EXCEPTION WHEN insufficient_privilege THEN NULL;
 END;
 BEGIN
   DELETE FROM garage.account_permission_audit;
   RAISE EXCEPTION 'Audit deletion unexpectedly allowed';
 EXCEPTION WHEN insufficient_privilege THEN NULL;
 END;
 BEGIN
   UPDATE garage.account_permission_audit SET granted = false;
   RAISE EXCEPTION 'Audit update unexpectedly allowed';
 EXCEPTION WHEN insufficient_privilege THEN NULL;
 END;
 BEGIN
   PERFORM id FROM public.runtime_protected_probe;
   RAISE EXCEPTION 'Protected table read unexpectedly allowed';
 EXCEPTION WHEN insufficient_privilege THEN NULL;
 END;
 IF has_table_privilege(current_user, to_regclass('public.flyway_schema_history'), 'SELECT') THEN
   RAISE EXCEPTION 'History read unexpectedly allowed';
 END IF;
 BEGIN
   CREATE TABLE garage.runtime_forbidden(id int);
   RAISE EXCEPTION 'DDL unexpectedly allowed';
 EXCEPTION WHEN insufficient_privilege THEN NULL;
 END;
 BEGIN
   CREATE SCHEMA runtime_forbidden;
   RAISE EXCEPTION 'Schema creation unexpectedly allowed';
 EXCEPTION WHEN insufficient_privilege THEN NULL;
 END;
 BEGIN
   ALTER TABLE garage.employees ADD COLUMN forbidden int;
   RAISE EXCEPTION 'ALTER unexpectedly allowed';
 EXCEPTION WHEN insufficient_privilege THEN NULL;
 END;
 BEGIN
   TRUNCATE garage.employees CASCADE;
   RAISE EXCEPTION 'TRUNCATE unexpectedly allowed';
 EXCEPTION WHEN insufficient_privilege THEN NULL;
 END;
 INSERT INTO garage.employees(employee_code,nic,first_name,last_name,phone,position)
 VALUES ('RUNTIME-TEST','RUNTIME-TEST-NIC','Runtime','Test','0770000000','OWNER') RETURNING id INTO new_id;
 UPDATE garage.employees SET first_name='Changed' WHERE id=new_id;
 IF NOT FOUND THEN RAISE EXCEPTION 'Employee update blocked'; END IF;
 DELETE FROM garage.employees WHERE id=new_id;
 IF NOT FOUND THEN RAISE EXCEPTION 'Employee delete blocked'; END IF;
END
$test$;
ROLLBACK;
