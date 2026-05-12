# 06 — Roadmap

## v0.1 — MVP Handheld + Backend Dasar

**Tujuan**: driver bisa login, lihat delivery, ubah status, tracking GPS aktif.

### Android
- [x] Splash screen
- [x] Login (company + branch + user/pass)
- [x] Register driver
- [x] Dashboard dummy
- [x] Session via SharedPreferences
- [ ] Integrasi Retrofit + ApiClient + interceptor token
- [ ] AuthRepository (login/register/me/logout) ke API real
- [ ] **ScanSpkActivity** (ML Kit QR scanner + fallback manual_code + kirim GPS)
- [ ] DeliveryListActivity + DeliveryDetailActivity
- [ ] TrackingService (foreground + notif persistent)
- [ ] Buffer lokal pakai Room untuk titik offline

### Backend (Laravel — modul Driver_Hub)
- [ ] Buat folder modul `app/Modules/DriverHub/` + namespace `App\Modules\DriverHub`
- [ ] `DriverHubServiceProvider` registered di `bootstrap/providers.php`
- [ ] Migration semua tabel **dengan prefix `drvhub_` eksplisit** (lihat ERD)
- [ ] Seeder: 1 super_admin, 2 company, 4 branch, beberapa pool/truck/customer dummy
- [ ] Auth Sanctum guard `driver-hub-api` + provider `drvhub_users`
- [ ] Endpoint `/api/v1/driver-hub/*`: auth, companies, branches, pools, work-orders, deliveries, tracking
- [ ] **Work Order + scan QR**: issue, scan (geofence check), expire, regenerate
- [ ] Delivery status transition + log + Event `DeliveryStatusChanged`
- [ ] Policy + middleware role
- [ ] Feature flag `DRIVER_HUB_ENABLED` di `.env`
- [ ] Smoke test: pastikan endpoint modul existing TIDAK terpengaruh

### Infra
- [ ] Docker Compose: app (php-fpm+sqlsrv) + nginx + mssql
- [ ] `.env.example`
- [ ] Postman collection

---

## v0.2 — Reliability & Bukti Kirim

- [ ] Foto bukti + tanda tangan di status `delivered` (upload ke storage)
- [ ] Offline-first untuk listing delivery (cache Room)
- [ ] Retry & backoff di tracking upload
- [ ] Cek mock location + tolak
- [ ] Unit test backend (PHPUnit) untuk DeliveryStatusService
- [ ] Crashlytics di Android

---

## v1.0 — Web Admin Panel

- [ ] Inertia + Vue / Blade admin panel
- [ ] Verifikasi driver pending
- [ ] CRUD Company / Branch / Truck / Customer
- [ ] Assign delivery ke driver + truck
- [ ] **Live map** semua truk per branch (Leaflet + tracking_logs)
- [ ] Laporan harian (PDF/Excel)
- [ ] Manajemen role & user

---

## v1.2 — Multi-Drop (FMCG)

- [ ] Tabel `drvhub_delivery_stops` + `drvhub_delivery_stop_items` (planned/delivered/returned qty)
- [ ] Android: UI list stop terurut, status per stop, partial delivery + alasan
- [ ] Backend: state machine per stop + agregat status induk
- [ ] Bukti POD + ttd per stop

---

## v1.3 — Shuttle (Loop Jug Air Minum)

- [ ] Tabel `drvhub_shuttle_trips` + `drvhub_shuttle_legs` (action: load_full/unload_full/load_empty/unload_empty + qty)
- [ ] Android: UI leg wizard (Pool→Pabrik→Depo→Pool), input qty per load/unload
- [ ] Rekonsiliasi: qty botol isi vs kosong (selisih per trip)
- [ ] Tracking GPS aktif sepanjang trip (multi-leg)

---

## v1.5 — Notifikasi & Optimasi Rute

- [ ] FCM push: assignment baru, status berubah
- [ ] ETA otomatis (Google Distance Matrix / OSRM)
- [ ] Geofencing: auto-update `arrived` saat truck dekat titik stop
- [ ] Route optimization untuk multi-drop (TSP / OR-Tools)

---

## v2.0 — Skala & Analytics

- [ ] Partition `tracking_logs` per bulan + arsip cold storage
- [ ] WebSocket (Pusher / Soketi) untuk live map real-time tanpa polling
- [ ] Dashboard analytics: utilisasi truk, on-time rate, jam kerja driver
- [ ] Multi-bahasa (EN)
- [ ] iOS app (opsional)

---

## Catatan prioritas
- **Stop dulu di v0.1** sebelum lanjut — pastikan E2E (Android <-> Laravel <-> SQL Server) jalan
- Web admin (v1.0) WAJIB sebelum produksi karena driver butuh diverifikasi & di-assign
- Tracking real-time WebSocket bisa ditunda — HTTP polling cukup untuk MVP
