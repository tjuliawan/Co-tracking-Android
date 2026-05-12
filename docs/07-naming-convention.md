# 07 — Naming Convention

Aturan penamaan resmi project **Driver_Hub**. Wajib diikuti di semua layer (Android, Laravel, DB, Git, dokumentasi).

> Highlight: nama app = **Driver_Hub**, prefix tabel DB = **`drvhub_`**.

---

## 1. Umum

| Hal | Aturan | Contoh ✅ | Contoh ❌ |
|-----|--------|-----------|-----------|
| Bahasa identifier | **Inggris** | `userName`, `getDelivery()` | `namaPengguna`, `ambilKiriman()` |
| Bahasa UI / string user | **Indonesia** | "Masuk", "Daftar" | "Login", "Sign Up" |
| Akronim ≥ 3 huruf | PascalCase | `ApiClient`, `GpsTracker`, `JsonParser` | `APIClient`, `GPSTracker` |
| Singkatan ambigu | **Dihindari** | `password` | `pwd`, `psw` |
| Boolean | prefix `is/has/can/should` | `isActive`, `hasPermission` | `active`, `permission` |

---

## 2. Android (Kotlin)

### 2.1 Package
- Root: `com.example.coatracking`
- Sub-package: lowercase, satu kata
- Struktur layer: `ui`, `data`, `domain`, `util`
  - Contoh: `com.example.coatracking.ui.auth`, `com.example.coatracking.data.repo`

### 2.2 File & Class
| Tipe | Aturan | Contoh |
|------|--------|--------|
| Activity | `<Nama>Activity` | `LoginActivity`, `DeliveryDetailActivity` |
| Fragment | `<Nama>Fragment` | `DashboardFragment` |
| Service | `<Nama>Service` | `TrackingService` |
| Adapter | `<Nama>Adapter` | `DeliveryListAdapter` |
| ViewModel | `<Nama>ViewModel` | `LoginViewModel` |
| Repository | `<Nama>Repository` | `AuthRepository` |
| Data class model | Singular noun PascalCase | `Delivery`, `User`, `Branch` |
| Interface API | `<Nama>Api` / `<Nama>Service` | `AuthApi`, `DeliveryApi` |
| Util / Helper | `<Nama>Util` / `<Nama>Helper` | `ValidationUtil`, `DateHelper` |
| Constant object | `<Nama>Const` | `ApiConst`, `PrefKey` |

### 2.3 Variable & Function
- Variable: `camelCase` — `userName`, `selectedBranch`
- Function: `camelCase`, **kata kerja** — `saveSession()`, `validateEmail()`, `fetchDeliveries()`
- Constant: `UPPER_SNAKE_CASE` di `companion object` — `const val KEY_TOKEN = "token"`
- Private property prefix: **tidak pakai** `m_` atau `_` (kecuali backing field Kotlin)

### 2.4 Resource Android

#### Layout (`res/layout/`)
| Tipe | Pola | Contoh |
|------|------|--------|
| Activity | `activity_<nama>.xml` | `activity_login.xml`, `activity_delivery_detail.xml` |
| Fragment | `fragment_<nama>.xml` | `fragment_dashboard.xml` |
| Dialog | `dialog_<nama>.xml` | `dialog_logout_confirm.xml` |
| Item list | `item_<nama>.xml` | `item_delivery.xml`, `item_quick_action.xml` |
| Include partial | `include_<nama>.xml` | `include_header.xml` |

#### Drawable (`res/drawable/`)
| Tipe | Prefix | Contoh |
|------|--------|--------|
| Icon | `ic_` | `ic_truck.xml`, `ic_arrow_back.xml` |
| Background | `bg_` | `bg_header_gradient.xml`, `bg_card_rounded.xml` |
| Image | `img_` | `img_empty_state.xml` |
| Selector | `selector_<nama>.xml` | `selector_button_primary.xml` |
| Shape | `shape_<nama>.xml` | `shape_status_dot.xml` |
| Divider | `divider_<nama>.xml` | `divider_horizontal.xml` |

