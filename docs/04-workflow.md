# 04 — Workflow

## 1. Splash + Session Check

```mermaid
sequenceDiagram
    actor Driver
    participant Splash as SplashScreenActivity
    participant SM as SessionManager
    participant Login as LoginActivity
    participant Main as MainActivity

    Driver->>Splash: Buka app
    Splash->>Splash: Animasi 1800ms
    Splash->>SM: isLoggedIn()?
    alt Token tersimpan
        SM-->>Splash: true
        Splash->>Main: startActivity
    else Belum login
        SM-->>Splash: false
        Splash->>Login: startActivity
    end
```

## 2. Register Driver Baru

```mermaid
sequenceDiagram
    actor Driver
    participant App as RegisterActivity
    participant API as Laravel API
    participant DB as MS SQL Server
    actor Admin

    Driver->>App: Pilih company + branch, isi data, submit
    App->>App: Validasi (email, phone, password match, TnC)
    App->>API: POST /api/v1/auth/register
    API->>API: Validate FormRequest
    API->>DB: INSERT INTO users (status='pending')
    DB-->>API: id
    API-->>App: 201 {success:true, message:"Menunggu verifikasi admin"}
    App->>App: Snackbar + balik ke Login
    Note over Admin: Admin verifikasi di web panel
    Admin->>API: PATCH /api/v1/admin/users/{id} status=active
    API->>DB: UPDATE users SET status='active'
```

## 3. Login + Simpan Session

```mermaid
sequenceDiagram
    actor Driver
    participant App as LoginActivity
    participant API as Laravel API
    participant DB as MS SQL Server
    participant SM as SessionManager
    participant Main as MainActivity

    Driver->>App: Pilih company -> branch -> isi user/pass
    App->>App: Validasi field
    App->>API: POST /api/v1/auth/login
    API->>DB: SELECT user WHERE username + branch
    DB-->>API: user row
    API->>API: Hash check + status='active'?
    alt Valid
        API->>DB: INSERT personal_access_tokens
        API-->>App: 200 {token, user}
        App->>SM: saveSession(token, company, branch, username)
        App->>Main: startActivity (clearTop)
    else Invalid
        API-->>App: 401 {message}
        App->>App: Tampilkan error
    end
```

## 3A. Penerimaan & Eksekusi Order — Scan QR SPK (Open ↔ Close)

**Model**: Dispatcher menerbitkan SPK (Surat Perintah Kerja) yang berisi:
- Nomor SPK + QR code
- Ringkasan rute (mis. Pool → Pabrik Bekasi → Depo Cibitung → Pool)
- Jenis kendaraan yang dibutuhkan (`required_truck_type`)
- **Saran** driver + truck (`suggested_driver_id`, `suggested_truck_id`) — boleh kosong
- Flag `allow_reassign`: jika `true`, driver/truck lain boleh **claim** SPK ini (override saran)

SPK menempel ke **lokasi & waktu**: tiap titik kerja (pabrik, depo, dst) ada **checkpoint** yang harus di-update driver dari app. Trip selesai saat driver kembali ke pool dan **scan close** di PC dispatcher.

### 3A.1 Alur lengkap (single trip)

