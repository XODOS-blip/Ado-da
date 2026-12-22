# EcoFlow Control (Android)

Proyecto Android nativo en Kotlin, preparado para compilar el APK mediante GitHub Actions.

## Primera versión
- Solicita los permisos Bluetooth correspondientes a Android.
- Busca dispositivos Bluetooth Low Energy (BLE).
- Muestra nombre, dirección y señal.
- Permite conectar y descubrir servicios y características GATT.
- No envía comandos de control todavía.

## Importante sobre compatibilidad
EcoFlow tiene diferentes familias y generaciones de estaciones. El descubrimiento BLE por sí solo no permite controlar todos los modelos: hacen falta UUID, autenticación, formato de mensajes y comandos específicos del modelo/firmware. Esta base no inventa comandos ni promete compatibilidad universal. El siguiente paso es integrar y probar el protocolo del modelo concreto antes de habilitar controles de carga, AC/DC o batería.

## Compilar
El workflow `.github/workflows/android.yml` compila con JDK 17 y Gradle 8.9. Después de subir el proyecto a GitHub:
1. Abre la pestaña **Actions**.
2. Entra en **Build EcoFlow Control APK**.
3. Espera a que termine correctamente.
4. Descarga el artefacto **EcoFlow-Control-debug**.

Paquete: `com.xodos.ecoflowcontrol`
Versión inicial: `1.0.0`
