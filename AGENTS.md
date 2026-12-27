# Root-advance-functions — reglas del proyecto

- Repositorio del usuario (angelycoss/Root-advance-functions) para ajustes
  avanzados de root distintos a Root-tem: cada función vive en su propia
  app dentro de este repo cuando no encaje en el hotspot.
- Solo teléfono Android disponible (sin PC): todo se compila con GitHub
  Actions (`.github/workflows/build.yml`), que publica un release `vX.Y.Z`
  con el APK adjunto.
- Versiones desde 0.0.1, subiendo `versionCode` en cada entrega
  (`version.properties`).
- Firma PÚBLICA a propósito, igual que en Root-tem: el keystore y su
  contraseña están en el repositorio (`keystore/rootcam-public.jks`,
  contraseña y alias `rootcam-public`), así que no hace falta crear
  secretos en GitHub y todas las versiones se actualizan unas sobre otras
  sin desinstalar. No cambiar esta clave.
- En cada entrega: esperar a que el run de Actions con el mismo commit
  (`headSha`) termine en verde, comprobar que el release y el asset del
  APK existen, dar el enlace de descarga y no afirmar que algo funciona
  sin haberlo podido probar (no hay forma de probar la app en un
  teléfono real desde esta sesión).
- No se usan contraseñas, tokens ni secretos pedidos en el chat.

## RootCam (app/, paquete com.claude.rootcam)

Cámara de seguridad doméstica. Decisiones de diseño:

- Nada de vigilancia encubierta: la app no intenta ni intentará ocultar
  el indicador de cámara/micrófono de Android ni la notificación del
  servicio en primer plano. Son protecciones del sistema operativo.
- Grabación con Camera2 + MediaRecorder (sin CameraX, para no añadir
  dependencias pesadas); sin vista previa, pensada para pantalla apagada.
- Clips en `getExternalFilesDir()/grabaciones`, segmentados cada
  `segmentMinutes` (por defecto 5), con límite de almacenamiento en GB
  (`maxStorageGB`, por defecto 8) que borra los clips más viejos primero.
- Ajustes guardados en SharedPreferences (`Store` en Core.kt): calidad
  (480/720/1080), audio sí/no, cámara trasera/delantera, arranque
  automático al encender el teléfono.
- 0.0.1: primera versión (grabación, ajustes, lista de clips con
  reproducir/borrar, límite de almacenamiento, arranque automático).