```mermaid
sequenceDiagram
    actor Dispatcher
    actor Driver
    participant Web as Panel Web (PC Dispatcher)
    participant App as DriverHub Android
    participant API as Laravel API
    participant DB as MS SQL Server

    %% --- 1. Issue SPK ---
    Dispatcher->>Web: Buat SPK (rute, truck type,<br/>suggested driver/truck, allow_reassign)
    Web->>API: POST /work-orders
    API->>DB: INSERT drvhub_work_orders<br/>(status='issued', qr_token, manual_code, expires_at)
    API-->>Web: 201 {qr_token, code}
    Web->>Web: Tampilkan QR + No SPK di layar PC

    %% --- 2. Scan OPEN di pool ---
    Note over Driver: Driver datang ke meja dispatcher (di pool)
    Driver->>App: Tap "Scan SPK"
    App->>App: Kamera + decode QR + ambil GPS
    App->>API: POST /work-orders/scan-open<br/>{qr_token, lat, lng, claimed_truck_id}
    API->>DB: SELECT work_order + pool
    API->>API: Cek geofence (pool radius)
    alt Suggested driver = current OR allow_reassign=true
        API->>API: Lock SPK (UPDATE WHERE status='issued')
        API->>DB: UPDATE work_orders<br/>SET claimed_driver_id=current, claimed_truck_id=...,<br/>status='accepted', accepted_at, accept_lat, accept_lng
        API->>DB: INSERT work_order_events (event_type='scan_open')
        API-->>App: 200 {work_order + route detail}
        App->>App: Buka layar Trip Detail + checkpoint list
    else Driver bukan suggested + allow_reassign=false
        API-->>App: 422 NOT_AUTHORIZED
    else Sudah diklaim driver lain
        API-->>App: 422 ALREADY_CLAIMED
    else Di luar pool
        API-->>App: 422 OUT_OF_POOL
    end

    %% --- 3. Checkpoint Pabrik (loading) ---
    Note over Driver: Driver berangkat ke pabrik
    Driver->>App: Tap "Sampai Pabrik"
    App->>API: POST /work-orders/{id}/events<br/>{event_type:'arrived_pabrik', lat, lng, location_label}
    API->>DB: INSERT work_order_events
    API-->>App: 200
    Note over Driver: Driver muat barang di pabrik
    Driver->>App: Tap "Selesai Muat" + isi No Surat Jalan + foto + qty
    App->>API: POST /work-orders/{id}/events<br/>{event_type:'loaded', surat_jalan_no, photo, qty_full, notes}
    API->>DB: INSERT work_order_events
    API->>DB: UPDATE work_orders status='in_progress'
    API-->>App: 200

    %% --- 4. Checkpoint Depo (unloading) ---
    Note over Driver: Driver jalan ke depo (GPS tracking aktif)
    Driver->>App: Tap "Sampai Depo"
    App->>API: POST .../events {event_type:'arrived_depo', lat, lng}
    Note over Driver: Driver turunkan barang di depo
    Driver->>App: Tap "Selesai Bongkar" + isi No Surat Tanda Terima<br/>+ foto + ttd penerima + qty (untuk shuttle: qty_full keluar + qty_empty masuk)
    App->>API: POST .../events {event_type:'unloaded', tanda_terima_no, photo, signature, qty_full, qty_empty}
    API->>DB: INSERT work_order_events

    %% --- 5. Scan CLOSE di pool ---
    Note over Driver: Driver kembali ke pool
    Driver->>App: Tap "Scan SPK (Selesai)"
    App->>App: Scan QR yang sama / cetak ulang dispatcher
    App->>API: POST /work-orders/scan-close {qr_token, lat, lng}
    API->>API: Cek geofence pool + status='in_progress'
    API->>DB: UPDATE work_orders<br/>status='closed', closed_at, close_lat, close_lng
    API->>DB: INSERT work_order_events (event_type='scan_close')
    API->>DB: UPDATE deliveries/shuttle_trips status='completed', delivered_at/ended_at
    API-->>App: 200 {summary, rekonsiliasi}
    App->>App: Tampilkan ringkasan + balik ke Dashboard
```

### 3A.2 Aturan inti

| Aspek | Aturan |
|---|---|
| **Pre-assignment fleksibel** | SPK boleh punya `suggested_driver_id`/`suggested_truck_id` (saran), boleh juga kosong. Field `allow_reassign` mengizinkan driver/truck lain claim. |
| **Locking saat scan open** | `UPDATE drvhub_work_orders SET claimed_*=..., status='accepted' WHERE id=? AND status='issued'`. Race condition diatasi atomik. |
| **2 kali scan** | **Open** (di pool, sebelum berangkat) → status `issued`→`accepted`. **Close** (di pool, setelah kembali) → status `in_progress`→`closed`. Keduanya pakai `qr_token` yang sama, divalidasi geofence pool. |
| **Checkpoint update** | Setiap titik penting di-tap manual oleh driver: `arrived_pabrik`, `loaded` (+surat jalan), `arrived_depo`, `unloaded` (+surat tanda terima). Disimpan ke `drvhub_work_order_events`. |
| **Surat Jalan** (loading note) | Wajib diisi saat `loaded` di pabrik: nomor + foto + qty + catatan. |
| **Surat Tanda Terima** (POD) | Wajib diisi saat `unloaded` di depo: nomor + foto + ttd penerima + qty diterima. |
| **GPS tracking** | Auto-aktif setelah `scan_open`, auto-stop setelah `scan_close`. Link ke `delivery_id` atau `shuttle_trip_id`. |
| **Multi-drop / multi-leg** | Untuk multi-drop: tiap stop = 1 event `arrived_stop` + 1 event `unloaded` (atau `failed_stop`). Untuk shuttle multi-loop: pola pabrik→depo terjadi berkali-kali sebelum close. |

