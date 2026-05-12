# 10 — Design Aplikasi Driver_Hub

> Dokumen ini ringkasan **tujuan, fitur, panel, dan urutan pekerjaan** Driver_Hub.
> Detail teknis lain: [02-architecture.md](02-architecture.md), [04-workflow.md](04-workflow.md), [03-erd.md](03-erd.md).

---

## 1. Tujuan Aplikasi

**Driver_Hub** adalah aplikasi Android (handheld) untuk **driver truck** + panel web untuk **admin** & **super admin**, yang tujuannya:

1. **Melaksanakan pekerjaan pengiriman** — driver menerima job delivery, mengubah statusnya sampai selesai.
2. **Melacak posisi truck secara real-time** saat pengiriman berlangsung (GPS foreground service).
3. **Melaporkan progress & bukti** — foto bukti pickup/POD, alasan gagal, catatan.
4. **Memberi visibilitas ke admin/customer** — admin tahu siapa driver yang jalan, dimana, status apa.
5. **Audit trail** — semua perubahan status & titik GPS tersimpan untuk laporan & klaim.

Target user:
- **Driver** → app Android (handheld)
- **Admin cabang** → web panel
- **Super Admin (HO)** → web panel lintas cabang/company

---

## 2. Hierarki & Aktor

```mermaid
flowchart TD
    SA[Super Admin<br/>lintas company] --> CO[Company]
    CO --> BR[Branch / Cabang]
    AD[Admin Cabang] -.kelola.-> BR
    BR --> DR[Driver]
    BR --> TR[Truck]
    DR --> DEL[Delivery / Job]
    TR --> DEL
    DEL --> CUS[Customer / Tujuan]
    DEL --> LOG[Tracking Logs<br/>GPS]
    DEL --> SLOG[Status Logs]
```

Role:
| Role | Akses | Platform |
|---|---|---|
| `super_admin` | Semua company & branch | Web |
| `admin` | Hanya branch sendiri | Web |
| `driver` | Hanya delivery miliknya | Android |

---

## 3. Panel / Modul

Driver_Hub punya **2 panel**:

### A. Panel Android — Driver (handheld)
Untuk semua driver di lapangan. Login + operasional pengiriman.

Yang sudah ada: Splash, Login, Register, Main.
Yang direncanakan:
- Dashboard (job hari ini, status tracking)
- Daftar Delivery (assigned, in_progress, history) — 3 tipe: single_drop, multi_drop, shuttle
- Detail Delivery + tombol ubah status + upload bukti
- Untuk multi_drop: list stop terurut, status per stop, POD + ttd per stop
- Untuk shuttle: leg wizard + input qty botol isi/kosong per leg
- Tracking aktif (foreground service + notifikasi persistent)
- Profile + logout + ganti password

### B. Panel Web — Admin (Super Admin + Admin Cabang)
Satu panel web yang sama, fitur dibatasi berdasarkan **role**:

| Fitur | Admin Cabang | Super Admin |
|---|---|---|
| Login web | ✅ | ✅ |
| Dashboard | branch sendiri | lintas branch/company |
| Manajemen Driver (verifikasi, aktif/nonaktif, reset password) | branch sendiri | semua |
| Manajemen Truck (CRUD, assign) | branch sendiri | semua |
| Manajemen Customer | branch sendiri | semua |
| Create + Assign Delivery (3 tipe) | branch sendiri | semua |
| Live Map | branch sendiri | semua |
| Laporan (delivery, kinerja driver, GPS) | branch sendiri | semua |
| Manajemen Company & Branch | ❌ | ✅ |
| Manajemen Admin (user web) | ❌ | ✅ |
| Konfigurasi global (interval tracking, dll) | ❌ | ✅ |
| Audit log | ❌ | ✅ |

> Implementasi: 1 codebase panel web, navigasi & policy difilter via Laravel Gate berdasarkan `role` di `drvhub_users` (`admin` atau `super_admin`).

---

## 4. Fitur Utama

### 4.1 Authentication
- Register driver (status `pending` → harus diverifikasi admin)
- Login multi-tenant: pilih **Company → Branch → username/password**
- Session via Sanctum token, simpan di `SessionManager` (SharedPreferences)
- Logout, ganti password, lupa password (future)

