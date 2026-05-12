# 08 — Modular Monolith

> 🚨 **Hard rule terkait DB existing**: lihat [09-database-safety.md](09-database-safety.md). Modular monolith TIDAK memberi izin mengubah tabel existing — boundary modul justru memperkuat larangan ini.

> Driver_Hub berjalan **di atas database & Laravel app yang sudah ada**. Modular monolith dipilih agar zero-disruption ke modul/aplikasi existing.

## 1. Prinsip dasar

| Prinsip | Konsekuensi praktis |
|---------|---------------------|
| 1 codebase Laravel, 1 deploy | Mudah dijalankan tim kecil |
| 1 database fisik (MS SQL Server) | Tidak butuh infra baru |
| Tiap modul = boundary kode + boundary tabel | Modul tidak saling akses tabel langsung |
| Komunikasi antar modul via **Service** atau **Event** | Loose coupling |
| Tabel modul Driver_Hub **selalu** ber-prefix `drvhub_` | Aman dibedakan di DB share |
| Tidak ada FK keras dari modul lain ke `drvhub_*`, dan sebaliknya | Migration tetap independen |

## 2. Struktur folder

```
app/
├── Core/                              ← shared kernel app existing (opsional)
└── Modules/
    └── DriverHub/
        ├── Http/
        │   ├── Controllers/Api/V1/
        │   │   ├── AuthController.php
        │   │   ├── DeliveryController.php
        │   │   └── TrackingController.php
        │   ├── Requests/              ← FormRequest
        │   ├── Resources/             ← API Resources
        │   └── Middleware/
        ├── Models/                    ← Eloquent: Company, Branch, User, Delivery, ...
        ├── Services/                  ← DeliveryStatusService, TrackingService
        ├── Policies/
        ├── Events/                    ← DeliveryStatusChanged, DriverLocationUpdated
        ├── Listeners/
        ├── Database/
        │   ├── Migrations/            ← khusus tabel drvhub_*
        │   └── Seeders/
        ├── Routes/
        │   └── api.php                ← prefix /api/v1/driver-hub
        ├── Config/
        │   └── driver_hub.php
        ├── Lang/id/
        └── Providers/
            └── DriverHubServiceProvider.php
```

Daftar provider di `bootstrap/providers.php`:
```php
return [
    // ...
    App\Modules\DriverHub\Providers\DriverHubServiceProvider::class,
];
```

## 3. Service Provider modul

```php
namespace App\Modules\DriverHub\Providers;

use Illuminate\Support\ServiceProvider;

class DriverHubServiceProvider extends ServiceProvider
{
    public function register(): void
    {
        $this->mergeConfigFrom(__DIR__ . '/../Config/driver_hub.php', 'driver_hub');
    }

    public function boot(): void
    {
        $this->loadMigrationsFrom(__DIR__ . '/../Database/Migrations');
        $this->loadRoutesFrom(__DIR__ . '/../Routes/api.php');
        $this->loadTranslationsFrom(__DIR__ . '/../Lang', 'driver_hub');

        // Policies
        \Gate::policy(
            \App\Modules\DriverHub\Models\Delivery::class,
            \App\Modules\DriverHub\Policies\DeliveryPolicy::class
        );
    }
}
```

## 4. Database — strategi prefix

**Keputusan**: prefix `drvhub_` ditulis **eksplisit** di tiap migration & model. JANGAN set `'prefix' => 'drvhub_'` global di `config/database.php` (akan merusak modul existing yang tabelnya tidak ber-prefix).

Migration:
```php
// app/Modules/DriverHub/Database/Migrations/2026_05_11_100000_create_drvhub_companies_table.php
Schema::create('drvhub_companies', function (Blueprint $table) {
    $table->id();
    $table->string('code', 20)->unique('uq_drvhub_companies_code');
    $table->string('name', 150);
    $table->boolean('is_active')->default(true);
    $table->timestamps();
});
```

Model:
```php
namespace App\Modules\DriverHub\Models;

class Company extends Model
{
    protected $table = 'drvhub_companies';
    protected $fillable = ['code', 'name', 'address', 'is_active'];
}
```

Index/constraint dinamai manual mengikuti konvensi (`ix_drvhub_*`, `uq_drvhub_*`, `fk_drvhub_*`). Lihat [07-naming-convention.md](07-naming-convention.md) §4.

## 5. Migration: menjalankan hanya modul Driver_Hub

```bash
# jalankan migration modul ini saja
php artisan migrate --path=app/Modules/DriverHub/Database/Migrations

# rollback hanya modul ini (drop semua tabel drvhub_*)
php artisan migrate:rollback --path=app/Modules/DriverHub/Database/Migrations
```

> Karena `loadMigrationsFrom`, perintah `php artisan migrate` polos juga akan mengikutsertakan migration Driver_Hub. Gunakan flag `--path` saat butuh isolasi.

## 6. Route & namespace API

