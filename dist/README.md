# SFZ Player 1.13.0

Reproductor de instrumentos **SFZ** y **SoundFont2 (SF2)** para Android, con motor nativo de baja latencia, MIDI USB/Bluetooth con auto-reconexión, **MPE**, **MIDI Clock In/Out**, capas/split, MIDI Learn, arpegiador, detección de acordes y tonalidad, cadena de efectos, compresor/limitador con lookahead, ecualizador maestro, metrónomo, grabador WAV/FLAC/OGG y **UI 2.0** con temas, modos Live/Studio y teclado configurable.

Este directorio contiene el **APK release firmado**, listo para instalar.

| Archivo | Descripción |
| --- | --- |
| `sfz-player-1.13.0.apk` | APK universal firmado (arm64-v8a, armeabi-v7a, x86_64) |
| `sfz-player-1.13.0.apk.sha256` | Suma SHA-256 del APK |
| `APK-SIGNATURE.txt` | Verificación de firma y huellas del certificado |
| `APK-INFO.txt` | Paquete, versión, SDK, ABI, permisos y hash |

- **Paquete:** `com.astrako.sfzplayer`
- **Versión:** 1.13.0 (versionCode 27)
- **Android mínimo:** 8.0 / API 26
- **Android objetivo:** 15 / API 35
- **Firma:** APK Signature Scheme v2, RSA 4096 bits
- **Certificado SHA-256:** `DE:AF:98:16:86:A6:DF:A6:08:5B:C8:E2:07:37:0F:46:96:74:23:7A:7A:C4:BB:B2:1F:F6:53:F8:87:0B:34`

## Cambios en 1.13.0

- **Streaming tras memoria baja:** el streamer se pausa con `trimMemory` y se reanuda en el siguiente note-on.
- **Ajustes LazyColumn:** las tarjetas se componen solo cuando son visibles.
- **Envolventes por bloques:** `AdsrEnvelope::fill` genera ganancias por bloques y sustituye `next()` en el fast path; test de equivalencia incluido.
- **Carga asíncrona:** `library.json` se lee en segundo plano y la biblioteca muestra estado de carga.
- **Deduplicación:** nueva acción en Ajustes que sustituye muestras idénticas por hard links y muestra el espacio ahorrado.
- **MIDI preciso:** la reproducción usa reloj de nanosegundos y scheduler de alta resolución.
- **NEON:** compilación arm64 verificada en CI; filtro estéreo vectorizado.
- **Entrega:** AAB, APKs por ABI y baseline-profile scaffolding.
- Se mantiene todo lo de 1.12.0.

## Cambios en 1.12.0

- **Fast path con filtro:** las voces filtradas usan lectores especializados y evitan ramas de LFO, width, vibrato y crossfade. El benchmark de 64 voces filtradas bajó de ~372 µs a ~252 µs por bloque.
- **NEON estéreo:** el filtro de estado variable procesa los dos canales en un vector NEON en arm64.
- **Envolventes:** atajo de sustain para no llamar a la envolvente por muestra cuando la ganancia es constante.
- **Carga:** eliminado el readahead de archivos completos SF2/WAV; la precarga selectiva y el streamer deciden qué páginas calentar.
- **Streaming adaptativo:** ventana de 1–2 s según voces activas, top-up variable y deduplicación de muestras por iteración.
- **Biblioteca:** escritura del manifiesto con debounce de 400 ms y flush al pausar/cerrar.
- **Compose:** modelos de UI marcados como inmutables para reducir recomposiciones.
- **Entrega:** AAB y APKs por ABI, baseline-profile scaffolding y documentación de rendimiento.
- Se mantiene todo lo de 1.11.1.

## Cambios en 1.11.1

- **Arpegiador visible:** botón `ARP` permanente en la barra del teclado, en Studio y Live, con color activo y resumen de rate/patrón en pantallas anchas.
- **Panel inferior:** al pulsar `ARP` se abre un `ModalBottomSheet` con enable, rate, patrón, gate, swing, probabilidad, longitud y latch.
- **Controles compartidos:** el panel y la tarjeta de Ajustes usan el mismo composable, sin duplicar lógica.
- Se añadió un test instrumentado que comprueba que el botón abre el panel.
- Se mantiene todo lo de 1.11.0.

## Cambios en 1.11.0

- **Fast path de voces:** bucle simplificado para voces sin filtro, LFO, width, vibrato ni fade. En el benchmark de 64 voces sin filtro se pasó de ~203 µs a ~115–130 µs por bloque (~80–90× tiempo real).
- **Lectores de muestra especializados:** S16, S24, buffers propios y ruta genérica se seleccionan fuera del bucle de mezcla.
- **Precarga y memoria:** menos trabajo síncrono al cargar, streamer con más margen y liberación de páginas/`clearSf2Cache` bajo `onTrimMemory`.
- **Perfilado:** script `tools/capture_perfetto.sh`, configuración de Perfetto y guía en `docs/PERFORMANCE.md`.
- **Benchmarks y CI:** módulo Macrobenchmark de arranque, job de emulador para tests instrumentados y umbrales de rendimiento en CI.
- **Arquitectura:** `EffectsController` y `ThemeController` extraídos, ViewModel más pequeño y Ajustes dividido en `SettingsScreen` + `SettingsCards`.
- **MIDI:** Clock Out 24-PPQN con transporte Start/Stop/Continue y selector de dispositivos con puerto de entrada.
- **Medidores:** pico real a 4× y sonoridad LUFS aproximada en la tarjeta Signal.
- **Biblioteca:** etiquetas editables, búsqueda por etiqueta y acciones TalkBack por tecla en el piano.
- Se mantiene todo lo de 1.10.0.

## Cambios en 1.10.0

- **Cache de SoundFont:** al cambiar de preset se reutilizan el mapping, las tablas `pdta` y las vistas de muestra. El segundo preset de un `.sf2` grande ya no vuelve a parsear ni mapear todo el archivo.
- **Tonalidad y progresión:** estimación de tonalidad mayor/menor y notación romana (`I–V–vi–IV`) sobre el teclado, con historial de hasta 8 acordes.
- **Arpegiador ampliado:** swing, probabilidad por paso y longitud de patrón, además de rate, patrón, gate y latch.
- **Buscador de Ajustes:** filtro por audio, rendimiento, temas, teclado, arpegiador, backup, etc.
- **Diagnóstico de memoria:** el diálogo del instrumento muestra MB mapeados y MB en RAM.
- **Calidad:** fuzzing del parser SF2, test de audio golden del cache SF2/lector de muestras/voz, y extracción de `MidiPlaybackController`.
- **Entrega:** recursos limitados a inglés/español para reducir el APK y writer de grabación con prioridad baja.
- Se mantiene todo lo de 1.9.2.

## Cambios en 1.9.2

- **Perfilado:** secciones Perfetto/ATrace en el callback nativo para eventos, voces, DC, efectos, grabación y medidores; contadores de voces activas y carga DSP en builds con API 29+.
- **Benchmark nativo:** nuevo `tests/bench_dsp.cpp` para la cadena de efectos completa y 64 voces con filtro; se ejecuta en CI en cada push.
- **Moduladores SF2 con dirty flag:** cada canal lleva una revisión de CC/presión/pitch; las voces solo reevalúan sus moduladores cuando cambia algo. Se elimina trabajo repetido en cada bloque.
- **Teclado en dos capas:** las teclas estáticas se dibujan en una capa cacheada con `drawWithCache`; solo las notas activas se repintan al tocar.
- **Streaming de muestras:** un hilo de baja prioridad por slot sigue la posición de las voces y precarga los siguientes 2 segundos. El calentamiento secuencial en segundo plano está limitado a 512 MB.
- **Carga por slot:** los hilos de prefetch ya no se cancelan al cargar el otro instrumento, lo que mejora Layer/Split con bibliotecas grandes.
- **Pruebas instrumentadas:** tests Compose para la barra de acordes y el camino táctil del teclado; se compilan en CI y pueden ejecutarse con `connectedDebugAndroidTest`.
- **Arquitectura:** `RecorderController` y `MidiInputController` extraídos del ViewModel; la monitorización MIDI, el clock, el learn y la lista de grabaciones quedan aislados.
- Se mantiene todo lo de 1.9.1.

## Cambios en 1.9.1