### 4.2 Penerimaan Order — Scan QR SPK (Hybrid Push + Scan)
- **Model assignment**: dispatcher buat SPK berisi rute + jenis truck + **saran** driver/truck. Field `allow_reassign` mengizinkan driver/truck lain claim.
- Tabel inti: `drvhub_work_orders` (1 SPK = 1 delivery ATAU 1 shuttle_trip) + `drvhub_work_order_events` (audit checkpoint)
- QR berisi `qr_token` random (ULID), TTL default 8 jam
- **2 kali scan di pool** (PC dispatcher):
  - **Scan-Open**: di pool sebelum berangkat → claim SPK + lock driver+truck + status `accepted`
  - **Scan-Close**: di pool sesudah kembali → status `closed`, delivery/trip selesai
- **Geofence WAJIB**: scan harus dilakukan dalam radius `drvhub_pools.radius_m` (default 200m)
- Fallback `manual_code` 8 digit jika kamera bermasalah
- **Checkpoint update di lapangan** (tap tombol di app, bukan scan):
  - `arrived_pabrik` → `loaded` (+ no Surat Jalan + foto + qty)
  - `arrived_depo` → `unloaded` (+ no Surat Tanda Terima + foto + ttd + qty)
  - Multi-drop / multi-leg = event berulang per stop / per leg
- Detail flow: lihat [04-workflow.md §3A](04-workflow.md)

### 4.2 Delivery Management
- Admin **create + assign** delivery (driver + truck + customer + alamat)
- Driver lihat list delivery yang ditugaskan
- State machine status: `assigned → picked_up → in_transit → delivered / failed`
- Upload bukti: foto pickup, foto POD (Proof of Delivery), tanda tangan
- Catat alasan jika `failed`

### 4.3 GPS Tracking
- Foreground service aktif saat status `in_transit`
- Sampling 30 detik, batch upload 2 menit
- Simpan `lat, lng, accuracy, speed, recorded_at` ke `drvhub_tracking_logs`
- Live map di panel admin (polling/websocket future)

### 4.4 Notifikasi
- FCM push ke driver saat ada delivery baru di-assign (future)
- Notifikasi foreground saat tracking jalan
- Notifikasi admin saat delivery `delivered` / `failed` (future)

### 4.5 Pelaporan
- Laporan delivery per driver / per periode / per status
- Export Excel/PDF (future)
- Rekap KM tempuh per truck (dari tracking_logs)

### 4.6 Master Data
- Company, Branch (super admin)
- Truck, Driver, Customer (admin)

---

## 4A. Jenis Pengiriman yang Didukung

Driver_Hub melayani **3 tipe pengiriman** (field `drvhub_deliveries.type`):

### A. Single Drop — First Mile
- **Pola**: Pool → Pickup point (1 titik) → Drop point (1 titik) → selesai
- **Use case**: angkut barang dari supplier/pabrik ke gudang/hub
- **Status flow**: `assigned → arrived_pickup → picked_up → in_transit → arrived_drop → delivered`
- **Bukti**: 1 foto pickup + 1 foto POD
- **Field DB**: 1 row delivery, 1 origin, 1 destination

### B. Multi Drop — FMCG / Distribusi
- **Pola**: Pool → Pickup (1 titik, biasanya gudang/DC) → Drop 1 → Drop 2 → … → Drop N → kembali ke Pool
- **Use case**: distribusi **FMCG** ke banyak outlet/toko/customer dalam satu trip (sembako, minuman, snack, dll). 1 truck muat barang campuran untuk N tujuan.
- **Karakteristik FMCG**:
  - Tiap stop punya **surat jalan / DO** sendiri (nomor unik per outlet)
  - Tiap stop bawa **multi-SKU** dengan qty berbeda (perlu detail item per stop)
  - Bisa terjadi **partial delivery** (outlet tutup, qty kurang, retur barang rusak)
  - Urutan stop biasanya sudah dioptimalkan rute oleh admin
- **Status flow per stop**: `pending → arrived → unloaded → done` (atau `failed_stop` dengan alasan: toko tutup, ditolak, qty kurang, retur)
- **Bukti**: 1 foto pickup di gudang + **per stop**: foto POD + tanda tangan penerima + nota qty diterima (vs qty yang dimuat)
- **Field DB**: 1 row `drvhub_deliveries` induk + N row `drvhub_delivery_stops` (urutan, alamat, customer, no_DO, ETA, status, bukti) + `drvhub_delivery_stop_items` (SKU + qty_planned + qty_delivered + qty_returned)
- **Catatan**: stop bisa di-skip / partial dengan alasan, delivery induk tetap lanjut sampai stop terakhir, lalu truck balik ke pool

