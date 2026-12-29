# Database backup and restore

A database owner must approve the source, the write freeze, and the recovery plan. Pause application writes and schema changes during the export. Use an authorized read-only backup role that can see all `garage` data in scope, including rows protected by RLS. Keep backups on private encrypted storage outside the repository.

## Application backup and rehearsal

The [backup script](../scripts/backup-garage-with-restore-rehearsal.sh) exports the `garage` schema and data to a custom archive. It restores that archive in a fresh cluster reachable only through its private Unix socket. The published folder contains the archive, exact table row counts, a manifest, and SHA-256 checksums. The rehearsal assumes the disposable cluster can resolve the archive's required PostgreSQL extensions and policy roles. It creates synthetic `anon` and `authenticated` roles. Archives referencing other roles, such as `richcomes_runtime`, require a separately reviewed rehearsal that provisions those roles.

Configure `PGHOST`, `PGPORT`, `PGDATABASE` and `PGUSER` explicitly. For a TCP source, the script requires `PGSSLMODE=verify-full` and a readable CA file in `PGSSLROOTCERT`. If needed, supply credentials through an operator-owned `PGPASSFILE` with mode `0600`. Set `RICHCOMES_CONFIRM_SOURCE` to the exact `host:port/database`, `RICHCOMES_WRITES_PAUSED=YES` once the write freeze is in effect, and `RICHCOMES_BACKUP_DIR` to a private absolute directory with mode `0700`. Run the script using native PostgreSQL clients and server tools compatible with the archive.

```sh
bash scripts/backup-garage-with-restore-rehearsal.sh
```

## Recovery scope and approval

The archive omits owners, ACLs, global roles, and objects outside `garage`. Plan separate protection for any managed authentication, storage, configuration, or other data outside that schema. Keep off-site copies encrypted with restricted access and independent key custody. An authorized operator must retrieve and restore a copy to a separate target, then verify required grants, RLS, schema compatibility, and application access before approving recovery or cutover. Never restore over the source as a rehearsal.

Keep application and operator credentials separate. The application role should have only the reviewed grants it needs. Browser-facing roles must not gain direct access to protected application data. A restore count or checksum does not validate those grants.

The SQL files in [`ops/security/`](../ops/security) preserve controls for legacy targets. The runtime-role script has an exact historical schema preflight and uses table-scoped grants, RLS, append-only audit access, and an OWNER row lock without actual role edits. The history-table script protects a legacy metadata table if present. They are separate operator procedures. Preserve their guards and obtain database-owner approval for any use.