### 3A.3 State Machine SPK

```mermaid
stateDiagram-v2
    [*] --> issued: Dispatcher buat SPK
    issued --> accepted: Driver scan-open di pool
    accepted --> in_progress: Event 'loaded' pertama
    in_progress --> closed: Driver scan-close di pool
    issued --> expired: expires_at lewat
    issued --> cancelled: Dispatcher batalkan
    accepted --> released: Driver tolak setelah accept<br/>(harus disetujui dispatcher)
    closed --> [*]
    expired --> [*]
    cancelled --> [*]
    released --> issued: Reissue ke driver lain
```

### 3A.4 Edge cases

| Kasus | Penanganan |
|---|---|
| Suggested driver tidak hadir, driver lain mau ambil | Cek `allow_reassign=true` → boleh; kalau `false` → dispatcher harus override manual di web (set `allow_reassign=true` atau ubah `suggested_driver_id`) |
| Truck rusak, driver pakai truck lain | Saat scan-open, app kirim `claimed_truck_id` dari pilihan driver (dari daftar truck aktif yang tidak dipakai SPK lain) |
| Driver lupa scan-close, langsung pulang | SPK tetap `in_progress`. Esok pagi dispatcher bisa **force-close** via web (audit: `closed_by_admin=true`) |
| Driver scan QR SPK lain (salah scan) | API resolve `qr_token` → kalau bukan untuk driver ini + `allow_reassign=false` → 422 |
| QR rusak / kamera mati | Fallback input `manual_code` 8 digit (sama hasilnya) |
| Surat jalan / tanda terima lupa diisi | Tombol "Sampai" boleh, tapi tombol "Berangkat ke titik berikutnya" / scan-close **dikunci** sampai surat jalan/tanda terima terisi |



## 4. Tracking GPS Aktif

```mermaid
sequenceDiagram
    actor Driver
    participant Main as MainActivity
    participant Svc as TrackingService<br/>(foreground)
    participant GPS as FusedLocationProvider
    participant API as Laravel API
    participant DB as MS SQL Server

    Driver->>Main: Tap "Mulai Tracking"
    Main->>Main: Cek ada delivery in_transit?
    Main->>Svc: startForegroundService
    Svc->>GPS: requestLocationUpdates(30s)
    loop Setiap 30 detik
        GPS-->>Svc: Location(lat, lng, accuracy, speed)
        Svc->>Svc: Buffer titik
    end
    loop Setiap 2 menit (batch)
        Svc->>API: POST /api/v1/tracking (batch)
        API->>DB: INSERT tracking_logs (multi-row)
        DB-->>API: OK
        API-->>Svc: 200
    end
    Driver->>Main: Tap "Akhiri Tracking"
    Main->>Svc: stopService
    Svc->>API: Flush remaining buffer
```

## 5. Update Status Delivery

```mermaid
sequenceDiagram
    actor Driver
    participant App as DeliveryDetailActivity
    participant API as Laravel API
    participant SVC as DeliveryStatusService
    participant DB as MS SQL Server

    Driver->>App: Tap "Picked Up"
    App->>API: PATCH /api/v1/deliveries/{id}/status {to:'picked_up'}
    API->>SVC: changeStatus(delivery, to, user)
    SVC->>SVC: Validasi: driver pemilik? state transition valid?
    alt Transisi valid
        SVC->>DB: BEGIN TRAN
        SVC->>DB: UPDATE deliveries SET status, picked_up_at
        SVC->>DB: INSERT delivery_status_logs
        SVC->>DB: COMMIT
        SVC-->>API: ok
        API-->>App: 200 {delivery}
        App->>App: Refresh UI + Snackbar
    else Transisi invalid
        SVC-->>API: throw 422
        API-->>App: 422 {message}
    end
```