### C. Shuttle — Loop Botol Air Minum (Galon/Jug)
- **Pola tetap berulang**:
  ```
  Pool → Pabrik (ambil botol isi)
       → Depo (turunkan botol isi + ambil botol kosong)
       → Pool
       → Pabrik (kembalikan botol kosong + ambil botol isi)
       → Depo (loop)
       → ...
  ```
- **Use case**: shuttle internal jug air minum antara pabrik ↔ depo
- **1 "trip shuttle"** = 1 loop lengkap (Pool→Pabrik→Depo→Pool), atau bisa juga didefinisikan per leg
- **Step terstruktur (state per leg)**:
  | # | Leg | Aksi |
  |---|---|---|
  | 1 | Pool → Pabrik | drive |
  | 2 | Pabrik | muat botol isi (catat qty) |
  | 3 | Pabrik → Depo | drive (GPS aktif) |
  | 4 | Depo | turunkan botol isi (catat qty) |
  | 5 | Depo | muat botol kosong (catat qty) |
  | 6 | Depo → Pool | drive |
  | 7 | Pool | selesai leg / cek ulang |
- **Bukti**: foto + qty botol di setiap titik load/unload (rekonsiliasi kosong vs isi)
- **Field DB**: tabel `drvhub_shuttle_trips` + `drvhub_shuttle_legs` (sequence, location, action `load_full|unload_full|load_empty|unload_empty`, qty, photo, timestamp)
- **Tracking GPS**: aktif dari leg pertama meninggalkan pool sampai kembali ke pool

### Ringkasan perbedaan

| Aspek | Single Drop | Multi Drop | Shuttle |
|---|---|---|---|
| Pickup point | 1 | 1 | berulang (pabrik) |
| Drop point | 1 | N | berulang (depo) |
| Item tracked | barang | barang | qty botol isi + kosong (2 arah) |
| Trip selesai bila | sampai drop | semua stop done | kembali ke pool / shift habis |
| Tabel inti | `deliveries` | `deliveries` + `delivery_stops` | `shuttle_trips` + `shuttle_legs` |
| Tipe enum | `single_drop` | `multi_drop` | `shuttle` |

> ⚠️ Karena tipe shuttle punya struktur sangat berbeda (loop + rekonsiliasi qty 2 arah), kemungkinan **dipisah tabel** dari `drvhub_deliveries`, tidak dipaksa masuk ke skema delivery biasa. Detail final akan ditentukan di [03-erd.md](03-erd.md).

---

## 5. Urutan Pekerjaan (End-to-End)

### 5.1 Setup awal (Super Admin)
```
1. Super Admin login (web)
2. Buat Company
3. Buat Branch untuk Company
4. Buat akun Admin untuk Branch
```

### 5.2 Onboarding (Admin Cabang)
```
1. Admin login (web)
2. Tambah Truck cabang
3. Tunggu Driver register dari app → muncul di list "pending"
4. Admin verifikasi → status driver jadi 'active'
5. Driver bisa login
```

### 5.3 Siklus harian pengiriman
```mermaid
flowchart TD
    A1[Dispatcher: buat SPK<br/>rute + truck type +<br/>suggested driver/truck + allow_reassign] --> A2[Driver datang ke PC Dispatcher]
    A2 --> A3[Driver: Scan-OPEN QR di app]
    A3 --> A4{Geofence pool +<br/>driver authorized?}
    A4 -- Tidak --> A5[Error: OUT_OF_POOL /<br/>NOT_AUTHORIZED]
    A5 --> A2
    A4 -- Ya --> A6[SPK: status=accepted<br/>truck+driver ter-lock<br/>GPS tracking start]
    A6 --> A7[Driver berangkat ke Pabrik]
    A7 --> A8[Tap 'Sampai Pabrik' →<br/>event arrived_pabrik]
    A8 --> A9[Muat barang →<br/>tap 'Selesai Muat' +<br/>isi No Surat Jalan + foto + qty]
    A9 --> A10[Driver berangkat ke Depo]
    A10 --> A11[Tap 'Sampai Depo' →<br/>event arrived_depo]
    A11 --> A12[Bongkar barang →<br/>tap 'Selesai Bongkar' +<br/>isi No Surat Tanda Terima + foto + ttd + qty]
    A12 --> A13[Driver kembali ke Pool]
    A13 --> A14[Scan-CLOSE QR di app]
    A14 --> A15{Geofence pool?}
    A15 -- Ya --> A16[SPK: status=closed<br/>GPS tracking stop<br/>rekonsiliasi qty]
    A16 --> A17[Admin: lihat ringkasan +<br/>laporan tergenerate]
```

