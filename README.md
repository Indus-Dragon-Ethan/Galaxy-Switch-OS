**Galaxy Switch OS**

Una experiencia de consola para Android, pensada para jugar con mando o con la pantalla táctil.

[Descargar la beta](https://github.com/Indus-Dragon-Ethan/Galaxy-Switch-OS/releases) · [Discord](https://discord.gg/5eU3Uqdp8) · [Apoyar el proyecto en Ko-fi](https://ko-fi.com/dtrebol9234)

<!--
Cuando tengas las capturas, guárdalas en docs/images/ y activa las líneas correspondientes:
![Inicio](docs/images/inicio.png)
![Biblioteca](docs/images/biblioteca.png)
![Panel de control](docs/images/panel-de-control.png)
-->

## ¿Qué es Galaxy Switch OS?

Galaxy Switch OS es un launcher para Android que organiza juegos, aplicaciones y consolas emuladas en una interfaz inspirada en la navegación sencilla de una consola. La idea es que puedas recorrer tu colección desde el sofá, usando un mando, o directamente con la pantalla táctil.

El proyecto nació para acercar la experiencia de una consola portátil a más dispositivos Android: entrar al launcher, encontrar un juego y abrirlo sin tener que buscar entre muchas aplicaciones distintas.

Galaxy Switch OS es un proyecto independiente. No está afiliado, patrocinado ni respaldado por Nintendo ni por otras compañías cuyos sistemas o marcas puedan aparecer en la aplicación. El nombre y la interfaz pertenecen a este proyecto; no se incluyen juegos ni contenido de esas compañías.

![Mando](1.%20Mando.png)

## Estado del proyecto

La versión publicada actualmente es **0.0.8 Beta**. Galaxy Switch OS sigue en desarrollo y se prueba en una variedad limitada de dispositivos. Algunas funciones pueden comportarse de forma distinta según la versión de Android, el fabricante, el mando conectado y el emulador elegido.

Los comentarios y los informes de errores son bienvenidos; ayudan a decidir qué conviene mejorar en las próximas versiones.

## Funciones disponibles

### Inicio, aplicaciones y biblioteca

- Pantalla de inicio con una selección de juegos para acceder rápidamente a ellos.
- Apartados para explorar las aplicaciones instaladas y la biblioteca de juegos.
- Organización de juegos Android y títulos añadidos desde consolas configuradas.
- Fichas de juego con imágenes y datos cuando la fuente de metadatos encuentra información disponible.
- Navegación mediante mando, teclado compatible o pantalla táctil.

![Claro y oscuro](2.%20Claro%20y%20Oscuro.png)
![Biblioteca](6.%20Bibliteca.png)
![Aplicaciones](8.%20Aplicaciones.png)

### Consolas y juegos

Puedes crear una configuración para una consola, indicar qué emulador instalado quieres usar y seleccionar las carpetas donde guardas sus juegos. Galaxy Switch OS puede recorrer esas carpetas, organizar los títulos detectados y abrirlos con el emulador configurado.

Entre los sistemas que aparecen en la configuración de biblioteca se encuentran:

- **Nintendo:** NES, Super Nintendo, Nintendo 64, Game Boy, Game Boy Color, Game Boy Advance, Virtual Boy, Nintendo DS, Nintendo 3DS, GameCube, Wii, Wii U y Nintendo Switch.
- **PlayStation:** PlayStation, PlayStation 2, PlayStation Portable y PlayStation Vita.
- **Sega:** SG-1000, Master System, Game Gear, Genesis / Mega Drive, Sega CD, 32X, Saturn y Dreamcast.
- **Atari:** Atari 2600, 5200, 7800, Lynx y Jaguar.
- **Otros sistemas:** Arcade / MAME, Magnavox Odyssey, Intellivision, ColecoVision, Vectrex, PC Engine / TurboGrafx-16, Neo Geo, WonderSwan, MSX, Commodore 64, Amiga, DOS y Sharp X68000.

La lista permite organizar la biblioteca y reconocer formatos habituales. **No garantiza que todos los juegos puedan ejecutarse en cualquier dispositivo:** hace falta instalar un emulador compatible con el sistema y el formato del archivo. El rendimiento también depende del teléfono o dispositivo portátil.

### Búsqueda de información e imágenes

Galaxy Switch OS puede buscar información y material gráfico para los juegos mediante:

- **IGDB**, integrado mediante el servicio del proyecto.
- **SteamGridDB**, que requiere configurar una clave API personal desde los ajustes de cuentas.

La disponibilidad y los resultados dependen de cada servicio, la conexión a internet y la coincidencia del nombre del juego.

![Extracción](5.%20Extraccion.png)

### Personalización

- Apariencia clara u oscura.
- Selección de colores de acento y contornos.
- Fondos de pantalla y opciones visuales para adaptar el launcher.
- Música de fondo y sonidos de navegación configurables.

![Fondos de héroes](3.%20Fondo%20Heros.png)
![Entrar al juego](4.%20EntrarJuego.png)
![Ficha de detalles](7.%20Ficha%20Detalles.png)

### Panel de control y notificaciones

El panel de control reúne accesos rápidos y controles del dispositivo, como brillo y volumen. También puede mostrar notificaciones de Android y, cuando la aplicación de origen lo permite, ofrecer acciones como responder a determinados mensajes.

Algunas opciones necesitan permisos de Android. El launcher los solicita solo para las funciones que los utilizan; puedes revisarlos en los ajustes del dispositivo.

![Panel de notificaciones](9.%20Panel%20Notificaciones.png)

## Primeros pasos

1. Descarga el APK desde [Releases](https://github.com/Indus-Dragon-Ethan/Galaxy-Switch-OS/releases).
2. Instálalo en tu dispositivo Android. Si Android pregunta, permite la instalación desde la aplicación que usaste para abrir el APK.
3. Abre Galaxy Switch OS. Si quieres que aparezca al pulsar el botón de inicio, selecciónalo como aplicación de inicio predeterminada en Android.
4. Para organizar juegos de consolas, instala primero un emulador compatible. Después configura la consola, selecciona el emulador y concede acceso a la carpeta donde guardas tus archivos.
5. Si quieres completar las fichas con imágenes, configura SteamGridDB o usa la búsqueda disponible mediante IGDB.

Galaxy Switch OS es un launcher, **no un emulador**: no contiene juegos, ROMs, BIOS ni emuladores. Debes proporcionar tus propios archivos y respetar las leyes y derechos aplicables en tu país.

## Ideas para próximas versiones

Estas son áreas que me gustaría explorar a medida que avance el proyecto. No forman parte necesariamente de la versión actual y su llegada dependerá del tiempo y de las posibilidades técnicas:

- Una categoría de noticias para compartir novedades del proyecto.
- Mejoras en las fichas de los juegos y en la forma de presentar su información y material multimedia.
- Una experiencia más completa para organizar y visualizar capturas, imágenes y grabaciones.
- Integración social con Discord: perfil vinculado, presencia de juego, amigos y conversaciones dentro del launcher.
- Integración con Steam para consultar la lista de amigos y conversar desde el apartado social.
- Más funciones relacionadas con RetroAchievements, incluidas notificaciones de logros cuando sea posible obtener esa información de forma fiable.
- Nuevas opciones de personalización y ajustes para mandos.

## Comentarios, errores y comunidad

Si encuentras un error o tienes una sugerencia, puedes compartirla en [Issues](https://github.com/Indus-Dragon-Ethan/Galaxy-Switch-OS/issues) o conversar con la comunidad en [Discord](https://discord.gg/5eU3Uqdp8). Si quieres apoyar el desarrollo, también puedes hacerlo en [Ko-fi](https://ko-fi.com/dtrebol9234).

Cada prueba, comentario y apoyo ayuda a que Galaxy Switch OS siga creciendo y a que la experiencia de jugar en Android se sienta cada vez más cercana a la de una consola.

## Licencia

Este repositorio todavía no incluye una licencia. Que el código sea visible públicamente permite consultarlo, pero no concede por sí solo permiso para reutilizarlo, modificarlo o redistribuirlo. Se añadirá una licencia cuando el proyecto haya definido sus condiciones de uso.
