# EditsProCam Web Portal

Next.js 15 (App Router). Deploy to Vercel with root directory `web-portal`.

## Env (see `.env.example`)
| Var | Required | Purpose |
|-----|----------|---------|
| `GITHUB_REPO` | yes | `owner/repo` hosting the releases |
| `GITHUB_TOKEN` | no | higher GitHub API rate limit |
| `PORTAL_PIN` | yes for `/scripts` | PIN for Script Hub; Android sends `Authorization: Bearer <PIN>` |
| `KV_REST_API_URL`, `KV_REST_API_TOKEN` | prod | Vercel KV / Upstash Redis REST. Without them scripts use `.data/scripts.json` (dev only; Vercel disk is read-only) |

## Run
```
npm install
cp .env.example .env.local
npm run dev
```

## Routes
- `/` latest APK download + QR + history
- `/api/latest.json` `{versionCode, versionName, apkUrl, changelog, publishedAt}`; `versionCode = major*10000 + minor*100 + patch` from tag
- `/scripts` PIN-protected editor
- `GET/POST /api/scripts`, `DELETE /api/scripts/:id` (cookie or Bearer PIN)

## Vercel
Import the repo, set Root Directory to `web-portal`, add env vars above. Add an Upstash/Vercel KV integration for persistent scripts.
