# 09 — Database Safety Rules (HARD RULES)

> **STATUS: WAJIB MUTLAK**. Aturan di dokumen ini mengatasi (override) dokumen lain jika terjadi konflik.
>
> Driver_Hub berjalan di atas MS SQL Server yang **sudah digunakan aplikasi/sistem lain di produksi**. Karena itu, **dilarang keras** mengubah objek database apapun yang bukan milik Driver_Hub.

## 1. Definisi "milik Driver_Hub"

Sebuah objek DB dianggap milik Driver_Hub **JIKA DAN HANYA JIKA** namanya diawali prefix **`drvhub_`** (case-insensitive di SQL Server):

- Tabel: `drvhub_*`
- Index: `ix_drvhub_*`, `uq_drvhub_*`, `pk_drvhub_*`
- Foreign key constraint: `fk_drvhub_*`
- Check constraint: `ck_drvhub_*`
- Default constraint: `df_drvhub_*`
- View: `vw_drvhub_*`
- Stored procedure: `sp_drvhub_*`
- Function: `fn_drvhub_*`
- Trigger: `tr_drvhub_*`
- Sequence: `seq_drvhub_*`

Segala objek **tanpa prefix `drvhub_`** dianggap **bukan milik Driver_Hub** = **TABEL EXISTING** = **HARAM DISENTUH**.

## 2. Daftar yang DILARANG (HARAM)

Pada objek DB yang **bukan** ber-prefix `drvhub_`:

| Aksi | Status | Contoh yang DILARANG |
|------|--------|----------------------|
| `ALTER TABLE` | ❌ DILARANG | menambah/menghapus/mengubah kolom, mengubah tipe data |
| `DROP TABLE` | ❌ DILARANG | apapun |
| `RENAME` / `sp_rename` | ❌ DILARANG | apapun |
| `TRUNCATE TABLE` | ❌ DILARANG | apapun |
| `INSERT` / `UPDATE` / `DELETE` / `MERGE` | ❌ DILARANG | menulis data ke tabel modul lain |
| `CREATE/ALTER/DROP INDEX` di tabel existing | ❌ DILARANG | termasuk index yang "kelihatannya menguntungkan" |
| `CREATE/DROP TRIGGER` di tabel existing | ❌ DILARANG | apapun |
| `CREATE FOREIGN KEY` dari `drvhub_*` ke tabel existing | ❌ DILARANG | FK fisik lintas modul tidak boleh |
| `GRANT` / `REVOKE` di objek existing | ❌ DILARANG | minta DBA |
| `ALTER DATABASE` (collation, recovery model, dll) | ❌ DILARANG | minta DBA |
| `DBCC` yang menulis | ❌ DILARANG | apapun |
| `EXEC sp_*` Microsoft yang mengubah schema/data existing | ❌ DILARANG | apapun |

## 3. Daftar yang DIBOLEHKAN

Di objek **ber-prefix `drvhub_`** (milik kita sendiri):
- ✅ `CREATE`, `ALTER`, `DROP` tabel/index/constraint/view/SP/function/trigger
- ✅ `INSERT`, `UPDATE`, `DELETE`, `MERGE` data
- ✅ `TRUNCATE` tabel kita sendiri (hati-hati di produksi)

Di objek **tanpa prefix** (existing):
- ✅ `SELECT` (read-only) — **hanya** via Service kontrak modul existing, **bukan** raw `DB::table()`
- ✅ Membaca metadata (`INFORMATION_SCHEMA`, `sys.*`) untuk inspeksi developer

## 4. Aturan migration Laravel

### 4.1 Wajib
- File migration **HANYA** boleh `Schema::create('drvhub_xxx', ...)` atau `Schema::table('drvhub_xxx', ...)` atau `Schema::drop('drvhub_xxx')`
- Setiap migration **WAJIB** lewat review: `php artisan migrate --pretend --path=app/Modules/DriverHub/Database/Migrations` → cek SQL yang dihasilkan **hanya menyentuh tabel ber-prefix `drvhub_`**
- Setiap migration **WAJIB** punya `down()` yang reversible (drop tabel/kolom yang dibuat)

### 4.2 Dilarang
- ❌ `Schema::table('users', ...)` (tabel existing tanpa prefix)
- ❌ `Schema::rename('xxx', 'yyy')` untuk tabel existing
- ❌ `DB::statement('ALTER TABLE customers ...')` atau raw DDL apapun ke tabel existing
- ❌ Migration yang berisi `INSERT` ke tabel existing (pakai seeder modul, dan hanya untuk tabel `drvhub_*`)

### 4.3 Foreign Key
- ❌ FK fisik dari tabel `drvhub_*` ke tabel existing — JANGAN
- ✅ Gunakan kolom **soft reference**:
  ```php
  $table->unsignedBigInteger('legacy_user_id')->nullable()->index();
  // TANPA ->foreign()->references()
  ```
- Validasi keberadaan referensi dilakukan di **service layer**, bukan di constraint DB

## 5. Aturan kode runtime (Laravel)

