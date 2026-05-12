# Driver_Hub — REST API Documentation (v1)

> **Audience:** Android (Kotlin) developer  
> **Base URL (dev):** `http://<HOST_LARAVEL>:8000`  
> **API root:**     `http://<HOST_LARAVEL>:8000/api/v1/driver-hub`  
> **Content-Type:** `application/json`  
> **Auth scheme:**  Bearer token (DEV) — header `Authorization: Bearer <token>`  
> **Date format:**  ISO 8601 (`2026-05-11T14:35:00+07:00`)  
> **Status:**       Catatan, ini DEV. Produksi nanti akan migrasi ke Laravel Sanctum (kontrak header tetap sama).

---

## 0. Konvensi Umum

### 0.1 Standard Response Envelope

Semua endpoint mengembalikan struktur JSON yang konsisten:

```json
{
  "success": true,
  "data": { /* payload spesifik endpoint, bisa object/array/null */ },
  "message": "Pesan opsional untuk user/log",
  "errors": null
}
```

Kalau gagal:

```json
{
  "success": false,
  "data": null,
  "message": "Username atau password salah.",
  "errors": null
}
```

### 0.2 Validation Error (HTTP 422)

Response Laravel default — **bukan** envelope di atas:

```json
{
  "message": "The given data was invalid.",
  "errors": {
    "username": ["The username field is required."],
    "password": ["The password field is required."]
  }
}
```

Android wajib handle dua bentuk ini.

### 0.3 HTTP Status Codes

| Code | Arti |
|---|---|
| 200 | OK |
| 201 | Created |
| 401 | Belum login / token invalid |
| 403 | Status user bukan `active` (mis. `pending`) |
| 404 | Resource tidak ditemukan |
| 422 | Validation error (lihat bentuk khusus di 0.2) |
| 500 | Server error |

### 0.4 Header Wajib

```
Accept: application/json
Content-Type: application/json
Authorization: Bearer <token>      // hanya untuk endpoint protected
```

> Jika header `Accept: application/json` tidak dikirim, Laravel bisa balas HTML redirect saat error 401 — selalu kirim header ini.

### 0.5 Header `User-Agent` (rekomendasi)

```
User-Agent: DrvHubAndroid/1.0.0 (Android <ver>; <model>)
```

---

## 1. Authentication

### 1.1 Lookup Companies — pilih perusahaan saat login

`GET /api/v1/driver-hub/companies` — **public**

**Response 200:**
```json
{
  "success": true,
  "data": [
    { "id": 1, "code": "HGS", "name": "HGS Group" },
    { "id": 2, "code": "RCM", "name": "RCM Logistics" }
  ],
  "message": null,
  "errors": null
}
```

### 1.2 Lookup Branches berdasarkan Company

`GET /api/v1/driver-hub/companies/{company_id}/branches` — **public**

**Response 200:**
```json
{
  "success": true,
  "data": [
    { "id": 1, "code": "JKT01", "name": "Jakarta Pusat", "city": "Jakarta" },
    { "id": 2, "code": "BDG01", "name": "Bandung",       "city": "Bandung" }
  ],
  "message": null,
  "errors": null
}
```

> **Flow login Android:** user pilih Company → load branches → user pilih Branch → input username+password → POST login.

### 1.3 Login

`POST /api/v1/driver-hub/auth/login` — **public**

**Request:**
```json
{
  "branch_id": 1,
  "username": "driver1",
  "password": "password"
}
```

**Response 200:**
```json
{
  "success": true,
  "data": {
    "token": "01J...XYZ16chars",
    "user": {
      "id": 5,
      "username": "driver1",
      "email": "budi@hgs.co.id",
      "phone": "0812xxxxxxx",
      "full_name": "Budi Setiawan",
      "role": "driver",
      "status": "active",
      "branch": {
        "id": 1, "code": "JKT01", "name": "Jakarta Pusat",
        "company": { "id": 1, "code": "HGS", "name": "HGS Group" }
      }
    }
  },
  "message": "Login sukses.",
  "errors": null
}
```

**Error 401** — username/password salah.  
**Error 403** — `Akun belum diverifikasi admin (status: pending).`  
**Error 422** — validation.

> **Wajib simpan `token` di Android** (mis. EncryptedSharedPreferences / DataStore). Token ini dipakai di semua endpoint protected.

### 1.4 Register (driver baru)

`POST /api/v1/driver-hub/auth/register` — **public**

