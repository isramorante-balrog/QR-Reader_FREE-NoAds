# Runbook de Lector QR

Todos los comandos son para **PowerShell 7 (`pwsh`)** y funcionan en Windows, macOS y Linux. Ejecuta las fases en orden. Cada paso que publica o borra algo va solo y después de una verificación.

| Fase | Para qué | ¿Cambia algo fuera de tu equipo? |
|---|---|---|
| [1](#fase-1-instalar-en-el-teléfono) | Instalar en el teléfono | No |
| [2](#fase-2-preparar-el-código) | Preparar el código | No |
| [3](#fase-3-comprobar-sin-publicar) | Compilar y probar sin publicar | No |
| [4](#fase-4-firmar) | Firmar el APK | No |
| [5](#fase-5-publicar-una-versión) | Publicar una versión | **Sí** |
| [6](#fase-6-retirar-una-versión) | Retirar una versión | **Sí, borra** |

Para usar la app basta la fase 1.

## Fase 1. Instalar en el teléfono

**1.1 Desde el teléfono**

1. Abre [Releases](https://github.com/isramorante-balrog/QR-Reader_FREE-NoAds/releases/latest) en el navegador del teléfono y baja el archivo `.apk`.
2. Ábrelo. La primera vez Android pide permitir la instalación desde el navegador: *Ajustes*, *Permitir de esta fuente*.
3. Si Play Protect avisa que no conoce la app, elige *Más detalles* y luego *Instalar de todas formas*. Sale porque la app no viene de Play Store.

Resultado esperado: aparece **Lector QR** entre tus apps. Al abrirlo pide permiso de cámara y empieza a leer.

**1.2 Desde la computadora (opcional)**

Necesitas [GitHub CLI](https://cli.github.com) y `adb`, con la depuración USB activada en el teléfono.

```powershell
$Repo   = 'isramorante-balrog/QR-Reader_FREE-NoAds'
$Tag    = 'v1.0.0'
$Folder = Join-Path $HOME 'Downloads' "lector-qr-$Tag"
gh release download $Tag --repo $Repo --dir $Folder
$Apk      = Get-ChildItem $Folder -Filter *.apk | Select-Object -First 1
$Expected = (Get-Content "$Folder/SHA256SUMS.txt").Split(' ')[0]
(Get-FileHash $Apk.FullName -Algorithm SHA256).Hash -eq $Expected
```

| Parámetro | Significado |
|---|---|
| `$Tag` | Versión que quieres instalar |
| `--repo` | Repositorio de origen |
| `--dir` | Carpeta de destino |

Resultado esperado: `True`.

> **STOP & VERIFY:** confirma que la salida es `True` antes de ejecutar `adb install`. Si es `False`, borra el archivo y descárgalo otra vez.

```powershell
adb install -r $Apk.FullName
```

`-r` actualiza la app y conserva el historial. Resultado esperado: `Success`.

## Fase 2. Preparar el código

Necesitas JDK 17 o más nuevo, y el SDK de Android con `platforms;android-37.0` y `build-tools;36.0.0`. Android Studio instala ambos.

```powershell
git clone https://github.com/isramorante-balrog/QR-Reader_FREE-NoAds.git
Set-Location QR-Reader_FREE-NoAds
$env:ANDROID_HOME
```

Resultado esperado: la última línea muestra la carpeta del SDK, por ejemplo `C:\Users\<tú>\AppData\Local\Android\Sdk`.

> **STOP & VERIFY:** si `$env:ANDROID_HOME` sale vacío, asígnalo antes de compilar: `$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"`.

## Fase 3. Comprobar sin publicar

**3.1 Pruebas y revisión de código**

```powershell
./gradlew testDebugUnitTest lintRelease
```

| Tarea | Qué hace |
|---|---|
| `testDebugUnitTest` | Prueba cómo se interpreta cada tipo de código |
| `lintRelease` | Busca errores comunes de Android |

Resultado esperado: `BUILD SUCCESSFUL`.

**3.2 Pruebas en un teléfono o emulador conectado**

```powershell
adb devices
./gradlew connectedDebugAndroidTest
```

Resultado esperado: `adb devices` lista un equipo con estado `device`, y después `BUILD SUCCESSFUL`. Lee las imágenes de prueba con el lector real y recorre la app.

> **STOP & VERIFY:** estas pruebas **borran el historial** de la versión instalada con la misma firma de depuración. Úsalas en un emulador, no en tu teléfono de diario.

## Fase 4. Firmar

Android solo acepta una actualización si está firmada con **la misma llave** que la versión instalada. Si se pierde, hay que desinstalar la app para poner una versión nueva.

**4.1 Decirle a Gradle dónde está la llave**

Crea `keystore.properties` en la raíz del proyecto. Git lo ignora.

```properties
QR_KEYSTORE_FILE=C:/llaves/lector-qr.jks
QR_KEYSTORE_PASSWORD=<contraseña>
QR_KEY_ALIAS=lector-qr
```

> **STOP & VERIFY:** ejecuta `git status --short`. Ni `keystore.properties` ni el `.jks` deben aparecer. Si aparecen, no hagas commit.

**4.2 Subir la versión**

En `app/build.gradle.kts` aumenta `versionCode` en 1 y cambia `versionName`, por ejemplo a `1.0.1`. Android rechaza una actualización con un `versionCode` menor.

**4.3 Compilar y revisar la firma**

```powershell
./gradlew assembleRelease
$Apk       = 'app/build/outputs/apk/release/app-release.apk'
$ApkSigner = Get-ChildItem "$env:ANDROID_HOME/build-tools" -Recurse -Include apksigner.bat, apksigner | Select-Object -Last 1
& $ApkSigner.FullName verify --print-certs $Apk
```

Resultado esperado: una línea `certificate SHA-256 digest:` igual a la de la versión anterior: `9eca66f5d692ab95860cd7f5fae99a7b83e7fb64aa9e235459721433365dec30`.

> **STOP & VERIFY:** si el archivo se llama `app-release-unsigned.apk`, falta la llave. Si la huella cambió, estás usando otra llave. En ambos casos no publiques.

## Fase 5. Publicar una versión

**5.1 Preparar los archivos (no publica)**

```powershell
$Version = '1.0.1'
$Name    = "lector-qr-$Version.apk"
New-Item -ItemType Directory -Path dist -Force | Out-Null
Copy-Item $Apk "dist/$Name"
"$((Get-FileHash "dist/$Name" -Algorithm SHA256).Hash.ToLower())  $Name" | Set-Content dist/SHA256SUMS.txt
Get-ChildItem dist
```

Resultado esperado: el APK y `SHA256SUMS.txt`.

Escribe las novedades en `docs/releases/v$Version.md` y revísalas:

```powershell
Get-Content "docs/releases/v$Version.md"
```

> **STOP & VERIFY:** confirma que las notas son de esta versión, e instala `dist/$Name` en tu teléfono con `adb install -r` y lee un código antes de publicar.

**5.2 Publicar**

```powershell
gh release create "v$Version" "dist/$Name" dist/SHA256SUMS.txt --title "Lector QR $Version" --notes-file "docs/releases/v$Version.md"
```

| Parámetro | Significado |
|---|---|
| `"v$Version"` | Etiqueta que se crea en GitHub |
| `--title` | Título visible |
| `--notes-file` | Archivo con las novedades de la versión |

Resultado esperado: la dirección de la versión nueva.

Los teléfonos con la 1.1.0 o más nueva avisan de ella en un día o menos. El aviso sale de la etiqueta, así que usa siempre números, como `v1.2.0`.

> **STOP & VERIFY:** abre la [página de la versión](https://github.com/isramorante-balrog/QR-Reader_FREE-NoAds/releases/latest) y confirma que el APK está adjunto. Si falta, la app mandaría a la gente a una página sin descarga.

**5.3 Corregir las notas de una versión ya publicada**

```powershell
gh release edit "v$Version" --notes-file "docs/releases/v$Version.md"
gh release view "v$Version"
```

Resultado esperado: las notas nuevas. El APK y la etiqueta no cambian.

## Fase 6. Retirar una versión

**6.1 Ver qué se va a borrar**

```powershell
$Tag = 'v1.0.1'
gh release view $Tag
```

> **STOP & VERIFY:** confirma que la versión mostrada es la que quieres quitar. El borrado no se puede deshacer, y quien ya la instaló la conserva.

**6.2 Borrar**

```powershell
gh release delete $Tag --cleanup-tag
```

`--cleanup-tag` borra también la etiqueta. Pide confirmación antes de borrar.