## 6. State Machine Delivery (Single Drop)

```mermaid
stateDiagram-v2
    [*] --> assigned: Admin assign ke driver
    assigned --> picked_up: Driver ambil barang
    picked_up --> in_transit: Driver mulai jalan
    in_transit --> delivered: Sampai + bukti
    in_transit --> failed: Gagal (alasan)
    delivered --> [*]
    failed --> [*]
```

## 7. Multi-Drop (FMCG) — Flow Lengkap End-to-End

Untuk multi-drop FMCG, alur SPK lebih kaya dibanding single drop karena ada **pre-trip handover** di gudang/kasir/dispatcher dan **post-trip settlement** balik ke gudang/kasir saat ada retur atau uang COD.

Pola standar **1 hari kerja** ada **10 fase**:

```mermaid
flowchart TD
    F1[1. PC Dispatcher:<br/>Scan-OPEN QR SPK<br/>event=scan_open] --> F2[2. Gudang Keluar:<br/>Scan/Click 'Serah Terima Muat'<br/>event=loaded_warehouse<br/>+ no surat jalan + foto + qty per SKU]
    F2 --> F3[3. Gerbang Pool:<br/>Click 'Berangkat Pool'<br/>event=departed_pool<br/>GPS tracking start]
    F3 --> F4[4. Tiba Outlet N:<br/>Click 'Sampai Stop'<br/>event=arrived_stop seq=N]
    F4 --> F5[5. Selesai Serah Terima Outlet N:<br/>Click 'Selesai Stop' +<br/>no tanda terima + foto + ttd +<br/>qty_delivered + qty_returned<br/>event=completed_stop seq=N]
    F5 --> F6{Masih ada<br/>stop berikutnya?}
    F6 -- Ya --> F4
    F6 -- Tidak --> F7[6. Selesai Semua Stop:<br/>Click 'Selesai Pengiriman'<br/>event=all_stops_done<br/>di lokasi stop terakhir]
    F7 --> F8[7. Gerbang Pool Masuk:<br/>Click 'Masuk Gerbang Pool'<br/>event=arrived_pool_gate<br/>GPS tracking stop]
    F8 --> F9[8. PC Dispatcher:<br/>Click/Scan 'Lapor Dispatcher'<br/>event=report_dispatcher]
    F9 --> F10[9. Gudang Masuk:<br/>Click/Scan 'Serah Terima Retur'<br/>event=return_warehouse<br/>+ qty retur per SKU + foto]
    F10 --> F11[10. Kasir:<br/>Click/Scan 'Setor Kasir'<br/>event=settle_cashier<br/>+ nominal COD + bukti +<br/>scan-CLOSE SPK]
    F11 --> F12[SPK status=closed<br/>delivery status=delivered/partial<br/>rekonsiliasi qty + uang]
```

### 7.1 Sequence detail (per fase)