- **Reconocimiento de acordes:** muestra el acorde sobre el teclado con nomenclatura inglesa (`C`, `Am`, `Cmaj7`, `C/E`, `G7`, etc.).
- Detecta tríadas, suspendidos, sextas, séptimas, novenas, disminuidos, aumentados y bemoles/medios disminuidos.
- Soporta inversiones con bajo (`C/E`), notas sueltas y acordes no reconocidos mostrando las notas activas.
- Funciona con teclado táctil, MIDI y notas latcheadas; se actualiza al cambiar la armonía.
- Se mantiene todo lo de 1.9.0.

## Cambios en 1.9.0

- **Rendimiento del teclado:** geometría cacheada por tamaño/octava/modo, evitando recalcular las 52 teclas en cada dibujo o toque.
- **Moduladores SF2 dinámicos:** los CC y el pitch wheel actualizan los moduladores durante las notas mantenidas, no solo al pulsar.
- **Nuevo efecto Lo-Fi:** reducción de bits (4–16) y de frecuencia de muestreo con mezcla, integrado en Efectos rápidos y presets.
- **Arpegiador:** rate 1/4–1/32, patrones arriba/abajo/arriba-abajo/aleatorio, gate y latch. Funciona con teclado táctil y MIDI.
- **Latch en el teclado:** botón directo en la barra del teclado, además de Ajustes.
- **Setlist anterior/siguiente** desde Live.
- **MIDI monitor** con historial de notas, CC, presión, pitch bend y Program Change.
- **Backup/restore local** de ajustes, efectos, presets, temas y perfiles de instrumento.
- **Calidad:** fuzzing del parser SFZ en CI, más pruebas nativas de Lo-Fi y unitarias del arpegiador.
- Se mantiene todo lo de 1.8.0.

## Cambios en 1.8.0

- **FLAC/OGG corregido:** al detener la grabación se usa la extensión y el MIME reales del formato seleccionado, en lugar de guardar siempre `.wav`. Se añadió un test de regresión formato → extensión.
- **Auto-reconexión MIDI:** al arrancar y al volver a la app se intenta conectar el último dispositivo reconocido, primero por ID y después por nombre. Se recuerda también el nombre del dispositivo y no se reconecta si el usuario lo desconectó manualmente.
- **Teclado resizable en horizontal:** nuevo control de ancho/zoom (75–200 %) con tirador en el borde derecho y deslizador en Ajustes. Funciona en Studio y Live, con desplazamiento lateral cuando el teclado es más ancho que la pantalla.
- Se mantiene todo lo de 1.7.0.

## Cambios en 1.7.0 — UI 2.0

- **Temas:** Material You, variantes claro/oscuro por tema, y seis paletas nuevas: Vintage Amp, Studio Console, Synthwave, Paper Score, OLED Black y High Contrast. En total, 22 opciones de tema.
- **Editor de temas:** vista previa real, temas personalizados guardados, aplicación, borrado e importación/exportación JSON.
- **Modos Live/Studio:** Live mantiene teclado, macros, setlist, master y transporte en una pantalla enfocada; Studio conserva todos los paneles.
- **Dashboard configurable:** elige, oculta y reordena las tarjetas de la pestaña Tocar.
- **Teclado:** skins Classic, Ivory, Wood, Neon y Minimal; modo de 88 teclas desplazable con etiquetas de notas.
- **Accesibilidad y tipografía:** tamaño de texto, densidad Compacta/Cómoda/Amplia, Sans/Serif/Mono, alto contraste, etiquetas de notas y controles accesibles.
- **Persistencia:** todos los ajustes nuevos se guardan entre sesiones.
- Se mantiene todo lo de 1.6.0.

## Cambios en 1.6.0

- **Grabación FLAC:** codificador libFLAC integrado, 24 bits estéreo, con el mismo flujo sin bloqueo del grabador.
- **Grabación OGG Vorbis:** codificador libvorbis/libogg integrado, 48 kHz estéreo y calidad VBR alta.
- **Formatos en la UI:** selector WAV 16, WAV 24, WAV float, FLAC y OGG; extensión y MIME correctos al guardar, listar, compartir y abrir.
- **Moduladores SF2:** se leen los bloques `pmod`/`imod` y se aplican en note-on las fuentes de velocidad, tecla, pitch wheel, presión y CC a atenuación, filtro, pan, tuning y profundidades de LFO, con curva, dirección, fuente de cantidad y transformación absoluta. Se añade el modulador por defecto velocidad→filtro.
- **Arquitectura:** nuevo `MetronomeController` extraído del `PlayerViewModel`, además de `MidiClockTracker`, `EffectsHistory` y `CountInMetronomeGuard`.
- **Pruebas:** se añaden pruebas nativas de los formatos FLAC/OGG y de la aritmética de moduladores SF2, y el CI instala las cabeceras de los codecs.
- Se mantiene todo lo de 1.5.0.

## Cambios en 1.5.0

- **MPE:** modo de expresión por nota y por canal. Se aceptan todos los canales MIDI, el canal maestro mantiene su rango de pitch bend y los canales miembro usan un rango configurable de ±1 a ±96 semitonos. El motor aplica el rango por canal.
- **MIDI Clock:** seguimiento de reloj 24-PPQN con suavizado, lectura de BPM en vivo y actualización automática del tempo del metrónomo. Los mensajes realtime del parser ya no se descartan.
- **Arquitectura:** nuevas piezas puras y testeables `MidiClockTracker` y `CountInMetronomeGuard`, con pruebas unitarias; el parser MIDI diferencia eventos de canal y realtime.
- **UI MIDI:** controles de MPE, rango de miembros, activación de MIDI Clock y BPM recibido.
- Se mantiene todo lo de 1.4.0.

## Cambios en 1.4.0

- **Compresor optimizado:** detector de pico por bloques de 64 muestras y ganancia en dominio lineal, eliminando `log10`/`pow` por muestra del camino crítico.
- **Limitador con lookahead opcional:** de 0 a 5 ms, con cola de máximos deslizante y ataque anticipado. A 0 ms mantiene la latencia mínima y el ataque instantáneo.
- **Accesibilidad:** los knobs y faders exponen semántica de progreso, acciones de ajuste para TalkBack, descripciones de estado y respuesta háptica.
- **UI más eficiente:** los medidores de nivel y voces se suscriben en hojas concretas de Compose, reduciendo recomposiciones de toda la pantalla.
- **Efectos rápidos y MIDI Learn ampliados:** compresor y limitador aparecen en Perform y se pueden mapear por CC (umbral, makeup, techo y on/off).
- **Presets portables:** importación y exportación JSON de presets de usuario con fusión por nombre y validación del estado de efectos.
- **Grabación protegida:** límite opcional de 10, 30 o 60 minutos que detiene la grabación automáticamente.
- **Build reproducible:** Gradle Wrapper incluido, CI con lint, tests unitarios/nativos, sanitizers y APKs; splits por ABI con `-PabiSplits=true`.
- **Pruebas añadidas:** guard de metrónomo de cuenta atrás, límites de parámetros del limitador/lookahead, compresor/limitador a 48 kHz, lookahead y entrada SFZ malformada.
- Se mantiene todo lo de 1.3.0.

## Cambios en 1.3.0

- **Compresor estéreo en la sección de efectos:** umbral, ratio, ataque, release y ganancia de compensación, con reducción de ganancia suave y enlace estéreo. Se aplica después de la EQ y antes del limitador.
- **Limitador configurable:** activación independiente, techo de salida de −12 a 0 dB y release de 10 a 1000 ms. Sustituye al limitador fijo y mantiene una etapa de protección suave para evitar saturación digital.
- **Metrónomo de cuenta atrás:** si la cuenta atrás activa el metrónomo automáticamente, ahora se detiene al detener la grabación (también al cancelar la cuenta atrás). Si el metrónomo ya estaba encendido antes de grabar, se respeta ese estado.
- Se mantiene todo lo de 1.2.1.

## Cambios en 1.2.1

- **Volumen del altavoz corregido:** la app podía seleccionar el auricular interno (earpiece) como salida activa cuando Android exponía altavoz y auricular con capacidades parecidas, y además le pasaba ese `deviceId` a Oboe. El resultado era un volumen muy bajo por el altavoz, mientras los auriculares y la grabación sonaban bien. Ahora se prioriza siempre el altavoz para reproducción multimedia y solo se fuerza el `deviceId` en interfaces USB; para el resto de rutas decide Android.
- Se mantiene todo lo de 1.2.0.

