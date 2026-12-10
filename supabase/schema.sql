-- ============================================================================
-- STOCKORA — Supabase PostgreSQL schema
-- Run this whole file in Supabase Studio → SQL Editor → New query → Run.
-- Conventions:
--   * All ids are UUID (text in the app), all dates/timestamps are BIGINT
--     epoch milliseconds (device-local midnight UTC for dates) so offline
--     sync is a plain last-write-wins on updated_at.
--   * Soft delete: deleted = true; rows are never physically removed.
--   * Every table carries shop_id; RLS isolates shops from each other.
-- ============================================================================

create extension if not exists pgcrypto;

-- ---------------------------------------------------------------------------
-- shops
-- ---------------------------------------------------------------------------
create table if not exists public.shops (
  id          uuid primary key default gen_random_uuid(),
  name        text not null,
  owner_name  text,
  address     text,
  phone       text,
  currency    text not null default 'PKR',
  created_at  bigint not null default (extract(epoch from now()) * 1000)::bigint,
  updated_at  bigint not null default (extract(epoch from now()) * 1000)::bigint,
  deleted     boolean not null default false
);

-- ---------------------------------------------------------------------------
-- profiles (= app "users" table; 1 row per auth.users row)
-- ---------------------------------------------------------------------------
create table if not exists public.profiles (
  id          uuid primary key references auth.users(id) on delete cascade,
  shop_id     uuid references public.shops(id),
  full_name   text not null default '',
  email       text not null default '',
  role        text not null default 'STAFF' check (role in ('OWNER','MANAGER','STAFF')),
  permissions jsonb not null default '[]'::jsonb,
  active      boolean not null default true,
  created_at  bigint not null default (extract(epoch from now()) * 1000)::bigint,
  updated_at  bigint not null default (extract(epoch from now()) * 1000)::bigint,
  deleted     boolean not null default false
);

create index if not exists idx_profiles_shop on public.profiles(shop_id);

-- compatibility view so the schema exposes a `users` relation too
create or replace view public.users
  with (security_invoker = true)
  as select * from public.profiles;

-- ---------------------------------------------------------------------------
-- user_roles (role assignments; kept in sync with profiles.role)
-- ---------------------------------------------------------------------------
create table if not exists public.user_roles (
  id         uuid primary key default gen_random_uuid(),
  shop_id    uuid not null references public.shops(id),
  user_id    uuid not null references auth.users(id) on delete cascade,
  role       text not null check (role in ('OWNER','MANAGER','STAFF')),
  created_at bigint not null default (extract(epoch from now()) * 1000)::bigint,
  updated_at bigint not null default (extract(epoch from now()) * 1000)::bigint,
  deleted    boolean not null default false,
  unique (shop_id, user_id)
);

-- ---------------------------------------------------------------------------
-- devices
-- ---------------------------------------------------------------------------
create table if not exists public.devices (
  id           uuid primary key default gen_random_uuid(),
  shop_id      uuid not null references public.shops(id),
  user_id      uuid not null references auth.users(id) on delete cascade,
  device_name  text not null default '',
  platform     text not null default 'android',
  last_seen_at bigint not null default (extract(epoch from now()) * 1000)::bigint,
  is_active    boolean not null default true,
  created_at   bigint not null default (extract(epoch from now()) * 1000)::bigint,
  updated_at   bigint not null default (extract(epoch from now()) * 1000)::bigint,
  deleted      boolean not null default false
);

create index if not exists idx_devices_shop on public.devices(shop_id);
create index if not exists idx_devices_user on public.devices(user_id);

-- ---------------------------------------------------------------------------
-- categories
-- ---------------------------------------------------------------------------
create table if not exists public.categories (
  id         uuid primary key default gen_random_uuid(),
  shop_id    uuid not null references public.shops(id),
  name       text not null,
  created_at bigint not null default (extract(epoch from now()) * 1000)::bigint,
  updated_at bigint not null default (extract(epoch from now()) * 1000)::bigint,
  deleted    boolean not null default false,
  unique (shop_id, name)
);

