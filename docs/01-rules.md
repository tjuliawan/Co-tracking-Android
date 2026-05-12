# 01 — Aturan

> 🚨 **Baca dulu**: [09-database-safety.md](09-database-safety.md) — hard rule dilarang mengubah DB existing. Semua aturan di bawah tunduk pada aturan tersebut.

## Coding rules

### Android (Kotlin)
- Package: `com.example.coatracking`
- Bahasa UI: **Indonesia**, taruh di `res/values/strings.xml` — JANGAN hardcode di kode/layout
- Naming:
  - Class: `PascalCase` (`LoginActivity`, `SessionManager`)
  - Variable/fun: `camelCase`
  - Resource id: `snake_case` dengan prefix tipe (`btn_login`, `txt_username`, `ic_truck`, `bg_card_rounded`)
  - Drawable: `ic_*` icon, `bg_*` background, `img_*` image
- Layout: `ConstraintLayout` + `NestedScrollView` untuk form panjang. Pakai `Guideline` 6%/94% supaya responsive di tablet
- Corner radius standar: **16dp** (card kecil), **24dp** (card besar), **28dp** (header bottom)
- Warna ambil dari `colors.xml`, JANGAN literal hex di layout
- Snackbar untuk notifikasi singkat, `MaterialAlertDialog` untuk konfirmasi destruktif (logout, batal kirim)
- Setiap Activity baru harus `exported="false"` kecuali launcher

### Backend (Laravel — Modular Monolith)
- PHP 8.2+, Laravel 11
- **Arsitektur**: modular monolith. Semua kode Driver_Hub di `app/Modules/DriverHub/` (namespace `App\Modules\DriverHub\*`). Detail: [08-modular-monolith.md](08-modular-monolith.md)
- **DB share dengan modul existing** — JANGAN ubah connection `sqlsrv` global (`'prefix'` tetap kosong). Tabel Driver_Hub selalu ditulis lengkap dengan prefix `drvhub_`
- Modul Driver_Hub TIDAK boleh akses tabel modul lain langsung. Modul lain TIDAK boleh akses tabel `drvhub_*` langsung. Komunikasi via Service kontrak atau Event
- Tidak ada Foreign Key fisik lintas modul. Pakai `legacy_<x>_id BIGINT NULL` jika perlu referensi
- Konvensi: PSR-12, route REST diawali `/api/v1/driver-hub/<resource>`
- Controller kurus, logic di Service class (`app/Modules/DriverHub/Services/`)
- Validation pakai FormRequest (`app/Modules/DriverHub/Http/Requests/`)
- Response API selalu envelope:
  ```json
  { "success": true, "data": {...}, "message": "..." }
  ```
- Auth: Laravel Sanctum dengan **guard terpisah** `driver-hub-api` (provider `drvhub_users`). Token disimpan di Android via `SessionManager` (SharedPreferences)
- Migration nama tabel: `snake_case` jamak dengan **prefix `drvhub_` ditulis eksplisit** di tiap migration & model (`drvhub_companies`, `drvhub_branches`, `drvhub_deliveries`)
- Tipe data MS SQL (lihat ERD): `nvarchar` untuk string, `datetime2` untuk timestamp, `bit` untuk boolean

### Database (MS SQL Server)
- Primary key: `BIGINT IDENTITY(1,1)` (kecuali tabel ber-skala besar pakai `UNIQUEIDENTIFIER`)
- Timestamp standar: `created_at DATETIME2`, `updated_at DATETIME2`, `deleted_at DATETIME2 NULL` (soft delete)
- Collation: `SQL_Latin1_General_CP1_CI_AS` (default), kolom Indonesia tetap aman karena pakai `NVARCHAR`
- Geo column: `GEOGRAPHY` untuk titik lokasi truck (`tracking_logs.location`)
- Index wajib untuk FK dan kolom yang sering difilter (status, driver_id, branch_id, created_at)

## Business rules

### Hierarki
- 1 **Company** punya banyak **Branch**
- 1 **Branch** punya banyak **User** (Driver / Admin / SuperAdmin)
- 1 **Branch** punya banyak **Truck**
- 1 **Delivery** = 1 Branch + 1 Driver + 1 Truck + 1 Customer

### User & Role
- Role: `super_admin` (lintas company), `admin` (per branch), `driver` (handheld)
- Driver hanya bisa lihat & ubah Delivery yang `driver_id = self`
- Admin hanya bisa lihat data branch-nya sendiri
- Register dari aplikasi handheld = role default `driver` dan **harus diverifikasi admin** sebelum bisa login (status `pending` -> `active`)

### Delivery
- Status flow: `assigned` -> `picked_up` -> `in_transit` -> `delivered` ATAU `failed`
- Driver TIDAK bisa skip status (mis. dari `assigned` langsung `delivered`)
- Status `delivered` & `failed` = final, tidak bisa diubah lagi
- Setiap perubahan status dicatat di `delivery_status_logs`

### Tracking
- Tracking aktif HANYA jika driver punya delivery `in_transit`
- Interval kirim lokasi: 30 detik (configurable)
- Lokasi disimpan di `tracking_logs` (audit) — bukan di-update di tabel truck
- Field wajib: `latitude`, `longitude`, `accuracy`, `speed`, `recorded_at`

### Session (Android)
- Token Sanctum disimpan di SharedPreferences `coatracking_session`
- Auto-logout jika API balikin `401` dua kali berturut-turut
- "Remember me" = default true (sesuai pesan user: tidak perlu login lagi kalau belum logout)