## Cambios en 1.2.0

- **Motor de audio en tiempo real:** la cola de eventos es lock-free y el instrumento se publica mediante una instantánea atómica; el callback ya no copia `shared_ptr` ni espera mutex. Se añaden hints de rendimiento de Android (APDF) cuando están disponibles.
- **Diagnóstico real de latencia:** se leen los xRuns reales del stream, se mide el callback máximo y el p99, se muestra el modo de compartición, la API, el dispositivo y si el hint está activo, con botón para reiniciar contadores.
- **Búfer mínimo de 1 burst:** nueva opción **Mínimo** además de Auto/64/128/256. Si el dispositivo reporta dropouts, vuelve automáticamente a Auto.
- **Render de voces optimizado:** rutas rápidas de lectura, cacheo de coeficientes de filtro, LFOs por tabla, filtro LP/HP/BP, crossfade de bucle y menos ramas por muestra.
- **Efectos optimizados:** el phaser actualiza coeficientes por bloques y el EQ omite bandas planas. Compilación con LTO.
- **Multitímbrico:** modo **Layer** (dos instrumentos a la vez) y **Split** (uno por debajo/encima del punto de split), con volumen y transposición independientes para el segundo instrumento.
- **MIDI Learn:** asigna cualquier CC a corte/resonancia/mezcla de filtro, reverb, delay, drive, chorus, phaser, trémolo, ganancia maestra o bandas de EQ.
- **Favoritos y setlist:** marca instrumentos como favoritos, ordénalos en un setlist y cámbialos con mensajes MIDI Program Change.
- **Ajustes por instrumento:** efectos, polifonía, capas máximas, curva de velocidad, velocity táctil y transposición se guardan y restauran por instrumento.
- **Audio focus:** solicita foco multimedia y detiene las notas durante llamadas o interrupciones, con opción para desactivarlo.
- **Grabación ampliada:** WAV de 16 bits, 24 bits o 32 bits float; incluir o no el metrónomo; cuenta atrás de 1, 2 o 4 compases.
- **Compatibilidad:** `loop_crossfade`, filtros de voz LP/HP/BP y LFOs de amplitud/filtro/pitch en SFZ; lectura `sm24` y LFOs básicos de vibrato/modulación en SF2.
- **Diagnóstico exportable:** genera un informe local con estado del motor, xRuns, tiempos de callback, ajustes, informe de carga y mapa MIDI, y lo comparte.
- **Calidad:** pruebas nativas del parser y de la lógica de búfer, pruebas unitarias de MIDI/velocidad y workflow de CI.
- Se mantienen todas las funciones de 1.1.0.

## Cambios en 1.1.2

- **Se revierte la cola de búferes de 1.1.1:** vuelve el comportamiento de 1.1.0. En modo **Auto** se usan dos bursts del hardware con un mínimo de 64 frames; los tamaños manuales (64/128/256) se aplican directamente, sin multiplicarlos por una cola de 16 búferes. Esto recupera la latencia anterior.
- **Se revierte la polifonía máxima a 128 voces:** el motor, el ajuste de Ajustes → Rendimiento y la reserva física vuelven al rango 8–128 voces (64 por defecto, 192 voces físicas). La polifonía adaptativa sigue protegiendo el margen DSP.
- Se elimina el deslizador de número de búferes y las claves de configuración asociadas. El resto de funciones de 1.1.0 se mantiene sin cambios.

## Cambios en 1.1.1 (revertidos en 1.1.2)

- **Polifonía ampliada hasta 512 voces:** el motor nativo, la reserva física de voces y el ajuste de Ajustes → Rendimiento admiten ahora de 8 a 512 voces. La polifonía adaptativa sigue protegiendo el margen DSP.
- **Nueva cola de búferes:** además del tamaño de búfer existente (Auto/64/128/256), se puede elegir el número de búferes de audio entre **2 y 128**, con **16** por defecto. El búfer total es el tamaño de búfer × número de búferes; en modo automático se usa un burst del hardware como base.
- El estado del motor y el registro nativo muestran ahora el burst, el número de búferes, la capacidad y el tamaño real aplicado.
- Se mantienen todas las funciones de 1.1.0: selector de carpeta SAF, metrónomo mecánico, siete curvas de velocidad, teclado redimensionable, temas personalizados y reproducción de grabaciones.

## Cambios en 1.1.0

- **Selector de ubicación de grabación:** elige mediante el selector de carpetas de Android (SAF) dónde guardar los WAV y MIDI, o vuelve al almacenamiento de la app. El permiso se conserva entre reinicios y, si la carpeta deja de estar disponible, se usa el almacenamiento de la app como respaldo.
- **Metrónomo mecánico:** nuevo sonido clásico de relojería, con tick/tock alternado y cuerpo de madera, además de los seis sonidos anteriores (siete en total).
- **Más curvas de velocidad MIDI:** Muy suave, Suave, Lineal, Dura, Muy dura, Curva S y Fija 100, aplicadas tanto al teclado táctil como a la entrada MIDI.
- **Teclado/piano redimensionable:** arrastra el tirador situado sobre las teclas para cambiar la altura; se guarda entre sesiones.
- **Cuatro temas nuevos y tema personalizado:** Ember y Twilight (oscuros), Blossom y Sage (claros), más un editor de tema personalizado con selector de modo claro/oscuro y colores de acento, secundario, fondo y superficie.
- **Reproducción de grabaciones:** los MIDI se reproducen dentro de la app usando el instrumento actualmente cargado, con barra de progreso y botón de parada. Los WAV se abren directamente en el reproductor de medios predeterminado del teléfono.
- **Reproductor de grabaciones integrado:** lista combinada de grabaciones en almacenamiento de la app y en la carpeta elegida, con compartir y eliminar.
- Se mantienen todas las funciones de 1.0.7: ecualizador de 10 bandas, filtro resonante LP/HP/BP, phaser, trémolo y presets de fábrica.

## Cambios en 1.0.7

- **Ecualizador maestro de 10 bandas:** bandas de 31 Hz a 16 kHz con ganancias de −12 a +12 dB, faders táctiles y activación independiente. Se aplica después de reverb y antes del compresor y el limitador.
- **Filtro resonante configurable:** filtro de estado variable con modos **paso bajo, paso alto y paso de banda**, corte de 20 Hz a 18 kHz, resonancia (Q de 0,5 a 20) y mezcla. Se coloca después del drive.
- **Nuevos efectos:** **Phaser** de cuatro etapas con LFO, profundidad y feedback; **Trémolo** con velocidad, profundidad y dispersión estéreo/auto-paneo. Se añaden al drive, chorus, delay y reverb existentes.
- **Presets nuevos:** *Resonant Sweep*, *Lo-Fi Radio*, *Wide Tremolo* y *Studio EQ*, además de los presets de fábrica anteriores. Los presets de usuario se pueden importar y exportar como JSON.
- **Metrónomo configurable:** tempo de 30 a 300 BPM, tap tempo, 1–16 pulsos por compás, subdivisiones de 1/4, 1/8, 1/8T y 1/16, acento del primer pulso, volumen y **seis sonidos** sintetizados (Click, Beep, Madera, Aro, Cencerro y Sintetizador). El click se mezcla después del grabador y no se incluye en las grabaciones de audio.
- **Grabador opcional de audio y MIDI:** WAV estéreo de 16 bits a la frecuencia del motor y archivos MIDI estándar (SMF, 480 PPQN) con notas, pedales, CC y pitch bend desde el teclado táctil y la entrada MIDI. Ambos se pueden activar por separado. Incluye biblioteca de grabaciones con fecha, tamaño, compartir y eliminar.
- **Cuatro temas nuevos:** **Ocean** y **Neon** (oscuros), **Forest** y **Sepia** (claros), con lo que la app ofrece diez temas.
- **Nueva pestaña Estudio:** reúne metrónomo y grabador, con indicador visual de pulso y contador de grabación.

## Cambios en 1.0.6