**Request:**
```json
{
  "branch_id": 1,
  "username": "driver5",
  "email": "newdriver@hgs.co.id",
  "phone": "08123456789",
  "full_name": "Driver Baru",
  "password": "rahasia123",
  "password_confirmation": "rahasia123"
}
```

**Response 201:**
```json
{
  "success": true,
  "data": { "id": 9, "username": "driver5" },
  "message": "Registrasi diterima. Menunggu verifikasi admin.",
  "errors": null
}
```

> Setelah register, status user = `pending`. Login akan return **403** sampai admin men-set `status=active` di backend.

### 1.5 Get Current User (Me)

`GET /api/v1/driver-hub/auth/me` — **protected**

Header: `Authorization: Bearer <token>`

**Response 200:** payload `data` sama dengan `user` di response login.

### 1.6 Logout

`POST /api/v1/driver-hub/auth/logout` — **protected**

**Response 200:**
```json
{ "success": true, "data": null, "message": "Logout sukses.", "errors": null }
```

> Setelah logout, token di server di-invalidate (di-set NULL). Android wajib hapus token lokal juga.

---

## 2. Work Orders / SPK

### 2.1 List Work Orders

`GET /api/v1/driver-hub/work-orders` — **protected**

**Query params (opsional):**

| Param | Nilai | Default | Arti |
|---|---|---|---|
| `mine` | `available` \| `claimed` \| `suggested` | `available` | Filter relevansi ke driver login |
| `status` | `issued` \| `accepted` \| `in_progress` \| `closed` \| `expired` \| `cancelled` \| `released` | – | Filter status SPK |

**Arti `mine`:**
- `available` (default) — SPK yang **boleh** dikerjakan driver ini = (di-suggest ke saya) **OR** (sudah saya claim) **OR** (`allow_reassign=true` dan masih `issued`).
- `suggested` — hanya yang di-suggest ke saya.
- `claimed` — hanya yang sudah saya claim/accept.

**Contoh:** `GET /api/v1/driver-hub/work-orders?mine=available`

**Response 200:**
```json
{
  "success": true,
  "data": [
    {
      "id": 12,
      "code": "SPK-260511-AB12CD",
      "qr_token": "01J5...ULID",
      "manual_code": "47218390",
      "status": "issued",
      "route_summary": "Pool Cakung → Pabrik Air Bekasi → Depo Cibitung → Pool Cakung",
      "required_truck_type": "box_4ton",
      "allow_reassign": false,
      "issued_at": "2026-05-11T08:00:00+07:00",
      "expires_at": "2026-05-11T16:00:00+07:00",
      "pool": {
        "id": 1, "code": "POOL01", "name": "Pool Cakung",
        "latitude": -6.183333, "longitude": 106.945,
        "radius_m": 200
      },
      "suggested_driver": {
        "id": 5, "username": "driver1", "full_name": "Budi Setiawan"
      },
      "suggested_truck": {
        "id": 1, "plate_number": "B 1234 ABC", "truck_type": "box_4ton"
      },
      "delivery": {
        "id": 12,
        "code": "DO-260511-XY98ZK",
        "type": "single_drop",
        "status": "assigned",
        "scheduled_at": "2026-05-11T10:00:00+07:00",
        "pickup": {
          "label": "Pabrik Air Bekasi",
          "address": "Jl. Industri Raya 12, Bekasi",
          "latitude": -6.232,
          "longitude": 107.012
        },
        "drop": {
          "customer_id": 3,
          "label": "Depo Cibitung",
          "address": "Jl. Cibitung Raya 5, Bekasi",
          "latitude": -6.275,
          "longitude": 107.090
        },
        "items": [
          { "id": 21, "sku": null, "item_name": "Galon air 19L", "quantity": 30, "weight_kg": 570, "notes": null }
        ]
      },
      "issuer": null
    }
  ],
  "message": null,
  "errors": null
}
```

> Limit hardcode 100 row, urutan `issued_at DESC`.

### 2.2 Detail Work Order

`GET /api/v1/driver-hub/trips/{workOrder_id}` — **protected**

**Response 200:** struktur sama persis dengan satu item di list (poin 2.1), plus field `issuer` terisi.

### 2.3 Create Single Trip (dispatcher only)

`POST /api/v1/driver-hub/trips/single` — **protected**

> Endpoint dispatcher (role `admin`/`super_admin`). Driver biasa tidak akan dipakai untuk ini, tapi disediakan untuk admin tools.

