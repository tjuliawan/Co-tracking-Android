# 03 — ERD (MS SQL Server)

> Semua tabel Driver_Hub di-prefix `drvhub_` agar mudah dibedakan dari tabel modul lain di database yang sama. Modul lain TIDAK boleh menulis langsung ke tabel ber-prefix ini — lihat [08-modular-monolith.md](08-modular-monolith.md).

## Diagram

```mermaid
erDiagram
    DRVHUB_COMPANIES ||--o{ DRVHUB_BRANCHES : has
    DRVHUB_BRANCHES ||--o{ DRVHUB_USERS : employs
    DRVHUB_BRANCHES ||--o{ DRVHUB_TRUCKS : owns
    DRVHUB_BRANCHES ||--o{ DRVHUB_DELIVERIES : manages
    DRVHUB_USERS ||--o{ DRVHUB_DELIVERIES : drives
    DRVHUB_TRUCKS ||--o{ DRVHUB_DELIVERIES : assigned_to
    DRVHUB_CUSTOMERS ||--o{ DRVHUB_DELIVERIES : receives
    DRVHUB_DELIVERIES ||--o{ DRVHUB_DELIVERY_ITEMS : contains
    DRVHUB_DELIVERIES ||--o{ DRVHUB_DELIVERY_STATUS_LOGS : tracks
    DRVHUB_DELIVERIES ||--o{ DRVHUB_TRACKING_LOGS : monitored_by
    DRVHUB_DELIVERIES ||--o{ DRVHUB_DELIVERY_STOPS : has_stops
    DRVHUB_DELIVERY_STOPS ||--o{ DRVHUB_DELIVERY_STOP_ITEMS : contains
    DRVHUB_BRANCHES ||--o{ DRVHUB_SHUTTLE_TRIPS : manages
    DRVHUB_USERS ||--o{ DRVHUB_SHUTTLE_TRIPS : drives
    DRVHUB_TRUCKS ||--o{ DRVHUB_SHUTTLE_TRIPS : assigned_to
    DRVHUB_SHUTTLE_TRIPS ||--o{ DRVHUB_SHUTTLE_LEGS : has_legs
    DRVHUB_BRANCHES ||--o{ DRVHUB_POOLS : owns
    DRVHUB_POOLS ||--o{ DRVHUB_WORK_ORDERS : issued_at
    DRVHUB_DELIVERIES ||--o| DRVHUB_WORK_ORDERS : claimed_via
    DRVHUB_SHUTTLE_TRIPS ||--o| DRVHUB_WORK_ORDERS : claimed_via
    DRVHUB_USERS ||--o{ DRVHUB_WORK_ORDERS : assigned_driver

    DRVHUB_COMPANIES {
        bigint id PK
        nvarchar code
        nvarchar name
        nvarchar address
        bit is_active
        datetime2 created_at
        datetime2 updated_at
    }

    DRVHUB_BRANCHES {
        bigint id PK
        bigint company_id FK
        nvarchar code
        nvarchar name
        nvarchar city
        nvarchar address
        bit is_active
        datetime2 created_at
        datetime2 updated_at
    }

    DRVHUB_USERS {
        bigint id PK
        bigint branch_id FK
        nvarchar username UK
        nvarchar email UK
        nvarchar phone
        nvarchar password_hash
        nvarchar full_name
        nvarchar role
        nvarchar status
        datetime2 last_login_at
        datetime2 created_at
        datetime2 updated_at
    }

    DRVHUB_TRUCKS {
        bigint id PK
        bigint branch_id FK
        nvarchar plate_number UK
        nvarchar brand
        nvarchar model
        int capacity_kg
        bit is_active
        datetime2 created_at
        datetime2 updated_at
    }

    DRVHUB_CUSTOMERS {
        bigint id PK
        bigint branch_id FK
        nvarchar name
        nvarchar phone
        nvarchar address
        decimal latitude
        decimal longitude
        datetime2 created_at
        datetime2 updated_at
    }

    DRVHUB_DELIVERIES {
        bigint id PK
        nvarchar code UK
        nvarchar type "single_drop|multi_drop"
        bigint branch_id FK
        bigint driver_id FK
        bigint truck_id FK
        bigint customer_id FK "nullable utk multi_drop"
        nvarchar status
        nvarchar notes
        datetime2 scheduled_at
        datetime2 picked_up_at
        datetime2 delivered_at
        datetime2 created_at
        datetime2 updated_at
    }

    DRVHUB_DELIVERY_ITEMS {
        bigint id PK
        bigint delivery_id FK
        nvarchar item_name
        int quantity
        decimal weight_kg
        nvarchar notes
    }

    DRVHUB_DELIVERY_STATUS_LOGS {
        bigint id PK
        bigint delivery_id FK
        bigint changed_by FK
        nvarchar from_status
        nvarchar to_status
        nvarchar reason
        datetime2 changed_at
    }

    DRVHUB_TRACKING_LOGS {
        bigint id PK
        bigint delivery_id FK "nullable"
        bigint shuttle_trip_id FK "nullable"
        bigint driver_id FK
        bigint truck_id FK
        decimal latitude
        decimal longitude
        float accuracy
        float speed_kmh
        datetime2 recorded_at
    }

    DRVHUB_DELIVERY_STOPS {
        bigint id PK
        bigint delivery_id FK
        int sequence
        bigint customer_id FK
        nvarchar do_number
        nvarchar address
        decimal latitude
        decimal longitude
        nvarchar status "pending|arrived|unloaded|done|failed_stop"
        nvarchar failure_reason
        nvarchar pod_photo_url
        nvarchar signature_url
        datetime2 eta_at
        datetime2 arrived_at
        datetime2 completed_at
    }

    DRVHUB_DELIVERY_STOP_ITEMS {
        bigint id PK
        bigint stop_id FK
        nvarchar sku
        nvarchar item_name
        int qty_planned
        int qty_delivered
        int qty_returned
        nvarchar notes
    }

    DRVHUB_SHUTTLE_TRIPS {
        bigint id PK
        nvarchar code UK
        bigint branch_id FK
        bigint driver_id FK
        bigint truck_id FK
        nvarchar status "planned|in_progress|completed|cancelled"
        datetime2 started_at
        datetime2 ended_at
        datetime2 created_at
        datetime2 updated_at
    }

    DRVHUB_SHUTTLE_LEGS {
        bigint id PK
        bigint trip_id FK
        int sequence
        nvarchar from_location "pool|pabrik|depo"
        nvarchar to_location "pool|pabrik|depo"
        nvarchar action "drive|load_full|unload_full|load_empty|unload_empty"
        int qty_full
        int qty_empty
        nvarchar photo_url
        nvarchar status "pending|in_progress|done"
        datetime2 started_at
        datetime2 ended_at
    }

    DRVHUB_POOLS {
        bigint id PK
        bigint branch_id FK
        nvarchar code
        nvarchar name
        nvarchar address
        decimal latitude
        decimal longitude
        int radius_m
        bit is_active
    }

    DRVHUB_WORK_ORDERS {
        bigint id PK
        nvarchar code UK
        nvarchar qr_token UK
        nvarchar manual_code
        bigint pool_id FK
        bigint delivery_id FK "nullable"
        bigint shuttle_trip_id FK "nullable"
        nvarchar route_summary
        nvarchar required_truck_type
        bigint suggested_driver_id FK "nullable"
        bigint suggested_truck_id FK "nullable"
        bit allow_reassign "jika true, driver/truck lain boleh claim"
        bigint claimed_driver_id FK "nullable"
        bigint claimed_truck_id FK "nullable"
        nvarchar status "issued|accepted|in_progress|closed|expired|cancelled|released"
        datetime2 issued_at
        datetime2 expires_at
        datetime2 accepted_at
        decimal accept_lat
        decimal accept_lng
        datetime2 closed_at
        decimal close_lat
        decimal close_lng
        bigint issued_by FK
    }
```

