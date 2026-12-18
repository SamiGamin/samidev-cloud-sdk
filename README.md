# SamiDev Cloud SDK (`com.samidev:samidev-cloud`)

SDK nativo para Android (Kotlin) diseñado para conectar cualquier aplicación de **SamiDev** al backend centralizado en **AWS Amplify Gen 3** (Better Auth + PostgreSQL Data API + Row Level Security).

## Qué resuelve este SDK

- **Autenticación centralizada:** Registro (`signUp`), inicio de sesión (`signIn`) y cierre de sesión (`signOut`) con cookies persistentes cifradas en **Android Keystore (AES-256-GCM)**.
- **Gestión automática de JWT:** Renueva el token de 15 minutos (`/auth/token`) de forma proactiva antes de vencer y reactiva ante respuestas `401`.
- **Control multi-app de suscripciones y dispositivos:** Ejecuta `POST /rest/rpc/get_app_access` validando hora del servidor (`NOW()`), estado del usuario, vigencia del plan y límite `max_devices` mediante un hash SHA-256 estable de `ANDROID_ID`.
- **Arquitectura Local-First con ventana offline:** Mantiene las preferencias cacheadas localmente y permite operar sin conexión durante la ventana de gracia configurada (`offlineGraceHours`).
- **Preferencias genéricas tipadas (`JSONB`):** Cada app define su propia `data class @Serializable` sin crear tablas nuevas en PostgreSQL.
- **Listo para R8 / Release:** Incluye `consumer-rules.pro` para proteger los DTOs internos en compilaciones ofuscadas.

---

## Requisitos previos en el backend (AWS Amplify Gen 3)

Antes de conectar una **nueva app Android**, regístrala en la tabla `public.apps` desde el SQL Editor de Amplify (`preview` y/o `production`):

```sql
INSERT INTO public.apps (app_id, name, min_version, is_active)
VALUES ('mi_nueva_app', 'Mi Nueva App', '1.0.0', true)
ON CONFLICT (app_id) DO NOTHING;
```

El `app_id` que registres aquí debe coincidir exactamente con el que pases en `CloudConfig`.

---

## Instalación en un nuevo proyecto Android

### 1. Configurar acceso a GitHub Packages (una sola vez por equipo)

Agrega tu usuario y un Personal Access Token (classic) con permiso `read:packages` en tu `gradle.properties` global (`~/.gradle/gradle.properties` o `C:\Users\<TuUsuario>\.gradle\gradle.properties`):

```properties
gpr.user=SamiGamin
gpr.key=ghp_TU_TOKEN_CON_READ_PACKAGES
```

> En **GitHub Actions** de tus apps, pasa `GITHUB_ACTOR` y un secret con permiso `read:packages` (o `GITHUB_TOKEN` si el paquete tiene acceso habilitado para ese repositorio en **Package settings → Manage Actions access**).

### 2. Agregar el repositorio en `settings.gradle.kts`

```kotlin
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven {
            name = "GitHubPackages"
            url = uri("[https://maven.pkg.github.com/SamiGamin/samidev-cloud-sdk](https://maven.pkg.github.com/SamiGamin/samidev-cloud-sdk)")
            credentials {
                username = providers.gradleProperty("gpr.user").orNull
                    ?: System.getenv("GITHUB_ACTOR")
                password = providers.gradleProperty("gpr.key").orNull
                    ?: System.getenv("GITHUB_TOKEN")
            }
        }
    }
}

// Opcional: si desarrollas el SDK localmente, Gradle usará tu copia local automáticamente
val localCloudSdk = file("F:/AndroidStudio/samidev-cloud-sdk")
if (localCloudSdk.exists()) {
    includeBuild(localCloudSdk)
}
```

### 3. Configurar plugins, credenciales y dependencia en `app/build.gradle.kts`

Activa el plugin `kotlin-serialization` (para anotar las preferencias de tu app con `@Serializable`) y `buildConfig = true`:

```kotlin
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use(::load)
}

fun secret(key: String): String =
    localProps.getProperty(key) ?: System.getenv(key) ?: ""

android {
    // ... namespace y defaultConfig (minSdk >= 26) ...

    buildTypes {
        debug {
            buildConfigField("String", "AMPLIFY_BACKEND_URL", "\"${secret("AMPLIFY_PREVIEW_URL")}\"")
            buildConfigField("String", "AMPLIFY_PUBLISHABLE_KEY", "\"${secret("AMPLIFY_PREVIEW_KEY")}\"")
        }
        release {
            buildConfigField("String", "AMPLIFY_BACKEND_URL", "\"${secret("AMPLIFY_PROD_URL")}\"")
            buildConfigField("String", "AMPLIFY_PUBLISHABLE_KEY", "\"${secret("AMPLIFY_PROD_KEY")}\"")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation("com.samidev:samidev-cloud:1.0.0")
}
```

### 4. Agregar las claves del backend en `local.properties` (no subir a Git)

Obtén tu `PublishableKey` ejecutando `aws amplifygen3 backend info -e preview` (o `-e production`):

```properties
AMPLIFY_PREVIEW_URL=[https://source-upload-9f1196--aws-backend-android.backend.amplify.app](https://source-upload-9f1196--aws-backend-android.backend.amplify.app)
AMPLIFY_PREVIEW_KEY=TU_PUBLISHABLE_KEY_PREVIEW

AMPLIFY_PROD_URL=https://TU_URL_DE_PRODUCCION.backend.amplify.app
AMPLIFY_PROD_KEY=TU_PUBLISHABLE_KEY_PROD
```

> El permiso `android.permission.INTERNET` se hereda automáticamente del manifiesto del SDK.

---

## Guía de uso paso a paso

### 1. Inicializar `SamiCloud` en tu clase `Application`

Crea una sola instancia por aplicación (también puedes proveerla como `@Singleton` con Hilt):

```kotlin
class MiAppApplication : Application() {
    lateinit var cloud: SamiCloud
        private set

    override fun onCreate() {
        super.onCreate()
        cloud = SamiCloud.create(
            context = applicationContext,
            config = CloudConfig(
                baseUrl = BuildConfig.AMPLIFY_BACKEND_URL,
                publishableKey = BuildConfig.AMPLIFY_PUBLISHABLE_KEY,
                appId = "mi_nueva_app",
                appVersion = BuildConfig.VERSION_NAME,
                offlineGraceHours = 24L
            )
        )
    }
}
```

Recuerda registrar `android:name=".MiAppApplication"` en `AndroidManifest.xml`.

---

### 2. Definir los datos / preferencias de tu app

Cualquier configuración o dato por usuario/app se guarda en `public.app_preferences.config` (`JSONB`). Define una `data class` anotada con `@Serializable` y valores por defecto:

```kotlin
import kotlinx.serialization.Serializable

@Serializable
data class MisPreferencias(
    val temaOscuro: Boolean = true,
    val tarifaMinima: Int = 8000,
    val alertasActivas: Boolean = true
)
```

---

### 3. Registrar usuarios, iniciar y cerrar sesión

Todas las funciones son `suspend` y corren en `Dispatchers.IO`:

```kotlin
// Registrar usuario (crea cuenta en auth."user", emite JWT y crea fila en public.user_profiles)
val registro = cloud.signUp(
    email = "usuario@correo.com",
    password = "PasswordSegura123", // Mínimo 8 caracteres
    fullName = "Juan Pérez",
    phone = "+573001234567" // Opcional
)

// Iniciar sesión (persiste cookie cifrada y obtiene JWT)
val login = cloud.signIn(
    email = "usuario@correo.com",
    password = "PasswordSegura123"
)

// Comprobar rápidamente si existe cookie de sesión local
val tieneSesion: Boolean = cloud.hasLocalSession()

// Cerrar sesión (revoca sesión en servidor y borra cookies, JWT y caché local)
cloud.signOut()
```

---

### 4. Validar suscripción, registrar dispositivo y descargar preferencias

Llama a `checkAccess<T>()` al abrir la app y justo después de `signIn` o `signUp`:

