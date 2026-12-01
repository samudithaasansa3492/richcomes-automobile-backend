
#!/usr/bin/env bash
# Negative tests: invalid local backup metadata must NEVER reach S3 or age.

set -euo pipefail
set +x

source_repo="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd -P)"

tmp="$(mktemp -d /tmp/richcomes-backup-guard-test.XXXXXXXX)"
trap 'rm -rf "$tmp"' EXIT

mkdir -p "$tmp/bin" "$tmp/snapshot"

# =====================================================
# VALIDATE COMPLETE MIGRATION SOURCE
# =====================================================

python3 "$source_repo/scripts/check-flyway-source-versions.py"

latest="$(python3 "$source_repo/scripts/check-flyway-source-versions.py" --latest)"

# =====================================================
# CREATE MOCK EXTERNAL COMMANDS
# =====================================================

for command in aws age; do
  cat > "$tmp/bin/$command" <<'STUB'
#!/usr/bin/env bash
printf 'unexpected external invocation\n' >> "$MOCK_MARKER"
exit 98
STUB
  chmod +x "$tmp/bin/$command"
done

export MOCK_MARKER="$tmp/unexpected-calls"
export PATH="$tmp/bin:$PATH"

# =====================================================
# CREATE ISOLATED V31 SOURCE FIXTURE
# =====================================================

repo="$tmp/v31-source"

mkdir -p "$repo/scripts/fixtures"
mkdir -p "$repo/src/main/resources/db/migration"

cp "$source_repo/scripts/railway-offsite-v31-backup.sh" \
   "$repo/scripts/"

cp "$source_repo/scripts/check-flyway-source-versions.py" \
   "$repo/scripts/"

cp "$source_repo/scripts/fixtures/v26-applied-flyway-history.csv" \
   "$repo/scripts/fixtures/"

# Copy only the immutable V1-V31 migrations.
for version in {1..31}; do
  cp "$source_repo/src/main/resources/db/migration/V${version}__"*.sql \
     "$repo/src/main/resources/db/migration/"
done

# Verify exact V31 source and historical checksums.
[[ "$(python3 "$repo/scripts/check-flyway-source-versions.py" --latest)" == 31 ]] || {
  echo "FAIL: isolated V31 source fixture is invalid"
  exit 1
}

# Create a clean temporary Git repository.
git -C "$repo" init -q
git -C "$repo" add .

git -C "$repo" \
  -c user.name="Recovery Guard Test" \
  -c user.email="recovery-test@example.invalid" \
  -c commit.gpgsign=false \
  -c core.hooksPath=/dev/null \
  commit -qm "Synthetic V31 recovery test fixture"

echo "PASS: isolated immutable V1-V31 source fixture created"

# =====================================================
# SYNTHETIC TEST CONFIGURATION
# =====================================================

export RICHCOMES_RECOVERY_PROJECT=abcdefghijklmnopqrst
export RICHCOMES_CONFIRM_PROJECT="$RICHCOMES_RECOVERY_PROJECT"
export RICHCOMES_RECOVERY_APPROVAL=YES
export RICHCOMES_APPROVED_COMMIT="$(git -C "$repo" rev-parse HEAD)"

export RICHCOMES_BACKUP_BUCKET=local-test-private-bucket
export RICHCOMES_S3_ENDPOINT=https://example.invalid

export AWS_REGION=auto
export AWS_ACCESS_KEY_ID=dummy
export AWS_SECRET_ACCESS_KEY=dummy

export RICHCOMES_AGE_RECIPIENT=age1synthetictestrejectonly

# =====================================================
# CREATE SYNTHETIC BACKUP FILES
# =====================================================

for f in garage.dump flyway-history.dump; do
  printf 'synthetic %s\n' "$f" > "$tmp/snapshot/$f"
done

(
  cd "$tmp/snapshot"
  sha256sum --text garage.dump flyway-history.dump > SHA256SUMS
)

# =====================================================
# HELPER FUNCTIONS
# =====================================================

write_manifest() {
  printf '%s\n' \
    PROJECT_REF=abcdefghijklmnopqrst \
    FLYWAY_HISTORY=31:31 \
    "SOURCE_COMMIT=$RICHCOMES_APPROVED_COMMIT" \
    "$@" \
    RESTORE_TEST=isolated_postgres17_pass \
    > "$tmp/snapshot/manifest.txt"
}

reject() {
  local reason="$1"
  local expected="$2"
  local output

  if output="$(bash "$repo/scripts/railway-offsite-v31-backup.sh" \
      upload "$tmp/snapshot" 2>&1)"; then
    echo "FAIL: $reason was accepted" >&2
    exit 1
  fi

  [[ ! -e "$MOCK_MARKER" ]] || {
    echo "FAIL: $reason attempted to call age/S3 before validation" >&2
    exit 1
  }

  [[ "$output" == *"$expected"* ]] || {
    echo "FAIL: $reason wrong rejection: $output"
    exit 1
  }

  echo "PASS: $reason rejected before external service access"
}

