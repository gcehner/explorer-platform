# M5.2 acceptance and development rollout

## Manual API acceptance

Use the isolated `explorer_test` database and a dedicated private media root. Run this outside
the automated test window because the backend test suite resets test rows. Use a public-domain
or synthetic JPEG/PNG. A second fixture and an HEIC fixture from the documented CC0 set can
exercise additional paths. Use a fresh folder each time.

Windows PowerShell from the repository root

```powershell
docker compose start postgres-test
docker compose port postgres-test 5432
docker compose exec -T postgres-test psql -X -U explorer -d explorer_test -Atc "select current_database()"
```

Continue only if the host port is 5433 and the database name is `explorer_test`. Start the backend
on loopback with the verified test database URL. In the first shell set absolute paths to the
portable executable and trusted sRGB ICC.

```powershell
$env:QUARKUS_DATASOURCE_JDBC_URL = 'jdbc:postgresql://localhost:5433/explorer_test'
$env:QUARKUS_DATASOURCE_DEVSERVICES_ENABLED = 'false'
$env:QUARKUS_HTTP_HOST = '127.0.0.1'
$env:QUARKUS_HTTP_PORT = '8082'
$env:EXPLORER_GPX_STORAGE_ROOT = Join-Path $env:TEMP ('explorer-m52-gpx-' + [guid]::NewGuid())
$env:EXPLORER_PHOTOS_STORAGE_ROOT = (New-Item -ItemType Directory -Path (Join-Path $env:TEMP ('explorer-m52-media-' + [guid]::NewGuid()))).FullName
$env:EXPLORER_PHOTOS_MAGICK_EXECUTABLE = 'C:/path/to/magick.exe'
$env:EXPLORER_PHOTOS_SRGB_PROFILE = 'C:/path/to/sRGB.icc'
Set-Location backend
.\mvnw.cmd quarkus:dev
```

Check the startup log reports `jdbc:postgresql://localhost:5433/explorer_test` and V7 before sending
requests. In a second shell, import a test-only GPX with the existing CLI and note its returned
draft ID. Complete its required editorial fields through the documented management PATCH.
Keep the draft unpublished initially.

```powershell
java -jar cli/target/explorer.jar tour import C:/path/to/test-route.gpx --backend-url http://127.0.0.1:8082
$base = 'http://127.0.0.1:8082'
$tourId = [long](Read-Host "Isolated test tour ID")
$tour = "$base/api/management/tours/$tourId"
$photoFile = 'C:/path/to/test-photo.png'
$first = curl.exe --fail-with-body -sS -F "file=@$photoFile" "$tour/photos" | ConvertFrom-Json
$second = curl.exe --fail-with-body -sS -F "file=@$photoFile" "$tour/photos" | ConvertFrom-Json
Invoke-RestMethod "$tour/photos"
```

The first ID should be the cover and display positions should be 0 and 1. Download through
`$base + $first.originalDownloadUrl` with `Invoke-WebRequest -OutFile` to a new temporary file.
Compare its `Get-FileHash -Algorithm SHA256` to the input and `originalSha256`. Open the three
management variant URLs and verify that the public equivalents give 404 while the tour is a draft.

```powershell
Invoke-RestMethod -Method Patch -Uri "$tour/photos/$($first.id)" -ContentType 'application/json' -Body '{"caption":"Test ridge","focalPointX":0,"focalPointY":1}'
Invoke-RestMethod -Method Put -Uri "$tour/photos/order" -ContentType 'application/json' -Body (@{photoIds=@($second.id,$first.id)} | ConvertTo-Json -Compress)
Invoke-RestMethod -Method Put -Uri "$tour/cover-photo" -ContentType 'application/json' -Body '{"photoId":null}'
$third = curl.exe --fail-with-body -sS -F "file=@$photoFile" "$tour/photos" | ConvertFrom-Json
Invoke-RestMethod "$tour/photos"
Invoke-RestMethod -Method Put -Uri "$tour/cover-photo" -ContentType 'application/json' -Body (@{photoId=$second.id} | ConvertTo-Json -Compress)
Invoke-RestMethod -Method Post -Uri "$tour/publish"
curl.exe -I "$base/api/tours/$tourId/photos/$($second.id)/medium"
curl.exe -I "$base/api/tours/$tourId/photos/$($second.id)/original"
Invoke-RestMethod -Method Post -Uri "$tour/unpublish"
curl.exe -I "$base/api/tours/$tourId/photos/$($second.id)/medium"
Invoke-RestMethod -Method Delete -Uri "$tour/photos/$($second.id)"
Invoke-RestMethod "$tour/photos"
```