### 5.1 Larangan keras
```php
// ❌ JANGAN — sentuh tabel existing langsung
DB::table('users')->where(...)->update([...]);
DB::table('customers')->insert([...]);
DB::statement('UPDATE customers SET ...');
Customer::find($id)->update([...]);  // di mana Customer = model existing

// ❌ JANGAN — raw DDL apapun ke existing
DB::statement('ALTER TABLE products ADD COLUMN ...');
```

### 5.2 Yang dibolehkan
```php
// ✅ Read-only ke existing via service kontrak
$employee = app(\App\Core\Contracts\EmployeeLookup::class)->findByNip($nip);

// ✅ Tulis ke tabel sendiri
\App\Modules\DriverHub\Models\Delivery::create([...]);

// ✅ Read-only data lookup dengan Eloquent terbatas (jika service belum ada)
// — hanya SELECT, dan harus dibungkus di Repository read-only di app/Modules/DriverHub/Data/ReadOnly/
```

## 6. Pre-deploy checklist (wajib dijalankan setiap rilis)

Sebelum `php artisan migrate` ke server produksi:

- [ ] `php artisan migrate --pretend --path=app/Modules/DriverHub/Database/Migrations` → simpan output
- [ ] **Grep** output: harus **hanya** mengandung kata `drvhub_`. Kalau ada nama tabel lain → **STOP, REVIEW**
- [ ] `php artisan migrate:status` → konfirmasi tidak ada migration di luar folder `app/Modules/DriverHub/Database/Migrations` yang akan ikut jalan
- [ ] Backup full database **sebelum** migrate pertama kali
- [ ] Jalankan dulu di **staging mirror** (snapshot DB produksi), bukan langsung produksi
- [ ] Smoke test endpoint modul existing **setelah** migrate untuk memastikan tidak ada efek samping (response 200, schema response sama)

## 7. CI gate (rekomendasi)

Tambahkan check otomatis di CI sebelum merge ke `main`:

```bash
# Cek migration hanya menyentuh tabel drvhub_
php artisan migrate --pretend --path=app/Modules/DriverHub/Database/Migrations \
  | tee /tmp/migrate.sql

# Fail kalau ada DDL ke tabel tanpa prefix drvhub_
if grep -E '(create table|alter table|drop table) [`"\[]?(?!drvhub_)' /tmp/migrate.sql; then
  echo "ERROR: migration menyentuh tabel di luar drvhub_*"
  exit 1
fi

# Cek kode tidak akses tabel existing langsung
! grep -RE "DB::table\(['\"](?!drvhub_)" app/Modules/DriverHub/
```

## 8. Read-only access ke tabel existing (jika benar-benar perlu)

Kalau Driver_Hub butuh data dari modul existing (mis. lookup karyawan untuk validasi NIP saat register):

### Langkah resmi
1. **Cek dulu** apakah modul existing sudah menyediakan service/contract. Kalau ada → pakai itu.
2. Kalau belum ada → minta tim modul existing menambahkan kontrak `app/Core/Contracts/<X>Lookup.php` (read-only).
3. Sebagai jalan terakhir (jika tim existing tidak responsif) — buat **read-only Repository** di Driver_Hub:
   ```php
   namespace App\Modules\DriverHub\Data\ReadOnly;

   class LegacyEmployeeReader
   {
       public function findByNip(string $nip): ?array
       {
           // HANYA SELECT, tidak ada write
           return DB::table('employees')
               ->select('id', 'nip', 'full_name')
               ->where('nip', $nip)
               ->first()
               ? (array) ... : null;
       }
   }
   ```
   - **Wajib**: hanya `SELECT`
   - **Wajib**: kelas diawali `Legacy*Reader` agar jelas ini akses lintas modul
   - **Wajib**: didokumentasikan di PR + komentar di kelas

### Yang TETAP dilarang
- Menulis ke tabel existing dengan alasan apapun (sinkronisasi, "biar konsisten", dsb.)
- Membuat trigger di tabel existing untuk membaca data
- Bikin view yang JOIN ke tabel existing dan dipakai untuk write (view harus read-only)

## 9. Penanganan pelanggaran

- Kalau ditemukan kode/migration yang melanggar aturan ini:
  1. **STOP merge / deploy**
  2. Revert commit pelanggar
  3. Investigasi: ada data terpengaruh? Restore dari backup
  4. Tambah test/CI rule supaya kasus serupa tidak berulang

## 10. Pengecualian

- Pengecualian terhadap aturan di dokumen ini **HANYA** bisa diberikan oleh:
  - **DBA / pemilik database existing**, secara tertulis (issue/email)
  - DAN disetujui oleh **tech lead Driver_Hub**
- Pengecualian dicatat di issue tracker dengan label `db-exception` + dilampirkan persetujuan tertulisnya.

---

## Ringkasan untuk developer

> 🟢 **Boleh**: bikin/ubah/hapus/isi tabel & objek DB yang diawali `drvhub_`
> 🟡 **Boleh tapi hati-hati**: SELECT (read-only) ke tabel existing via kontrak resmi
> 🔴 **HARAM**: menyentuh apapun yang tidak diawali `drvhub_` selain SELECT