## Daftar tabel (17)

| # | Tabel | Deskripsi |
|---|-------|-----------|
| 1 | `drvhub_companies` | Master perusahaan |
| 2 | `drvhub_branches` | Cabang per perusahaan |
| 3 | `drvhub_pools` | Pool / depot per cabang (lokasi start trip + geofence) |
| 4 | `drvhub_users` | Driver, admin, super admin |
| 5 | `drvhub_trucks` | Armada per cabang |
| 6 | `drvhub_customers` | Penerima barang |
| 7 | `drvhub_deliveries` | Job pengiriman (`type`: single_drop / multi_drop) |
| 8 | `drvhub_delivery_items` | Item dalam 1 delivery (untuk single_drop) |
| 9 | `drvhub_delivery_stops` | Stop per delivery (untuk multi_drop FMCG) |
| 10 | `drvhub_delivery_stop_items` | Item + qty planned/delivered/returned per stop |
| 11 | `drvhub_delivery_status_logs` | Audit perubahan status |
| 12 | `drvhub_shuttle_trips` | Trip shuttle (loop jug air minum) |
| 13 | `drvhub_shuttle_legs` | Leg per trip shuttle (drive / load / unload) |
| 14 | `drvhub_work_orders` | Surat Perintah Kerja — QR claim & close oleh driver di pool |
| 15 | `drvhub_work_order_events` | Event checkpoint per SPK (sampai pabrik, sampai depo, dll) |
| 16 | `drvhub_tracking_logs` | Titik GPS truck (link ke delivery ATAU shuttle_trip) |
| 17 | `drvhub_personal_access_tokens` | (Sanctum) — ganti nama dari `personal_access_tokens` |