-- ---------------------------------------------------------------------------
-- suppliers
-- ---------------------------------------------------------------------------
create table if not exists public.suppliers (
  id         uuid primary key default gen_random_uuid(),
  shop_id    uuid not null references public.shops(id),
  name       text not null,
  company    text default '',
  phone      text default '',
  address    text default '',
  email      text default '',
  notes      text default '',
  created_at bigint not null default (extract(epoch from now()) * 1000)::bigint,
  updated_at bigint not null default (extract(epoch from now()) * 1000)::bigint,
  deleted    boolean not null default false
);

create index if not exists idx_suppliers_shop on public.suppliers(shop_id);

-- ---------------------------------------------------------------------------
-- products
-- ---------------------------------------------------------------------------
create table if not exists public.products (
  id                  uuid primary key default gen_random_uuid(),
  shop_id             uuid not null references public.shops(id),
  name                text not null,
  image_url           text,
  barcode             text,
  sku                 text,
  brand               text default '',
  category_id         uuid references public.categories(id),
  mrp                 numeric(14,2) not null default 0 check (mrp >= 0),
  unit                text not null default 'pcs',
  stock_qty           numeric(14,2) not null default 0 check (stock_qty >= 0),
  min_stock           numeric(14,2) not null default 0 check (min_stock >= 0),
  default_supplier_id uuid references public.suppliers(id),
  description         text default '',
  active              boolean not null default true,
  created_at          bigint not null default (extract(epoch from now()) * 1000)::bigint,
  updated_at          bigint not null default (extract(epoch from now()) * 1000)::bigint,
  deleted             boolean not null default false
);

create index if not exists idx_products_shop on public.products(shop_id);
create index if not exists idx_products_name on public.products(shop_id, lower(name));
create unique index if not exists uq_products_barcode on public.products(shop_id, barcode)
  where barcode is not null and barcode <> '' and deleted = false;
create unique index if not exists uq_products_sku on public.products(shop_id, sku)
  where sku is not null and sku <> '' and deleted = false;

-- ---------------------------------------------------------------------------
-- purchase_invoices
-- ---------------------------------------------------------------------------
create table if not exists public.purchase_invoices (
  id            uuid primary key default gen_random_uuid(),
  shop_id       uuid not null references public.shops(id),
  supplier_id   uuid references public.suppliers(id),
  invoice_no    text not null,
  purchase_date bigint not null,
  notes         text default '',
  total_amount  numeric(14,2) not null default 0 check (total_amount >= 0),
  created_by    uuid references auth.users(id),
  created_at    bigint not null default (extract(epoch from now()) * 1000)::bigint,
  updated_at    bigint not null default (extract(epoch from now()) * 1000)::bigint,
  deleted       boolean not null default false,
  unique (shop_id, invoice_no)
);

create index if not exists idx_invoices_shop_date on public.purchase_invoices(shop_id, purchase_date desc);

-- ---------------------------------------------------------------------------
-- purchase_items
-- ---------------------------------------------------------------------------
create table if not exists public.purchase_items (
  id          uuid primary key default gen_random_uuid(),
  shop_id     uuid not null references public.shops(id),
  invoice_id  uuid not null references public.purchase_invoices(id) on delete cascade,
  product_id  uuid not null references public.products(id),
  quantity    numeric(14,2) not null check (quantity > 0),
  batch_no    text not null,
  expiry_date bigint,
  mrp         numeric(14,2) not null default 0 check (mrp >= 0),
  notes       text default '',
  created_at  bigint not null default (extract(epoch from now()) * 1000)::bigint,
  updated_at  bigint not null default (extract(epoch from now()) * 1000)::bigint,
  deleted     boolean not null default false
);

create index if not exists idx_purchase_items_invoice on public.purchase_items(invoice_id);
create index if not exists idx_purchase_items_product on public.purchase_items(shop_id, product_id);

