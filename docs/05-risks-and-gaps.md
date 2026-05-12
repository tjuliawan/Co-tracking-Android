# 05 — Risiko & Gap

## Risiko teknis

| # | Risiko | Dampak | Mitigasi |
|---|--------|--------|----------|
| R1 | Driver di area sinyal jelek -> tracking gagal kirim | Data lokasi hilang | Buffer lokal (Room DB) + retry batch saat online |
| R2 | Battery drain karena GPS terus-menerus | Driver tidak mau pakai app | Pakai `FusedLocationProvider` PRIORITY_BALANCED, interval 30s, hanya saat `in_transit` |
| R3 | Token Sanctum bocor di device hilang | Akun bisa disalahgunakan | Token TTL + endpoint admin revoke + login wajib re-auth setelah X hari |
| R4 | MS SQL Server perlu lisensi (Std/Ent) | Biaya | Gunakan **SQL Server Express** untuk dev/MVP (free, max 10GB), upgrade saat produksi |
| R5 | Driver `sqlsrv` PHP harus diinstall manual (Linux/Windows) | Deploy susah | Dockerize Laravel dengan image yang sudah punya `sqlsrv` |
| R6 | Migration Laravel ada bbrp fitur MySQL-only | Migration error | Test migration di SQL Server sejak awal, hindari `ENUM` (pakai `string` + check constraint), hindari `unsignedBigInteger` (jadi `BIGINT` biasa di sqlsrv) |
| R7 | Volume `tracking_logs` cepat membengkak | Query lambat | Index composite + partitioning per bulan + arsip > 6 bulan |
| R8 | Aplikasi handheld banyak versi Android (minSdk 27) | Kompatibilitas | Test minimal di Android 8, 11, 14 |
| R9 | Driver mengaktifkan mock location | Data palsu | Cek `Location.isFromMockProvider` (API 18+), tolak + log |
| R10 | Race condition update status delivery (driver double-tap) | State invalid | Lock di service + idempotency key per request |
| R11 | Developer lain "nyolong" akses ke tabel `drvhub_*` lewat raw query | Coupling tinggi, susah dipecah | Code review wajib + lint rule (PHPStan custom) + dokumentasi boundary di [08-modular-monolith.md](08-modular-monolith.md) |
| R12 | Migration modul Driver_Hub konflik nama dengan modul existing | Migration gagal / data corrupt | Prefix `drvhub_` wajib di tiap tabel + `--pretend` review SQL sebelum eksekusi |
| R13 | `composer update` di app existing memecah dependency Driver_Hub (atau sebaliknya) | App down | Lock versi di `composer.json`, jalankan test full sebelum deploy |

## Gap fungsional (belum ada di MVP)

- **Web admin panel** untuk: verifikasi driver, CRUD company/branch/truck/customer, assign delivery, lihat peta real-time
- **Bukti pengiriman**: foto + tanda tangan saat `delivered` (perlu storage S3/Azure Blob)
- **Notifikasi push** ke driver saat ada assignment baru (FCM)
- **Offline mode** penuh (sekarang asumsinya selalu online untuk listing)
- **Multi-stop delivery** (1 trip banyak customer)
- **Laporan harian** per cabang
- **Audit log** lebih luas (siapa edit apa)
- **Bahasa lain** (sekarang ID-only)

## Gap arsitektur saat ini

- Semua activity masih pakai dummy data hard-coded -> belum ada Retrofit/Repository
- Tidak ada DI framework (Hilt/Koin) -> susah testing
- Belum ada error handling terpusat (timeout, no internet, 401 auto-logout)
- Belum ada unit test selain `ExampleUnitTest.kt`
- Belum ada CI/CD

## Asumsi

1. 1 driver = 1 device handheld pribadi (bukan shared)
2. Driver hanya bisa pegang ≤ 1 delivery `in_transit` sekaligus
3. Koordinat lokasi pakai WGS84 (decimal degrees)
4. Server timezone = UTC, konversi ke WIB di client
5. Volume target MVP: ≤ 50 driver, ≤ 500 delivery/hari per company