Expect no auto-cover after the manual clear while photos remain, and none after deleting the
selected cover. Expect 200 with WebP headers only for the published variant, and 404 for the
public original and the variant after unpublication. Also try sending a duplicate ID to reorder,
a focal point outside the range, and a corrupt file. The gallery should stay unchanged.

To inspect reconciliation, restart this isolated backend with
`EXPLORER_PHOTOS_MAINTENANCE=true` using the same media root. With other instances stopped and
all writes drained, `GET http://127.0.0.1:8082/api/management/photo-reconciliation` should return no
missing or orphan entries in a new, healthy acceptance run.

## Development backup and V7 rollout

Perform this only after separate approval. Stop the development backend and any media writers.
Use the normal Compose development PostgreSQL service, verify the host port is **5432**, and verify
the database identity and versions. V1–V6 should be successful and V7 absent. If the identity
or history differs, stop. Record a read-only snapshot of tour IDs, statuses, timestamps, cover IDs
and existing photo IDs, caption, position and references in a private location.

```powershell
docker compose port postgres 5432
docker compose exec -T postgres psql -X -U explorer -d explorer -v ON_ERROR_STOP=1 -c "select current_database(); select version, success from flyway_schema_history order by installed_rank"
$backupName = "explorer-pre-v7-" + (Get-Date -Format 'yyyyMMdd-HHmmss-fff')
$backup = Join-Path 'C:/Projects/explorer-backups' "$backupName.dump"
New-Item -ItemType Directory -Force (Split-Path -Parent $backup) | Out-Null
if (Test-Path -LiteralPath $backup) { throw 'Backup path already exists.' }
docker compose exec -T postgres psql -X -U explorer -d explorer -v ON_ERROR_STOP=1 -Atc "select row_to_json(t) from (select id, publication_status, published_at, cover_photo_id from tour order by id) t; select row_to_json(p) from (select id, tour_id, image_reference, caption, display_order from tour_photo order by id) p" | Set-Content -Encoding utf8 "$backup.rows.jsonl"
if ($LASTEXITCODE) { throw 'Could not record the pre-migration snapshot' }
docker compose exec -T postgres pg_dump -U explorer -d explorer -Fc -f "/tmp/$backupName.dump"
if ($LASTEXITCODE) { throw 'pg_dump failed' }
docker cp "explorer-postgres:/tmp/$backupName.dump" $backup
if ($LASTEXITCODE -or (Get-Item -LiteralPath $backup).Length -le 0) { throw 'Backup copy failed' }
docker cp $backup "explorer-postgres:/tmp/$backupName-verify.dump"
if ($LASTEXITCODE) { throw 'Backup verification copy failed' }
docker compose exec -T postgres pg_restore --list "/tmp/$backupName-verify.dump"
if ($LASTEXITCODE) { throw 'pg_restore could not read the backup' }
```

With writers still stopped, back up any existing media root and legacy media from the same
point in time using the normal private backup procedure. Stop if either backup fails. Check any
shell overrides for datasource or Flyway and keep the verified development JDBC URL. From
`backend`, start `.\mvnw.cmd quarkus:dev` with
`QUARKUS_DATASOURCE_JDBC_URL=jdbc:postgresql://localhost:5432/explorer` and
`QUARKUS_DATASOURCE_DEVSERVICES_ENABLED=false`. The normal Flyway startup should apply V7.
Confirm successful startup and V7 in Flyway history. Compare the saved snapshots and verify
the new columns, focal defaults, and deferred uniqueness constraint in PostgreSQL. Repeat the snapshot query into a separate file and compare the two files with
`Compare-Object (Get-Content "$backup.rows.jsonl") (Get-Content "$backup.after.jsonl")`.
The original metadata should be null on all pre-existing rows and both focal coordinates
should be 0.5. Check the migration and constraints directly.

```powershell
docker compose exec -T postgres psql -X -U explorer -d explorer -v ON_ERROR_STOP=1 -c "select current_database(); select version, success from flyway_schema_history order by installed_rank; select column_name, data_type, column_default from information_schema.columns where table_schema='public' and table_name='tour_photo' order by ordinal_position; select conname, condeferrable, condeferred from pg_constraint where conrelid='public.tour_photo'::regclass order by conname"
```

Reconcile legacy references and missing media before enabling writes. Keep the backups private.