> Catatan: tabel default Laravel (`migrations`, `failed_jobs`, `password_reset_tokens`, `personal_access_tokens`) bisa diberi prefix juga via `config/database.php` (`'prefix' => 'drvhub_'`) supaya seragam. Lihat section "Prefix global" di bawah.

## Skema SQL (DDL — MS SQL Server)

> Referensi. Implementasi nyata pakai migration Laravel.

```sql
CREATE TABLE drvhub_companies (
    id BIGINT IDENTITY(1,1) PRIMARY KEY,
    code NVARCHAR(20) NOT NULL UNIQUE,
    name NVARCHAR(150) NOT NULL,
    address NVARCHAR(500) NULL,
    is_active BIT NOT NULL DEFAULT 1,
    created_at DATETIME2 NOT NULL DEFAULT SYSUTCDATETIME(),
    updated_at DATETIME2 NOT NULL DEFAULT SYSUTCDATETIME()
);

CREATE TABLE drvhub_branches (
    id BIGINT IDENTITY(1,1) PRIMARY KEY,
    company_id BIGINT NOT NULL FOREIGN KEY REFERENCES drvhub_companies(id),
    code NVARCHAR(20) NOT NULL,
    name NVARCHAR(150) NOT NULL,
    city NVARCHAR(100) NULL,
    address NVARCHAR(500) NULL,
    is_active BIT NOT NULL DEFAULT 1,
    created_at DATETIME2 NOT NULL DEFAULT SYSUTCDATETIME(),
    updated_at DATETIME2 NOT NULL DEFAULT SYSUTCDATETIME(),
    CONSTRAINT uq_drvhub_branches_company_code UNIQUE (company_id, code)
);
CREATE INDEX ix_drvhub_branches_company ON drvhub_branches(company_id);

CREATE TABLE drvhub_users (
    id BIGINT IDENTITY(1,1) PRIMARY KEY,
    branch_id BIGINT NOT NULL FOREIGN KEY REFERENCES drvhub_branches(id),
    username NVARCHAR(60) NOT NULL UNIQUE,
    email NVARCHAR(120) NOT NULL UNIQUE,
    phone NVARCHAR(20) NULL,
    password_hash NVARCHAR(255) NOT NULL,
    full_name NVARCHAR(150) NOT NULL,
    role NVARCHAR(20) NOT NULL DEFAULT 'driver', -- super_admin | admin | driver
    status NVARCHAR(20) NOT NULL DEFAULT 'pending', -- pending | active | suspended
    last_login_at DATETIME2 NULL,
    created_at DATETIME2 NOT NULL DEFAULT SYSUTCDATETIME(),
    updated_at DATETIME2 NOT NULL DEFAULT SYSUTCDATETIME()
);
CREATE INDEX ix_drvhub_users_branch ON drvhub_users(branch_id);
CREATE INDEX ix_drvhub_users_role_status ON drvhub_users(role, status);

CREATE TABLE drvhub_trucks (
    id BIGINT IDENTITY(1,1) PRIMARY KEY,
    branch_id BIGINT NOT NULL FOREIGN KEY REFERENCES drvhub_branches(id),
    plate_number NVARCHAR(20) NOT NULL UNIQUE,
    brand NVARCHAR(60) NULL,
    model NVARCHAR(60) NULL,
    capacity_kg INT NULL,
    is_active BIT NOT NULL DEFAULT 1,
    created_at DATETIME2 NOT NULL DEFAULT SYSUTCDATETIME(),
    updated_at DATETIME2 NOT NULL DEFAULT SYSUTCDATETIME()
);
CREATE INDEX ix_drvhub_trucks_branch ON drvhub_trucks(branch_id);

CREATE TABLE drvhub_customers (
    id BIGINT IDENTITY(1,1) PRIMARY KEY,
    branch_id BIGINT NOT NULL FOREIGN KEY REFERENCES drvhub_branches(id),
    name NVARCHAR(150) NOT NULL,
    phone NVARCHAR(20) NULL,
    address NVARCHAR(500) NULL,
    latitude DECIMAL(10,7) NULL,
    longitude DECIMAL(10,7) NULL,
    created_at DATETIME2 NOT NULL DEFAULT SYSUTCDATETIME(),
    updated_at DATETIME2 NOT NULL DEFAULT SYSUTCDATETIME()
);
CREATE INDEX ix_drvhub_customers_branch ON drvhub_customers(branch_id);

CREATE TABLE drvhub_deliveries (
    id BIGINT IDENTITY(1,1) PRIMARY KEY,
    code NVARCHAR(30) NOT NULL UNIQUE,
    type NVARCHAR(20) NOT NULL DEFAULT 'single_drop', -- single_drop | multi_drop
    branch_id BIGINT NOT NULL FOREIGN KEY REFERENCES drvhub_branches(id),
    driver_id BIGINT NOT NULL FOREIGN KEY REFERENCES drvhub_users(id),
    truck_id BIGINT NOT NULL FOREIGN KEY REFERENCES drvhub_trucks(id),
    customer_id BIGINT NULL FOREIGN KEY REFERENCES drvhub_customers(id), -- NULL utk multi_drop (lihat drvhub_delivery_stops)
    status NVARCHAR(20) NOT NULL DEFAULT 'assigned', -- assigned | picked_up | in_transit | delivered | failed | partial
    notes NVARCHAR(1000) NULL,
    scheduled_at DATETIME2 NULL,
    picked_up_at DATETIME2 NULL,
    delivered_at DATETIME2 NULL,
    created_at DATETIME2 NOT NULL DEFAULT SYSUTCDATETIME(),
    updated_at DATETIME2 NOT NULL DEFAULT SYSUTCDATETIME()
);
CREATE INDEX ix_drvhub_deliveries_driver_status ON drvhub_deliveries(driver_id, status);
CREATE INDEX ix_drvhub_deliveries_branch_status ON drvhub_deliveries(branch_id, status);
CREATE INDEX ix_drvhub_deliveries_scheduled ON drvhub_deliveries(scheduled_at);
CREATE INDEX ix_drvhub_deliveries_type ON drvhub_deliveries(type);

CREATE TABLE drvhub_delivery_items (
    id BIGINT IDENTITY(1,1) PRIMARY KEY,
    delivery_id BIGINT NOT NULL FOREIGN KEY REFERENCES drvhub_deliveries(id) ON DELETE CASCADE,
    item_name NVARCHAR(200) NOT NULL,
    quantity INT NOT NULL DEFAULT 1,
    weight_kg DECIMAL(10,2) NULL,
    notes NVARCHAR(500) NULL
);
CREATE INDEX ix_drvhub_delivery_items_delivery ON drvhub_delivery_items(delivery_id);

CREATE TABLE drvhub_delivery_status_logs (
    id BIGINT IDENTITY(1,1) PRIMARY KEY,
    delivery_id BIGINT NOT NULL FOREIGN KEY REFERENCES drvhub_deliveries(id),
    changed_by BIGINT NOT NULL FOREIGN KEY REFERENCES drvhub_users(id),
    from_status NVARCHAR(20) NULL,
    to_status NVARCHAR(20) NOT NULL,
    reason NVARCHAR(500) NULL,
    changed_at DATETIME2 NOT NULL DEFAULT SYSUTCDATETIME()
);
CREATE INDEX ix_drvhub_status_logs_delivery ON drvhub_delivery_status_logs(delivery_id);

CREATE TABLE drvhub_tracking_logs (
    id BIGINT IDENTITY(1,1) PRIMARY KEY,
    delivery_id BIGINT NULL FOREIGN KEY REFERENCES drvhub_deliveries(id),
    shuttle_trip_id BIGINT NULL FOREIGN KEY REFERENCES drvhub_shuttle_trips(id),
    driver_id BIGINT NOT NULL FOREIGN KEY REFERENCES drvhub_users(id),
    truck_id BIGINT NOT NULL FOREIGN KEY REFERENCES drvhub_trucks(id),
    latitude DECIMAL(10,7) NOT NULL,
    longitude DECIMAL(10,7) NOT NULL,
    accuracy FLOAT NULL,
    speed_kmh FLOAT NULL,
    location GEOGRAPHY NULL,
    recorded_at DATETIME2 NOT NULL,
    CONSTRAINT ck_drvhub_tracking_owner CHECK (
        (delivery_id IS NOT NULL AND shuttle_trip_id IS NULL) OR
        (delivery_id IS NULL AND shuttle_trip_id IS NOT NULL)
    )
);
CREATE INDEX ix_drvhub_tracking_delivery_time ON drvhub_tracking_logs(delivery_id, recorded_at DESC);
CREATE INDEX ix_drvhub_tracking_shuttle_time ON drvhub_tracking_logs(shuttle_trip_id, recorded_at DESC);
CREATE INDEX ix_drvhub_tracking_driver_time ON drvhub_tracking_logs(driver_id, recorded_at DESC);

-- ============================================================
-- Multi-Drop (FMCG)
-- ============================================================

CREATE TABLE drvhub_delivery_stops (
    id BIGINT IDENTITY(1,1) PRIMARY KEY,
    delivery_id BIGINT NOT NULL FOREIGN KEY REFERENCES drvhub_deliveries(id) ON DELETE CASCADE,
    sequence INT NOT NULL,
    customer_id BIGINT NOT NULL FOREIGN KEY REFERENCES drvhub_customers(id),
    do_number NVARCHAR(50) NULL,
    address NVARCHAR(500) NULL,
    latitude DECIMAL(10,7) NULL,
    longitude DECIMAL(10,7) NULL,
    status NVARCHAR(20) NOT NULL DEFAULT 'pending', -- pending | arrived | unloaded | done | failed_stop
    failure_reason NVARCHAR(500) NULL,
    pod_photo_url NVARCHAR(500) NULL,
    signature_url NVARCHAR(500) NULL,
    eta_at DATETIME2 NULL,
    arrived_at DATETIME2 NULL,
    completed_at DATETIME2 NULL,
    CONSTRAINT uq_drvhub_delivery_stops_seq UNIQUE (delivery_id, sequence)
);
CREATE INDEX ix_drvhub_delivery_stops_delivery ON drvhub_delivery_stops(delivery_id, sequence);
CREATE INDEX ix_drvhub_delivery_stops_customer ON drvhub_delivery_stops(customer_id);

CREATE TABLE drvhub_delivery_stop_items (
    id BIGINT IDENTITY(1,1) PRIMARY KEY,
    stop_id BIGINT NOT NULL FOREIGN KEY REFERENCES drvhub_delivery_stops(id) ON DELETE CASCADE,
    sku NVARCHAR(50) NULL,
    item_name NVARCHAR(200) NOT NULL,
    qty_planned INT NOT NULL DEFAULT 0,
    qty_delivered INT NOT NULL DEFAULT 0,
    qty_returned INT NOT NULL DEFAULT 0,
    notes NVARCHAR(500) NULL
);
CREATE INDEX ix_drvhub_delivery_stop_items_stop ON drvhub_delivery_stop_items(stop_id);

-- ============================================================
-- Shuttle (Loop Jug Air Minum)
-- ============================================================

CREATE TABLE drvhub_shuttle_trips (
    id BIGINT IDENTITY(1,1) PRIMARY KEY,
    code NVARCHAR(30) NOT NULL UNIQUE,
    branch_id BIGINT NOT NULL FOREIGN KEY REFERENCES drvhub_branches(id),
    driver_id BIGINT NOT NULL FOREIGN KEY REFERENCES drvhub_users(id),
    truck_id BIGINT NOT NULL FOREIGN KEY REFERENCES drvhub_trucks(id),
    status NVARCHAR(20) NOT NULL DEFAULT 'planned', -- planned | in_progress | completed | cancelled
    started_at DATETIME2 NULL,
    ended_at DATETIME2 NULL,
    created_at DATETIME2 NOT NULL DEFAULT SYSUTCDATETIME(),
    updated_at DATETIME2 NOT NULL DEFAULT SYSUTCDATETIME()
);
CREATE INDEX ix_drvhub_shuttle_trips_driver_status ON drvhub_shuttle_trips(driver_id, status);
CREATE INDEX ix_drvhub_shuttle_trips_branch_status ON drvhub_shuttle_trips(branch_id, status);

CREATE TABLE drvhub_shuttle_legs (
    id BIGINT IDENTITY(1,1) PRIMARY KEY,
    trip_id BIGINT NOT NULL FOREIGN KEY REFERENCES drvhub_shuttle_trips(id) ON DELETE CASCADE,
    sequence INT NOT NULL,
    from_location NVARCHAR(20) NOT NULL, -- pool | pabrik | depo
    to_location NVARCHAR(20) NULL,       -- target leg (NULL kalau action di tempat)
    action NVARCHAR(20) NOT NULL,        -- drive | load_full | unload_full | load_empty | unload_empty
    qty_full INT NOT NULL DEFAULT 0,
    qty_empty INT NOT NULL DEFAULT 0,
    photo_url NVARCHAR(500) NULL,
    status NVARCHAR(20) NOT NULL DEFAULT 'pending', -- pending | in_progress | done
    started_at DATETIME2 NULL,
    ended_at DATETIME2 NULL,
    CONSTRAINT uq_drvhub_shuttle_legs_seq UNIQUE (trip_id, sequence)
);
-- ============================================================
-- Pool & Work Order (Scan QR SPK)
-- ============================================================

CREATE TABLE drvhub_pools (
    id BIGINT IDENTITY(1,1) PRIMARY KEY,
    branch_id BIGINT NOT NULL FOREIGN KEY REFERENCES drvhub_branches(id),
    code NVARCHAR(20) NOT NULL,
    name NVARCHAR(150) NOT NULL,
    address NVARCHAR(500) NULL,
    latitude DECIMAL(10,7) NOT NULL,
    longitude DECIMAL(10,7) NOT NULL,
    radius_m INT NOT NULL DEFAULT 200, -- geofence radius dalam meter
    is_active BIT NOT NULL DEFAULT 1,
    created_at DATETIME2 NOT NULL DEFAULT SYSUTCDATETIME(),
    updated_at DATETIME2 NOT NULL DEFAULT SYSUTCDATETIME(),
    CONSTRAINT uq_drvhub_pools_branch_code UNIQUE (branch_id, code)
);
CREATE INDEX ix_drvhub_pools_branch ON drvhub_pools(branch_id);

CREATE TABLE drvhub_work_orders (
    id BIGINT IDENTITY(1,1) PRIMARY KEY,
    code NVARCHAR(30) NOT NULL UNIQUE,                -- nomor SPK human-readable
    qr_token NVARCHAR(64) NOT NULL UNIQUE,            -- ULID/UUID, ditanam di QR
    manual_code NVARCHAR(10) NOT NULL,                -- fallback 8 digit kalau kamera bermasalah
    pool_id BIGINT NOT NULL FOREIGN KEY REFERENCES drvhub_pools(id),
    delivery_id BIGINT NULL FOREIGN KEY REFERENCES drvhub_deliveries(id),
    shuttle_trip_id BIGINT NULL FOREIGN KEY REFERENCES drvhub_shuttle_trips(id),
    -- Rencana awal dari dispatcher (boleh kosong)
    route_summary NVARCHAR(500) NULL,                 -- mis. "Pool -> Pabrik Bekasi -> Depo Cibitung -> Pool"
    required_truck_type NVARCHAR(50) NULL,            -- mis. "box_4ton", "reefer"
    suggested_driver_id BIGINT NULL FOREIGN KEY REFERENCES drvhub_users(id),
    suggested_truck_id BIGINT NULL FOREIGN KEY REFERENCES drvhub_trucks(id),
    allow_reassign BIT NOT NULL DEFAULT 0,            -- 1 = driver/truck lain boleh claim
    -- Hasil claim setelah scan
    claimed_driver_id BIGINT NULL FOREIGN KEY REFERENCES drvhub_users(id),
    claimed_truck_id BIGINT NULL FOREIGN KEY REFERENCES drvhub_trucks(id),
    status NVARCHAR(20) NOT NULL DEFAULT 'issued',    -- issued | accepted | in_progress | closed | expired | cancelled | released
    issued_at DATETIME2 NOT NULL DEFAULT SYSUTCDATETIME(),
    expires_at DATETIME2 NOT NULL,                    -- default 8 jam dari issued_at
    accepted_at DATETIME2 NULL,                       -- waktu scan open di pool
    accept_lat DECIMAL(10,7) NULL,
    accept_lng DECIMAL(10,7) NULL,
    closed_at DATETIME2 NULL,                         -- waktu scan close di pool (selesai)
    close_lat DECIMAL(10,7) NULL,
    close_lng DECIMAL(10,7) NULL,
    issued_by BIGINT NOT NULL FOREIGN KEY REFERENCES drvhub_users(id),
    CONSTRAINT ck_drvhub_work_orders_owner CHECK (
        (delivery_id IS NOT NULL AND shuttle_trip_id IS NULL) OR
        (delivery_id IS NULL AND shuttle_trip_id IS NOT NULL)
    )
);
CREATE INDEX ix_drvhub_work_orders_suggested_driver ON drvhub_work_orders(suggested_driver_id, status);
CREATE INDEX ix_drvhub_work_orders_claimed_driver ON drvhub_work_orders(claimed_driver_id, status);
CREATE INDEX ix_drvhub_work_orders_pool ON drvhub_work_orders(pool_id);
CREATE INDEX ix_drvhub_work_orders_expires ON drvhub_work_orders(expires_at) WHERE status = 'issued';

-- ============================================================
-- Checkpoint Events (catatan tiap titik penting dalam SPK)
-- ============================================================
-- Mencatat event: arrived_pabrik (+isi surat jalan), arrived_depo (+isi surat tanda terima),
-- arrived_stop_N (multi-drop), dll. Bukan menggantikan delivery_stops/shuttle_legs,
-- tapi audit trail terpadu per SPK.

CREATE TABLE drvhub_work_order_events (
    id BIGINT IDENTITY(1,1) PRIMARY KEY,
    work_order_id BIGINT NOT NULL FOREIGN KEY REFERENCES drvhub_work_orders(id) ON DELETE CASCADE,
    event_type NVARCHAR(40) NOT NULL,
    -- Daftar event_type yang dipakai:
    --   scan_open              : scan QR di PC dispatcher (start)
    --   loaded_warehouse       : serah terima muat di gudang (loading)
    --   departed_pool          : keluar gerbang pool
    --   arrived_pabrik         : tiba di pabrik (single_drop/shuttle)
    --   loaded                 : selesai muat di pabrik (single_drop/shuttle)
    --   arrived_depo           : tiba di depo (single_drop/shuttle)
    --   unloaded               : selesai bongkar di depo (single_drop/shuttle)
    --   arrived_stop           : tiba di outlet (multi_drop)
    --   completed_stop         : selesai serah terima outlet (multi_drop)
    --   failed_stop            : outlet gagal (tutup/ditolak)
    --   all_stops_done         : semua stop selesai (multi_drop)
    --   arrived_pool_gate      : masuk gerbang pool (kembali)
    --   report_dispatcher      : lapor di PC dispatcher
    --   return_warehouse       : serah terima retur di gudang
    --   settle_cashier         : setor COD/laporan ke kasir
    --   scan_close             : scan QR final (close SPK)
    sequence INT NULL,                                -- untuk arrived_stop/completed_stop/failed_stop
    location_label NVARCHAR(100) NULL,                -- mis. "Pabrik Bekasi", "Outlet Alfamart Cikarang"
    surat_jalan_no NVARCHAR(50) NULL,                 -- diisi saat loaded / loaded_warehouse
    tanda_terima_no NVARCHAR(50) NULL,                -- diisi saat unloaded / completed_stop
    photo_url NVARCHAR(500) NULL,
    signature_url NVARCHAR(500) NULL,
    qty_full INT NULL,                                -- shuttle: jumlah botol isi
    qty_empty INT NULL,                               -- shuttle: jumlah botol kosong
    qty_delivered INT NULL,                           -- multi_drop: qty diterima outlet
    qty_returned INT NULL,                            -- multi_drop: qty retur dari outlet
    cod_amount DECIMAL(15,2) NULL,                    -- diisi saat settle_cashier
    failure_reason NVARCHAR(500) NULL,                -- diisi saat failed_stop
    notes NVARCHAR(1000) NULL,
    latitude DECIMAL(10,7) NULL,
    longitude DECIMAL(10,7) NULL,
    occurred_at DATETIME2 NOT NULL DEFAULT SYSUTCDATETIME(),
    closed_by_admin BIT NOT NULL DEFAULT 0,           -- true kalau event di-force oleh dispatcher
    created_by BIGINT NOT NULL FOREIGN KEY REFERENCES drvhub_users(id)
);
CREATE INDEX ix_drvhub_wo_events_wo_time ON drvhub_work_order_events(work_order_id, occurred_at);
CREATE INDEX ix_drvhub_wo_events_type ON drvhub_work_order_events(event_type);

-- ============================================================
-- Tambahan field di shuttle_trips: scan_mode
-- ============================================================
ALTER TABLE drvhub_shuttle_trips
    ADD scan_mode NVARCHAR(10) NOT NULL DEFAULT 'once'; -- once | per_leg
```

## Prefix di Laravel (modular monolith)

Karena DB di-share dengan modul lain, **JANGAN** set `'prefix' => 'drvhub_'` di `config/database.php` (akan merusak migration modul existing).

**Tulis prefix `drvhub_` eksplisit** di tiap migration & model Driver_Hub:

```php
// Migration
Schema::create('drvhub_companies', function (Blueprint $table) { ... });

// Model
class Company extends Model {
    protected $table = 'drvhub_companies';
}
```

Index/constraint juga manual: `ix_drvhub_*`, `uq_drvhub_*`, `fk_drvhub_*` (lihat [07-naming-convention.md](07-naming-convention.md) §4).

**Trade-off**: lebih verbose, tapi connection `sqlsrv` tetap netral untuk semua modul. Lihat [08-modular-monolith.md §4](08-modular-monolith.md).

## Catatan
- `location GEOGRAPHY` di-generate dari lat/lng (Computed Column atau diisi backend)
- `password_hash` pakai `bcrypt` (default Laravel)
- Soft delete: tambah `deleted_at DATETIME2 NULL` jika diperlukan per tabel
- Tabel `drvhub_tracking_logs` ber-volume tinggi → siapkan partitioning per bulan saat sudah produksi
