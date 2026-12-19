# Salud de Batería (APK Android)

App que muestra:
- Nivel, estado, fuente de carga (AC / USB / inalámbrica) y modo ahorro.
- **Salud de la batería** (%): del sistema (Android 14+), por capacidad actual/diseño o estimada.
- Capacidad de diseño, capacidad actual, carga restante y ciclos (según lo que reporte el equipo).
- **Tiempo para carga completa** o autonomía estimada, y sesión de carga (tiempo y % ganado).
- Corriente, voltaje, potencia (W), temperatura, tecnología.
- **Apps con más uso** en las últimas 24 h (requiere permiso "Acceso de uso").
- **Fondo animado** (olas y burbujas) mientras la batería carga.

## Cómo subirlo a GitHub y obtener la APK
1. Crea un repositorio nuevo en GitHub y sube todo el contenido de esta carpeta (rama `main`).
2. GitHub Actions compila solo la APK y crea un **Release** con `SaludBateria.apk`.
3. Descárgala desde la sección **Releases** del repositorio e instálala en el celular
   (permite "instalar apps de orígenes desconocidos").

Si el Release falla por permisos: Settings → Actions → General → Workflow permissions → *Read and write permissions*.

## Compilar localmente
Android Studio (abrir la carpeta) o `gradle assembleRelease` con JDK 17.