**Request:**
```json
{
  "branch_id": 1,
  "pool_id": 1,
  "pickup": {
    "label": "Pabrik Air Bekasi",
    "address": "Jl. Industri Raya 12, Bekasi",
    "latitude": -6.232,
    "longitude": 107.012
  },
  "drop": {
    "customer_id": 3
  },
  "suggested_driver_id": 5,
  "suggested_truck_id": 1,
  "required_truck_type": "box_4ton",
  "allow_reassign": false,
  "scheduled_at": "2026-05-11T10:00:00+07:00",
  "items": [
    { "item_name": "Galon air 19L", "quantity": 30, "weight_kg": 570 }
  ]
}
```

**Catatan field:**
- `drop` minimal harus berisi salah satu: `customer_id` **ATAU** (`label`/`address`).
- `expires_at` opsional — auto = `now + 8 jam` kalau kosong.
- `allow_reassign=true` artinya SPK boleh diambil driver mana saja (bukan cuma `suggested_driver`).

**Response 201:** payload `data` = WorkOrder lengkap (struktur sama dgn 2.2).

---

## 3. Reference Data

### 3.1 Status enum

**WorkOrder.status:**  
`issued` → `accepted` → `in_progress` → `closed`  
side: `expired`, `cancelled`, `released`

**Delivery.status:**  
`pending` → `assigned` → `picked_up` → `delivered`  
side: `failed`, `cancelled`

**Delivery.type:** `single_drop` | `multi_drop` (modul ini fokus single dulu)

**User.role:** `super_admin` | `admin` | `driver`  
**User.status:** `pending` | `active` | `inactive`

**Truck.truck_type:** `box_4ton`, `cdd_8ton`, `wing_box`, `reefer`, ... (free-form, tapi seeder memakai nilai ini)

### 3.2 ID Generation (info, bukan input)

| Field | Pola | Contoh |
|---|---|---|
| `Delivery.code` | `DO-YYMMDD-XXXXXX` | `DO-260511-AB12CD` |
| `WorkOrder.code` | `SPK-YYMMDD-XXXXXX` | `SPK-260511-XY98ZK` |
| `WorkOrder.qr_token` | ULID 26 char | `01J5W2K3...` |
| `WorkOrder.manual_code` | 8-digit numeric | `47218390` |

`qr_token` = isi QR yang akan di-scan driver saat scan-open di pool.  
`manual_code` = fallback kalau scanner tidak bisa (driver input manual 8 digit).

---

## 4. Demo Accounts (seeder)

Semua password = **`password`**.

### Companies & Branches
| Company | Branch ID (kemungkinan) | Code | Name |
|---|---|---|---|
| HGS (id=1) | 1 | JKT01 | Jakarta Pusat |
| HGS | 2 | BDG01 | Bandung |
| RCM (id=2) | 3 | SBY01 | Surabaya |

> **ID di atas adalah indikasi**, bukan kontrak. Selalu ambil dari endpoint `/companies` dan `/companies/{id}/branches` saat runtime.

### Users
| Username | Branch | Role | Status |
|---|---|---|---|
| `dispatcher1` | JKT01 | admin | active |
| `dispatcher2` | BDG01 | admin | active |
| `superadmin`  | JKT01 | super_admin | active |
| `driver1`     | JKT01 | driver | active |
| `driver2`     | JKT01 | driver | active |
| `driver3`     | BDG01 | driver | active |
| `driver4`     | JKT01 | driver | **pending** (untuk uji 403 saat login) |

### Sample SPK (sudah ter-seed)
1. SPK status `issued`, suggested ke `driver1`, truk `B 1234 ABC`.
2. SPK status `issued`, `allow_reassign=true` (siapa saja boleh ambil).
3. SPK status `accepted` oleh `driver1` (sudah scan-open).
4. SPK status `closed` (history) — sudah selesai full siklus event.

---

## 5. End-to-End Flow Android (Login → List SPK)

```
1) GET /companies                                    → user pilih HGS
2) GET /companies/1/branches                         → user pilih JKT01 (id=1)
3) POST /auth/login {branch_id:1, username:"driver1", password:"password"}
   → simpan token
4) GET /work-orders?mine=available
   Header: Authorization: Bearer <token>
   → tampilkan list SPK
5) GET /trips/{id}                                   → detail SPK
6) (nanti) POST /trips/{id}/scan-open dst.           → BELUM diimplementasikan
7) POST /auth/logout                                 → hapus token lokal
```