-- ---------------------------------------------------------------------------
-- inventory_batches (never overwritten; one row per received batch)
-- ---------------------------------------------------------------------------
create table if not exists public.inventory_batches (
  id                 uuid primary key default gen_random_uuid(),
  shop_id            uuid not null references public.shops(id),
  product_id         uuid not null references public.products(id),
  supplier_id        uuid references public.suppliers(id),
  batch_no           text not null,
  purchase_date      bigint not null,
  quantity_received  numeric(14,2) not null check (quantity_received > 0),
  quantity_remaining numeric(14,2) not null check (quantity_remaining >= 0),
  expiry_date        bigint,
  mrp                numeric(14,2) not null default 0 check (mrp >= 0),
  invoice_no         text default '',
  notes              text default '',
  created_at         bigint not null default (extract(epoch from now()) * 1000)::bigint,
  updated_at         bigint not null default (extract(epoch from now()) * 1000)::bigint,
  deleted            boolean not null default false
);

create index if not exists idx_batches_shop_product on public.inventory_batches(shop_id, product_id);
create index if not exists idx_batches_expiry on public.inventory_batches(shop_id, expiry_date)
  where deleted = false and quantity_remaining > 0;

-- ---------------------------------------------------------------------------
-- stock_movements (audit of every stock change; quantity is signed)
-- ---------------------------------------------------------------------------
create table if not exists public.stock_movements (
  id           uuid primary key default gen_random_uuid(),
  shop_id      uuid not null references public.shops(id),
  product_id   uuid not null references public.products(id),
  batch_id     uuid references public.inventory_batches(id),
  type         text not null check (type in
                 ('PURCHASE','IN','OUT','ADJUST','DAMAGE','EXPIRED','COUNT','RETURN')),
  quantity     numeric(14,2) not null check (quantity <> 0),
  reference_id text default '',
  note         text default '',
  user_id      uuid references auth.users(id),
  created_at   bigint not null default (extract(epoch from now()) * 1000)::bigint,
  updated_at   bigint not null default (extract(epoch from now()) * 1000)::bigint,
  deleted      boolean not null default false
);

create index if not exists idx_movements_shop_date on public.stock_movements(shop_id, created_at desc);
create index if not exists idx_movements_product on public.stock_movements(shop_id, product_id);

-- ---------------------------------------------------------------------------
-- supplier_returns
-- ---------------------------------------------------------------------------
create table if not exists public.supplier_returns (
  id          uuid primary key default gen_random_uuid(),
  shop_id     uuid not null references public.shops(id),
  supplier_id uuid references public.suppliers(id),
  product_id  uuid not null references public.products(id),
  batch_id    uuid not null references public.inventory_batches(id),
  quantity    numeric(14,2) not null check (quantity > 0),
  return_date bigint not null,
  reason      text not null default 'RETURN_TO_SUPPLIER'
                check (reason in ('RETURN_TO_SUPPLIER','DAMAGED','EXPIRED')),
  note        text default '',
  user_id     uuid references auth.users(id),
  created_at  bigint not null default (extract(epoch from now()) * 1000)::bigint,
  updated_at  bigint not null default (extract(epoch from now()) * 1000)::bigint,
  deleted     boolean not null default false
);

create index if not exists idx_returns_shop_date on public.supplier_returns(shop_id, return_date desc);

-- ---------------------------------------------------------------------------
-- notifications
-- ---------------------------------------------------------------------------
create table if not exists public.notifications (
  id             uuid primary key default gen_random_uuid(),
  shop_id        uuid not null references public.shops(id),
  user_id        uuid references auth.users(id),
  type           text not null check (type in
                   ('EXPIRY','EXPIRED','LOW_STOCK','PURCHASE','ADJUSTMENT','SYNC_FAILED','SYSTEM')),
  title          text not null,
  body           text not null default '',
  reference_type text default '',
  reference_id   text default '',
  is_read        boolean not null default false,
  created_at     bigint not null default (extract(epoch from now()) * 1000)::bigint,
  updated_at     bigint not null default (extract(epoch from now()) * 1000)::bigint,
  deleted        boolean not null default false
);

