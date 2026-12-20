# BismoPower

Reproductor de música local para Android, con funciones al estilo de Poweramp y el
diseño de vidrio esmerilado de la app hermana **Bruma**
(https://github.com/juanjoserodriguezmora4-spec/Bruma). Las dos apps deben verse de la
misma familia: cualquier componente nuevo se basa primero en lo que ya existe en
`ui/theme` y `ui/common`.

Textos de la interfaz, comentarios y mensajes de commit en español.

## Stack

- Kotlin, Jetpack Compose (Material 3 solo como base; el aspecto es propio)
- Media3: ExoPlayer + `MediaSessionService` (notificación y pantalla de bloqueo)
- Room (caché de la biblioteca escaneada), DataStore (ajustes)
- Haze 1.7 (desenfoque), Coil 2 (carátulas), Palette (colores de la carátula)
- minSdk 26, targetSdk/compileSdk 37
- AGP 9.5 (Kotlin integrado: **no** se aplica `org.jetbrains.kotlin.android`),
  Kotlin 2.3, KSP 2.3, Gradle 9.8
- Sin Hilt: `AppContainer` en `BismoApp.kt` es el contenedor de dependencias

## Estructura

```
app/src/main/java/com/bismopower/app/
  BismoApp.kt              AppContainer (db, ajustes, biblioteca, reproductor, efectos)
  audio/AudioEffects.kt    Motor: cadena de AudioProcessor (EQ → limitador → analizador → salida) + RenderersFactory
  audio/BismoAudioSink.kt  Salida de audio con dos caminos: clásico (16 bits) y alta precisión (float de punta a punta)
  audio/UsbOutput.kt       DAC USB: UsbDac (todo lo que reporta), RoutedOutput/SpyOutputProvider (salida real del AudioTrack),
                           OutputMonitor (DAC, ruta, usbRoute) y UsbMixer (Android 14+: frecuencia y bit perfect)
  audio/Dsp.kt             Las cuentas, sin Android: EqEngine, LookaheadLimiter, Dither
  audio/Spatial.kt         Sonido 3D: SpatialMode (modos) y SpatialEngine (ancho, cruce, rebotes, sala)
  audio/Loudness.kt        Medidor de sonoridad (LUFS, norma BS.1770) y cuánto subir/bajar cada canción
  library/LoudnessScanner  LoudnessStore (caché en archivo) + medición de canciones en segundo plano
  library/WaveformStore    Extracción de la forma de onda real (60 barras RMS+pico) y caché (`waveforms.tsv`)
  audio/Biquad.kt          Fórmulas de los filtros (Audio EQ Cookbook) y respuesta en dB
  audio/EqSettings.kt      Ajustes del ecualizador (inmutables), presets, guardar/leer como texto
  audio/EqProfiles.kt      Perfiles con nombre (EqProfile, los de fábrica) y AutoEq (leer/escribir ParametricEQ.txt)
  ui/sheets/EqSheets.kt    Hojas del ecualizador: perfiles, menú de perfil, nombre, importar AutoEQ, hoja rápida, AbToggle
  ui/sheets/AudioPipelineSheet.kt  Diagrama vertical "Audio Pipeline" (puntuación 0–100 + 5 nodos de la señal en vivo)
  data/EqRepository.kt     Estado del ecualizador: lo guarda (DataStore "equalizer") y lo aplica
  ui/equalizer/            Pantalla del ecualizador (visor oscuro con curva, faders, perillas)
  ui/settings/FolderPicker Elegir carpetas de música (overlay desde Biblioteca o Ajustes)
  ui/playlists/            Pestaña Listas: favoritas, más escuchadas, recientes y listas propias
  ui/sheets/Sheets.kt      Hojas de acciones (menú de canción, añadir a lista, nombrar lista,
                           menú de lista, temporizador). Se abren con LocalSheets.current.open(...)
                           y las dibuja SheetHost al final de BismoRoot, encima de todo
  ui/common/Reorder.kt     Reordenar arrastrando el asa ≡ (filas de alto fijo)
  ui/common/FastScroller   Barra rápida a la derecha de las listas (burbuja con letra + punto de la que suena)
  ui/common/AlphabetIndex  Índice A–Z de Canciones (solo con orden por nombre)
  ui/library/SongRow.kt    Fila de canción sin carátula + etiquetas de formato y calidad (QualityBadges)
  library/AudioFormat.kt   Formato (MP3, FLAC…), calidad (HQ/SQ/HI-RES) y lectura del encabezado FLAC/WAV
  data/db/Playlists.kt     Tablas playlists, playlist_tracks, favorites, play_stats + PlaylistDao
  library/PlaylistRepository  Listas, favoritas, conteo de reproducciones
  player/PlayCounter       Cuenta una reproducción a los 30 s (o la mitad si es más corta)
  player/SleepTimer        Temporizador con fundido de 20 s; también "al terminar la canción"
  player/Crossfader        Fundido entre canciones con un segundo ExoPlayer (ver Fase 3)
  player/QueueStore        Guarda y restaura la última cola, canción y posición (`playback_queue.tsv`)
  library/LyricsParser     LRC + letras incluidas en el archivo (ID3 USLT, Vorbis LYRICS, M4A ©lyr)
  library/LyricsRepository Busca la letra: pegada → .lrc al lado → carpeta de letras (SAF) → incluida → internet; desfase por canción
  library/Lrclib.kt        Letras de LRCLIB (lrclib.net, API abierta): /api/get exacto y /api/search; limpia títulos de YouTube
  library/LyricsSources.kt Proveedores de letras: SimpMusic (por id de YouTube), LRCLIB, Musixmatch, NetEase, KuGou, QQ Music
  library/CoverSearch.kt   Carátulas de internet: iTunes Search API (hasta 3000 px) y Deezer (1000 px)
  ui/sheets/CoverSheet.kt  Hoja "Carátula de internet" (cuadrícula, todo el álbum o las seleccionadas)
  ui/sheets/LyricsProvidersSheet.kt  Hoja "Elegir proveedor de letras" (busca en todos a la vez)
  ui/player/LyricsView     Letra en el lugar de la carátula; la línea actual se ilumina
  widget/                  Widget 4×1 (RemoteViews): PlayerWidget, WidgetUpdater, WidgetSync
  audio/AudioAnalyzer.kt   Copia en mono del audio (AnalyzerTap, después del ecualizador) para el visualizador
  ui/player/visualizer/    Spectrum (FFT 2048, 64 bandas + bajo con FFT 16384 + notas), VizStyles (15 estilos + paletas), VisualizerView
  ui/player/visualizer/NoteColors  Colores de las notas (juegos, girar, intensidad, mis colores) y NoteLook (sostenidos, nombres, río)
  ui/library/SongSort.kt   Orden de Canciones (nombre, artista, álbum, recientes, duración, mezclada)
  data/Settings.kt         DataStore: tema, color, reducir transparencia, carpetas de música
  data/db/BismoDatabase.kt Room: TrackEntity, consultas de álbumes/artistas/carpetas
  library/                 Escaneo de MediaStore → Room (filtrado por carpetas), permiso de audio, carátulas
  player/PlaybackService   MediaSessionService con ExoPlayer
  player/PlayerConnection  MediaController + StateFlow<PlayerUiState> para la UI
  ui/theme/Theme.kt        Estilos visuales (Bruma, Liquid Glass, Minimalista, OLED Puro), 15 paletas, tipografía Inter
  ui/common/Glass.kt       FloatingGlass (shader AGSL de refracción curva), Modifier.glass(), glassSegment(), GlassBackground
  ui/common/Bars.kt        Barra inferior flotante y mini reproductor
  ui/common/Icons.kt       Íconos de línea (los mismos de Bruma + extras de música)
  ui/BismoRoot.kt          Pestañas, capa de Haze, hoja del reproductor
  ui/player/PlayerScreen   Reproductor a pantalla completa con gestos (ver abajo); diseños Portada y Clásico
  ui/library/LibraryTarget Pedido para abrir un álbum/artista/carpeta desde el reproductor (AppContainer.libraryTarget)
  ui/player/WaveSeekBar    Barra de progreso con la forma de onda real de cada canción
  ui/player/QueueSheet     Cola que sube encima del reproductor
  ui/player/PlayerColors   Acento y brillos sacados de la carátula (Palette)
  ui/library, ui/settings, ui/soon
```

## Reproductor: gestos y animaciones (estilo Poweramp, identidad propia)

El reproductor imita la forma de usar Poweramp (gestos, animaciones, distribución), no su
aspecto: no se copian su logo, nombre, skins ni íconos. Sigue el tema de la app (claro u
oscuro), con la carátula desenfocada de fondo (Android 12+) y el acento de la canción en los
controles. Los colores fijos del reproductor están en `PlayerInk` (`DarkInk`/`LightInk`,
`LocalPlayerInk`, en `PlayerColors.kt`): texto, velo sobre la carátula, botones, hoja de la
cola. En claro el velo es blanco y el acento se oscurece si es muy claro; en oscuro el velo es
negro y el acento se aclara si es muy oscuro. Encima del acento va `ink.onAccent`.
Visualizador en el tema claro: SIN cuadro. `drawViz(light = true)` dibuja todo igual que en
oscuro dentro de una capa con `LightPaint` (inversión "inteligente" = `invert(1)
hue-rotate(180deg)` de CSS: salida = 1 − H·color; blanco→negro, negro→blanco, cada color
conserva su tono, el alfa no cambia). Así Eclipse y Prisma quedan con bola blanca, las líneas y
partículas negras y la Bola con los colores invertidos. El Halo en claro no lleva carátula: dibuja
una bola (negra → blanca) en el centro. Línea y Barras usan velo blanco sobre la carátula. Las
miniaturas de `Sheet.Visualizer` usan lo mismo. El usuario aprobó esto con vistas previas.
Ecualizador en claro: visor casi blanco (`inkFor`), texto y rejilla con `c.text` (`fgFor`),
acento oscurecido si es muy claro (`glowFor`) y tapas de los faders blancas con borde fino.

**Diseño "Portada"** (por defecto; `AppSettings.playerStyle` = PORTADA o CLASSIC, se cambia en el
menú ⋯ → "Diseño del reproductor"). Pedido por el usuario a partir de ReChord (GPL-3.0: solo la
idea, código propio). La carátula completa de borde a borde arriba (detrás de la barra de estado,
alto = mín(ancho, 50 % de la pantalla)), que se desvanece en su último 40 % (`DstIn` en una capa
`Offscreen`) hacia el fondo desenfocado de siempre (`PlayerBackdrop`). Encima: rayita (tocar =
cerrar) y "Reproduciendo · álbum"; abajo de la carátula la línea de formato (`formatLine`: formato,
bits, kHz, kbps, estéreo; lo que falte se completa con `AudioEffects.output`). Debajo: título y
artista con el tono de la canción (`lerp(texto, acento, 0,3)`), favorita y ⋯ (`Sheet.PlayerMenu`)
en botones redondos; la línea de la letra que suena (`LyricPeek`; "Por ahora, solo el ritmo" sin
letra en ese momento; tocar abre la letra); barra delgada (`LineSeekBar`) con la calidad entre los
tiempos; controles sin círculo (aleatorio y repetir a los lados); fila de abajo: letra,
visualizador, salida, ecualizador, cola, y el nombre de la salida (`OutputMonitor.route`) con kHz y
bits. SIN barra de volumen (el usuario la pidió quitar). La letra y el visualizador ocupan el lugar
de la carátula. Sin carátula animada: los "meseros que caminan" de ReChord son videos de Apple
Music/Spotify sacados con sus APIs privadas; el usuario vio una prueba 3D con IA (MiDaS) y decidió
no hacer animación.
`Sheet.PlayerMenu` (botón ⋯ en los dos diseños; en Clásico está al final de la barra de arriba, así se
puede volver a Portada): diseño, barra de progreso (Línea u Onda, elegible en ambos diseños), favorita, añadir a lista, letra, buscar/quitar letra de internet,
desfase de la letra (`Sheet.LyricsOffset`), cambiar carátula / volver a la original, temporizador,
abrir álbum / artista / carpeta (pone `libraryTarget`: `BismoRoot` va a la Biblioteca y cierra el
reproductor, `LibraryScreen` abre el detalle), información de la canción (`Sheet.TrackInfo`),
quitar de la biblioteca y borrar.

**Letras de internet**: permiso INTERNET para esto y para las carátulas. `PlaybackService.announce` llama
`lyrics.autoFetch(id)` al cambiar de canción; `fetchOnline` busca solo si no hay letra y el ajuste
`onlineLyrics` está encendido (Ajustes → Letras), proveedor por proveedor en `LyricsRepository.AUTO_ORDER`
(SimpMusic → LRCLIB → Musixmatch → NetEase → KuGou → QQ Music): gana la primera sincronizada; si solo
hay sin tiempos, la primera que haya; "instrumental" solo se cree de LRCLIB/SimpMusic. El usuario
eligió incluir las APIs privadas (Musixmatch, NetEase, KuGou, QQ) sabiendo que pueden romperse; Deezer
(pide sesión), BetterLyrics (bloquea otras apps), YouLyPlus, lrc.red, YouTube y Genius NO se usan.
SimpMusic busca por el id del video: `LyricsRepository.videoIdOf` lo saca como texto del principio/final
del archivo (yt-dlp `--embed-metadata`, que usa Bruma, guarda el enlace en el comentario y en "purl").
`Sheet.LyricsProviders` (⋯ → "Elegir proveedor de letras") busca en todos a la vez y deja elegir;
`<id>.from` guarda el proveedor (`Lyrics.provider`; sin archivo = LRCLIB, como las de antes).
`LyricsSources.tidy` quita créditos (作词/作曲/Composer: …) y la línea "Artista - Título". Probado con kotlinc. Guarda en `filesDir/lyrics_online/`: `<id>.lrc`,
`<id>.instrumental` o `<id>.none` (no encontrada: no se repite en 7 días; "Buscar en internet" en
la vista de letra o en el menú ⋯ fuerza la búsqueda). Es la última fuente (gana lo pegado, los .lrc
y lo incluido). `Lrclib.clean` quita "(Official Video)", "[Letra]", "VEVO", " - Topic" y separa
"Artista - Canción" (probado con kotlinc). User-Agent con el nombre de la app, como pide LRCLIB.
Desfase por canción en `filesDir/lyrics_offsets.tsv` (+ = la letra sale después): `LyricsView` y
`LyricPeek` usan posición − desfase. Desde este equipo no se puede llegar a lrclib.net: probar en el celular.

**Carátula de internet** (`Sheet.CoverSearch`: ⋯ de la canción o del reproductor y "Carátula" en la barra
de selección): busca "artista título" limpio (se puede editar, sirve sin etiquetas) en iTunes y Deezer a la
vez, intercaladas. iTunes: la miniatura "100x100bb" → "100000x100000-999" da la original (si falla,
3000 y 1400). `CustomCovers.setBytes` guarda el JPEG tal cual si mide ≤3000 px (si no, lo reduce a 3000,
calidad 95) en una o varias canciones; con una canción de álbum real, interruptor "Usarla en todo el álbum".
**Carátulas propias** (`CustomCovers` en `TrackArt.kt`): `filesDir/covers/<id>.jpg` (≤1600 px elegidas del teléfono),
ganan en `ArtLoader.load`; `trackArtUri` añade `v=<fecha>` para que Coil no reutilice la vieja, y
el reproductor arma la carátula con `track.artUri()` (escucha `CustomCovers.changes`).
**Quitar de la biblioteca**: `library.hide(ids)` guarda los ids en `hiddenTracks` (DataStore) y los
saca de `tracks`; `scan()` no los vuelve a meter; Ajustes → "Mostrar las canciones quitadas".
**Hi-Res**: lista automática en Listas (`ListView.HiRes`, calidad HI-RES, de mayor a menor kHz y
bits) y orden "Frecuencia y bits" en Canciones (`SongSort.RATE`; en Android 12 los MP3/AAC no traen
frecuencia en la biblioteca: quedan al final como "Sin dato").

| Dónde | Gesto | Acción |
|---|---|---|
| Carátula | Deslizar izquierda / derecha | Siguiente / anterior (la carátula sigue al dedo, sale volando y la nueva entra con rebote) |
| Carátula | Deslizar arriba | Abrir la cola |
| Carátula o pantalla | Deslizar abajo | Cerrar el reproductor |
| Carátula | Un toque | Pausa / reproducir (ícono grande que aparece y se desvanece) |
| Carátula | Doble toque izquierda / derecha | −10 s / +10 s |
| Anterior / siguiente | Mantener | Retroceder / adelantar 5 s cada 180 ms |
| Onda | Tocar o arrastrar | Saltar a ese punto (burbuja con el tiempo) |
| Mini reproductor | Deslizar izquierda / derecha | Siguiente / anterior |
| Mini reproductor | Tocar o deslizar arriba | Abrir el reproductor |

- La onda todavía es decorativa (se genera con el id de la canción). La onda real, leída
  del audio, queda para una fase posterior.
- Pausado, la carátula se encoge al 88 %; los botones se hunden al tocarlos y rebotan.
- Los gestos de carátula usan `nextTrack()`/`previousTrack()` de `PlayerConnection`
  (cambian de canción siempre); el botón "anterior" usa `previous()`, que primero
  reinicia la canción si lleva más de unos segundos.

## Sistema de diseño (vidrio esmerilado en tres capas)

1. **Fondo**: color base con 4 manchas grandes muy difuminadas (degradados radiales) —
   `GlassBackground`. En el reproductor las manchas toman los colores de la carátula.
2. **Paneles de vidrio**: tarjetas translúcidas, borde de 1 dp y sombra muy suave —
   `Modifier.glass()`. Las barras flotantes usan `blur = true` (Haze, 22 dp).
3. **Contenido**: texto de alto contraste, íconos de línea y un solo color de acento
   para lo que se puede tocar.

| Elemento         | Modo claro                                  | Modo oscuro                                      |
|------------------|---------------------------------------------|--------------------------------------------------|
| Fondo base       | #EEF1F7 + manchas azul, lila, rosa, menta   | #050507 (casi negro) + manchas del tema al 38 %  |
| Panel de vidrio  | Blanco 62 %, blur 22 dp                     | Blanco 7 %, blur 22 dp                           |
| Borde            | Blanco 90 %                                 | Blanco 12 %                                      |
| Texto principal  | #121826                                     | #EEF1F8                                          |
| Texto secundario | #5B6475                                     | #A0A0A8                                          |
| Acento           | Según el tema de color (Bruma: #4B5BFF)     | Según el tema de color (Bruma: #8B98FF)          |
| Esquinas         | Tarjetas 20 dp, botones 14 dp, barra inferior 26 dp | Iguales                                  |

Temas de color (`COLOR_THEMES` en `Theme.kt`): Bruma, Océano, Atardecer, Bosque, Uva,
Cereza, Grafito y "Fondo de pantalla" (Material You, Android 12+). Cada tema solo define
acento, `onAccent` y las 4 manchas en claro y oscuro; el resto del vidrio es igual.
Encima del acento siempre se usa `c.onAccent`, nunca `Color.White` fijo.
`LocalBismoDark` es la versión oscura del tema actual (el reproductor ya no la usa: sigue el tema).
El modo oscuro es negro neutro, no azulado: paneles #141416, superficies #121214–#1C1C20,
hoja inferior #121214, fondo del reproductor #050507. Grafito oscuro usa manchas grises.

Reglas:
- "Reducir transparencia": paneles 100 % opacos sin blur. Android 8 a 11 sin esa opción:
  paneles al 85 % sin blur (`LocalSolid`, colores `solid`).
- Barras flotantes (`glass(blur = true)` → `floatingGlass`): "vidrio líquido". Relleno más
  transparente (oscuro blanco 8 %, claro blanco 52 %) sobre el desenfoque, brillo que baja desde
  arriba (`sheen`), borde de luz en degradado vertical (brilla arriba, se apaga a los lados,
  vuelve un poco abajo) y un contorno fino por FUERA (`outerLine`: negro 55 % en oscuro, gris
  10 % en claro). Sin desenfoque usa `c.solid` con el mismo borde
- Solo las barras flotantes (barra inferior y mini reproductor) desenfocan de verdad;
  las tarjetas de las listas solo tienen detrás las manchas del fondo, que ya están
  difuminadas, así que usan el tinte translúcido y la app va fluida en celulares viejos.
- Sin carátula: degradado de Bruma según el nombre del álbum (`gradientFor`).
- Carátulas: siempre por canción con `trackArtUri(trackId, albumId)` (esquema `bismoart://`),
  nunca con `albumArtUri` directo. `ArtLoader` prueba: miniatura de Android (10+) → imagen
  incrustada en el archivo → carátula del álbum. Coil lo lee con `TrackArtFetcher` (registrado
  en `BismoApp.newImageLoader`) y Media3 con `TrackArtBitmapLoader` (en `PlaybackService`).
  Motivo: las descargas de Bruma no traen álbum y Android las junta en un solo "álbum" con
  el nombre de la carpeta, así que la carátula del álbum sale vacía o repetida.
- Por eso, para cada canción se usa `TrackEntity.artUri()` y `artKey()`: el respaldo de la
  carátula del álbum y el degradado compartido solo aplican si `hasRealAlbum()` (el álbum no
  es "Álbum desconocido" ni el nombre de la carpeta). `gradientFor` arma el degradado con un
  tono sacado del nombre (HSV), así no se repite entre canciones.
- Tema claro/oscuro según el sistema, con opción en Ajustes.
- Tipografía Inter (la misma de Bruma) y estilos de texto en el objeto `T`.
- Animaciones cortas (150–320 ms) con `tween`/`animateColorAsState`; nada de efectos
  continuos ni sombras pesadas.

## Fases

**Fase 1 (hecha)**
- Permiso de audio (+ notificaciones en Android 13+) y escaneo con MediaStore
- Biblioteca con pestañas Canciones, Álbumes, Artistas, Carpetas y vistas de detalle
- Reproductor completo: carátula, título, artista, progreso,
  play/pausa, siguiente/anterior, aleatorio, repetir; colores de fondo con Palette
- (0.2.0) Reproductor rehecho con gestos y animaciones estilo Poweramp, cola visible
  (saltar y quitar canciones) y APK firmado
- Reproducción en segundo plano con controles en notificación y pantalla de bloqueo
- Listas y Ecualizador como pantallas "Próximamente"

**Fase 2**
- 2a (hecha) Ecualizador paramétrico propio en `ParametricEq`:
  - 10 bandas (31 Hz–16 kHz) con frecuencia, ganancia (±15 dB), Q y forma (campana,
    estante de graves, estante de agudos) + perillas de graves (100 Hz) y agudos (10 kHz)
  - Preamplificador y limitador (ver "Motor de audio: calidad" más abajo)
  - Acepta PCM 16 bits y float; calcula en Double con forma directa II transpuesta
  - Los ajustes llegan desde la UI con `AudioEffects.update()` (objeto inmutable + @Volatile);
    el hilo de audio recalcula coeficientes cuando cambia el objeto, la frecuencia o los canales
  - Presets de fábrica (incluye "KZ EDX Pro (Hi-Res Vocal & Balance)", pedido por el usuario
    para sus IEM: 0/+1/−1,5/−2/0/+2/+2,5/−2,5/−2,5/+1 dB; 31 Hz en 0); cualquier cambio a mano pasa a "Personalizado"
  - Pantalla (rediseño 0.3): visor oscuro tipo equipo de sonido con lectura de la banda
    elegida (cifras tabulares, `tnum`) y la curva con brillo; faders de consola con marcas
    cada 6 dB; editor de banda y tono con perillas (arrastrar arriba/abajo, doble toque =
    valor normal); paneles con `glass(strong = true)` para que se lea mejor
- Biblioteca: elegir carpetas de música (todas o solo las marcadas, con subcarpetas);
  el filtro se aplica en `LibraryRepository.scan()`
- 2b (hecha) Listas de reproducción, favoritas, más escuchadas y recientes:
  - Base de datos versión 2. Las tablas del usuario NO tienen llave foránea hacia `tracks`
    (se rellena en cada escaneo); las consultas hacen JOIN, así que una canción que ya no
    está simplemente no aparece. Desde la v2, cualquier cambio de tablas necesita una
    `Migration` (solo la v1 se borra sola: `fallbackToDestructiveMigrationFrom(true, 1)`)
  - Sin "INSERT ... ON CONFLICT DO UPDATE": el SQLite de Android 8 no lo soporta
  - Menú ⋯ en cada canción: reproducir después, añadir a la cola, favorita, añadir a lista
  - En el reproductor: corazón, añadir a lista y temporizador en la fila de abajo
- 2c (hecha) Cola reordenable (asa ≡), temporizador para dormir y búsqueda en la
  Biblioteca (sin tildes, varias palabras a la vez: canciones, artistas y álbumes)
- Pendiente del ecualizador: presets propios con nombre, onda real en el reproductor

**Ecualizador 2: paramétrico, perfiles y AutoEQ**
- Motor igual que antes (`ParametricEq`/`EqEngine`: biquads RBJ en Double, recibe 16 bits o float y
  entrega float; con "Alta precisión" el FLAC de 24 bits no pasa por 16). Sin `audiofx` ni offload:
  `PlaybackService` lo deja apagado explícito (`AUDIO_OFFLOAD_MODE_DISABLED`), porque con offload se
  salta la cadena de efectos
- Dos modos (`EqSettings.mode`): gráfico (las 10 `bands` fijas, faders y presets de siempre) y
  paramétrico (`params`, 0–15 bandas libres, `MAX_PARAM_BANDS`). `EqBand.on` apaga una banda.
  Rangos: ±12 dB (`MAX_GAIN_DB`), Q 0,3–10 (`MIN_Q`/`MAX_Q`, perilla en escala log), 20 Hz–20 kHz.
  `addParam` pone la banda nueva en el hueco más grande (en escala log)
- Preamp: automático = −subida máxima de la curva (`headroomDb`; ya NO suma la perilla encima),
  manual = −12 a 0 dB. El limitador ya no tiene interruptor (lo pidió el usuario): siempre activo
  con EQ, volumen parejo o 3D (`PeakLimiter.isOn`); el campo `limiter` queda sin uso
- A/B (`compareOff`): "A" quita la curva pero deja el preamp, así se compara al mismo volumen
  (medido con kotlinc: AK6 en A = −4 dB parejo; en B, −4,1 dB a 5 kHz y +2,6 a 1 kHz encima).
  `curveFilters()` = la curva aunque esté en A (la usan la gráfica y `headroomDb`); `filters()` = lo
  que suena
- Perfiles (`EqProfile`, DataStore "equalizer": claves `profiles`, `routes`, `auto_output`): la curva
  vive en el perfil activo (`EqSettings.profile`); `EqRepository.set` copia cada cambio a su perfil.
  De fábrica: Plano, "KZ AK6 (inicial)" (paramétrico, preamp −4, valores leídos a ojo por el usuario)
  y "KZ EDX Pro" VACÍO con aviso (`note`): el usuario no quiere valores inventados. El ajuste gráfico
  "KZ EDX Pro (Hi-Res Vocal & Balance)" (sus valores de antes) se quedó entre los presets. La
  primera vez, si había una curva propia, se guarda como "Mi ajuste"
- Según la salida: `OutputMonitor.route` (con cable, "Bluetooth: nombre", nombre del DAC USB,
  altavoz) → `routes`. Con "Cambiar solo según la salida", elegir un perfil lo asocia a la salida
  actual y al cambiar de salida se pone solo
- AutoEQ (`AutoEq.parse/export`): "Preamp: x dB" y "Filter n: ON|OFF PK|LSC|HSC Fc … Hz Gain … dB Q …"
  (también PEQ/LS/HS, sin Q, coma decimal y "1,800 Hz" como mil ochocientos; otros tipos se saltan,
  más de 15 se cortan, se ajustan a los rangos). Importar = perfil paramétrico con el preamp del
  archivo (automático si no trae). Exportar escribe el mismo formato (archivo .txt o compartir/copiar).
  Probado con kotlinc (leer, exportar, guardar/leer perfiles y ajustes viejos)
- Pantalla: A/B arriba, chip del perfil (abre `Sheet.EqProfiles`), aviso del perfil vacío con
  "Importar", Gráfico/Paramétrico, curva con los puntos del modo (apagadas en gris), lista de bandas
  (`ParamRow`: interruptor, PK/LS/HS, Hz, dB, Q) + "Añadir banda", editor con "Quitar banda",
  "Preamp y tono" (interruptor Automático) y Calidad (interruptor del ecualizador + medidor del
  limitador). En el reproductor el botón del ecualizador abre `Sheet.EqQuick` (A/B, perfiles y
  "Abrir el ecualizador completo"); el de la salida sigue abriendo la pantalla completa

**Salida de audio y DAC USB** (el usuario tiene Android 12 y un DAC USB-C, probablemente CX31993)
- Salida real: cada `DefaultAudioSink` de `BismoAudioSink` crea sus AudioTrack con `SpyOutputProvider`
  (`ForwardingAudioOutputProvider` sobre `AudioTrackAudioOutputProvider`, Media3 1.11): no cambia nada,
  solo pasa el AudioTrack (`AudioTrackAudioOutput.getAudioTrack()`) a `RoutedOutput`, que lee
  `getRoutedDevice` (y `OnRoutingChangedListener`), `getSampleRate`, `getAudioFormat`. Solo el
  reproductor principal (`analyze`). `OutputMonitor.route` usa ese dispositivo si sigue conectado
  (`routeFromSystem` = true); si no, deduce por orden (Bluetooth → USB → cable → altavoz) como respaldo.
  `usbRoute` = nombre del DAC si la música sale por él
- Tarjeta "Calidad" (`OutputBadge`): DAC + "Ver detalles" (`Sheet.DacDetails`: frecuencias, formatos,
  canales, modos bit perfect, lo abierto ahora), "Archivo: FLAC · 24 bits · 96 kHz", "✓ Salida: … ·
  kHz · formato" (lo reporta Android) o "≈ …" (estimado). En Android 12 no se puede leer la frecuencia
  final del DAC: si el archivo está en la lista del DAC (o la lista viene vacía = "Acepta cualquier
  frecuencia (según Android)") dice "≈ Android decide la frecuencia final"; si no, "≈ Android
  probablemente la convierte a X kHz" (48 kHz si el DAC la tiene; si no, la más cercana por debajo)
- Aviso al conectar/quitar (AppContainer): Toast "DAC conectado: nombre · Perfil: …" (si
  "Cambiar solo según la salida" tiene uno para ese DAC) / "DAC desconectado". La pausa al quitarlo la
  hace ExoPlayer (`setHandleAudioBecomingNoisy`)
- Volumen máximo con DAC (`EqRepository.dacCaps`, clave `dac_caps`: nombre del DAC → 50–100 %): solo
  mientras `usbRoute` es ese DAC; `AudioEffects.volumeCap` = (pct/100)² (escala de volumen: 70 % ≈
  −6,2 dB, 50 % ≈ −12 dB, medido con kotlinc) y entra en la ganancia única de `EqEngine.prepare(cap)`
  (sin clics, funciona con el ecualizador apagado)
- Bit perfect (`EqSettings.bitPerfect`, campo 17; Android 14+ y DAC con `MIXER_BEHAVIOR_BIT_PERFECT`):
  camino `pure` (DefaultAudioSink sin efectos, 16 bits) + `UsbMixer.preferBitPerfect(rate, 16 bits)`.
  No toca los demás ajustes (al apagarlo vuelven). Bit perfect real solo si el archivo es de 16 bits
  (`AudioEffects.sourceBitsOf`, de la biblioteca): un FLAC de 24 llega en 16 y se avisa. Sin fundido
  entre canciones en bit perfect. Cambiarlo, o conectar/quitar el DAC con él encendido, rearma la
  salida en el mismo punto (`PlaybackService`). En Android 12/13 el interruptor sale deshabilitado
  ("Disponible desde Android 14"); NO se pudo probar en un teléfono con Android 14

**Fase 3 (hecha)**
- Ecualizador: la curva ya no se arrastra; tocar un punto solo elige la banda (se edita
  con los faders y las perillas)
- Gapless: lo hace ExoPlayer solo (lee los datos de relleno de MP3/M4A). No poner nada que
  vacíe el AudioProcessor entre canciones
- Crossfade (Ajustes → Reproducción: apagado, 3, 6 o 10 s): `Crossfader` crea un segundo
  ExoPlayer con la siguiente canción, cruza volúmenes con curva de igual potencia y al final
  el principal salta (seekTo) a esa canción en la misma posición. Se cancela al pausar,
  saltar, mover la barra o cambiar la cola, y no se usa con el temporizador "al terminar la
  canción". Cada reproductor necesita su propia cadena de efectos: `AudioEffects.newChain()`
- Widget 4×1: el servicio lo actualiza (`WidgetSync`); los botones mandan un broadcast a
  `PlayerWidget`, que usa `PlayerConnection.command`. Sin cola, todo el widget abre la app
- Letras: botón en la barra de arriba del reproductor. Android 11+ no deja leer .lrc sueltos,
  por eso existe la "carpeta de letras" (OpenDocumentTree con permiso persistente)

**Después de la Fase 3**
- Biblioteca: deslizar hacia abajo vuelve a escanear (`PullToRefreshBox` en
  `SectionsWithRefresh`; el indicador usa `library.scanning`, así que también sale en el
  escaneo automático al abrir)
- Ícono nuevo: corchea grande de vidrio (blanca translúcida, un solo trazado) sobre fondo
  rojo desvanecido (#B3122E → #E5384F → #FF9AA8 con brillo blanco arriba)

**Orden y visualizador**
- Canciones: el botón "Aleatorio" se cambió por un menú (`SortButton`). "Mezclar la lista"
  reordena la lista misma con una semilla guardada (`shuffleSeed`), y "Reproducir" la toca
  en ese orden con el modo aleatorio del reproductor apagado. Las demás listas siguen igual.
  Si lo que suena salió de Canciones (`play(..., songsTab = true)`), al cambiar el orden o mezclar
  la cola sigue el orden nuevo sin cortar la canción (`PlayerConnection.followSongOrder`: quita todo
  menos la actual y pone lo demás alrededor; respeta las quitadas de la cola)
- Visualizador sin permiso de micrófono: `AnalyzerTap` copia el audio dentro de ExoPlayer.
  El audio suena ~280 ms después de procesarse (`AudioAnalyzer.LATENCY_MS`); `Spectrum`
  mueve un "cabezal" a ritmo real y lo corrige hacia ese punto para que se vea suave.
  El reproductor del fundido no alimenta el analizador (`newChain(analyze = false)`)
- Estilos: Halo, Eclipse, Prisma, Bola, Aura, Línea, Barras, LED, Pulso, Cordillera, Brillo, Espejo
  (Anillo se quitó; un `vizStyle` desconocido cae en Halo). `VizFrame.slow` son las bandas
  muy suavizadas; `VizFrame.spin` es un ángulo que avanza más rápido con música fuerte (casi
  quieto en pausa). Línea dibuja la onda (`wave`) tal cual, como la primera versión (así
  le gusta al usuario).
  Eclipse = luz real alrededor de un disco negro: se pinta en una capa (`saveLayer`) con los
  colores de la paleta alrededor + núcleo blanco, y una máscara radial `BlendMode.DstIn` hecha
  con la suma de 4 caídas exponenciales (fuerte en el borde, cola larga hasta el fondo).
  Prisma = como Eclipse pero con 6 focos de color separados (azul, rosado, verde, rojo, blanco,
  morado; no usa la paleta) que giran despacio (`time·0.2`). Cada foco escucha un grupo de
  bandas (`PRISM_LIGHTS`) y el blanco además el golpe del bombo. Capa: anillo de colores
  mezclados por cercanía + focos con `BlendMode.Plus` + filo blanco + la misma máscara radial.
  Aura = estilo NoCopyrightSounds: carátula en círculo (CoverMode.CIRCLE), 120 barras blancas
  simétricas hacia afuera. `whiteGlow()` y `particles()` (resplandor blanco con los graves y
  partículas que se alejan con `spin`) se comparten: Aura usa `whiteGlow`, Halo usa
  `rimLight()` (luz blanca pegada al aro, misma caída que la del Eclipse) y las partículas.
  Eclipse reacciona al "golpe" de los graves: `bass = energy·1.15 + kick·1.6`, donde
  `kick = energy − promedio lento de los graves` (de `VizFrame.slow`); desde la Bola además
  suma `beat` (`bass·0.75 + beat·0.55`) y el disco crece hasta 7 % con `beat`. Eclipse y Prisma
  usan las partículas 3D de la Bola (`particles3d`): Eclipse con los colores de la paleta,
  Prisma con el color del foco más cercano. En Prisma el blanco casi solo destella con el
  bombo (`v·0.3 + kick·2.5`, peso 0,55 en la mezcla) y la mezcla de colores es angosta
  (σ 0,4) para que no salga oliva entre rojo y verde.
  Bola = estilo de los videos tipo Trap Nation, con código propio (se estudió js.nation, LGPL:
  no se copió nada). `Spectrum` mide el bajo aparte solo si el estilo lo pide
  (`VizStyle.bass` → `spectrum.wantBass`), a ritmo fijo de 60 por segundo: FFT de 16384
  muestras con ventana Blackman, 48 puntos de 20 a 130 Hz, suavizado 0,1/0,9. La FORMA se mide
  contra el bajo más fuerte del momento (rango 12 dB, ^2, relleno con una campana ±9 ×0,5) y
  el TAMAÑO con qué tan fuerte es (ref−18 a ref−4 dB); así en el drop no se vuelve un círculo,
  en lo suave casi no sale del círculo y abajo (130 Hz) queda delgada. Segunda ronda afinada
  cuadro por cuadro con el video del usuario (antes: rango 18, ^1,4, ×0,9, ref−32 a ref−18). Da
  `bassAt(edad)` (historial de 8), `beat` (multiplicador de js: ((−avg^1,2 + 1,2·avg)/0,2)^0,8),
  `rush` (+max(beat, 0,12) por paso: velocidad de las partículas) y `wobble`. Probado: el
  Kotlin da lo mismo que la vista previa que aprobó el usuario (diferencia ≤ 0,001).
  Dibujo: 8 capas de atrás (verde) hacia adelante (blanca), cada una un cuadro más atrasada,
  más suavizada (`BALL_SMOOTH`) y más estirada (`BALL_GROW` 0 a 1,12); radio de cada capa =
  R + 4 + x·(1+grow)·140 + grow·80·x² (en unidades de 1080), con x ×(1 + 1,2·(1−t))/1,6 (las
  ondas tiran hacia arriba como en el video: ×1,375 arriba, ×0,625 abajo), ángulo = π·t^1,1 y
  freno suave pasado el 80 % del radio del área para no salirse; grave arriba y espejo izq/der,
  unidas con curvas cuadráticas. Radio de la bola `ballRadius` = lado·(258 + 55·pulse)/1080,
  medido en el video de referencia (radio del emblema ~262 px en reposo, 310–330 en los golpes).
  `pulse` (no `beat`): golpe cerca del más fuerte = ((top − (ref − 12)) / 12)², sube 0,6 y baja
  0,25 por paso (la bola casi quieta en lo suave; antes latía todo el tiempo con `beat` y no
  coincidía con el video: correlación 0,10 → 0,71). Niveles relativos a `bassRef` (el golpe más
  fuerte reciente: sube al instante, baja 0,25 dB/s, empieza en −4, mínimo −16): la forma usa
  ref−32 a ref−18 dB, así se ve igual con volumen parejo, ecualizador o canciones bajitas
  (probado con ±4 dB). La carátula (`CoverMode.BALL`) la pone `VisualizerView` ENCIMA del dibujo,
  al 93 % de la bola (`BALL_COVER`): queda un aro blanco como el del emblema. 420 partículas.
  Paletas: Carátula, Neón, Lavanda, Fuego, Aurora, Hielo, Atardecer, Blanco y "Mi color"
  (CUSTOM: tono `vizCustomHue` 0–360 e intensidad `vizCustomSat` 0–1, elegidos con dos barras
  en `Sheet.Visualizer`; se guardan al soltar con `setVizCustom`). Se guardan en Ajustes
  (`vizStyle`, `vizPalette`) igual que la vista del centro del reproductor (`playerView`: COVER/LYRICS/VIZ)
- Estilos de notas (cromestesia, `VizStyle.notes`): Prisma de notas, Río de notas y Rueda de notas.
  Motor en `Spectrum` (solo con `wantNotes`, dentro de `stepBass` a 60 por segundo, con la misma
  FFT de 16384): bins de 50 a 2000 Hz → 36 casillas (3 por semitono, Do = 0) según `noteA4`;
  raíz de la magnitud; forma relativa `((x/máx − 0,32)/0,68)^1,6 × nivel`, nivel contra `noteRef`
  (sube al instante, baja 0,25 dB/s, rango 30 dB); ataque 0,5, caída 0,08. `key` = las 12 notas
  promediadas ~6 s (tono de la canción). Historial de 256 columnas (`noteHistory`, `noteHead`,
  `noteSteps`). Probado con kotlinc contra la vista previa aprobada (diferencia media 0,001)
  - Colores: `NoteLook` (de `NoteColors.kt`, armado con `NoteLook.from(settings)`). Juegos: Quintas
    (tono = quinta·30°, notas vecinas en armonía = colores vecinos), Cromático, Scriabin y "Mis
    colores" (`noteHues`, 12 tonos; tocar una nota en la hoja la pasa a Mis colores). Además girar
    todos (`noteRotate`), intensidad (`noteSat` 0,3–1), sostenidos (sin ellos cada # reparte su
    valor a las dos naturales vecinas: `fold`), nombres (Do Re Mi / C D E / ninguno), velocidad
    del río (`riverSpeed` → `RIVER_SPANS` 256/160/96 columnas) y afinación (La 440/442/432)
  - Río: imagen de 256 × 36 (o 7) en `RiverBuffer` (una por `VizFrame`, WeakHashMap), anillo
    alineado con `noteHistory`: solo se escriben las columnas nuevas (todo de nuevo si cambia
    `NoteLook`). Celdas transparentes donde no suena (para que el tema claro invierta bien), se
    estira con `FilterQuality.Medium` y la izquierda se desvanece
  - Rueda: notas en el orden de `look.order` (quintas, o 7 naturales), crecen al sonar, rayos
    desde el centro; el centro mezcla los colores (gris si las notas están muy separadas)
  - Prisma de notas: como el Prisma, con un foco por nota (σ 0,34; 0,5 sin sostenidos) girando
    despacio, resplandor del color de `key` y partículas del color de la nota más cercana
  - La hoja del visualizador muestra "Colores de las notas" en vez de la paleta con estos estilos
    (y se desplaza si no cabe)
- En el visualizador: deslizar a los lados cambia de estilo, un toque pausa, el botón de la
  esquina abre `Sheet.Visualizer` (miniaturas dibujadas con `PreviewFrame`)

**Borrar, seleccionar y repetidas**
- Borrar del teléfono (`ui/sheets/TrackDeleter.kt`, `LocalDeleter`): Android 11+ usa
  `MediaStore.createTrashRequest` (un solo aviso del sistema, papelera ~30 días, sin permiso);
  Android 8-10 confirma con `Sheet.ConfirmDelete` y borra con WRITE_EXTERNAL_STORAGE
  (maxSdk 29, `requestLegacyExternalStorage`). Al terminar: `library.forget(ids)` (tracks,
  listas, favoritas, conteos) y `player.removeIds`
- Selección múltiple (`ui/common/Selection.kt`, `LocalSelection`): mantener presionada una
  canción en Biblioteca (Canciones, álbum/artista/carpeta, búsqueda). Mientras hay marcadas,
  `SelectionBar` reemplaza al mini reproductor y a las pestañas; "atrás" la suelta. Cada
  pantalla pone su lista en `selection.visible` (para "Todas" y el orden)
- Repetidas (`library/Duplicates.kt`): mismo título (sin "(1)", "- copia"...) y artista,
  sin tildes, y duración ±2,5 s. Se queda el archivo más pesado. Con "Ocultar canciones
  repetidas" (por defecto encendido) el escaneo guarda solo una copia; la pantalla
  `DuplicatesScreen` deja borrar las demás. La cola tampoco repite: `addToQueue` salta las
  que ya están y `playNext` mueve la canción si ya estaba

**Álbumes a mano**
- Tabla `album_overrides` (base de datos versión 3, `MIGRATION_2_3`): álbum elegido por el
  usuario para una canción. `LibraryRepository.scan()` la aplica encima de las etiquetas;
  `moveToAlbum` también actualiza `tracks` al instante. Álbum nuevo = `albumId` negativo
  (hash del nombre). El archivo no se modifica
- `Sheet.MoveToAlbum` (menú ⋯ y barra de selección: "Álbum") y `Sheet.AddToAlbum` (botón +
  en el detalle de un álbum; marca solas las canciones "sueltas" del mismo artista)
- Por qué pasaba: las canciones sin etiqueta de álbum quedan en un "álbum" con el nombre de
  su carpeta (por ejemplo "Música"). Bruma ya graba el álbum en todas las canciones de un
  álbum de YouTube Music (`--ppa Metadata+ffmpeg_o:-metadata album=…`)

**Motor de audio: calidad**
- Cadena propia (`EffectChain`, un `AudioProcessorChain` sin Sonic ni saltar silencios, que
  solo aceptan 16 bits), en este orden: `ParametricEq` (a float; volumen parejo + preamp como
  UNA ganancia, luego el EQ) → `SpatialFx` (Sonido 3D) → `PeakLimiter` → `AnalyzerTap` →
  `OutputStage` (con "Alta precisión" inactivo: sale float; apagada, 16 bits con dither triangular)
- Dónde va la cadena (`BismoAudioSink`, lo crea `BismoRenderersFactory`): el `DefaultAudioSink`
  de Media3 1.11 baja a 16 bits (`ToInt16PcmAudioProcessor`) todo lo de más resolución ANTES de
  la cadena, y con `setEnableFloatOutput(true)` se SALTA la cadena con audio de alta resolución.
  Por eso hay dos caminos, elegidos cuando la salida arranca de cero (`fresh`: tras flush/reset):
  - Clásico ("Alta precisión" apagada): `DefaultAudioSink` con la cadena dentro, como siempre
  - Alta precisión: `getFormatSupport` responde "directo" para float, así `MediaCodecAudioRenderer`
    le pide float al decodificador (`KEY_PCM_ENCODING`). El `AudioProcessingPipeline` propio
    (`front`: `TrimmingAudioProcessor` → `ToFloatPcmAudioProcessor` → la cadena) procesa y le
    pasa float a un `DefaultAudioSink` con salida float y sin efectos (`direct`). El relleno del
    códec se recorta en `front` (a `direct` le llega encoderDelay/Padding = 0). Entre canciones
    sin cortes hace lo mismo que `DefaultAudioSink`: `configure` deja la configuración pendiente
    en `front` (para que el recorte final use la del tramo viejo), y en el siguiente
    `handleBuffer` termina el tramo (cola del limitador incluida) antes de activarla. La salida
    que `direct` no acepta entera se le vuelve a pasar como el MISMO buffer (`pendingOut`; lo exige
    `DefaultAudioSink`). Hora de cada trozo = la del último buffer que entró (error ≤ 1 ms)
  - Si algo falla en el camino nuevo, apagar "Alta precisión" vuelve al clásico exacto
  - Android 14+ con DAC USB y alta precisión: `UsbMixer.prefer` pide `setPreferredMixerAttributes`
    (modo normal, no bit-perfect) a la frecuencia de la canción. En Android 13 o menos el sistema
    decide la frecuencia del DAC; la app abre el AudioTrack a la de la canción, nada más
  - `AudioEffects.output` (`OutputInfo`), `AudioEffects.decoderName` y `RoutedOutput.state` dicen qué
    sale (códec MediaCodec, frecuencia, bits, búfer, camino); `OutputMonitor` (`AudioDeviceCallback`)
    informa el hardware activo y si hay DAC USB. Los muestra `AudioPipelineInline` en la tarjeta
    "Calidad" y el modal `Sheet.AudioPipeline` desde el reproductor
- Limitador con anticipación (`LookaheadLimiter`): mira 1 ms adelante (= ataque: ningún pico
  pasa), baja la ganancia con un mínimo deslizante (1 ms + 30 ms de espera) suavizado, suelta
  con constante de 60 ms, canales unidos, techo −0,1 dBFS (0,98855). Medido con kotlinc: tonos de
  40 Hz a 1 kHz pasados 6 dB y bajo + 3 kHz → 0 % de distorsión; sin la espera de 30 ms, 2,6 % a
  40 Hz y 14 % de intermodulación (por eso la espera se queda). Reemplaza al `tanh` (22 %).
  No añade silencio: guarda el primer 1 ms y lo entrega al final del flujo (`getOutput`/
  `isEnded` sobrescritos, como `TrimmingAudioProcessor`), así el gapless sigue sin hueco
- Preamp automático (`EqSettings.autoPreamp`, `headroomDb`): resta el máximo de la curva
  (bandas + tono) para que nada se pase; la perilla de preamp suma encima (`effectivePreampDb`)
- `EqSettings.encode()` añadió dos campos al final (auto, alta precisión); `decode` acepta
  el texto viejo de 8 campos
- "Alta precisión" se decide al configurar el sink: `PlaybackService` guarda canción y posición,
  hace `stop()` + `prepare()` y vuelve a ese punto (`seekTo`) cuando cambia. El medidor del limitador (`AudioEffects.limiterReductionDb` /
  `limiterAt`) lo lee la tarjeta "Calidad" del ecualizador cada 90 ms
- Probar el motor sin Android: `Dsp.kt` no depende de nada; se compila con kotlinc y se le
  pasan tonos (así se midió lo de arriba)

**Volumen parejo (normalización)**
- `LoudnessMeter` mide la sonoridad en LUFS (filtro K, bloques de 400 ms, dos puertas). Probado
  con el tono de la norma: 1 kHz estéreo a −23 dBFS da −23,0
- `LoudnessScanner` mide con MediaExtractor + MediaCodec en un hilo propio de prioridad mínima:
  tres trozos de 20 s (15 %, 45 %, 75 %; las de menos de 75 s completas). Primero las que van a
  sonar (`prioritize`, lo llama `PlaybackService`) y luego toda la biblioteca. Solo trabaja con
  `EqSettings.normalize` encendido. `progress` alimenta el texto de la tarjeta "Calidad"
- `LoudnessStore` es una caché en `filesDir/loudness.tsv` (id, LUFS, pico), a propósito fuera
  de Room: se puede recalcular y así no hay migración. Las canciones que no se pudieron leer
  no se guardan en el archivo (se reintentan al volver a abrir la app)
- Ganancia: `normalizationGainDb` lleva cada canción a `TARGET_LUFS` (−16, EBU R128; lo pidió el
  usuario, antes −10). Bajar siempre; subir solo hasta que su pico medido quede en −0,1 dBFS (así
  una bajita no se satura). Se suma al preamp automático en una sola ganancia antes del EQ: el
  preamp quita lo que suben las bandas y esto no pasa el pico. Canción sin medir = 0 dB. La
  tarjeta "Calidad" muestra cuánto sube/baja la que suena
- Cómo sabe el motor qué canción suena: `ParametricEq.onFlush(StreamMetadata)` recibe la línea
  de tiempo y el período del tramo que empieza (ExoPlayer reconfigura y vacía la cadena en cada
  canción) y saca el `mediaId`. Si no viene, usa `AudioEffects.currentTrackId` (lo pone el
  servicio). La medida se fija al empezar el tramo: no cambia a mitad de canción
- `EqEngine` aplica preamp + volumen parejo como una sola ganancia que persigue al objetivo en
  ~15 ms (sin clics al cambiar de canción ni al mover el preamp). El volumen parejo funciona
  aunque el ecualizador esté apagado; el limitador se activa si hay EQ o volumen parejo

**Sonido 3D**
- Efectos propios (no son los de ningún fabricante): `SpatialMode` = Apagado, Amplio, Frontal,
  Sala, Envolvente. Cada modo mezcla cuatro ingredientes de `SpatialEngine`: abrir los lados
  (lateral por encima de 150 Hz), cruce entre oídos (0,28 ms, sin agudos), primeros rebotes
  (copias del centro a 11/18/24 ms que van solo a los lados) y sala (4 peines + 2 pasa-todo
  por canal). Los graves no se tocan y lo añadido a los lados se cancela en mono
- `SpatialFx` va entre el ecualizador y el limitador; solo se activa con estéreo. Cambiar de
  modo baja el efecto a cero y sube con el nuevo (50 ms), sin clics. La intensidad (0–1) es
  `EqSettings.spatialAmount`; el modo, `EqSettings.spatial` (campos 12 y 13 del texto guardado)
- Tarjeta "Sonido 3D" en el ecualizador (fichas + perilla de intensidad). Los números de cada
  modo se afinaron midiendo, no oyendo: ajustarlos con lo que diga el usuario

**Controles de las listas**
- Canción que suena: `ListRow(highlight = true)` aplica `Modifier.nowPlaying(c)` (brillo de acento
  desde la izquierda + borde que se apaga hacia la derecha, quieto) y `RowArt` pone el ícono de
  ondas sobre la carátula. También en las listas de reproducción (dentro del alto fijo de la fila,
  para no romper el reordenar) y en Álbumes/Artistas/Carpetas (el que contiene la que suena)
- `FastScroller` (ui/common): asa a la derecha que aparece al mover la lista y se esconde 1,5 s
  después; escondida no recibe toques (no tapa el ⋯). Arrastrar salta con `scrollToItem`; la
  burbuja muestra la inicial, el artista, el álbum, el mes o la duración según el orden de
  Canciones. El punto (`marker`) es la canción que suena; tocarlo lleva a ella. Se usa con
  `rememberScrollSource(LazyListState | LazyGridState)`; solo sale con 30+ elementos (16 en Álbumes)
- Biblioteca: el encabezado (título + pestañas) quedó fijo y las cuatro secciones van en un
  `HorizontalPager` (deslizar ← → cambia de sección; tocar la pestaña anima hasta ella). Las
  posiciones de cada lista viven en `LibraryLists`, creado fuera del `AnimatedContent` del
  detalle: al volver de un álbum la lista sigue donde estaba
- Letra pegada a mano: `Sheet.Lyrics` (desde el menú ⋯, el lápiz de la vista de letra o
  "Pegar la letra" cuando no hay). Se guarda en `filesDir/lyrics/<id>.lrc` y gana a las demás
  fuentes (`LyricsRepository.savePasted/removePasted/pasted`). Con tiempos `[mm:ss.xx]` queda
  sincronizada. `LyricsRepository.changes` avisa a `LyricsView` para recargar. Al editar una
  letra que vino de un .lrc o de la canción, se abre con ella (`Lyrics.toText()`)

**Filas de canciones y calidad**
- Tamaño de los nombres (Ajustes → Biblioteca): `songTextSize` 0–3 → `SONG_TEXT_SCALES`
  (0,88 / 1 / 1,14 / 1,3), que `MainActivity` pone en `LocalSongTextScale`. `SongRow` escala el
  título; la línea de abajo crece al 60 % y el alto de la fila un poco
- Biblioteca (Canciones, álbum/artista/carpeta y búsqueda): `SongRow` sin carátula, como
  Poweramp (lo eligió el usuario: "opción B"). Título de 16,5 sp y debajo formato + calidad +
  "artista - álbum"; línea fina entre filas (`SongDivider`, no junto a la que suena). En un
  álbum va el número de pista a la izquierda. Artistas, carpetas y listas siguen con `ListRow`
- Etiquetas (`AudioFormat.quality`): HI-RES = sin pérdida y >16 bits o >48 kHz (dorada),
  SQ = sin pérdida de CD (acento lleno), HQ = con pérdida ≥256 kbps (contorno de acento), nada
  por debajo. Un M4A de ≥500 kbps se toma como ALAC (sin pérdida)
- Datos: base de datos versión 4 (`MIGRATION_3_4`: columnas `format`, `bitrate`, `sampleRate`,
  `bits` en `tracks`, con `@ColumnInfo(defaultValue)` igual al DEFAULT del ALTER). El escaneo los
  saca de MediaStore (MIME/extensión; BITRATE en Android 11+, si no tamaño·8/duración;
  SAMPLERATE y BITS_PER_SAMPLE en 14+). Para FLAC/WAV sin esos datos lee el encabezado
  (STREAMINFO / trozo "fmt ", pocos bytes) una sola vez: los ya leídos se reutilizan
  (`TrackDao.audioHeaders`). Probado con kotlinc y archivos de ffmpeg (16/44,1, 24/96, 16/192)
- Índice A–Z (`AlphabetIndex`) en vez de la barra rápida, solo con el orden "Nombre". Tocar o
  arrastrar salta a la primera canción de la letra (o la siguiente letra que tenga); "#" =
  números y símbolos (van arriba). La Ñ va con la N (`initial` quita las tildes)

**Reanudar la última cola**
- `QueueStore` + `QueueSaver` guardan la cola, canción, posición, aleatorio, repetir y `fromSongs`
  en `filesDir/playback_queue.tsv` de forma atómica (cada 5 s mientras suena y al pausar, saltar,
  cambiar la cola o cerrar el servicio). `loadResolved` consulta `TrackDao.byIds` en bloques de 500
  y ajusta el índice si alguna canción fue borrada
- `PlaybackService` restaura la cola en pausa al abrir la app o conectar el widget sin robar el foco
  de audio, e implementa `onPlaybackResumption` + `MediaButtonReceiver` para reanudar desde
  audífonos Bluetooth o controles del sistema. `PlayerWidget` y `WidgetSync` conservan la última
  canción y carátula incluso tras cerrar el servicio o reiniciar el teléfono

**Estilos visuales y paletas de color (Ajustes → Apariencia)**
- `VisualStyle` (`AppSettings.visualStyle`, `LocalVisualStyle` en `Theme.kt`): cuatro estilos con
  miniaturas en cuadrícula 2×2 en Ajustes:
  - `BRUMA` (por defecto): vidrio esmerilado suave y manchas difuminadas clásicas
  - `LIQUID` (*Liquid Glass*): cápsulas 100 % redondeadas (`CircleShape`) en pestañas superiores,
    mini reproductor y barra inferior con cristal húmedo muy transparente (`blurRadius = 5,5 dp`,
    sin recuadros ni burbujas internas: solo ícono/texto activo iluminado en el acento), shader AGSL
    real en GPU (`LiquidAgsl` en `Glass.kt`) en los biseles curvos y transición horizontal deslizante
    entre las 4 pestañas principales en `BismoRoot`
  - `MINIMAL` (*Minimalista*): sin manchas ni desenfoques (`LocalSolid = true`), fondo mate Papel
    (`#F6F6F3`) en claro y Carbón (`#0E1014`) en oscuro con tarjetas planas y bordes finos de 1 dp
  - `OLED` (*OLED Puro*): fuerza negro absoluto `#000000` sin manchas, paneles obsidiana `#070709`
    y bordes finos de 1 dp
- 15 paletas fijas en `COLOR_THEMES` (+ `DINAMICO` Material You en cuadrícula de 4 columnas):
  *Bruma, Océano, Atardecer, Bosque, Uva, Cereza, Oro Hi-Fi, Sakura, Ártico, Zafiro, Lavanda,
  Cobre, Lima, Grafito y Monocromo*

**Onda real en la barra de progreso**
- `WaveformStore` + `WaveformExtractor` decodifican el audio real (recorrido continuo con submuestreo
  en canciones de ≤3,5 min, ventanas de 220 ms en canciones largas y lectura PCM directa para WAV) y
  guardan 60 barras en hexadecimal en `filesDir/waveforms.tsv` (120 caracteres por canción). Solo
  prelee las siguientes de la cola cuando la barra de onda está activa
- `AppSettings.seekBarStyle` (`AUTO`, `WAVE`, `LINE`) permite alternar entre **Onda** y **Línea** desde
  `Sheet.PlayerMenu` (menú ⋯) tanto en **Portada** como en **Clásico**

**Ideas para después**
- Volumen parejo por álbum (que un álbum conserve sus diferencias) y elegir el nivel objetivo
- Motor nativo (C++/Oboe), presets propios del ecualizador

## Compilar

```bash
./gradlew assembleDebug
```

El APK queda en `app/build/outputs/apk/debug/`. GitHub Actions compila un APK **release
firmado** en cada push a cualquier rama y lo sube como artifact (`.github/workflows/build.yml`).
En los pushes a `main` además lo publica en GitHub Releases (etiqueta `build-<número>`)
para descargarlo desde el celular.

Firma: el keystore (`bismopower.jks`, alias `bismopower`) NO está en el repositorio. Vive en
cuatro secretos de GitHub: `BISMO_KEYSTORE_BASE64`, `BISMO_KEYSTORE_PASSWORD`,
`BISMO_KEY_ALIAS`, `BISMO_KEY_PASSWORD`. Sin ellos el workflow avisa y firma con la clave de
depuración. Nunca cambiar de clave: Android no deja actualizar una app firmada con otra.

En este equipo (Windows, JDK 25) Java no puede crear sus sockets locales en la carpeta
temporal por defecto; si Gradle falla con "Unable to establish loopback connection":

```powershell
$env:JAVA_TOOL_OPTIONS="-Djdk.net.unixdomain.tmpdir=C:\Users\Public"
```