#### View ID (di XML & `findViewById`)
| Tipe view | Prefix | Contoh |
|-----------|--------|--------|
| Button | `btn` | `@+id/btnLogin` |
| TextView | `tv` / `txt` | `@+id/tvWelcome`, `@+id/txtGoRegister` |
| EditText / TextInputEditText | `et` | `@+id/etUsername` |
| TextInputLayout | `til` | `@+id/tilPassword` |
| AutoCompleteTextView | `ac` | `@+id/acCompany` |
| ImageView | `iv` / `img` | `@+id/ivLogo` |
| RecyclerView | `rv` | `@+id/rvDeliveries` |
| CardView | `card` | `@+id/cardStatus` |
| Layout container | `layout` / `ll` / `cl` | `@+id/clRoot`, `@+id/llActions` |
| CheckBox | `cb` | `@+id/cbAgree` |
| ProgressBar | `pb` | `@+id/pbLoading` |

> Konsistensi: pilih SATU gaya `tv` ATAU `txt` untuk seluruh project. **Project ini pakai `txt`** (sesuai yang sudah ada).

#### String, Color, Dimen
| Resource | Pola | Contoh |
|----------|------|--------|
| String | `<screen>_<purpose>` snake_case | `login_title`, `register_btn_submit`, `error_email_invalid` |
| Color | `<purpose>_<variant>` | `primary`, `primary_dark`, `text_secondary`, `bg_surface` |
| Dimen | `<scope>_<purpose>` | `padding_md`, `corner_lg`, `text_size_title` |
| Style | `Widget.Coatracking.<Component>` | `Widget.Coatracking.TextField` |
| Theme | `Theme.Coatracking[.<variant>]` | `Theme.Coatracking`, `Theme.Coatracking.NoActionBar` |
| Animation | `<screen>_<action>` | `splash_logo_in.xml`, `slide_in_right.xml` |

#### Mipmap
- Hanya untuk launcher icon: `ic_launcher`, `ic_launcher_round`, `ic_launcher_foreground`, `ic_launcher_background`

---

## 3. Laravel / Backend (PHP) — Modular Monolith

> Driver_Hub berada di **modul terpisah** dalam Laravel app yang share DB dengan modul existing. Semua kelas Driver_Hub HARUS di namespace `App\Modules\DriverHub\*`. Lihat [08-modular-monolith.md](08-modular-monolith.md).