# =====================================================
# VERIFY NEWER MIGRATION SOURCE IS REJECTED
# =====================================================

if [[ "$latest" -gt 31 ]]; then

  # Test newer migrations inside a disposable repository,
  # rather than modifying the actual development checkout.
  newer_repo="$tmp/newer-source"

  cp -R "$repo" "$newer_repo"

  for ((version=32; version<=latest; version++)); do
    cp "$source_repo/src/main/resources/db/migration/V${version}__"*.sql \
       "$newer_repo/src/main/resources/db/migration/"
  done

  git -C "$newer_repo" add .

  git -C "$newer_repo" \
    -c user.name="Recovery Guard Test" \
    -c user.email="recovery-test@example.invalid" \
    -c commit.gpgsign=false \
    -c core.hooksPath=/dev/null \
    commit -qm "Synthetic newer migration source fixture"

  [[ "$(python3 "$newer_repo/scripts/check-flyway-source-versions.py" --latest)" == "$latest" ]]

  if output="$(
    RICHCOMES_APPROVED_COMMIT="$(git -C "$newer_repo" rev-parse HEAD)" \
    bash "$newer_repo/scripts/railway-offsite-v31-backup.sh" \
    upload "$tmp/snapshot" 2>&1
  )"; then
    echo "FAIL: newer migration source was accepted"
    exit 1
  fi

  [[ "$output" == *"Exact V1-V31 source required"* ]] || {
    echo "FAIL: unexpected newer-source rejection: $output"
    exit 1
  }

  [[ ! -e "$MOCK_MARKER" ]] || {
    echo "FAIL: newer migration source reached external services"
    exit 1
  }

  echo "PASS: newer migration source rejected before external service access"
fi

# =====================================================
# EXISTING V31 NEGATIVE TESTS
# =====================================================

counts="$(printf '0:%.0s' {1..33})0"

write_manifest "APP_ROW_COUNTS=$counts"
reject 'missing format' 'Backup snapshot lacks'

write_manifest BACKUP_FORMAT_VERSION=4 "APP_ROW_COUNTS=$counts"
reject 'obsolete format' 'Backup snapshot lacks'

write_manifest BACKUP_FORMAT_VERSION=5 "APP_ROW_COUNTS=${counts%:0}"
reject '33 instead of 34 counts' 'row-count manifest invalid'

write_manifest BACKUP_FORMAT_VERSION=5 "APP_ROW_COUNTS=${counts%0}invalid"
reject 'malformed counts' 'row-count manifest invalid'

write_manifest BACKUP_FORMAT_VERSION=5 "APP_ROW_COUNTS=$counts"

RICHCOMES_RECOVERY_PROJECT=iehuxwbrwfysgujaqagj \
RICHCOMES_CONFIRM_PROJECT=iehuxwbrwfysgujaqagj \
reject 'quarantined incident target' 'Specify a NEW'

RICHCOMES_RECOVERY_APPROVAL=NO \
reject 'missing approval' 'Record team/DB owner approval'

RICHCOMES_APPROVED_COMMIT=0000000000000000000000000000000000000000 \
reject 'wrong source commit' 'Use the exact approved merged commit'

# =====================================================
# ARCHIVE INTEGRITY TESTS
# =====================================================

printf 'tampered dump\n' > "$tmp/snapshot/garage.dump"
reject 'tampered V31 archive' 'Source archive checksum mismatch'

(
  cd "$tmp/snapshot"
  sha256sum --text garage.dump flyway-history.dump > SHA256SUMS
)

printf '%064d  /tmp/forbidden\n' 0 >> "$tmp/snapshot/SHA256SUMS"
reject 'unexpected archive member' 'Unexpected archive hash manifest'

# =====================================================
# POSITIVE MOCK PATH
# =====================================================

# A valid synthetic manifest must reach the fake age binary,
# not an earlier rejection.

(
  cd "$tmp/snapshot"
  sha256sum --text garage.dump flyway-history.dump > SHA256SUMS
)

if bash "$repo/scripts/railway-offsite-v31-backup.sh" \
    upload "$tmp/snapshot" > "$tmp/positive" 2>&1; then

  echo "FAIL: stubbed encryption unexpectedly succeeded"
  exit 1
fi

[[ -s "$MOCK_MARKER" ]] &&
grep -q 'Client-side encryption failed' "$tmp/positive" || {
  echo 'FAIL: valid manifest did not reach fake encryption'
  cat "$tmp/positive"
  exit 1
}

echo 'PASS: V31 offline guard tests and positive mock path'