---

## 6. Contoh cURL Cepat (untuk verifikasi)

```bash
# 1) Login
curl -X POST http://localhost:8000/api/v1/driver-hub/auth/login \
  -H "Accept: application/json" -H "Content-Type: application/json" \
  -d '{"branch_id":1,"username":"driver1","password":"password"}'

# 2) List SPK (ganti TOKEN dari step 1)
curl http://localhost:8000/api/v1/driver-hub/work-orders?mine=available \
  -H "Accept: application/json" \
  -H "Authorization: Bearer TOKEN"

# 3) Detail SPK
curl http://localhost:8000/api/v1/driver-hub/trips/1 \
  -H "Accept: application/json" \
  -H "Authorization: Bearer TOKEN"

# 4) Logout
curl -X POST http://localhost:8000/api/v1/driver-hub/auth/logout \
  -H "Accept: application/json" \
  -H "Authorization: Bearer TOKEN"
```

---

## 7. Rekomendasi Implementasi Android

### 7.1 Retrofit Service Skeleton (Kotlin)

```kotlin
interface DriverHubApi {

    @GET("api/v1/driver-hub/companies")
    suspend fun companies(): ApiEnvelope<List<Company>>

    @GET("api/v1/driver-hub/companies/{id}/branches")
    suspend fun branches(@Path("id") companyId: Int): ApiEnvelope<List<Branch>>

    @POST("api/v1/driver-hub/auth/login")
    suspend fun login(@Body body: LoginRequest): ApiEnvelope<LoginData>

    @POST("api/v1/driver-hub/auth/register")
    suspend fun register(@Body body: RegisterRequest): ApiEnvelope<RegisterData>

    @GET("api/v1/driver-hub/auth/me")
    suspend fun me(): ApiEnvelope<UserDto>

    @POST("api/v1/driver-hub/auth/logout")
    suspend fun logout(): ApiEnvelope<Unit?>

    @GET("api/v1/driver-hub/work-orders")
    suspend fun workOrders(
        @Query("mine") mine: String = "available",
        @Query("status") status: String? = null
    ): ApiEnvelope<List<WorkOrderDto>>

    @GET("api/v1/driver-hub/trips/{id}")
    suspend fun workOrderDetail(@Path("id") id: Long): ApiEnvelope<WorkOrderDto>
}

data class ApiEnvelope<T>(
    val success: Boolean,
    val data: T?,
    val message: String?,
    val errors: Map<String, List<String>>?
)
```

### 7.2 OkHttp Auth Interceptor

```kotlin
class AuthInterceptor(private val tokenStore: TokenStore) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val req = chain.request().newBuilder()
            .header("Accept", "application/json")
        tokenStore.token?.let { req.header("Authorization", "Bearer $it") }
        return chain.proceed(req.build())
    }
}
```

### 7.3 Handle 401

Kalau response 401 datang di endpoint protected → token expired/invalidated → hapus token lokal → redirect ke Login.

### 7.4 Error Body Mapper

- HTTP 422 → parse `{ errors: { field: [msg, ...] } }` → tampilkan di field form.
- HTTP 4xx lain → ambil `body.message` (envelope) untuk pesan user.

---

## 8. Roadmap (belum diimplementasikan, akan ditambah)

| Endpoint | Tujuan |
|---|---|
| `POST /trips/{id}/accept` | Driver klaim SPK (kalau dia bukan suggested driver tapi `allow_reassign=true`) |
| `POST /trips/{id}/events/scan-open` | Scan QR di pool, status → `accepted/in_progress` |
| `POST /trips/{id}/events/arrived-pabrik` | GPS event |
| `POST /trips/{id}/events/loaded` | Kirim no surat jalan + qty muat |
| `POST /trips/{id}/events/arrived-depo` | GPS event |
| `POST /trips/{id}/events/unloaded` | No tanda terima + qty bongkar (+ foto) |
| `POST /trips/{id}/events/scan-close` | Tutup SPK kembali ke pool, status → `closed` |
| `POST /trips/{id}/locations` (batch) | Stream GPS tracking (interval = `tracking_interval_seconds` di config = default 30s) |

Saat endpoint di atas siap, dokumen ini akan diperbarui.

---

**Last updated:** 2026-05-11  
**Maintainer:** Backend team Driver_Hub