```php
// app/Modules/DriverHub/Routes/api.php
use App\Modules\DriverHub\Http\Controllers\Api\V1\AuthController;
use App\Modules\DriverHub\Http\Controllers\Api\V1\DeliveryController;
use App\Modules\DriverHub\Http\Controllers\Api\V1\TrackingController;

Route::prefix('api/v1/driver-hub')
    ->name('driver-hub.')
    ->middleware('api')
    ->group(function () {
        Route::post('auth/register', [AuthController::class, 'register'])->name('auth.register');
        Route::post('auth/login', [AuthController::class, 'login'])->name('auth.login');

        Route::middleware('auth:driver-hub-api')->group(function () {
            Route::post('auth/logout', [AuthController::class, 'logout'])->name('auth.logout');
            Route::get('me', [AuthController::class, 'me'])->name('me');

            Route::get('deliveries', [DeliveryController::class, 'index'])->name('deliveries.index');
            Route::get('deliveries/{delivery}', [DeliveryController::class, 'show'])->name('deliveries.show');
            Route::patch('deliveries/{delivery}/status', [DeliveryController::class, 'updateStatus'])
                ->name('deliveries.status.update');

            Route::post('tracking', [TrackingController::class, 'store'])->name('tracking.store');
        });
    });
```

Semua URL Driver_Hub diawali `/api/v1/driver-hub/*` agar tidak bentrok dengan endpoint modul lain.

## 7. Auth guard terisolasi

`config/auth.php` (tambahkan, JANGAN ubah yang sudah ada):
```php
'guards' => [
    // existing 'web', 'api', dll. JANGAN diubah
    'driver-hub-api' => [
        'driver' => 'sanctum',
        'provider' => 'drvhub_users',
    ],
],

'providers' => [
    // existing 'users', dll. JANGAN diubah
    'drvhub_users' => [
        'driver' => 'eloquent',
        'model' => App\Modules\DriverHub\Models\User::class,
    ],
],
```

Model User Driver_Hub:
```php
namespace App\Modules\DriverHub\Models;

use Illuminate\Foundation\Auth\User as Authenticatable;
use Laravel\Sanctum\HasApiTokens;

class User extends Authenticatable
{
    use HasApiTokens;
    protected $table = 'drvhub_users';
    protected $hidden = ['password_hash'];
    public function getAuthPassword() { return $this->password_hash; }
}
```

## 8. Aturan kontrak antar modul

### 8.1 Akses data
| Aturan | ✅ Boleh | ❌ Dilarang |
|--------|---------|-------------|
| Akses tabel `drvhub_*` dari modul lain | Via `app(DriverHubDeliveryService::class)->find($id)` | `DB::table('drvhub_deliveries')->...` |
| Akses tabel existing dari Driver_Hub | Via service kontrak (interface di `app/Core/Contracts`) | Eloquent langsung ke tabel modul lain |
| FK lintas modul | Soft reference: kolom `legacy_<x>_id BIGINT NULL` tanpa FK keras | `$table->foreign('user_id')->references('id')->on('users')` |

### 8.2 Event-driven
Untuk reaksi lintas modul, pakai Laravel Events:

```php
// di Driver_Hub
event(new \App\Modules\DriverHub\Events\DeliveryStatusChanged($delivery, $from, $to));

// di modul lain (mis. ERP) bisa listen
class UpdateFinanceOnDelivered {
    public function handle(DeliveryStatusChanged $e): void {
        if ($e->to === 'delivered') { /* ... */ }
    }
}
```

### 8.3 Public contract
Setiap modul mengekspos:
- **Service interface** di `app/Modules/<Module>/Contracts/`
- **Event class** di `app/Modules/<Module>/Events/` (jadi bagian public API)

Modul lain HANYA boleh `use` class dari folder `Contracts/` atau `Events/` modul lain. Class di `Models/`, `Services/` (implementasi), `Http/` adalah **internal**.

## 9. Deployment non-disruptive

Checklist sebelum push ke server existing:
1. [ ] `composer install` jalan tanpa konflik dependency
2. [ ] `php artisan migrate --pretend --path=app/Modules/DriverHub/Database/Migrations` — review SQL yang akan dijalankan
3. [ ] Backup full DB sebelum migrate pertama kali
4. [ ] Migrate di staging mirror dulu
5. [ ] Smoke test endpoint existing **dan** endpoint Driver_Hub
6. [ ] Feature flag `DRIVER_HUB_ENABLED=true` di `.env` — kalau false, route Driver_Hub di-skip

Feature flag di provider:
```php
public function boot(): void
{
    if (! config('driver_hub.enabled', true)) {
        return; // skip register routes/migrations runtime
    }
    // ...
}
```

## 10. Rollback plan

Jika ada masalah produksi terkait Driver_Hub:
1. Set `DRIVER_HUB_ENABLED=false` di `.env` + `php artisan config:cache` → route mati, app existing tetap jalan
2. Jika perlu drop tabel: `php artisan migrate:rollback --path=app/Modules/DriverHub/Database/Migrations`
3. Hapus provider dari `bootstrap/providers.php`
4. App existing 100% tidak terpengaruh karena tidak ada FK ke `drvhub_*`

## 11. Future-proof: ekstraksi ke microservice (opsional, jauh hari)

Karena modul sudah terisolasi:
- Pindahkan folder `app/Modules/DriverHub/` ke repo baru
- Ganti event in-process → message broker (Redis/RabbitMQ)
- Ganti service call → HTTP/gRPC
- DB tetap bisa share, atau replikasi `drvhub_*` ke DB sendiri