create index if not exists idx_notifications_shop on public.notifications(shop_id, created_at desc);

-- ---------------------------------------------------------------------------
-- audit_logs
-- ---------------------------------------------------------------------------
create table if not exists public.audit_logs (
  id         uuid primary key default gen_random_uuid(),
  shop_id    uuid not null references public.shops(id),
  user_id    uuid references auth.users(id),
  action     text not null,
  entity     text not null default '',
  entity_id  text not null default '',
  details    jsonb not null default '{}'::jsonb,
  created_at bigint not null default (extract(epoch from now()) * 1000)::bigint,
  updated_at bigint not null default (extract(epoch from now()) * 1000)::bigint,
  deleted    boolean not null default false
);

create index if not exists idx_audit_shop on public.audit_logs(shop_id, created_at desc);

-- ============================================================================
-- Helper functions (SECURITY DEFINER so they bypass RLS recursion)
-- ============================================================================
create or replace function public.current_shop_id()
returns uuid
language sql stable security definer
set search_path = public
as $$
  select shop_id from public.profiles
  where id = auth.uid() and deleted = false
  limit 1
$$;

create or replace function public.current_role()
returns text
language sql stable security definer
set search_path = public
as $$
  select role from public.profiles
  where id = auth.uid() and deleted = false
  limit 1
$$;

create or replace function public.has_permission(p text)
returns boolean
language sql stable security definer
set search_path = public
as $$
  select case
    when public.current_role() = 'OWNER' then true
    else coalesce(
      (select permissions ? p from public.profiles
        where id = auth.uid() and deleted = false limit 1),
      false)
  end
$$;

-- updated_at maintenance
create or replace function public.set_updated_at()
returns trigger language plpgsql as $$
begin
  new.updated_at := (extract(epoch from now()) * 1000)::bigint;
  return new;
end $$;