> Untuk **multi-drop**: langkah A11-A12 berulang per stop (event `arrived_stop` + `unloaded` per outlet).
> Untuk **shuttle multi-loop**: langkah A7-A12 berulang berkali-kali sebelum A13 (scan-close).

### 5.4 Urutan per Activity Android (yang sudah / akan dibuat)
| # | Activity | Status | Fungsi |
|---|---|---|---|
| 1 | `SplashScreenActivity` | ✅ ada | Animasi + cek session |
| 2 | `LoginActivity` | ✅ ada | Pilih company→branch + login |
| 3 | `RegisterActivity` | ✅ ada | Daftar driver baru (pending) |
| 4 | `MainActivity` | ✅ ada | Dashboard + entry point fitur |
| 5 | `ScanSpkActivity` | ⏳ todo | Scan QR SPK di pool (ML Kit) + fallback manual_code |
| 6 | `DeliveryListActivity` | ⏳ todo | List job (tab: today / history) |
| 7 | `DeliveryDetailActivity` | ⏳ todo | Detail + tombol ubah status |
| 8 | `ProofUploadActivity` | ⏳ todo | Foto pickup / POD + ttd |
| 9 | `TrackingService` | ⏳ todo | Foreground GPS service |
| 10 | `ProfileActivity` | ⏳ todo | Info user + logout + ganti password |
| 11 | `MapActivity` | ⏳ todo (opsional) | Lihat rute & posisi sendiri |

### 5.5 Urutan pengembangan (saran roadmap)
Lihat juga [06-roadmap.md](06-roadmap.md).

```
M1  Backend skeleton: module DriverHub, auth, migration drvhub_companies/branches/users
M2  Android: integrasi Login + Register real (replace dummy)
M3  Backend: deliveries (single_drop), status logs, FormRequest, Service
M4  Android: DeliveryList + DeliveryDetail + ubah status
M5  Android: ProofUpload (foto multipart) + storage Laravel
M6  Backend: tracking_logs + batch endpoint
M7  Android: TrackingService foreground + permission flow
M8  Panel Web (Admin role): dashboard + verifikasi driver + assign delivery
M9  Panel Web: Live Map + laporan
M10 Panel Web (Super Admin role): manage company/branch/admin/global config
M11 Multi-drop (FMCG): stops + stop_items + UI Android + UI admin
M12 Shuttle (jug air): shuttle_trips + legs + UI Android + rekonsiliasi qty
```

---

## 6. Ringkasan Visual

```mermaid
flowchart LR
    subgraph Driver["Panel A — Android (Driver)"]
        D1[Login] --> D2[Dashboard]
        D2 --> D3[Delivery List]
        D3 --> D4[Detail + Status]
        D4 --> D5[Upload Bukti]
        D4 --> D6[Tracking GPS]
    end
    subgraph Web["Panel B — Web (Admin + Super Admin)"]
        direction TB
        W0[Login Web]
        W0 --> W1{Role?}
        W1 -- admin --> WA[Scope: branch sendiri<br/>Verifikasi Driver, Manage Truck/Customer,<br/>Create Delivery, Live Map, Laporan]
        W1 -- super_admin --> WS[Scope: lintas branch/company<br/>+ Manage Company/Branch, Manage Admin,<br/>Konfigurasi global, Audit log]
    end
    WA --> D3
    WS --> WA
    D6 --> WA
    D5 --> WA
```

---

## 7. Referensi cepat

- Detail flow per fitur → [04-workflow.md](04-workflow.md)
- Arsitektur teknis → [02-architecture.md](02-architecture.md)
- Skema database → [03-erd.md](03-erd.md)
- Aturan coding → [01-rules.md](01-rules.md)
- Roadmap implementasi → [06-roadmap.md](06-roadmap.md)