- **Controles CC MIDI estándar:** además de modulación, volumen, expresión y sustain, se procesan **panorama (CC10)**, **pedal suave (CC67)**, **brillo/cutoff (CC74)**, **resonancia (CC71)** y el **rango de pitch bend por RPN (CC101/100/6/38)**. La pantalla MIDI muestra en vivo volumen, pan, expresión, modulación, brillo, resonancia y pedal suave.
- **Detección de la salida de audio:** la app consulta las rutas de salida de Android (`AudioDeviceInfo`/`AudioProfile`) y limita las frecuencias de muestreo a las que anuncia el dispositivo activo. En el Samsung A25 con jack integrado solo aparecen hasta **48 kHz**; al conectar una interfaz USB que anuncie **96 kHz** o más, esas opciones aparecen automáticamente. También se muestra el formato PCM (por ejemplo, 16 bits) y la app vuelve a frecuencia automática si se desconecta la interfaz.
- **Temas adicionales:** además de Sistema, Claro y Oscuro, se añaden **Midnight**, **Nord** y **Sunset**, con selector visual y persistencia.
- Se mantiene todo lo de 1.0.5: corrección del retrigger/glitch de notas repetidas, pares estéreo SF2 con longitudes distintas, bloqueo DC, afinación SF2, opcodes SFZ ampliados e información del archivo cargado.

## Cambios en 1.0.5

- **Glitch al repetir notas (por ejemplo F7):** al volver a pulsar una tecla, las voces anteriores de esa misma nota/canal se funden brevemente en lugar de acumularse. Antes, pulsaciones rápidas podían llenar el pool de voces, forzar un corte brusco y dejar sonando una cola grave. El robo de voces tampoco corta ya una voz que acaba de empezar a fundirse.
- **Pares estéreo SF2 con longitudes distintas:** el canal derecho se limita a su propio final en lugar de leer los datos de la siguiente muestra del banco. Esto eliminaba una fuente de glitches y de contenido de otra nota en algunos SoundFonts.
- **Bloqueo de continua:** un filtro subsónico suave elimina el offset DC de muestras de soundboard/reverse, que podía producir un golpe grave al repetir la nota.
- **Afinación SF2 corregida:** `coarseTune` (51) y `fineTune` (52) se aplican en sus unidades correctas; antes se usaba por error el offset de bucle (50). La clave raíz de preset ya no se suma a la del instrumento.
- **Opcodes SFZ ampliados:** `amp_keytrack`, `amp_random`, `amp_velcurve_N`, `pitch_veltrack`, `pitch_random`, `fil_random`, `width`, `delay`, `delay_random`, `rt_decay`, `chance`, `note_polyphony`, `sw_previous`, `loop_until_release`, `trigger=release_key`, `end`/`loop_end` inclusivos y `end=-1` para regiones de silencio/choke. Los opcodes no soportados se muestran en el informe de carga en vez de ignorarse en silencio.
- **Información del archivo cargado:** nuevo botón de información en la tarjeta del instrumento y en Ajustes. Muestra nombre, ruta completa, formato, tamaño, preset SF2, regiones, muestras, capas por nota, tiempo de carga, opcodes compatibles/no compatibles y avisos.

## Cambios en 1.0.4

- **Corrección del SF2 Garritan CFX:** los generadores de preset se suman ahora al valor del instrumento (o al valor por defecto de SF2), como exige el estándar. Antes un `initialFilterFc` relativo como `-884` se interpretaba como un corte absoluto de ~5 Hz y dejaba el piano prácticamente mudo. También se corrigieron los índices de `sampleModes` (54), `endLoopAddrsCoarseOffset` (50), `scaleTuning` (56) y `exclusiveClass` (57).
- **Estéreo L/R deduplicado:** los pares de muestras izquierda/derecha de un SF2 generan una sola voz estéreo centrada, en lugar de dos voces duplicadas. Esto reduce carga y evita problemas de fase.
- **Aviso de capas corregido:** ahora cuenta el máximo de regiones para una combinación concreta de nota y velocidad, no todas las capas de velocidad del instrumento. El aviso de 288 capas ya no aparecerá en fuentes multivelocidad normales.
- **Compensación de volumen por capas recortadas:** cuando una nota tiene más regiones que el límite de capas, las capas que sí suenan reciben una compensación de energía (hasta +18 dB, limitada por el limitador). La compensación mezcla suma lineal para capas muy correlacionadas y suma RMS para muestras independientes, de modo que un SF2 de 288 capas por nota no se vuelve silencioso solo porque el motor arranque 32. Solo se aplica cuando realmente se han recortado capas.
- **Diagnóstico de capas:** el motor cuenta las regiones reproducibles, las muestras distintas y las voces que finalmente arranca; la compensación se calcula con esos valores, no con regiones descartadas por velocidad o round-robin.
- **Nuevo logo:** icono adaptativo con teclado y onda, también usado como marca interna y en la pantalla de arranque.
- **Modo oscuro corregido:** el tema raíz instala ahora el color de contenido adecuado y los diálogos/superficies personalizadas fijan su color de texto. Se acabaron los títulos y textos negros sobre fondo oscuro.
- **Reconexión MIDI:** la app recuerda el último dispositivo y vuelve a conectarlo cuando aparece. Si lo desconectas manualmente, deja de reconectarse hasta que lo vuelvas a elegir.
- **Feedback MIDI en el teclado:** las notas NoteOn/NoteOff del teclado externo iluminan las teclas correspondientes del piano en pantalla, además de sonar; si la nota cae fuera del octave visible, la vista se desplaza automáticamente.
- **Curva de velocidad MIDI:** la curva seleccionada (Soft/Linear/Hard) se aplica también a la velocity de los mensajes MIDI, no solo al teclado táctil.
- **Rango de rendimiento:** polifonía y capas máximas por nota hasta **128**, con valores por defecto de 64 y 32. Se ha vuelto a este rango para evitar cargas excesivas en el A25; la polifonía adaptativa sigue protegiendo el margen DSP.
- Se mantienen el límite configurable de capas, la polifonía adaptativa, la precarga en segundo plano y las optimizaciones de 1.0.3.

## Cambios en 1.0.3

- **Capas máximas por nota configurable:** nuevos ajustes de rendimiento con valor por defecto **32 capas por nota**. En un SF2 que declara 288 regiones para una sola nota, el motor ya no intenta arrancar 128 voces superpuestas; empieza como máximo 32 y mantiene el audio estable. Se puede subir hasta 128 en **Ajustes → Rendimiento**.
- **Polifonía adaptativa:** el motor mide el tiempo real de cada callback y, si se acerca al límite del búfer, reduce automáticamente el límite efectivo de voces (con fundidos de 4 ms). Cuando la carga baja, vuelve a subir hasta el valor configurado. El límite efectivo y la carga DSP se muestran en Ajustes.
- **Render de voces más ligero:** se omite la envolvente de filtro en voces sin filtro y el vibrato cuando el mod wheel está a cero. Esto reduce el coste de cada voz en instrumentos SFZ/SF2 normales.
- **Búfer automático más bajo:** en modo automático se usan 2 bursts en lugar de la capacidad total del stream; el estado muestra el tamaño real.
- **Precarga en segundo plano:** tras cargar, un hilo de baja prioridad sigue calentando las muestras restantes (hasta 1 GB adicional) y se frena mientras hay voces sonando, para evitar page faults en el callback de audio.
- **Aviso de capas más claro:** el informe de carga indica cuántas regiones pueden arrancar en una nota y recuerda revisar el límite de capas en Ajustes.
- Se mantienen las mejoras de 1.0.2: índice de regiones, precarga de muestras, robo de voces con fundido, limitador con headroom y corrección de `originalPitch = 255`.

## Cambios en 1.0.2

