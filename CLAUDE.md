# EditsProCam monorepo

Instagram-Edits-style camera + teleprompter + fast timeline editor for Android, plus a Vercel web portal and a tag-triggered release pipeline.

## Layout
- `android-app/` Kotlin, Compose M3, CameraX + Camera2Interop, Media3 Transformer, Room, Ktor CIO, OkHttp.
  - `camera/` CapsReader (Camera2/CameraX capability queries), CameraEngine (bind/record/manual controls), Models
  - `data/` Room (projects, clips, scripts) · `editor/` TClip model, Waveform, Exporter (Transformer), MediaSaver
  - `net/` Updater, ScriptSync, TransferServer (Ktor, LAN), Wifi (IP + QR)
  - `ui/` CameraScreen, Teleprompter, TimelineScreen, Dialogs, Theme · `MainViewModel.kt` is the single state holder
- `web-portal/` Next.js 15 App Router, Tailwind 3. `/` release hub, `/api/latest.json`, `/scripts` + `/api/scripts` (PIN).
- `.github/workflows/release.yml` builds and publishes the signed APK on `v*` tags.

## Commands
- Portal: `cd web-portal && npm install && npm run dev | npm run build`
- Android (needs Android SDK + Gradle 8.11; no wrapper is committed, run `gradle wrapper --gradle-version 8.10.2` once in `android-app/`):
  `gradle assembleDebug`, `gradle assembleRelease -PVERSION_NAME=1.2.3 -PVERSION_CODE=10203`
- Release: `git tag v1.2.3 && git push origin v1.2.3`

## Contracts that must stay in sync
- **versionCode** = `major*10000 + minor*100 + patch` of the tag. Implemented in `web-portal/lib/github.ts#versionCodeFromTag` and in release.yml. Change both together.
- `/api/latest.json` shape `{versionCode, versionName, apkUrl, changelog, publishedAt}` is parsed by `net/Updater.kt#UpdateInfo`.
- `/api/scripts` returns `{scripts:[{id,title,body,updatedAt}]}`, parsed by `net/ScriptSync.kt`. Auth = cookie or `Authorization: Bearer <PORTAL_PIN>`.
- `PORTAL_BASE_URL` is a BuildConfig field: Gradle prop, `local.properties`, or env var (CI uses repo variable `PORTAL_BASE_URL`).
- Release signing reads env `KEYSTORE_FILE`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`; missing keystore falls back to the debug key.

## Conventions
- Theme: OLED `#0A0A0C`, glass surface `#141418` @82% + 1dp white@12% border, accent `#FF2A6D` (`ui/Theme.kt`, `web-portal/tailwind.config.ts`).
- Camera options are never hardcoded as supported: derive from `CapsReader`; disable only what the sensor/CameraX reports unsupported.
- Takes live in `getExternalFilesDir(Movies)/takes`, exports in `/exports`; gallery copies go to `Movies/EditsProCam` via `MediaSaver`.
- Kotlin: one `MainViewModel`, StateFlow for state, Compose only for UI. Portal: TypeScript strict, server components by default.
- Never commit keystores, `.env*`, `local.properties`.

## Known limits
- CameraX 1.4 has no `Quality` for 1440p/8K: detected from Camera2 but chips stay disabled (needs a raw Camera2+MediaCodec path).
- Recording "speed" is stored per clip and applied in the editor/export, not at capture time.
- USB mic routes automatically when plugged; Bluetooth mic uses `setCommunicationDevice`/SCO.
- Wi-Fi server runs only while the app is alive (no foreground service).
- Android project was written without an SDK available: first `gradle assembleDebug` may surface compile fixes.
