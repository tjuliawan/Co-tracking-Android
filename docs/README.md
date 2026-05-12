# Driver_Hub — Dokumentasi

> Codename / package legacy: `coatracking`. Branding resmi: **Driver_Hub**.

Aplikasi Android untuk **driver truck** dalam melaksanakan, melaporkan, dan meng-update pekerjaan pengiriman. Fitur utama: ambil job, jalankan pengiriman, tracking posisi truk real-time, update status di tiap titik, dashboard operasional per cabang per perusahaan.

## Konvensi penting
- **Nama aplikasi**: Driver_Hub (display di splash, launcher, header)
- **Prefix tabel DB**: semua tabel diawali `drvhub_` (mis. `drvhub_companies`, `drvhub_deliveries`)
- **Package Android (saat ini)**: `com.example.coatracking` — rencana rename ke `com.driverhub.app` di milestone refactor

## 🚨 HARD RULE — DB EXISTING

> Project ini berjalan di atas MS SQL Server yang **sudah dipakai produksi**.
>
> **DILARANG mengubah apapun** (`ALTER`/`DROP`/`RENAME`/`INSERT`/`UPDATE`/`DELETE`/`CREATE INDEX`/`TRIGGER`/dll) pada objek database yang **TIDAK** ber-prefix `drvhub_`.
>
> Hanya boleh: **CREATE objek baru ber-prefix `drvhub_`**, dan **SELECT (read-only)** ke tabel existing via Service kontrak.
>
> Detail lengkap + checklist deploy: **[09-database-safety.md](09-database-safety.md)** (wajib baca).

## Stack
- **Mobile**: Android (Kotlin, Material 3, minSdk 27)
- **Backend**: Laravel 11 (PHP 8.2+) sebagai **Modular Monolith** — Driver_Hub adalah satu modul terisolasi di dalam Laravel app yang share DB dengan aplikasi existing
- **Database**: Microsoft SQL Server (driver `sqlsrv`) — **shared dengan aplikasi lain**, modul Driver_Hub hanya menyentuh tabel ber-prefix `drvhub_`
- **Realtime tracking**: HTTP polling untuk MVP, opsional Pusher/WebSocket di fase berikut

## Struktur dokumentasi
| File | Isi |
|------|-----|
| [01-rules.md](01-rules.md) | Aturan coding, naming, dan business rules |
| [02-architecture.md](02-architecture.md) | Arsitektur sistem (mobile + backend + DB) |
| [03-erd.md](03-erd.md) | Entity Relationship Diagram (MS SQL) |
| [04-workflow.md](04-workflow.md) | Sequence diagram alur kerja utama |
| [05-risks-and-gaps.md](05-risks-and-gaps.md) | Risiko, gap, dan asumsi |
| [06-roadmap.md](06-roadmap.md) | Roadmap MVP -> v1 -> v2 |
| [07-naming-convention.md](07-naming-convention.md) | Naming convention semua layer (Android, Laravel, DB, API, Git) |
| [08-modular-monolith.md](08-modular-monolith.md) | Arsitektur modular monolith, isolasi modul, deploy non-disruptive |
| [09-database-safety.md](09-database-safety.md) | **HARD RULES** — dilarang ubah DB existing. Wajib baca sebelum tulis migration |
| [10-app-design.md](10-app-design.md) | Tujuan aplikasi, panel, fitur, urutan kerja, jenis pengiriman |

## Jenis Pengiriman yang Didukung
Lihat detail di [10-app-design.md §4A](10-app-design.md):
1. **Single Drop (first mile)** — Pool → 1 Pickup → 1 Drop
2. **Multi Drop (FMCG)** — Pool → 1 Pickup (gudang/DC) → N Drop (outlet) → balik Pool. Multi-SKU per stop, qty planned vs delivered vs returned
3. **Shuttle (jug air minum)** — loop Pool ↔ Pabrik ↔ Depo, rekonsiliasi qty botol isi & kosong 2 arah

## Fitur MVP (v0.1)
1. **Auth**: register & login driver (company + branch + username/password) dengan session token
2. **Dashboard**: status driver, ringkasan pengiriman hari ini, tombol mulai/akhiri tracking
3. **Daftar Pengiriman**: list delivery yang ditugaskan ke driver (3 tipe: single_drop, multi_drop, shuttle)
4. **Tracking GPS**: kirim lokasi truk berkala saat tracking aktif
5. **Update Status Pengiriman**: ubah status sesuai tipe pengiriman (lihat state machine di [04-workflow.md](04-workflow.md))
6. **Bukti pengiriman**: foto pickup/POD + ttd penerima; untuk shuttle: qty botol isi/kosong per leg