- **Polifonía real:** el límite configurado (8–128 voces) ahora se aplica antes de asignar una voz. Antes podían sonar hasta 128 voces aunque el ajuste fuera menor.
- **Robo de voces sin clicks:** cuando se alcanza la polifonía, la voz retirada se desvanece durante 4 ms mientras la nueva empieza. `Panic`, All Sound Off y el cambio de canal también usan fundido en lugar de cortar la onda en seco.
- **Índice de regiones:** los SFZ/SF2 con miles de zonas ya no recorren todas las regiones en cada NoteOn/NoteOff. Se indexan por nota al cargar; un SoundFont de más de 20.000 regiones solo comprueba las que pueden sonar en esa tecla. También se limita el número de regiones que una sola nota puede arrancar para evitar bloquear el hilo de audio.
- **Precarga de muestras:** los WAV/AIFF y las muestras internas de SF2 se precalientan (prefault) al cargar, con un presupuesto de memoria. Esto evita los page faults que provocaban crujidos al pulsar varias teclas nuevas. La barra de carga incluye esta fase.
- **Render más ligero:** lectura estéreo en una sola pasada, ruta rápida para PCM de 16 bits y float, actualización del filtro por bloques, caché de pitch y flush-to-zero para evitar denormales.
- **Efectos a demanda:** chorus, delay y reverb se saltan cuando su mezcla está a cero; el LFO del chorus usa tabla en lugar de dos `sin()` por muestra.
- **Búfer real:** el ajuste de búfer ya no fuerza un callback artificial de 64 frames. Se aplica al tamaño real del stream y se respeta el burst del dispositivo, lo que reduce los xruns.
- **Limitador:** reducción de ganancia suave antes del saturador, con más headroom, para diminuir la distorsión con acordes densos.
- **SF2:** se corrige el caso de `originalPitch = 255` (marcador de muestra sin tono), que antes se interpretaba como nota 127 y desafinaba la muestra varias octavas.
- El informe de carga avisa cuando una sola nota puede arrancar más de 32 regiones (capas pesadas), para poder subir la polifonía o elegir otro preset.

## Cambios en 1.0.1

- Corregida la carga de bibliotecas SFZ que declaran `default_path` dentro de `<control>` (habitual en los pianos de Pianobook, por ejemplo *The Experience – New York S&S Model B*). Antes se ignoraba esa sección y las muestras no se encontraban.
- Se aceptan rutas con espacios sin comillas (tanto en `sample=` como en `default_path=`) y espacios alrededor del signo `=`.
- Las muestras se buscan también en carpetas hermanas del `.sfz` y bajo la carpeta raíz del instrumento, con comparación de mayúsculas/minúsculas, por lo que funcionan los paquetes con el `.sfz` en una subcarpeta `SFZ/` y las muestras en `The Experience Samples/`.
- El mensaje de error de carga incluye ahora el primer detalle disponible (por ejemplo, la ruta de la muestra que no se pudo encontrar).
- Se admite el final de línea clásico de Mac (CR) además de LF/CRLF.
- Los SoundFont2 de gran tamaño ya no se rechazan por el antiguo límite de 512 MB; se admite cualquier archivo que quepa en el contenedor RIFF (hasta 4 GB).
- Se elimina el límite práctico de regiones y el límite de memoria de las muestras SF2: las muestras internas de 16 bits se leen directamente del archivo mapeado, sin expandirlas a `float` en memoria.
- FLAC, OGG y MP3 se expanden a un archivo temporal mapeado en lugar de la pila de memoria. Así las bibliotecas grandes no pierden muestras por el límite de memoria y todas las notas siguen sonando.

## Instalación

```bash
adb install -r sfz-player-1.13.0.apk
```

También puede copiarse el APK al teléfono y abrirlo con un explorador de archivos, permitiendo la instalación desde orígenes desconocidos.

Verificación de integridad:

```bash
cd dist
sha256sum -c sfz-player-1.13.0.apk.sha256
```

El hash actual está en `APK-INFO.txt`. La firma puede comprobarse con:

```bash
apksigner verify --verbose --print-certs sfz-player-1.13.0.apk
```

En Android 13 o superior la app solicita permiso de notificaciones. Se usa para mostrar la notificación permanente del motor de audio en segundo plano. Si se deniega, el servicio residente sigue funcionando, pero la notificación puede quedar oculta.

## Funciones

### Instrumentos

- Carga de instrumentos **SFZ v1/v2**: regiones, grupos, master/global, `#include`, `#define`, capas de velocidad, `amp_velcurve`, round-robin, keyswitches y `sw_previous`, release samples, `rt_decay`, bucles con `loop_crossfade`, envelopes de amplitud y filtro, paneo, `width`, volumen, tuning, `delay`, `chance`, `note_polyphony`, filtros de voz LP/HP/BP y LFOs de amplitud/filtro/pitch. Los opcodes no implementados se listan en el informe en vez de ignorarse silenciosamente.
- Carga de **SoundFont2 (.sf2)**: presets, zonas de preset/instrumento, rangos de tecla y velocidad, capas, muestras mono y estéreo enlazadas, bucles, envelopes de amplitud/filtro, atenuación, paneo, tuning, clase exclusiva, datos `sm24` y LFOs básicos de vibrato/modulación.
- **Selector de presets SF2** cuando el banco contiene más de uno. Por defecto se elige el preset General MIDI `bank 0 / program 0` si existe; si no, el primer preset reproducible.
- Formatos de muestra: **WAV, AIFF, FLAC, OGG y MP3**.
- WAV/AIFF y las muestras internas de SF2 se leen directamente desde el archivo mapeado; FLAC/OGG/MP3 se expanden a un archivo temporal mapeado para no agotar la memoria.
- Los SF2 se leen desde los bloques `smpl`/`sm24` internos sin copiar el banco completo a memoria.
- Importación por carpeta (SAF), archivo ZIP o archivo `.sf2` directo. Todo se copia al almacenamiento privado de la app; los originales no se modifican.
- Instrumento de demostración incluido: piano eléctrico sintetizado, 7 raíces, 2 capas de velocidad y bucles sin cortes.
- Biblioteca con búsqueda, favoritos, setlist, renombrado, eliminación, recarga y descarga.

### Audio y MIDI

- Motor nativo C++ con **Oboe** y **AAudio** (fallback OpenSL ES) en modo de baja latencia.
- Frecuencia de muestreo automática o las frecuencias que anuncie la salida activa (normalmente 44.1/48 kHz en el jack integrado y hasta 96/192 kHz en una interfaz USB compatible); tamaño de búfer **Mínimo** (un burst), automático (dos bursts, mínimo 64 frames) o 64/128/256 frames. Si el modo mínimo detecta dropouts, vuelve a Auto. El estado muestra el tamaño real aplicado.
- Detección de la ruta de salida de Android: altavoz, auriculares con cable, USB, Bluetooth o HDMI, con su frecuencia máxima y formato PCM. La ruta activa se pasa al stream y, si la interfaz se desconecta, la app vuelve a una frecuencia válida automáticamente.
- Polifonía configurable de 8 a 128 voces y capas máximas por nota de 8 a 128.
- **Layer/Split:** segundo instrumento con volumen y transposición independientes; en Split se elige la nota de división.
- MIDI USB y Bluetooth mediante la API MIDI de Android: notas, velocity, pitch bend, mod wheel (CC1), volumen (CC7), panorama (CC10), expresión (CC11), sustain (CC64), pedal suave (CC67), resonancia (CC71), brillo/cutoff (CC74), rango de pitch bend por RPN (CC101/100/6/38), aftertouch de canal/polifónico, Program Change, all-notes-off y all-sound-off.
- **Auto-reconexión MIDI** al iniciar y al volver a la app, por ID o por nombre del último dispositivo.
- **MPE** con canales miembro y rango de pitch bend independiente por canal, además de **MIDI Clock** 24-PPQN para sincronizar el tempo del metrónomo.
- **MIDI Learn:** asigna cualquier CC a parámetros de efectos y guárdalo entre sesiones.
- **Arpegiador y latch:** rate 1/4–1/32, patrones arriba/abajo/arriba-abajo/aleatorio, gate, latch y control tanto desde teclado táctil como MIDI.
- **Reconocimiento de acordes:** barra sobre el piano con nomenclatura inglesa, tríadas/séptimas/novenas, inversiones (`C/E`) y notas activas cuando el acorde no es exacto.
- **MIDI monitor:** historial de notas, CC, presión, pitch bend y Program Change.
- **Favoritos y setlist:** los instrumentos marcados se ordenan primero y el setlist responde a Program Change.
- **Audio focus:** detiene las notas durante llamadas o interrupciones (se puede desactivar).
- Teclado multitáctil con velocidad por posición vertical, sustain, cambio de octava y plegado.
- Medidores de nivel, osciloscopio, voces activas, xRuns reales, p99/máximo del callback y diagnóstico exportable.

### Efectos y presets

Cadena en serie: **Filtro → Drive → Lo-Fi → Phaser → Trémolo → Chorus → Delay → Reverb → EQ → Compresor → Limitador**.

