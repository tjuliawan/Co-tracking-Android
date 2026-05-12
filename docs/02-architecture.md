# 02 — Arsitektur

> Backend pakai **Modular Monolith** — Driver_Hub adalah satu modul di dalam Laravel app yang share DB dengan modul/aplikasi lain. Detail isolasi modul: lihat [08-modular-monolith.md](08-modular-monolith.md).

## High-level

```mermaid
flowchart LR
    subgraph Handheld["Handheld Android (Driver_Hub)"]
        UI[Activities/Layouts]
        SM[SessionManager<br/>SharedPreferences]
        REPO[Repository / API Client<br/>Retrofit + OkHttp]
        GPS[FusedLocationProvider]
    end

    subgraph Mono["Laravel 11 (Modular Monolith)"]
        direction TB
        subgraph Core["Core / Existing Modules"]
            EX[ERP / WMS / dll<br/>(tabel existing)]
        end
        subgraph DH["Module: DriverHub (NEW)"]
            AUTH[Sanctum Guard<br/>driver-hub-api]
            CTRL[Controllers<br/>/api/v1/driver-hub/*]
            SVC[Services / Use Cases]
            JOB[Queue Jobs]
        end
        EVT[Event Bus<br/>Laravel Events]
        Core -. listen .- EVT
        DH -. publish .- EVT
    end

    subgraph DB["MS SQL Server (shared)"]
        T1[(Tabel existing<br/>tanpa prefix)]
        T2[(Tabel drvhub_*<br/>milik Driver_Hub)]
    end

    UI --> SM
    UI --> REPO
    GPS --> REPO
    REPO -->|HTTPS + Bearer Token| CTRL
    CTRL --> AUTH
    CTRL --> SVC
    SVC --> T2
    SVC --> JOB
    Core --> T1
```

**Aturan emas**:
- Modul `DriverHub` HANYA boleh menulis ke tabel `drvhub_*`
- Modul existing TIDAK boleh akses tabel `drvhub_*` langsung — harus via Service/Event Driver_Hub
- Tidak ada FK keras lintas modul (lihat [08-modular-monolith.md §8](08-modular-monolith.md))

## Layer Android

```
com.example.coatracking            ← package legacy, brand: Driver_Hub
├── ui/
│   ├── splash/      SplashScreenActivity
│   ├── auth/        LoginActivity, RegisterActivity
│   ├── main/        MainActivity (dashboard)
│   ├── delivery/    DeliveryListActivity, DeliveryDetailActivity (future)
│   └── tracking/    TrackingService (foreground service, future)
├── data/
│   ├── api/         ApiClient, DriverHubApi (Retrofit)
│   ├── model/       Company, Branch, User, Delivery, TrackingPoint
│   ├── repo/        AuthRepository, DeliveryRepository, TrackingRepository
│   └── local/       SessionManager
└── util/            Validators, Extensions
```

## Layer Backend (Modular Monolith)

```
app/
├── Core/                                       ← shared kernel (opsional)
└── Modules/
    └── DriverHub/                              ← MODUL KITA
        ├── Http/
        │   ├── Controllers/Api/V1/
        │   │   ├── AuthController.php
        │   │   ├── CompanyController.php
        │   │   ├── BranchController.php
        │   │   ├── DeliveryController.php
        │   │   └── TrackingController.php
        │   ├── Requests/                       ← FormRequest
        │   └── Resources/                      ← API Resource
        ├── Models/                             ← Company, Branch, User, Truck, ...
        ├── Services/                           ← DeliveryStatusService, TrackingService
        ├── Policies/                           ← DeliveryPolicy, dll
        ├── Events/                             ← DeliveryStatusChanged
        ├── Listeners/
        ├── Contracts/                          ← public API utk modul lain
        ├── Database/
        │   ├── Migrations/                     ← create_drvhub_*_table.php
        │   └── Seeders/                        ← DriverHubDatabaseSeeder
        ├── Routes/
        │   └── api.php                         ← prefix /api/v1/driver-hub
        ├── Config/
        │   └── driver_hub.php
        ├── Lang/id/
        └── Providers/
            └── DriverHubServiceProvider.php
```

## Endpoint REST Driver_Hub (MVP)

Semua di bawah prefix `/api/v1/driver-hub/`.

| Method | Path | Auth | Deskripsi |
|--------|------|------|-----------|
| POST | `/api/v1/driver-hub/auth/register` | public | Daftar driver baru (status pending) |
| POST | `/api/v1/driver-hub/auth/login` | public | Login → token Sanctum |
| POST | `/api/v1/driver-hub/auth/logout` | bearer | Revoke token |
| GET | `/api/v1/driver-hub/companies` | public | List company (untuk dropdown) |
| GET | `/api/v1/driver-hub/companies/{id}/branches` | public | List cabang per company |
| GET | `/api/v1/driver-hub/me` | bearer | Profil driver |
| GET | `/api/v1/driver-hub/deliveries?status=...` | bearer | Daftar delivery driver |
| GET | `/api/v1/driver-hub/deliveries/{id}` | bearer | Detail delivery |
| PATCH | `/api/v1/driver-hub/deliveries/{id}/status` | bearer | Update status |
| POST | `/api/v1/driver-hub/tracking` | bearer | Kirim batch titik lokasi |

Auth guard: `driver-hub-api` (provider `drvhub_users`, driver `sanctum`).

## Konfigurasi DB Laravel

`config/database.php` — **JANGAN ubah** connection existing. Connection `sqlsrv` tetap tanpa prefix global supaya modul lain tidak rusak:

```php
'sqlsrv' => [
    'driver' => 'sqlsrv',
    'host' => env('DB_HOST', '127.0.0.1'),
    'port' => env('DB_PORT', '1433'),
    'database' => env('DB_DATABASE'),
    'username' => env('DB_USERNAME'),
    'password' => env('DB_PASSWORD'),
    'charset' => 'utf8',
    'prefix' => '',                              // ← TETAP KOSONG
    'prefix_indexes' => true,
    'encrypt' => env('DB_ENCRYPT', 'yes'),
    'trust_server_certificate' => env('DB_TRUST_SERVER_CERTIFICATE', 'true'),
],
```

Prefix `drvhub_` ditulis **eksplisit** di tiap migration & model Driver_Hub. Contoh lengkap: [08-modular-monolith.md §4](08-modular-monolith.md).

Extension PHP wajib: `pdo_sqlsrv` + `sqlsrv` (Microsoft Drivers for PHP for SQL Server).

## Auth guard tambahan

`config/auth.php` — **tambah** entry baru, jangan ubah yang existing:

```php
'guards' => [
    // ... existing guards (web, api) tetap
    'driver-hub-api' => [
        'driver' => 'sanctum',
        'provider' => 'drvhub_users',
    ],
],

'providers' => [
    // ... existing providers tetap
    'drvhub_users' => [
        'driver' => 'eloquent',
        'model' => App\Modules\DriverHub\Models\User::class,
    ],
],
```

## Feature flag

`.env`:
```
DRIVER_HUB_ENABLED=true
```

`config/driver_hub.php`:
```php
return [
    'enabled' => env('DRIVER_HUB_ENABLED', true),
    'tracking_interval_seconds' => env('DRIVER_HUB_TRACKING_INTERVAL', 30),
];
```

Provider skip register routes kalau flag false → modul existing tetap jalan walau Driver_Hub dimatikan.
