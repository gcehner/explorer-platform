# Photo storage and processing

M5.1 provides two backend services. `PhotoStorage` writes, opens and deletes complete photo
bundles. `ImageProcessor` turns a privately staged original into WebP variants. M5.2 connects
these services to the tour photo API and persists photo metadata in the V7 schema.

## Setup

Set the following Quarkus properties or the equivalent environment variables. The first three
are required when processing photos. Use absolute paths.

| Property | Environment variable | Default |
| --- | --- | --- |
| `explorer.photos.storage-root` | `EXPLORER_PHOTOS_STORAGE_ROOT` | Required private, existing directory |
| `explorer.photos.magick-executable` | `EXPLORER_PHOTOS_MAGICK_EXECUTABLE` | Required path to `magick.exe` or `magick` |
| `explorer.photos.srgb-profile` | `EXPLORER_PHOTOS_SRGB_PROFILE` | Required trusted sRGB ICC file |
| `explorer.photos.max-original-bytes` | `EXPLORER_PHOTOS_MAX_ORIGINAL_BYTES` | 31,457,280 bytes (30 MiB) |
| `explorer.photos.max-pixels` | `EXPLORER_PHOTOS_MAX_PIXELS` | 50,000,000 pixels |
| `explorer.photos.max-concurrent` | `EXPLORER_PHOTOS_MAX_CONCURRENT` | 1 per JVM, excess requests refused immediately |
| `explorer.photos.process-timeout` | `EXPLORER_PHOTOS_PROCESS_TIMEOUT` | PT90S per subprocess |
| `explorer.photos.webp-quality` | `EXPLORER_PHOTOS_WEBP_QUALITY` | 85 |

Use Java 21 and ImageMagick **7.1.2-37 Q16-HDRI** as the initial tested baseline. Install the
portable build in a directory controlled by the operator. Supply a trusted standard sRGB ICC
profile, such as the profile accompanying the validated setup. On Windows x64, keep the portable
distribution's DLLs alongside `magick.exe`. The tested Linux x64 build is the glibc portable
archive and requires a compatible glibc and `libgomp.so.1` (Debian/Ubuntu package `libgomp1`).
Use a build with LCMS, libheif and an HEVC decoder, libjpeg, libpng, and libwebp. The baseline
reported libheif 1.23.7, libjpeg-turbo 3.2.1, libpng 1.6.59, and libwebp 1.6.0 on Windows.
Check `magick -version` and `magick -list format` in the deployment. The service validates codec
capabilities and policy discovery on first use. A system-wide install and PATH changes are unnecessary.

Use a filesystem that supports atomic directory rename. On Windows, an example root is
`C:/Projects/explorer-media`. Keep the root outside the checkout and all web roots, including
frontend `public/`. Grant access to the service account and the backup operator only. Keep the
native binary, its libraries and plugins, and the ICC file read-only for the service.

## Image contract

Accepted inputs are single still JPEG, PNG, WebP, and HEVC-coded HEIC/HEIF. Format comes from
container inspection and the native decoder. The HEIF path selects the designated primary still,
including tiled images, and allows auxiliary images and embedded thumbnails. Container
rotation/mirroring takes precedence over EXIF, which is used once when applicable. Display P3
and other supported SDR profiles are converted to sRGB before stripping metadata. The web
variants use the SDR primary of an iPhone HEIC that carries an HDR gain map. The original retains
the gain map, embedded profile, EXIF, GPS, and all other original bytes.

PQ/HLG primaries and HEIF with ambiguous color metadata are rejected. The tested ICC path for HEIF
covers SDR matrix RGB profiles with the standard sRGB transfer curve, including Display P3.
Animated images, timed HEIF sequences, unsupported bursts, RAW/DNG and Live Photo video are rejected.

| File | Maximum longest edge |
| --- | --- |
| `large.webp` | 2560 px |
| `medium.webp` | 1600 px |
| `thumbnail.webp` | 480 px |

All variants preserve aspect ratio and transparency, with no upscaling or cropping. Private
metadata is stripped. The complete bundle contains one `original.<validated-extension>`
(`jpg`, `png`, `webp`, `heic`, or `heif`) and exactly three WebPs. A diagnostic PNG is used only
during photo validation.

## Storage, recovery and protection

A bundle key is `tours/<positive-tour-id>/<server-generated-uuid>`, using forward slashes.
Clients supply neither file names nor identifiers. Work and deletion staging live in a private
`.staging` directory on the same filesystem. The service checks bundle completeness before
an atomic rename makes it visible. Deletion first renames a complete bundle back into staging.
The service rejects redirecting directories and symlink leaves. Treat filesystem permissions as
part of this boundary. Other users and processes must lack write access to this tree.

