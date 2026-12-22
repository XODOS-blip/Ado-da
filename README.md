# EcoFlow Control

Android application foundation for discovering and inspecting EcoFlow devices over Bluetooth Low Energy (BLE).

## Current implementation

- BLE scan and device list.
- GATT connection and service/characteristic discovery.
- Attempts to read the standard Bluetooth Battery Service (UUID `180F`) and Battery Level characteristic (`2A19`) when exposed by the connected device.
- Dashboard placeholders for input/output power and estimated runtime.
- Clearly disabled controls for AC, USB, DC, charging settings and automations until a verified model-specific protocol is integrated.

## Important compatibility and safety note

EcoFlow products do not expose one universal, publicly documented BLE command protocol across every model and firmware. This project does not guess packet formats or send unverified write commands. Reading a standard BLE battery characteristic is possible only when the device exposes that standard service. EcoFlow-specific telemetry and control require a verified protocol adapter or authorized cloud API integration for each supported product family. Consequently, the current project is a discovery and integration foundation, not yet a replacement for the official EcoFlow app.

## Build

GitHub Actions builds a debug APK and uploads it as the `EcoFlow-Control-APK` artifact.
