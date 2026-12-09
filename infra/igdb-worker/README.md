# Galaxy Switch IGDB Worker

Este Worker mantiene las credenciales de Twitch fuera del APK y expone solo una
consulta pequeña para IGDB.

## Configuración

1. Crea un Worker en Cloudflare.
2. Copia `src/index.js` en el editor del Worker.
3. En **Settings → Variables and Secrets**, añade estos secretos:
   - `TWITCH_CLIENT_ID`
   - `TWITCH_CLIENT_SECRET`
4. Publica el Worker y copia su URL `workers.dev`.
5. Coloca esa URL en `IGDB_PROXY_URL` dentro de
   `app/src/main/java/com/galaxyswitchos/com/GameContentSources.kt`.

El launcher envía el cuerpo Apicalypse de IGDB al Worker. El Worker obtiene y
renueva el token de Twitch en el servidor y devuelve la respuesta de IGDB.