```kotlin
when (val access = cloud.checkAccess<MisPreferencias>()) {
    is AccessResult.Granted -> {
        val prefs = access.preferences ?: MisPreferencias()
        // Acceso aprobado en línea:
        // access.planCode, access.status, access.expiresAt,
        // access.activeDevices, access.maxDevices, access.minVersion
    }

    is AccessResult.OfflineGrace -> {
        val prefs = access.preferences ?: MisPreferencias()
        // Sin internet, pero dentro de offlineGraceHours y plan no vencido
    }

    is AccessResult.Denied -> {
        when (access.reason) {
            AccessDenyReason.SUBSCRIPTION_INACTIVE -> { /* Mostrar pantalla de activación */ }
            AccessDenyReason.SUBSCRIPTION_EXPIRED -> { /* Solicitar renovación */ }
            AccessDenyReason.DEVICE_LIMIT_REACHED -> { /* Límite activeDevices/maxDevices */ }
            AccessDenyReason.DEVICE_REVOKED -> { /* Equipo revocado por admin */ }
            AccessDenyReason.USER_INACTIVE -> { /* Cuenta suspendida */ }
            AccessDenyReason.APP_INACTIVE -> { /* App en mantenimiento */ }
            AccessDenyReason.UNKNOWN -> { /* Error genérico de acceso */ }
        }
    }

    AccessResult.Unauthenticated -> {
        // Sin sesión válida: mostrar pantalla de Login
    }

    is AccessResult.NetworkError -> {
        // Error de red sin caché offline válida: mostrar botón Reintentar
    }
}
```

---

### 5. Guardar y leer preferencias (Local-First)

`savePreferences` guarda inmediatamente en `DataStore` cifrado y sincroniza contra `public.app_preferences` (`PATCH` y si no existe fila hace `POST`):

```kotlin
// Guardar preferencias del usuario para esta app
val resultado = cloud.savePreferences(
    MisPreferencias(temaOscuro = true, tarifaMinima = 10000)
)

// Lectura instantánea desde caché local cifrada (sin tocar red, ideal para motores en tiempo real)
val prefsLocales: MisPreferencias = cloud.getCachedPreferences<MisPreferencias>()
    ?: MisPreferencias()
```

---

### 6. Perfil del usuario y dispositivos vinculados

```kotlin
// Leer perfil actual
val perfil: Result<UserProfile?> = cloud.getProfile()

// Actualizar campos permitidos del perfil (is_active está protegido por RLS/grants en servidor)
val actualizado = cloud.updateProfile(
    fullName = "Juan Carlos Pérez",
    phone = "+573009876543",
    avatarKey = "avatars/user123/foto.jpg"
)

// Consultar dispositivos registrados para este appId (solo lectura)
val dispositivos: Result<List<UserDevice>> = cloud.getMyDevices()

// Verificar salud del backend (GET /health)
val health: Result<String> = cloud.pingHealth()
```

---

## Administración rápida de usuarios (SQL Editor en Amplify)

Las tablas `user_subscriptions` y `user_devices` son de **solo lectura** para Android. Para activar planes o liberar dispositivos usa el SQL Editor de AWS Amplify:

### Activar o renovar una suscripción

```sql
INSERT INTO public.user_subscriptions (user_id, app_id, plan_code, status, expires_at, max_devices)
SELECT id, 'mi_nueva_app', 'pro', 'active', now() + interval '30 days', 1
FROM auth."user"
WHERE email = 'usuario@correo.com'
ON CONFLICT (user_id, app_id) DO UPDATE
SET status = 'active',
    plan_code = 'pro',
    expires_at = excluded.expires_at,
    max_devices = excluded.max_devices,
    updated_at = now();
```

### Revocar o liberar un dispositivo cuando un usuario cambia de teléfono

```sql
UPDATE public.user_devices
SET is_active = false
WHERE app_id = 'mi_nueva_app'
  AND user_id = (SELECT id FROM auth."user" WHERE email = 'usuario@correo.com');
```

---

## Cómo publicar una nueva versión del SDK

1. Realiza tus cambios en `:samidev-cloud` y haz commit en `main`.
2. Crea y sube un nuevo tag semántico:
   ```bash
   git tag v1.0.1
   git push origin v1.0.1
   ```
3. GitHub Actions publicará automáticamente `com.samidev:samidev-cloud:1.0.1`.
4. Actualiza la versión en `app/build.gradle.kts` de las apps que la consuman.