do $$
declare t text;
begin
  foreach t in array array[
    'shops','profiles','user_roles','devices','categories','suppliers','products',
    'purchase_invoices','purchase_items','inventory_batches','stock_movements',
    'supplier_returns','notifications','audit_logs'
  ] loop
    execute format('drop trigger if exists trg_%1$s_updated on public.%1$s', t);
    execute format(
      'create trigger trg_%1$s_updated before update on public.%1$s
         for each row execute function public.set_updated_at()', t);
  end loop;
end $$;

-- ============================================================================
-- Row Level Security
-- ============================================================================
alter table public.shops             enable row level security;
alter table public.profiles          enable row level security;
alter table public.user_roles        enable row level security;
alter table public.devices           enable row level security;
alter table public.categories        enable row level security;
alter table public.suppliers         enable row level security;
alter table public.products          enable row level security;
alter table public.purchase_invoices enable row level security;
alter table public.purchase_items    enable row level security;
alter table public.inventory_batches enable row level security;
alter table public.stock_movements   enable row level security;
alter table public.supplier_returns  enable row level security;
alter table public.notifications     enable row level security;
alter table public.audit_logs        enable row level security;

-- shops ---------------------------------------------------------------------
drop policy if exists shops_select on public.shops;
create policy shops_select on public.shops for select
  using (id = public.current_shop_id());

drop policy if exists shops_insert on public.shops;
create policy shops_insert on public.shops for insert
  with check (auth.uid() is not null);

drop policy if exists shops_update on public.shops;
create policy shops_update on public.shops for update
  using (id = public.current_shop_id() and public.current_role() = 'OWNER');

-- profiles ------------------------------------------------------------------
drop policy if exists profiles_select on public.profiles;
create policy profiles_select on public.profiles for select
  using (id = auth.uid() or shop_id = public.current_shop_id());

drop policy if exists profiles_insert on public.profiles;
create policy profiles_insert on public.profiles for insert
  with check (
    id = auth.uid()
    or (shop_id = public.current_shop_id() and public.current_role() = 'OWNER')
  );

drop policy if exists profiles_update on public.profiles;
create policy profiles_update on public.profiles for update
  using (
    id = auth.uid()
    or (shop_id = public.current_shop_id() and public.current_role() in ('OWNER','MANAGER'))
  );

drop policy if exists profiles_delete on public.profiles;
create policy profiles_delete on public.profiles for delete
  using (shop_id = public.current_shop_id() and public.current_role() = 'OWNER');

-- user_roles ----------------------------------------------------------------
drop policy if exists user_roles_all on public.user_roles;
create policy user_roles_all on public.user_roles for all
  using (shop_id = public.current_shop_id())
  with check (shop_id = public.current_shop_id());

-- devices -------------------------------------------------------------------
drop policy if exists devices_select on public.devices;
create policy devices_select on public.devices for select
  using (shop_id = public.current_shop_id()
         and (user_id = auth.uid() or public.current_role() in ('OWNER','MANAGER')));

drop policy if exists devices_write on public.devices;
create policy devices_write on public.devices for insert
  with check (shop_id = public.current_shop_id() and user_id = auth.uid());

drop policy if exists devices_update on public.devices;
create policy devices_update on public.devices for update
  using (shop_id = public.current_shop_id()
         and (user_id = auth.uid() or public.current_role() in ('OWNER','MANAGER')));

-- categories ----------------------------------------------------------------
drop policy if exists categories_all on public.categories;
create policy categories_all on public.categories for all
  using (shop_id = public.current_shop_id())
  with check (shop_id = public.current_shop_id());

-- suppliers -----------------------------------------------------------------
drop policy if exists suppliers_read on public.suppliers;
create policy suppliers_read on public.suppliers for select
  using (shop_id = public.current_shop_id());

drop policy if exists suppliers_write on public.suppliers;
create policy suppliers_write on public.suppliers for all
  using (shop_id = public.current_shop_id()
         and (public.current_role() in ('OWNER','MANAGER') or public.has_permission('manage_suppliers')))
  with check (shop_id = public.current_shop_id()
         and (public.current_role() in ('OWNER','MANAGER') or public.has_permission('manage_suppliers')));

-- products ------------------------------------------------------------------
drop policy if exists products_read on public.products;
create policy products_read on public.products for select
  using (shop_id = public.current_shop_id());

drop policy if exists products_write on public.products;
create policy products_write on public.products for all
  using (shop_id = public.current_shop_id()
         and (public.current_role() in ('OWNER','MANAGER') or public.has_permission('manage_products')))
  with check (shop_id = public.current_shop_id()
         and (public.current_role() in ('OWNER','MANAGER') or public.has_permission('manage_products')));

-- purchases -----------------------------------------------------------------
drop policy if exists invoices_read on public.purchase_invoices;
create policy invoices_read on public.purchase_invoices for select
  using (shop_id = public.current_shop_id());

drop policy if exists invoices_write on public.purchase_invoices;
create policy invoices_write on public.purchase_invoices for all
  using (shop_id = public.current_shop_id()
         and (public.current_role() in ('OWNER','MANAGER') or public.has_permission('manage_purchases')))
  with check (shop_id = public.current_shop_id()
         and (public.current_role() in ('OWNER','MANAGER') or public.has_permission('manage_purchases')));

drop policy if exists purchase_items_read on public.purchase_items;
create policy purchase_items_read on public.purchase_items for select
  using (shop_id = public.current_shop_id());

drop policy if exists purchase_items_write on public.purchase_items;
create policy purchase_items_write on public.purchase_items for all
  using (shop_id = public.current_shop_id()
         and (public.current_role() in ('OWNER','MANAGER') or public.has_permission('manage_purchases')))
  with check (shop_id = public.current_shop_id()
         and (public.current_role() in ('OWNER','MANAGER') or public.has_permission('manage_purchases')));

-- batches -------------------------------------------------------------------
drop policy if exists batches_read on public.inventory_batches;
create policy batches_read on public.inventory_batches for select
  using (shop_id = public.current_shop_id());

drop policy if exists batches_write on public.inventory_batches;
create policy batches_write on public.inventory_batches for all
  using (shop_id = public.current_shop_id()
         and (public.current_role() in ('OWNER','MANAGER')
              or public.has_permission('manage_stock') or public.has_permission('manage_purchases')))
  with check (shop_id = public.current_shop_id()
         and (public.current_role() in ('OWNER','MANAGER')
              or public.has_permission('manage_stock') or public.has_permission('manage_purchases')));

-- stock movements -----------------------------------------------------------
drop policy if exists movements_read on public.stock_movements;
create policy movements_read on public.stock_movements for select
  using (shop_id = public.current_shop_id());

drop policy if exists movements_write on public.stock_movements;
create policy movements_write on public.stock_movements for insert
  with check (shop_id = public.current_shop_id()
         and (public.current_role() in ('OWNER','MANAGER') or public.has_permission('manage_stock')));

-- returns -------------------------------------------------------------------
drop policy if exists returns_read on public.supplier_returns;
create policy returns_read on public.supplier_returns for select
  using (shop_id = public.current_shop_id());

drop policy if exists returns_write on public.supplier_returns;
create policy returns_write on public.supplier_returns for all
  using (shop_id = public.current_shop_id()
         and (public.current_role() in ('OWNER','MANAGER') or public.has_permission('manage_returns')))
  with check (shop_id = public.current_shop_id()
         and (public.current_role() in ('OWNER','MANAGER') or public.has_permission('manage_returns')));

-- notifications -------------------------------------------------------------
drop policy if exists notifications_all on public.notifications;
create policy notifications_all on public.notifications for all
  using (shop_id = public.current_shop_id() and (user_id is null or user_id = auth.uid()))
  with check (shop_id = public.current_shop_id());

-- audit logs ----------------------------------------------------------------
drop policy if exists audit_read on public.audit_logs;
create policy audit_read on public.audit_logs for select
  using (shop_id = public.current_shop_id() and public.current_role() in ('OWNER','MANAGER'));

drop policy if exists audit_write on public.audit_logs;
create policy audit_write on public.audit_logs for insert
  with check (shop_id = public.current_shop_id());

-- ============================================================================
-- Storage: product images bucket
-- ============================================================================
insert into storage.buckets (id, name, public)
values ('product-images', 'product-images', true)
on conflict (id) do nothing;

drop policy if exists product_images_read on storage.objects;
create policy product_images_read on storage.objects for select
  using (bucket_id = 'product-images');

drop policy if exists product_images_write on storage.objects;
create policy product_images_write on storage.objects for insert
  with check (
    bucket_id = 'product-images'
    and public.current_shop_id() is not null
    and (storage.foldername(name))[1] = public.current_shop_id()::text
  );

drop policy if exists product_images_update on storage.objects;
create policy product_images_update on storage.objects for update
  using (
    bucket_id = 'product-images'
    and (storage.foldername(name))[1] = public.current_shop_id()::text
  );

drop policy if exists product_images_delete on storage.objects;
create policy product_images_delete on storage.objects for delete
  using (
    bucket_id = 'product-images'
    and (storage.foldername(name))[1] = public.current_shop_id()::text
  );

-- ============================================================================
-- Realtime (optional live push; app also polls)
-- ============================================================================
do $$
declare t text;
begin
  foreach t in array array[
    'products','inventory_batches','stock_movements','suppliers','purchase_invoices',
    'purchase_items','supplier_returns','notifications'
  ] loop
    begin
      execute format('alter publication supabase_realtime add table public.%I', t);
    exception when others then
      -- already in publication / publication missing — ignore
      null;
    end;
  end loop;
end $$;
