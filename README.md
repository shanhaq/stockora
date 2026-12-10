# STOCKORA — Inventory & Expiry Management

Production-grade native Android app for shop inventory: products, batch-wise
stock, suppliers, purchases, expiry tracking, barcode scanning, returns,
reports and multi-device sync.

**Stack:** Kotlin · Jetpack Compose · Material 3 · Room (offline-first) ·
Supabase (PostgreSQL + Auth + Storage) · CameraX + ML Kit barcode scanning ·
WorkManager sync.

## Features (all connected to the real database)

| Section | What works |
|---|---|
| Dashboard | Live totals: products, stock units, low stock, expiring, expired, suppliers, recent purchases/movements |
| Products | Add / edit / view / search / filter / delete, image (camera or gallery), barcode (unique), SKU, category, MRP, unit, min stock, default supplier, active toggle |
| Add Product | Full validated form, duplicate barcode guard, scan-to-fill |
| Stock Management | IN / OUT / ADJUST / DAMAGE / EXPIRED / COUNT, FEFO batch auto-pick, manual batch choice, every change writes an audit movement |
| Purchase Records | Multi-item invoices → creates batches, increases stock, blocks duplicate invoice numbers |
| Suppliers | Create / edit / delete with confirmation and search, default supplier on products, supplier-linked purchases and returns |
| Expiry Management | 7 / 15 / 30 / 60 / 90 days, expired, no-expiry buckets; alert periods configurable |
| Barcode Scanner | CameraX + ML Kit; existing product → detail, new → add form; manual entry; duplicate prevention |
| Stock Alerts | Low stock, expiring, expired lists with actions |
| Returns | Return to supplier / damaged / expired, reduces batch remaining qty, full history |
| Reports | Date-range analytics (purchases, stock value, units in/out, low stock, expired), purchase register CSV, movement history CSV, inventory PDF, audit activity |
| Notifications | Expiry, expired, low stock, purchases, adjustments, failed sync — tap opens record |
| Users & Permissions | Owner / Manager / Staff, configurable permission flags, active toggle, device list + remote logout |
| Backup & Restore | Full local JSON export / import (SAF — no storage permission needed) |
| Settings | Shop profile, currency, expiry alert days, theme, Supabase URL/key, sync controls |

## 1. Create the Supabase project

1. https://supabase.com/dashboard → **New project** (free tier is fine).
2. Open **SQL Editor** → **New query** → paste the whole
   [`supabase/schema.sql`](supabase/schema.sql) → **Run**. It creates all 14
   tables, indexes, triggers and Row Level Security policies.
3. **Authentication → Providers → Email**: keep enabled. For quick testing
   turn **Confirm email** off (Authentication → Settings), so signup works
   instantly. Production: leave it on and confirm via email.
4. **Project Settings → API**: copy the **Project URL** and the
   **anon public** key.

## 2. Build the APK

GitHub Actions builds it in the cloud — the phone is not used for the build.

- Every push to `main` produces a release:
  `https://github.com/shanhaq/stockora/releases` → latest →
  `app-debug.apk`.
- Or run the **Build APK** workflow manually (Actions → Build APK → Run).

Install the APK on each device (allow "install unknown apps" once).

## 3. Connect the app

1. Open the APK → first launch shows **Create your shop**.
2. Enter shop name, your name, email and a password (min 8 chars). This
   creates the owner account (PBKDF2-hashed locally — no hardcoded logins).
3. Go to **Settings → Cloud sync**. Paste the Project URL and anon key, tap
   **Save keys**, then **Sync now**.
4. Tap **Sync now**. The shop, owner profile, categories and all local data
   are pushed to your Supabase project.
5. On a second device: install the app → **Sign in** with the same
   email/password (when Supabase keys are set, login goes through the cloud
   automatically) → data syncs down. Each device registers itself under
   **Team & devices**; the owner can sign a device out remotely.

> Without Supabase the app is fully functional offline on one device —
> sync simply stays disabled until keys are entered.

## 4. Roles & permissions

- **Owner** — everything.
- **Manager** — inventory + suppliers + purchases by default; owner can toggle
  individual permissions.
- **Staff** — only the permission flags the owner grants
  (`manage_products`, `manage_stock`, `manage_purchases`, `manage_suppliers`,
  `manage_returns`, `view_reports`, `manage_users`).

Enforced in the UI and in PostgreSQL RLS policies.

## Project layout

```
app/src/main/java/com/zyvo/stockora/
  data/        Room entities, DAOs, database, repository
  sync/        Supabase client, auth, sync engine, workers
  ui/          theme, shell, 15 feature screens, shared components
  util/        CSV/PDF export, hashing, formatting, notifications
supabase/schema.sql   complete server schema + RLS
```

## Notes & guarantees

- **Offline-first:** Room is the source of truth; every screen works with no
  network. Supabase sync is last-write-wins on `updated_at` with soft deletes.
- **No fake data:** the app seeds only empty categories the user can rename;
  every number on the dashboard is a real SQL aggregate locally.
- **FEFO:** stock-out automatically consumes the earliest-expiry batch; an
  authorized user can override the batch.
- **Duplicate protection:** barcode unique per shop, invoice number unique per
  shop, purchase save guarded against double taps.
- **Expired stock is never deleted** automatically — it stays visible with an
  EXPIRED badge.

## Build environment

AGP 8.7.3 · Kotlin 2.0.21 · Gradle 8.9 · compileSdk 35 · minSdk 26.