```mermaid
sequenceDiagram
    actor Driver
    participant App as DriverHub Android
    participant API as Laravel API
    participant DB as MS SQL Server

    %% Fase 1: Scan-Open di Dispatcher
    Driver->>App: [1] Scan QR di PC Dispatcher
    App->>API: POST /work-orders/scan-open + GPS + claimed_truck_id
    API->>DB: UPDATE work_orders status=accepted + INSERT event scan_open

    %% Fase 2: Gudang Keluar (loading)
    Driver->>App: [2] Tap 'Serah Terima Muat' di Gudang
    App->>App: Input/Scan no surat jalan + foto + qty per SKU
    App->>API: POST /work-orders/{id}/events event_type=loaded_warehouse
    API->>DB: INSERT event + UPDATE delivery_stop_items qty_loaded<br/>UPDATE work_orders status=in_progress

    %% Fase 3: Berangkat dari Pool
    Driver->>App: [3] Tap 'Berangkat Pool'
    App->>API: POST /events event_type=departed_pool
    App->>Service: Start TrackingService (foreground)

    %% Fase 4-6: Loop per stop
    loop Tiap stop (N kali)
        Driver->>App: [4] Tap 'Sampai Stop'
        App->>API: POST /events event_type=arrived_stop, sequence=N
        Driver->>App: [5] Serah terima ke outlet -> input tanda terima + foto + ttd + qty_delivered + qty_returned
        App->>API: POST /events event_type=completed_stop, sequence=N
        API->>DB: UPDATE delivery_stops + delivery_stop_items
        alt Outlet tutup / ditolak
            Driver->>App: Tap 'Failed Stop' + alasan
            App->>API: POST /events event_type=failed_stop
        end
    end

    %% Fase 6: Semua stop selesai
    Driver->>App: [6] Tap 'Selesai Pengiriman' (di stop terakhir)
    App->>API: POST /events event_type=all_stops_done

    %% Fase 7: Kembali ke gerbang pool
    Driver->>App: [7] Tap 'Masuk Gerbang Pool'
    App->>API: POST /events event_type=arrived_pool_gate (cek geofence pool)
    App->>Service: Stop TrackingService

    %% Fase 8: Lapor Dispatcher
    Driver->>App: [8] Tap 'Lapor Dispatcher' (di meja dispatcher)
    App->>API: POST /events event_type=report_dispatcher

    %% Fase 9: Gudang Masuk (retur)
    Driver->>App: [9] Tap 'Serah Terima Retur' di Gudang
    App->>App: Input/Scan qty retur per SKU + foto
    App->>API: POST /events event_type=return_warehouse

    %% Fase 10: Kasir (COD + scan-close)
    Driver->>App: [10] Tap 'Setor Kasir' / Scan QR di Kasir
    App->>App: Input nominal COD + foto bukti setor
    App->>API: POST /work-orders/scan-close (event=settle_cashier + scan_close)
    API->>DB: UPDATE work_orders status=closed, closed_at, close_lat/lng
    API->>DB: UPDATE deliveries status=delivered/partial, delivered_at
    API-->>App: 200 {summary, rekonsiliasi}
```

### 7.2 Daftar event multi-drop (urutan ideal)

| # | event_type | Lokasi fisik | Aksi driver | Field wajib |
|---|---|---|---|---|
| 1 | `scan_open` | PC Dispatcher (pool) | Scan QR SPK | qr_token, lat, lng, claimed_truck_id |
| 2 | `loaded_warehouse` | Gudang keluar (pool) | Scan/click + isi surat jalan | surat_jalan_no, photo, qty per SKU |
| 3 | `departed_pool` | Gerbang pool | Click | lat, lng |
| 4 | `arrived_stop` | Outlet ke-N | Click | sequence, lat, lng |
| 5 | `completed_stop` | Outlet ke-N | Click + serah terima | tanda_terima_no, photo, signature, qty_delivered, qty_returned |
| 5a | `failed_stop` | Outlet ke-N (alt) | Click + alasan | failure_reason, photo (opsional) |
| 6 | `all_stops_done` | Outlet terakhir | Click | lat, lng |
| 7 | `arrived_pool_gate` | Gerbang pool | Click (geofence cek) | lat, lng |
| 8 | `report_dispatcher` | PC Dispatcher | Click/scan | lat, lng |
| 9 | `return_warehouse` | Gudang masuk | Click/scan + foto retur | qty_returned per SKU, photo |
| 10 | `settle_cashier` + `scan_close` | Kasir | Click/scan + nominal COD | cod_amount, photo, qr_token (scan_close) |

### 7.3 Aturan urutan & validasi