- Filtro resonante: paso bajo, paso alto o paso de banda; corte, resonancia y mezcla.
- Drive: mezcla, cantidad y tono.
- Lo-Fi: cuantización de 4–16 bits, reducción de frecuencia de muestreo y mezcla.
- Phaser: mezcla, velocidad, profundidad y feedback.
- Trémolo: velocidad, profundidad y dispersión estéreo.
- Chorus: mezcla, velocidad y profundidad.
- Delay: mezcla, tiempo, feedback, damping y ping-pong.
- Reverb: mezcla, tamaño, damping, anchura y pre-delay.
- Ecualizador maestro de 10 bandas (31 Hz–16 kHz, ±12 dB).
- Compresor estéreo con detector de pico por bloques: umbral, ratio, ataque, release y ganancia de compensación. Se aplica después de la EQ y antes del limitador.
- Limitador de salida: activación independiente, techo de −12 a 0 dB, release de 10 a 1000 ms y lookahead de 0 a 5 ms, con ataque instantáneo a 0 ms y etapa de saturación suave de seguridad.
- Ganancia maestra.
- Guardado, carga, eliminación, importación y exportación JSON de presets de usuario, además de presets de fábrica. La pestaña de efectos incluye deshacer el último cambio.
- Backup/restore local completo de ajustes, efectos, presets, temas y perfiles.

### Metrónomo y grabador

- **Metrónomo:** 30–300 BPM, tap tempo, 1–16 pulsos por compás, subdivisiones 1/4, 1/8, 1/8T y 1/16, acento del primer pulso, volumen y siete sonidos, incluido el **mecánico** con tick/tock.
- **Grabador de audio opcional:** WAV estéreo de 16 bits, 24 bits o 32 bits float, FLAC de 24 bits u OGG Vorbis a la frecuencia del motor, capturado después de efectos, EQ, compresor y ganancia maestra. El metrónomo se puede incluir opcionalmente y la grabación admite cuenta atrás de 1, 2 o 4 compases, además de un límite opcional de 10/30/60 minutos. Si la cuenta atrás enciende el metrónomo automáticamente, se apaga al detener la grabación o cancelar la cuenta atrás.
- **Grabador MIDI opcional:** archivo SMF de 480 PPQN con notas, CC, pedales y pitch bend de la pantalla y de la entrada MIDI, usando el tempo actual del metrónomo.
- **Selector de ubicación:** elige cualquier carpeta mediante el selector de documentos de Android (SAF) o usa el almacenamiento privado de la app. La ruta se conserva y los archivos se listan y gestionan desde la pestaña Estudio.
- **Reproducción:** los MIDI se reproducen dentro de la app con el instrumento cargado (barra de progreso y parada); los WAV se abren en el reproductor de medios predeterminado del teléfono.
- Indicador visual de pulso, contador de duración y estado de las pistas WAV/MIDI.

### Audio residente con la pantalla apagada

La opción **Ajustes → Audio en segundo plano** (activada por defecto) mantiene el motor vivo mediante:

- Un **Foreground Service** de tipo `mediaPlayback`.
- Un **PARTIAL_WAKE_LOCK** mientras el instrumento está cargado.
- Una notificación permanente que abre la app al pulsarla.

Así el proceso conserva prioridad de primer plano, el stream de audio permanece activo y las notas MIDI pueden seguir entrando con la pantalla apagada. El servicio se detiene al descargar el instrumento, al desactivar la opción o al cerrar la tarea desde Recientes.

> Nota de batería: el wake lock mantiene la CPU despierta mientras hay un instrumento cargado. Si no se va a usar MIDI con la pantalla apagada, desactiva «Audio en segundo plano».

### Interfaz

- Material 3 con **22 opciones de tema**: Sistema, Material You, Claro, Oscuro, Midnight, Nord, Sunset, Ocean, Forest, Neon, Sepia, Ember, Twilight, Blossom, Sage, Vintage Amp, Studio Console, Synthwave, Paper Score, OLED Black, Alto contraste y Custom, con variantes claro/oscuro.
- **Modos Studio/Live**, dashboard configurable, densidad, tamaño de texto y tipografías Sans/Serif/Mono.
- El tema **Custom** permite elegir modo claro/oscuro y colores de acento, secundario, fondo y superficie con un selector HSV.
- Nueva pestaña **Estudio** con metrónomo y grabador; navegación inferior en retrato y rail lateral en horizontal.
- Diseño adaptativo en retrato y horizontal.
- Teclado/piano persistente, plegable y **redimensionable en alto y ancho** con tirador vertical, tirador horizontal y control de zoom, con skins Classic/Ivory/Wood/Neon/Minimal, modo de 88 teclas, etiquetas de notas y respuesta háptica.
- **Accesibilidad:** knobs, faders y teclas exponen descripciones, estado y acciones de ajuste para TalkBack; los controles táctiles responden con háptica.
- Idiomas: **inglés** y **español**.
- Sin permisos de red, sin telemetría y sin publicidad.

## Importación

1. **Carpeta:** selecciona una carpeta que contenga el `.sfz` y sus muestras, o una carpeta con un `.sf2`.
2. **Archivo:** selecciona un `.zip` con la estructura del instrumento o un `.sf2` autocontenido.
3. La app copia todo a `files/instruments/<uuid>/` y crea/actualiza `files/library.json`.
4. Los `.sfz` con varias posiciones de micrófono aparecen como instrumentos separados.
5. Los archivos `.sf2` se tratan como un instrumento con todos sus presets accesibles desde el selector.

## Limitaciones conocidas

- **SF2:** se admiten los bloques `smpl` y `sm24`; se leen los moduladores `pmod`/`imod` y se aplican para velocidad, tecla, pitch wheel, presión, CC, atenuación, filtro, pan, tuning y profundidades de LFO. Los CC y el pitch wheel se reevalúan durante las notas mantenidas; los envíos internos de chorus/reverb y algunos generadores avanzados siguen fuera.
- **SF2:** el preset inicial es el GM `bank 0 / program 0` o el primero reproducible; los demás se eligen desde el selector.
- **SFZ:** subconjunto práctico de v1/v2; los opcodes avanzados que aún no se implementan (envíos internos de efectos, moduladores avanzados, etc.) se ignoran y aparecen en el informe de carga junto con la lista de opcodes compatibles.
- Las voces del sampler admiten filtros paso bajo, paso alto y paso de banda (`fil_type` de SFZ); el filtro maestro de la pestaña Efectos ofrece los mismos tres modos con controles de corte, resonancia y mezcla.
- **Grabación:** el audio se guarda como WAV PCM de 16/24 bits, WAV float de 32 bits, FLAC de 24 bits u OGG Vorbis, y el MIDI como SMF de 480 PPQN usando el tempo actual del metrónomo. La grabación se detiene si se reinicia el motor de audio o cambia la ruta de salida. Los archivos se guardan en la carpeta elegida mediante SAF o en el almacenamiento externo privado de la app. El metrónomo se puede incluir opcionalmente. El límite práctico de WAV es de 4 GB; FLAC/OGG no tienen esa limitación práctica.
- **Reproducción MIDI:** se usa el instrumento cargado en ese momento y los eventos se envían al motor nativo. Los cambios de programa del archivo no cargan automáticamente otro instrumento.
- **Reproducción de audio:** depende de que Android tenga instalado un reproductor que acepte el formato (`audio/wav`, `audio/flac` u `audio/ogg`); se abre con el reproductor predeterminado del sistema.
- **Ecualizador:** las diez bandas usan filtros peaking con Q fijo; no es un ecualizador paramétrico completo con frecuencia y Q ajustables por banda.
- El metrónomo usa sonidos sintetizados en el motor nativo; no carga samples externos.
- La precarga de muestras usa un presupuesto de memoria (256 MB de muestras completas, 96 MB de ataques y 64 MB de bucles). En bibliotecas mayores, la primera nota de una muestra no precargada aún puede tardar en calentar páginas; el resto se lee bajo demanda.
- En instrumentos con capas muy pesadas (más de 32 regiones para una misma nota), el informe de carga muestra un aviso. El ajuste **Capas máximas por nota** (32 por defecto) recorta las capas sobrantes para no bloquear el hilo de audio; puedes subirlo hasta 128 si el instrumento realmente necesita más.
- La polifonía adaptable puede reducir temporalmente el límite efectivo de voces si el dispositivo se acerca al límite del búfer. El valor efectivo y la carga DSP se muestran en Ajustes → Rendimiento.
- La detección de frecuencias de una interfaz USB depende de que Android exponga sus capacidades mediante `AudioDeviceInfo`/`AudioProfile`. Si el hub no las anuncia o el sistema lo trata como una salida analógica, la app no puede inferir un máximo superior al de la ruta activa. En ese caso, `adb logcat -s SfzAudioRoute` muestra la ruta, el máximo y las frecuencias detectadas.
- El APK se ha probado en un emulador x86_64 Android 15. Las ABI ARM se compilan y empaquetan, pero no se han probado en hardware físico en este entorno.
- El audio focus es opcional en Ajustes. Cuando está activo, las llamadas e interrupciones detienen las notas; si se desactiva, el instrumento se mezcla con el audio del sistema.