### 3.0 Modular boundary
| Hal | Aturan | Contoh |
|-----|--------|--------|
| Namespace root modul | `App\Modules\DriverHub` | `App\Modules\DriverHub\Models\Delivery` |
| Folder fisik | `app/Modules/DriverHub/` | — |
| Public contract antar modul | `App\Modules\DriverHub\Contracts\*` | hanya class di sini yang boleh di-`use` oleh modul lain |
| Event publik | `App\Modules\DriverHub\Events\*` | `DeliveryStatusChanged` |
| **Dilarang**: modul lain `use` class di `Models\`, `Services\` (implementasi), atau `Http\` Driver_Hub | — | — |
| **Dilarang**: Driver_Hub `use` Eloquent model modul lain langsung | pakai service kontrak di `App\Core\Contracts` | — |

### 3.1 File & Class

| Tipe | Pola | Contoh |
|------|------|--------|
| Model | Singular PascalCase | `User.php`, `Delivery.php`, `TrackingLog.php` |
| Controller | `<Resource>Controller` (plural resource) | `DeliveriesController.php`, `AuthController.php` |
| FormRequest | `<Verb><Resource>Request` | `StoreDeliveryRequest.php`, `UpdateDeliveryStatusRequest.php` |
| Resource (API) | `<Model>Resource` / `<Model>Collection` | `DeliveryResource.php` |
| Service | `<Domain>Service` | `DeliveryStatusService.php`, `TrackingService.php` |
| Policy | `<Model>Policy` | `DeliveryPolicy.php` |
| Job | `<Verb><Noun>Job` | `SendAssignmentNotificationJob.php` |
| Event | `<Past-tense noun>` | `DeliveryStatusChanged.php` |
| Listener | `<Verb><Noun>Listener` | `NotifyDriverListener.php` |
| Middleware | `<Purpose>Middleware` (atau snake di kernel) | `EnsureUserIsActive.php` |
| Seeder | `<Table>Seeder` | `CompaniesSeeder.php` |
| Factory | `<Model>Factory` | `DeliveryFactory.php` |
| Migration | `YYYY_MM_DD_HHMMSS_<verb>_<table>_table` | `2026_05_11_100000_create_drvhub_deliveries_table.php` |

> Nama tabel di migration Driver_Hub WAJIB diawali `drvhub_` (lihat §4.1). Migration file name mengikuti nama tabel fisik.

### 3.2 Method
- Controller: RESTful — `index`, `show`, `store`, `update`, `destroy`
- Custom action: `camelCase` verb — `assignDriver()`, `markAsDelivered()`
- Service: kata kerja — `changeStatus()`, `uploadLocation()`

### 3.3 Route
| Hal | Aturan | Contoh |
|-----|--------|--------|
| URL segment modul | diawali `/api/v1/driver-hub/` | `/api/v1/driver-hub/deliveries` |
| Segment lain | `kebab-case`, **plural** | `/delivery-items`, `/tracking-logs` |
| Route name | dot notation berprefix `driver-hub.` | `driver-hub.deliveries.index`, `driver-hub.deliveries.status.update` |
| Versi | `/api/v{n}/...` | `/api/v1/driver-hub/...` |
| Parameter | singular | `/deliveries/{delivery}` |
| Auth guard | `driver-hub-api` | `Route::middleware('auth:driver-hub-api')` |

### 3.4 Config & Env
- Key env: `UPPER_SNAKE_CASE` — `DB_HOST`, `SANCTUM_TOKEN_EXPIRATION`
- Config file: `lowercase.php` — `config/coatracking.php`
- Akses: `config('coatracking.tracking_interval_seconds')`

---

## 4. Database (MS SQL Server)

### 4.1 Tabel
- **plural snake_case** dengan **prefix wajib `drvhub_`** — `drvhub_users`, `drvhub_deliveries`, `drvhub_delivery_items`, `drvhub_tracking_logs`
- Tabel pivot: `drvhub_<singular_a>_<singular_b>` urut alfabetis — `drvhub_branch_user`, `drvhub_role_user`
- Prefix bisa di-set global di `config/database.php` (`'prefix' => 'drvhub_'`) supaya migration tetap singkat (`Schema::create('users', ...)`) tapi tabel fisik ber-prefix

### 4.2 Kolom
| Tipe | Pola | Contoh |
|------|------|--------|
| Primary key | `id` | `id BIGINT IDENTITY(1,1)` |
| Foreign key | `<table_singular>_id` | `branch_id`, `driver_id`, `truck_id` |
| Timestamp | `<verb>_at` | `created_at`, `updated_at`, `picked_up_at`, `delivered_at` |
| Boolean | `is_<adj>` / `has_<noun>` | `is_active`, `has_signature` |
| Counter | `<noun>_count` | `items_count`, `failed_attempts_count` |
| Total/sum | `total_<noun>` | `total_weight_kg`, `total_distance_km` |
| Unit di nama | suffix unit | `weight_kg`, `distance_km`, `speed_kmh`, `duration_seconds` |
| Enum-like | nama tanpa suffix | `status`, `role` (value: `'assigned'`, `'driver'`) |

### 4.3 Index & Constraint
> Index & constraint juga ber-prefix `drvhub_`. **Tulis manual** di migration karena prefix tidak di-set global.

| Tipe | Pola | Contoh |
|------|------|--------|
| Index biasa | `ix_drvhub_<table>_<col1>[_<col2>]` | `ix_drvhub_deliveries_driver_status` |
| Unique | `uq_drvhub_<table>_<col>` | `uq_drvhub_users_username` |
| Foreign key | `fk_drvhub_<table>_<ref_table>` | `fk_drvhub_deliveries_branches` |
| Primary key | `pk_drvhub_<table>` | `pk_drvhub_deliveries` |
| Check | `ck_drvhub_<table>_<col>` | `ck_drvhub_deliveries_status` |
| Default | `df_drvhub_<table>_<col>` | `df_drvhub_deliveries_status` |

> Catatan FK lintas modul: **dilarang**. Jika perlu relasi ke entitas modul existing, pakai kolom `legacy_<x>_id BIGINT NULL` tanpa constraint FK fisik.

### 4.4 Stored Procedure / View (jika dipakai)
- View: `vw_drvhub_<purpose>` — `vw_drvhub_active_deliveries`
- Stored procedure: `sp_drvhub_<verb>_<noun>` — `sp_drvhub_get_driver_summary`
- Function: `fn_drvhub_<purpose>` — `fn_drvhub_distance_between`

---

## 5. API Contract (JSON)

- Key JSON: **`snake_case`** (selaras kolom DB Laravel) — `created_at`, `driver_id`, `total_weight_kg`
- Field boolean tetap pakai `is_*` / `has_*`
- Tanggal: ISO-8601 UTC — `"2026-05-11T10:30:00Z"`
- Enum value: lowercase snake — `"in_transit"`, `"picked_up"`
- Envelope response:
  ```json
  {
    "success": true,
    "data": { ... },
    "message": "string",
    "errors": null
  }
  ```
- Pagination: `data`, `meta: { current_page, per_page, total, last_page }`

---

## 6. Git

### 6.1 Branch
| Tipe | Pola | Contoh |
|------|------|--------|
| Feature | `feat/<short-desc>` | `feat/login-screen`, `feat/tracking-service` |
| Bugfix | `fix/<short-desc>` | `fix/login-crash-empty-branch` |
| Hotfix | `hotfix/<short-desc>` | `hotfix/token-expired-loop` |
| Chore | `chore/<short-desc>` | `chore/update-gradle` |
| Docs | `docs/<short-desc>` | `docs/erd-update` |
| Refactor | `refactor/<short-desc>` | `refactor/extract-repository` |

### 6.2 Commit (Conventional Commits)
Format: `<type>(<scope>): <subject>`

Type: `feat`, `fix`, `docs`, `style`, `refactor`, `perf`, `test`, `chore`, `build`, `ci`

Contoh:
- `feat(auth): tambah RegisterActivity`
- `fix(login): handle empty branch dropdown`
- `docs(erd): update tracking_logs schema`
- `chore(deps): bump material to 1.12.0`

Subject: lowercase awal, tanpa titik, ≤ 72 karakter, boleh bahasa Indonesia.

### 6.3 Tag versi
- Format **SemVer**: `vMAJOR.MINOR.PATCH` — `v0.1.0`, `v0.1.1`, `v1.0.0`

---

## 7. Dokumentasi (folder `docs/`)
- File: `NN-<kebab-case>.md` dengan urutan dua digit — `01-rules.md`, `07-naming-convention.md`
- Heading H1 = judul dokumen, H2 = section utama
- Diagram: Mermaid di dalam fenced code block ```` ```mermaid ````

---

## 8. Penegakan
- Code review wajib cek penamaan
- File yang tidak sesuai konvensi → rename di PR yang sama (jangan ditunda)
- Konvensi ini = **single source of truth**. Konflik dengan template generator → konvensi menang, sesuaikan file generated.