| Aturan | Detail |
|---|---|
| **Urutan paksa** | Event berikutnya hanya boleh kalau event sebelumnya sudah ter-record. Mis. `departed_pool` ditolak jika `loaded_warehouse` belum ada. |
| **Geofence tiap titik in-pool** | `scan_open`, `loaded_warehouse`, `departed_pool`, `arrived_pool_gate`, `report_dispatcher`, `return_warehouse`, `settle_cashier`, `scan_close` semua wajib di-validate berada di radius pool. |
| **Geofence per stop** | `arrived_stop` di-validate jarak ke `delivery_stops.latitude/longitude` ≤ 100m (configurable). |
| **Skip event opsional** | `return_warehouse` boleh dilewati jika `qty_returned=0` di semua stop. `settle_cashier` boleh nominal=0 jika non-COD. Tetap wajib di-click sebagai "no return / no COD" supaya audit lengkap. |
| **Tracking GPS aktif** | Dari `departed_pool` sampai `arrived_pool_gate`. |
| **Scan vs Click** | Fase 1 (open) & 10 (close) **WAJIB scan QR**. Fase 2, 9, 10 (sebelum scan) bisa **click ATAU scan QR titik** (jika gudang/kasir punya QR sendiri untuk audit tambahan). Fase 3-8 **click saja**. |
| **Multiple stop di lokasi sama** | Boleh — `sequence` unik per stop walau lat/lng sama. |
| **Force-finish admin** | Jika driver lupa scan-close di kasir, dispatcher bisa force-close di web; event tersisa di-mark `closed_by_admin=true`. |

### 7.4 State per stop (sama seperti sebelumnya)

```mermaid
stateDiagram-v2
    [*] --> pending
    pending --> arrived: arrived_stop event
    arrived --> done: completed_stop event
    arrived --> failed_stop: failed_stop event
    pending --> failed_stop: skip dengan alasan
    done --> [*]
    failed_stop --> [*]
```

> Untuk single_drop & shuttle, alur sederhana (tanpa fase 8-10) — cukup `scan_open` → checkpoint → `scan_close` di dispatcher.


## 8. Shuttle (Jug Air Minum) — Flow & State

```mermaid
sequenceDiagram
    actor Driver
    participant App as ShuttleTripActivity
    participant Svc as TrackingService
    participant API as Laravel API
    participant DB as MS SQL Server

    Note over App: trip dibuat admin (planned), 7 leg pre-generated
    Driver->>App: Tap "Mulai Trip"
    App->>API: POST /shuttle-trips/{id}/start
    API->>DB: UPDATE shuttle_trips status=in_progress, started_at
    App->>Svc: startForegroundService (GPS aktif)

    loop Tiap leg
        Driver->>App: Tap leg berikutnya (mis. "Tiba di Pabrik")
        App->>API: PATCH /legs/{legId} status=in_progress, started_at
        alt action = load_full / unload_full / load_empty / unload_empty
            Driver->>App: Input qty + ambil foto
            App->>API: PATCH /legs/{legId} qty_full/qty_empty + photo + status=done
        else action = drive
            Note over Svc: GPS continue logging, link ke shuttle_trip_id
            Driver->>App: Sampai tujuan -> tap "Tiba"
            App->>API: PATCH /legs/{legId} status=done, ended_at
        end
        API->>DB: UPDATE shuttle_legs
    end

    Driver->>App: Tap "Akhiri Trip" di pool
    App->>API: POST /shuttle-trips/{id}/finish
    API->>DB: UPDATE shuttle_trips status=completed, ended_at
    App->>Svc: stopService
    API->>API: Hitung rekonsiliasi: total isi keluar pabrik vs isi sampai depo, kosong keluar depo vs kosong kembali pabrik
    API-->>App: 200 {summary, selisih}
```

State trip:
```mermaid
stateDiagram-v2
    [*] --> planned: Admin buat trip + N leg
    planned --> in_progress: Driver mulai trip
    in_progress --> completed: Semua leg done, balik pool
    in_progress --> cancelled: Dibatalkan
    completed --> [*]
    cancelled --> [*]
```

Pola leg standar (7 langkah 1 loop):
| Seq | from | to | action |
|---|---|---|---|
| 1 | pool | pabrik | drive |
| 2 | pabrik | pabrik | load_full |
| 3 | pabrik | depo | drive |
| 4 | depo | depo | unload_full |
| 5 | depo | depo | load_empty |
| 6 | depo | pool | drive |
| 7 | pool | pool | unload_empty / handover |

> Jika 1 trip = banyak loop, leg di-extend: setelah seq 7 ulang lagi seq 8 = drive ke pabrik (membawa kosong untuk dikembalikan), dst.