## Compilación

Herramientas usadas:

- JDK 17
- Gradle 8.9
- Android SDK 35 / Build Tools 35.0.0
- Android NDK 27.2.12479018
- CMake 3.22.1

```bash
export JAVA_HOME=/home/astrako/android-dev/jdk-17.0.21+9
export ANDROID_HOME=/home/astrako/android-dev/sdk

./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug --no-daemon
./gradlew :app:assembleRelease --no-daemon
./gradlew :app:assembleRelease -PabiSplits=true --no-daemon   # APKs por ABI
```

El APK release se firma con la configuración local de `keystore.properties` y el almacén `keystore/sfz-player-release.jks`. Si esos archivos no existen, Gradle genera un APK release sin firmar.

> **Seguridad:** el keystore y sus credenciales no se versionan en Git. Para publicar en producción, genera un keystore nuevo, guárdalo fuera del repositorio y no distribuyas `keystore.properties`. El workflow de CI compila y publica artefactos sin necesidad de la clave de entrega.

## Estructura del proyecto

```text
app/src/main/cpp/            Motor nativo: Oboe, sampler, parser SFZ/SF2, voz, filtros, efectos
app/src/main/java/.../audio/ NativeEngine + foreground service
app/src/main/java/.../ui/    Compose: pantallas, teclado, diálogos, tema
app/src/main/java/.../library/ Importación y biblioteca
app/src/main/java/.../preset/  Presets de efectos
app/src/main/java/.../recording/ Grabador MIDI y almacenamiento de grabaciones
app/src/main/assets/demo/    Instrumento de demostración
gradle/wrapper/              Gradle Wrapper (build reproducible)
keystore/                    Keystore local de release (no versionado)
dist/                        APK firmado y documentación
tools/generate_demo.py       Generador del instrumento demo
```

## Pruebas realizadas

- Arranque limpio, onboarding y permiso de notificaciones.
- Instalación del instrumento demo y reproducción con el teclado.
- Importación de ZIP y de SF2 directo desde el selector de archivos.
- SF2 de prueba: **GeneralUser GS v1.471** (269 presets). Carga del preset GM de piano (200 regiones, 17 muestras), cambio a Marimba mediante el selector y reproducción.
- Cambio de preset, recarga y restauración del último instrumento tras reiniciar.
- Carga de un SFZ de prueba con `<control> default_path`, rutas con espacios y el `.sfz` en una subcarpeta distinta de las muestras (3 regiones, 2 muestras) en las variantes debug y release.
- Efectos, persistencia de ajustes y guardado de presets.
- Rotación retrato/horizontal con rail lateral y navegación inferior.
- Pruebas nativas del cargador: SF2 de 520 MB y de 25.000 regiones, muestras estéreo enlazadas, y FLAC (16 y 24 bits), OGG y MP3 cargados con un presupuesto de memoria mínimo sin omitir ninguna muestra.
- Temas claro y oscuro; español e inglés.
- Servicio en primer plano y wake lock con la pantalla apagada; proceso vivo y estado `FGS` confirmado con `dumpsys`.
- Firma verificada con `apksigner`; instalación del APK release en Android 15.
- 1.0.4: compilación release para arm64-v8a, armeabi-v7a y x86_64, verificación de firma y comprobación de índices de regiones, precarga, límite de capas, polifonía adaptativa y compensación de volumen por capas. La validación auditiva final debe hacerse en el dispositivo físico (A25).
- 1.0.4: probado con el SF2 **Garritan CFX Concert Grand Lite** (162 MB, 20.064 regiones): carga como 10.032 regiones tras deduplicar los pares L/R, 88 muestras, 1 capa real por nota/velocidad, sin aviso de capas, y reproduce con señal en ambos medidores.
- 1.0.5: repetición rápida de F7 en el mismo SF2 (20 pulsaciones) sin cortes, sin bloqueo del hilo de audio y con 0 voces residuales al cabo de un segundo; diálogo de información con formato, tamaño, ruta, preset, regiones, muestras, capas, tiempo de carga y opcodes verificado en el emulador. También probado un SFZ con los nuevos opcodes (`amp_velcurve`, `delay`, `width`, `chance`, `note_polyphony`, etc.) y aviso de opcodes no soportados.
- 1.0.6: detección de la ruta de salida en emulador (48 kHz, sin opción de 96), selector dinámico de frecuencias, paneo por CC10 comprobado en el motor de voces (canal izquierdo/derecho), tarjeta de controles CC en vivo y los tres temas nuevos (Midnight, Nord y Sunset) verificados en la interfaz. La prueba con una interfaz USB de 96 kHz debe hacerse en el A25 con el hub conectado.
- 1.0.7: verificación de la nueva pestaña Estudio en el emulador Android 15: metrónomo activado con indicador de pulso, grabación simultánea WAV + MIDI con una nota del teclado, archivos válidos (WAV 48 kHz estéreo PCM de 16 bits de 5,46 s y SMF tipo 0 de 480 PPQN), listado de grabaciones, compartir mediante FileProvider, borrado con confirmación, faders del ecualizador de 10 bandas, conmutación LP/HP/BP, activación de phaser/trémolo y temas Ocean y Sepia. También se comprobó que el SMF exportado usa el tempo del metrónomo (138 BPM) y se ejecutó una prueba nativa de 400 bloques con todos los efectos al máximo (sin NaN/infinitos), los tres modos del filtro y 500 bloques de metrónomo. La escucha final debe hacerse en el dispositivo físico.
- 1.1.0: verificación en emulador Android 15 del selector SAF (carpeta `Download/SfzPlayer`), grabación WAV + MIDI en la carpeta elegida y en el almacenamiento de la app, extensión `.mid` correcta, reproducción MIDI interna con el instrumento cargado (1 voz activa confirmada), apertura de WAV en el reproductor de medios del sistema (YouTube Music), teclado redimensionable con persistencia (213 dp), siete curvas de velocidad, sonido mecánico del metrónomo, temas Ember/Twilight/Blossom/Sage y editor de tema personalizado en claro y oscuro. También se ejecutó una prueba nativa específica del metrónomo mecánico (sin NaN y con energía de salida).
- 1.13.0: compilación debug/release, lint, tests unitarios/nativos y ASan/UBSan, test de envolvente por bloques, golden test con voz filtrada, benchmark DSP, AAB, baseline profile y compilación arm64 NEON. La deduplicación, el streaming tras trim, el scheduler MIDI y el panel ARP deben validarse en dispositivo.
- 1.12.0: compilación debug/release, lint, tests unitarios/nativos y ASan/UBSan, golden test con voz filtrada, benchmark DSP, AAB y módulo de baseline profile. La captura Perfetto, NEON en arm64, el panel ARP, el Clock Out y los medidores deben validarse en hardware.
- 1.11.1: compilación debug/release, lint, tests unitarios/nativos y compilación del test instrumentado del botón ARP. La apertura del panel y su ergonomía deben validarse visualmente en dispositivo.
- 1.11.0: compilación debug/release y lint correctos; tests unitarios, nativos y ASan/UBSan, test golden de audio, benchmark DSP y compilación del módulo Macrobenchmark y del APK de tests instrumentados. La captura Perfetto, el Clock Out, los medidores y las acciones TalkBack deben validarse en hardware/emulador.
- 1.10.0: compilación debug/release y lint correctos; tests unitarios de tonalidad/progresión y timing del arpegiador, test golden del cache SF2/lector de muestras/voz, fuzzing SF2 y benchmark DSP. El cambio de preset y el buscador de Ajustes deben validarse visualmente en dispositivo.
- 1.9.2: compilación debug/release y lint correctos; pruebas unitarias y nativas, benchmark DSP nativo, y compilación del APK de tests instrumentados. Las secciones Perfetto, el streaming de muestras y los tests de UI requieren un dispositivo o emulador para su validación final.
- 1.9.1: compilación debug/release y lint correctos, con pruebas unitarias del detector de acordes (tríadas, séptimas, inversiones y conjuntos no reconocidos) y del resto de la lógica. La validación visual de la barra de acordes debe hacerse en dispositivo físico.
- 1.9.0: compilación debug/release, lint, pruebas unitarias y nativas correctas. Se añadieron pruebas del arpegiador, del procesador Lo-Fi y del guardado FLAC/OGG, además de fuzzing del parser SFZ en CI. La validación del arpegiador con hardware MIDI, el latch y la restauración completa de backups debe hacerse en dispositivo físico.
- 1.8.0: pruebas unitarias del mapeo formato → extensión/MIME, compilación debug/release, lint y pruebas nativas correctas. Verificados el guardado FLAC/OGG, la auto-reconexión MIDI por ID/nombre y el ancho variable del teclado. La comprobación con un dispositivo MIDI físico y la reproducción de los archivos exportados debe hacerse en hardware.
- 1.7.0: compilación debug/release, pruebas unitarias y nativas, y lint correctos con la UI 2.0. Se verificaron la persistencia de temas y ajustes, el cambio Studio/Live, el dashboard configurable, los skins del teclado y el modo de 88 teclas. La validación visual final de temas, Material You y TalkBack debe hacerse en dispositivo físico.
- 1.6.0: pruebas nativas de grabación FLAC/OGG (cabeceras, tamaño y frames), de la aritmética de moduladores SF2, de las fuentes de modulación y del resto del motor; compilación debug/release, lint y pruebas unitarias correctas. La validación auditiva de FLAC/OGG y la carga de SoundFonts con moduladores personalizados debe hacerse en dispositivo físico.
- 1.5.0: pruebas unitarias del tracker de MIDI Clock (tempo estable, cambio de tempo y reset), del reenvío de mensajes realtime del parser y del resto de la lógica. Compilación debug/release y lint correctos. La comprobación con un controlador MPE y una fuente de MIDI Clock real debe hacerse en hardware físico.
- 1.4.0: compilación release con Gradle Wrapper, lint, pruebas unitarias y nativas con y sin sanitizers. Verificados el detector por bloques, el limitador con y sin lookahead, el techo de salida, la entrada SFZ malformada, el guard del metrónomo de cuenta atrás y los límites de los nuevos parámetros. La comprobación auditiva y la accesibilidad con TalkBack deben hacerse en el dispositivo físico.
- 1.3.0: compilación release correcta para las tres ABI, pruebas nativas del compresor/limitador (reducción de picos y techo de salida) y pruebas unitarias del estado de efectos. La comprobación auditiva y del apagado automático del metrónomo al detener la grabación debe hacerse en el dispositivo físico.
- 1.2.1: corregida la selección de salida integrada. Se prioriza el altavoz sobre el auricular interno y solo se fuerza `deviceId` para USB; el resto de rutas las decide Android. Verificado el arranque en emulador con la misma configuración de motor.
- 1.2.0: comprobado en emulador Android 15: arranque del motor con AAudio, instrumento demo cargado en el slot principal y en el secundario, modo **Layer** con 2 voces por tecla y medidores activos, favoritos/setlist, selector de segundo instrumento, ajustes por instrumento, opción de búfer **Mínimo** con vuelta automática a Auto al detectar xRuns, estadísticas reales (xRuns, p99/máximo del callback, modo de compartición y hint activo), formatos de grabación 16/24/float y cuenta atrás. Las pruebas nativas de búfer y del parser SFZ (`loop_crossfade`, `fil_type`, LFOs) y las pruebas unitarias de MIDI/velocidad pasan. La comprobación auditiva final debe hacerse en el dispositivo físico.
- 1.1.2: compilación release correcta para las tres ABI. Se verificó en el binario nativo que el modo automático vuelve a dos bursts (mínimo 64 frames), que no existe la cola configurable de búferes y que la polifonía queda limitada a 128 voces con una reserva física de 192. La comprobación auditiva de latencia debe hacerse en el dispositivo físico.
- 1.1.1: comprobado en emulador Android 15 que el ajuste de búferes se aplica al stream (`buffers=16` → `buffer=4360` con capacidad máxima del emulador; `buffers=2` → `buffer=1920`) y que el deslizador de polifonía permite valores hasta 512 (probado 496 voces). Compilación release correcta para las tres ABI. Esta configuración se revirtió en 1.1.2 por el aumento de latencia.