Upload writes the bundle before the short transaction takes a tour row lock and inserts the
photo. When the transaction manager reports a rollback, the service reacquires the tour
lock in a fresh transaction and checks that no managed row owns the bundle before deleting it.
This also covers a failure at commit. Uncertain outcomes retain the bundle and log its key.
Deletion commits cover and gallery
changes first and then removes the physical bundle. A post-commit cleanup failure logs the
key and reports that the record was removed. Legacy references stay in the database with
null original metadata. They are never used as filesystem keys. V7 defers gallery position
uniqueness to commit so a reorder can safely swap positions.

For a read-only reconciliation report, stop all other backend instances, let any photo
requests finish, and restart the remaining trusted local instance with
`EXPLORER_PHOTOS_MAINTENANCE=true`. That setting pauses photo writes on the instance and
enables `GET /api/management/photo-reconciliation`. The report lists records whose bundles
are missing or incomplete, complete unreferenced bundles and legacy photo IDs. Staging
entries are reported only after 24 hours. Drain all writers before checking any unreferenced
bundle, including files finalized by uploads that have yet to commit. Reconciliation never
deletes media. Restore normal configuration after inspection.

Back up the database and complete media tree from a consistent point in time and verify
references after restoration. Keep backups private. Atomic rename governs visibility and
does not guarantee persistence through a power loss.


The bundled ImageMagick policy limits coders, disables external delegates and file indirection,
and sets 12,000-pixel per-axis limits, a 50 MP pixel-cache area threshold, 1 GiB memory and map
limits, a 1.5 GiB disk cache limit, two threads, 32 images in a native list and 90 seconds of native
runtime. Java also bounds upload size, probed pixels, concurrent work, subprocess time and captured
output (32 KiB). Temporary files use the private staging tree. For deployment, use OS-enforced
egress denial for the image process, CPU/memory/disk limits, and low-privilege filesystem access.
Native codec allocations can fall outside ImageMagick's cache limits. Quarkus REST spools
multipart files to disk, deletes them at response end, and caps the total body at 32 MiB,
including multipart overhead. The service checks the per-file limit before processing,
and storage enforces it while copying. Keep the Quarkus upload directory private and
budget disk space for simultaneous HTTP uploads separately from native processing slots.
Set proxy/client request timeouts for upload transfer and synchronous processing. Processing
may take tens of seconds, and successive native commands each have their own timeout.
Keep uploads tightly rate-limited at the local network boundary pending authentication.

Before production, review the exact resolved native dependency SBOM for updates and advisories,
especially ImageMagick, libheif, the HEVC decoder, libwebp and libpng. Revalidate replacement builds
with the same fixtures. Review libheif's LGPL and all bundled library redistribution requirements
and obtain a deployment-specific review of HEVC patent terms.
[ImageMagick advisories](https://github.com/ImageMagick/ImageMagick/security/advisories) ·
[libheif advisories](https://github.com/strukturag/libheif/security/advisories) ·
[libheif licensing](https://github.com/strukturag/libheif#license) ·
[HEVC/VVC patent pool](https://www.via-la.com/licensing-programs/hevc-vvc/)

## Native verification

Compile the tests from `backend` with `mvnw.cmd test-compile` on Windows or
`./mvnw test-compile` on Linux. Download the CC0 fixture set from
[heic.fyi](https://heic.fyi/heic-sample-files), check its supplied SHA-256 manifest, and extract
it outside the repository. Raster controls are generated as part of this test. Use the same
native build and profile configured for the service. Run from `backend`.

Windows CMD

```bat
java -Djava.awt.headless=true -cp "target\test-classes;target\classes" com.gregisoft.explorer.tour.photo.PhotoNativeChecks "C:\path\to\magick.exe" "C:\path\to\srgb.icc" "C:\path\to\heic-fyi-sample-files"
```

Linux

```sh
java -Djava.awt.headless=true -cp target/test-classes:target/classes com.gregisoft.explorer.tour.photo.PhotoNativeChecks /absolute/path/magick /absolute/path/srgb.icc /absolute/path/heic-fyi-sample-files
```

An optional fourth argument points to a directory of local private photographs. The check reads
the originals and processes copies sequentially in temporary storage. It never uploads photos.

## Future focal point

M5.2 persists and exposes normalized `focalPointX` and `focalPointY` across persistence, API and
the editor, with coordinates in `0.0–1.0` and a default of `0.5` for each axis. The client
uses them to position crops for each aspect ratio. Changing the focal point does not regenerate
variants or change the original.
