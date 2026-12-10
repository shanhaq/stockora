# TASK — STOCKORA (Inventory & Expiry Management)

## GOAL
Production-ready native Android app (Kotlin + Jetpack Compose + Material 3) with
Supabase PostgreSQL/Auth/Storage sync, full offline-first Room cache, 15 working
sections, role permissions, barcode scanner, reports (PDF/CSV), notifications.
Repo: https://github.com/shanhaq/stockora — APK via GitHub Actions.

## PLAN (phases, numbered)

- [x] P1 Repo + Gradle/Compose scaffold + CI workflow + design tokens + adaptive icon
- [x] P2 Supabase schema (supabase/schema.sql: 14 tables, FKs, indexes, RLS, triggers)
- [x] P3 UI preview gate (3 design directions → user pick)
- [x] P4 Data layer: Room entities/DAOs (14 tables), DB, converters, seed defaults
- [x] P5 Auth + session: first-run shop/owner setup, PBKDF2 local login, Supabase auth, roles
- [x] P6 App shell: drawer nav (15 sections), theme light/dark, common components (cards, states, chips)
- [x] P7 Products: list/search/filter/CRUD, image (camera/gallery), barcode unique, categories, FEFO-ready
- [x] P8 Suppliers: CRUD, history, totals, returns, search/filter; default supplier per product
- [x] P9 Purchases: multi-item invoice, batch creation, stock IN, idempotency (dup submit guard), history
- [x] P10 Stock ops: IN/OUT/ADJUST/DAMAGE/EXPIRED/COUNT with audit movements, FEFO auto-pick, batch override
- [x] P11 Expiry management: 7/15/30/60/90/expired/no-date buckets, configurable alert periods
- [x] P12 Returns: supplier/damaged/expired returns, batch qty reduction, history
- [x] P13 Barcode scanner: CameraX+MLKit, scan→detail/add, manual entry, duplicate guard
- [x] P14 Alerts + notifications: low stock, expiry, purchases, adjustments, sync failures; actionable
- [x] P15 Dashboard: live aggregates + recents from DB
- [x] P16 Reports: 8 reports, date/category/supplier filters, CSV + PDF export (SAF)
- [x] P17 Users & permissions: owner/manager/staff, configurable perms, device list/logout
- [x] P18 Backup & restore: JSON export/import of full local DB
- [x] P19 Settings: shop profile, currency, expiry alert periods, theme, Supabase config, sync
- [x] P20 Supabase sync engine: push/pull LWW (updated_at), soft deletes, WorkManager + foreground loop
- [ ] P21 QA: role tests, build green, APK install test, README/SETUP docs final

## KEY DECISIONS
- Kotlin 2.0.21, AGP 8.7.3, Gradle 8.9, Compose BOM 2024.10.01, Room 2.6.1 (KSP),
  supabase direct REST via OkHttp (GoTrue/PostgREST), CameraX 1.4.0 + MLKit 17.3.0.
- All timestamps/dates = epoch millis (bigint) for trivial sync; UUID text PKs.
- Soft delete (deleted flag) + updatedAt for LWW sync; per-shop isolation.
- App is offline-first: every feature works with Room; Supabase is sync/auth layer.
- Supabase URL + anon key entered in Settings (never hardcoded).
- First run creates shop + owner locally (PBKDF2 hash); with Supabase configured,
  owner also signs up and cloud rows are created; other devices log in via Supabase.
- FEFO default for OUT; authorized roles may pick batch manually.
- PDF via Android PdfDocument (no heavy deps); CSV via SAF ACTION_CREATE_DOCUMENT.

## NOW
P4-P20 implemented locally and pushed (data, sync, all 15 screens, nav shell,
drawer, theme modes, users/devices, backup, reports with CSV/PDF export).
P21 in progress: compiling via GitHub Actions now — fix any compile errors,
then build+install test the APK, finalize README/SETUP docs.