## Créditos y licencias

- [Oboe](https://github.com/google/oboe) — Apache License 2.0.
- [dr_libs](https://github.com/mackron/dr_libs) (WAV/FLAC/MP3) — dominio público / MIT.
- [stb_vorbis](https://github.com/nothings/stb) — dominio público / MIT.
- [libFLAC](https://xiph.org/flac/) — BSD de 3 cláusulas.
- [libogg](https://xiph.org/ogg/) y [libvorbis](https://xiph.org/vorbis/) — BSD de 3 cláusulas.
- Jetpack Compose, AndroidX y Material 3 — Apache License 2.0.
- El instrumento de demostración se genera con `tools/generate_demo.py` y es original para este proyecto.

## English quick reference

SFZ Player 1.13.0 is a signed Android sampler for **SFZ** and **SoundFont2** instruments. It uses a native Oboe low-latency engine with a lock-free audio event queue, atomic instrument snapshots and Android performance hints. It supports WAV/AIFF/FLAC/OGG/MP3 samples, USB/Bluetooth MIDI with automatic last-device reconnection, MPE, MIDI Clock tempo sync, a MIDI monitor, an SF2 preset picker, a revision-gated dynamic SF2 modulator engine for pmod/imod records, a parsed SoundFont cache for fast preset switching, a filtered/unfiltered voice fast path with storage-specific sample readers and arm64 NEON stereo filtering, adaptive sample streaming, block-filled envelopes, asynchronous library loading, sample-file deduplication, nanosecond MIDI playback scheduling, Perfetto capture tooling, a per-slot voice-following sample streamer, MIDI Clock Out and transport, true-peak/LUFS metering, an arpeggiator with a persistent keyboard ARP button, bottom-sheet controls, swing/probability/pattern length and latch, chord recognition with English note names and slash inversions, key/scale estimation with Roman-numeral progression, a searchable Settings screen with tags in the instrument library, per-key TalkBack actions, dual-instrument Layer/Split performance, MIDI Learn, favorites/setlist with Program Change, per-instrument settings, a serial effects chain with a 10-band master EQ, a block-detected stereo compressor, a configurable output limiter with optional lookahead and a resonant multimode filter, phaser, tremolo, chorus, delay, reverb and Lo-Fi degradation, effect presets with JSON import/export, full local backup/restore, a configurable metronome with seven sounds including a mechanical tick-tock, seven velocity curves, a resizable on-screen piano with horizontal width/zoom, five skins and an optional 88-key mode, and optional WAV 16/24/float, FLAC 24-bit or OGG Vorbis + MIDI recording with correct extension/MIME handling to app storage or any SAF folder (with optional metronome, count-in and a maximum recording duration; a metronome enabled by the count-in stops when recording ends). Polyphony is configurable from 8 to 128 voices; the buffer can be Minimum (one burst), Auto (two bursts) or 64/128/256 frames, with automatic fallback if the device reports dropouts. MIDI recordings play in-app with the loaded instrument; audio recordings open in the default media player. **UI 2.0** adds Studio and Live modes, a configurable Perform dashboard, Material You and 22 theme options, light/dark variants, saved custom themes with JSON import/export, five keyboard skins, adjustable density/text size, Sans/Serif/Mono typography, accessible knobs/faders with TalkBack actions and haptic key feedback. Background audio is kept alive by a mediaPlayback foreground service plus a partial wake lock, so MIDI and the audio engine remain available with the screen off (can be disabled in Settings). Install with `adb install -r sfz-player-1.13.0.apk` on Android 8.0+.

The release APK is signed with the included demo keystore. Replace the keystore before production distribution.
