# ElfEyes QR · gratis y sin anuncios

Lector de códigos QR y de barras para Android. Abre directo en la cámara, lee y ya.

- **Sin anuncios, sin cuentas, sin rastreo.** Lo que lees se queda en tu teléfono. La app solo usa internet para saber si hay una versión nueva, y se puede apagar.
- **Funciona siempre.** Todo se lee dentro del teléfono, sin conexión y sin depender de Google Play Services.
- **Nunca abre un enlace por su cuenta.** Primero te enseña el sitio real y te avisa si la dirección parece disfrazada.
- **Código libre**, licencia [MIT](LICENSE).

[**Descargar el APK**](https://github.com/isramorante-balrog/ElfEyes-QR/releases/latest) · Android 7.0 o más nuevo

<p>
  <img src="docs/img/resultado.png" width="220" alt="Resultado de un enlace con los botones Abrir, Copiar y Compartir">
  <img src="docs/img/historial.png" width="220" alt="Historial de códigos leídos">
  <img src="docs/img/permiso.png" width="220" alt="Aviso que explica para qué se usa la cámara">
</p>

## Cómo se instala

1. Baja el [APK más nuevo](https://github.com/isramorante-balrog/ElfEyes-QR/releases/latest) desde el navegador del teléfono y ábrelo.
2. Si Android lo pide, permite instalar desde esa fuente. Sale porque la app no viene de Play Store.
3. Abre ElfEyes QR y acepta el permiso de cámara.

Las novedades de cada versión están en [docs/releases](docs/releases).

## Qué hace

| Función | Detalle |
|---|---|
| Cámara | Lectura continua, linterna, zoom con dos dedos y enfoque al tocar |
| Imágenes | Lee desde la galería, o usa *Compartir* en una captura y elige ElfEyes QR |
| Códigos | QR, Micro QR, rMQR, Data Matrix, Aztec, PDF417, EAN, UPC, Code 128, Code 39, Code 93, ITF, Codabar y DataBar |
| Acciones | Abrir enlaces, conectar a Wi-Fi, guardar contactos y eventos, llamar, escribir, ver en el mapa y buscar productos |
| Historial | Sin límite, solo en tu teléfono. Mantén presionado un código para borrarlo |
| Actualizaciones | Revisa una vez al día y avisa si hay versión nueva. Tú decides si la bajas |
| Idiomas | Español e inglés |

La conexión directa a Wi-Fi necesita Android 11 o más nuevo. En versiones anteriores, y en redes WEP o empresariales, la app copia la contraseña y abre los ajustes de Wi-Fi.

## Permisos y privacidad

La app solo te pide la **cámara**, y puedes negarla y leer desde imágenes. No pide ubicación, contactos ni archivos. Las fotos se eligen con el selector de Android, así que la app solo ve la que tú escoges. El historial vive en el teléfono, no entra en el respaldo en la nube y se borra al desinstalar.

Desde la 1.1.0 también tiene permiso de **internet**, con un solo uso: al abrirla, como máximo una vez al día, pregunta a GitHub cuál es la última versión. No manda códigos, historial ni datos del teléfono, aunque GitHub ve la dirección IP, como en cualquier visita a una página. Se apaga en el botón **ⓘ** de la pantalla principal, y todo lo demás funciona igual sin conexión. El código está en [`Updates.kt`](app/src/main/kotlin/io/github/isramorantebalrog/qrreader/Updates.kt).

Cuando tocas un botón como *Abrir* o *Buscar en la web*, el contenido pasa a la app que lo abre, por ejemplo tu navegador.

## Si algo no sale

| Problema | Qué hacer |
|---|---|
| No lee un código | Limpia el lente, acércate o aléjate, y prende la linterna. También puedes tomarle foto y abrirla desde el botón de imagen |
| Dice que no se pudo abrir la cámara | Cierra otras apps que la usen y toca *Reintentar* |
| Negaste el permiso de cámara | Toca el botón que aparece en pantalla para permitirla o abrir los ajustes |
| Un código no vuelve a aparecer al cerrarlo | Es a propósito mientras siga enfrente. Apunta a otro lado un momento y regresa |
| No avisa de una versión nueva | Toca **ⓘ** y luego *Buscar ahora*. La 1.0.0 no trae avisos: hay que bajar la versión nueva a mano |
| Android no deja actualizar | El APK está firmado con otra llave. Baja el de [Releases](https://github.com/isramorante-balrog/ElfEyes-QR/releases/latest) |

Huella SHA-256 del certificado con el que se firma la app:
`9eca66f5d692ab95860cd7f5fae99a7b83e7fb64aa9e235459721433365dec30`

## Compilar

```powershell
git clone https://github.com/isramorante-balrog/ElfEyes-QR.git
Set-Location ElfEyes-QR
./gradlew testDebugUnitTest assembleDebug
```

Requiere JDK 17 o más nuevo y el SDK de Android. El [runbook](docs/RUNBOOK.md) explica paso a paso cómo instalar, compilar, firmar y publicar.

## English

Free, open source QR and barcode reader for Android. No ads and no tracking: everything is decoded on the device. The internet is only used to check for a new version once a day, and you can turn that off. Download the APK from [Releases](https://github.com/isramorante-balrog/ElfEyes-QR/releases/latest).

## Créditos

Hasta la versión 1.1 la app se llamó Lector QR (QR Reader en inglés).

[zxing-cpp](https://github.com/zxing-cpp/zxing-cpp) y [AndroidX CameraX](https://developer.android.com/jetpack/androidx/releases/camera), ambos con licencia Apache 2.0. Los iconos de los botones son de [Material Icons](https://github.com/google/material-design-icons), Apache 2.0.
