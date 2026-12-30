# Funciones de Cefit

Inventario del 2026-12-24. Mirarlo antes de programar algo que quizá ya exista; actualizarlo en el mismo commit que cambie una función. Nada personal aquí.

Qué es: app de salud y ejercicio (Android, Kotlin + Compose) que **acompaña y no examina** (norma en `Ce/docs/CEFIT.md`; `WordsTest` la vigila en los tres idiomas). Pestañas: Hoy, Comida, Recetas, Actividad y Cuerpo. En el menú ☰, además: Plan y compra, Tu semana, Sobre ti y Ajustes. **Es la app más personal de la familia** (César, 25-dic-2026): saluda por el nombre y se diseña pensando en eso.

| Función | Dónde | Notas |
|---|---|---|
| Dos versiones: Tranquila (de serie) y Con números; mismos datos | `data/`, `settings.shows(See.X)` | Se cambia arriba en Hoy |
| Lee de Health Connect peso, grasa, pasos, sueño, pulso y ejercicios | `health/` | No escribe nada. Registros crudos por app y una sola fuente por dato |
| Peso con palabras y cinta sin números, mirando cuatro semanas | `think/`, `ui/` | El número, al tocarlo |
| «Hoy no estoy para nada» | `ui/` | Quita sugerencias y avisos hasta mañana |
| Apuntar comida: plato, foto o receta | `ui/` | «Qué llevaba» en vez de calorías |
| Archivos de RENPHO Health y Hevy (.csv) | `files/` | Repetirlos no duplica |
| Libro de recetas, con ingredientes que cambian con las raciones | `ui/RecipeViews.kt`, `think/Ingredients.kt` | Una línea que no se entiende se deja como está |
| Cocinar paso a paso, con lo que toca en cada paso y temporizador | `ui/CookPage.kt`, `think/Cooking.kt`, `notify/CookTimer.kt` | Suena con la app cerrada; recuerda el paso |
| Receta de internet: compartir una página con Cefit | `web/WebRecipes.kt`, `web/Incoming.kt`, `ui/WebRecipePage.kt` | Lee los datos de receta que publica la página |
| Recetas en varios idiomas: se leen en el de la app | `data/Model.kt` (`Recipe.saidIn`), `RecipeStore.teach` | Los idiomas llegan en un .zip de recetas con `teaches: true`, que añade y no reemplaza. Al editar, lo cambiado queda igual en todos |
| Traducir la receta en el propio móvil (ML Kit) | `web/Translator.kt` | Baja cada idioma una vez. Si una línea pierde un número, se queda en el original |
| Plan de los próximos días y lista de la compra | `ui/PlanPage.kt`, `think/Planning.kt` | «Enviar» la comparte con casillas `- [ ]` (Cenotes) |
| Tu semana: solo lo que se hizo | `think/WeekReview.kt`, `ui/ReviewPage.kt` | Sin subidas de peso ni lo que faltó. Se puede compartir |
| Relaciones entre datos (gimnasio, pasos, sueño, pulso) | `think/Relations.kt` | Últimos 120 días, 10 por lado como mínimo; se calla si puede ser casualidad |
| Hevy con clave propia (Hevy Pro) | `hevy/` | Solo lee. Clave cifrada y fuera del registro. También trae qué músculos trabaja cada ejercicio |
| Actividad: mes con los días de ejercicio, semanas por zonas de pulso, músculos de las 8 últimas sesiones de gimnasio y lista de todo el ejercicio | `ui/ActivityViews.kt`, `think/Efforts.kt`, `think/Muscles.kt` | Enfocada a la salud: los kilos y las series una a una son cosa de Hevy (decisión de César) |
| Pulso minuto a minuto y calorías de cada sesión | `HealthConnect.efforts`, `HealthSync.efforts`, `BodyData.efforts` | Leído sesión a sesión, nunca del resumen del día. Las 200 más nuevas en cada lectura hasta tenerlas todas; los 3 últimos días, siempre |
| Qué calorías se enseñan | `Efforts.kcal`, `Efforts.spent` | Primero las de la app que apuntó la sesión (en las de Hevy, las que su app deja en Health Connect), luego las del reloj. Si son menos de 1,5 veces lo que se gasta en reposo, no se creen: las calcula Cefit con el tiempo, el peso y lo que gasta esa persona en sus otras sesiones de ese tipo (`Efforts.usual`, la mitad de las 20 últimas creíbles, con 3 como mínimo); sin ellas, con el Compendio de 2011 y, en pesas, las zonas de pulso. Lo dice en la sesión |
| Bloquear Cefit con la huella o el bloqueo del móvil | `Lock.kt`, `LockedPage` y `LockRow` en `ui/ProfilePage.kt`; `security/Unlock` de CeKit | En «Sobre ti», apagado de serie y de cada dispositivo. Vuelve a pedirlo tras un minuto fuera. Tapa la miniatura de apps recientes (antes de Android 13, también las capturas) y vacía el widget |
| Widget «Hoy» con «+» para apuntar | `widget/TodayWidget.kt` | Lo hecho hoy: ejercicio, noche y platos. Nunca el peso ni lo que no hay |
| Al mantener pulsado el icono: Apuntar comida, Plan y compra, Actividad | `res/xml/shortcuts.xml`, `MainActivity` | |
| Pruebas que abren todas las pantallas | `test/.../ui/ScreensTest.kt` | Vacía y con meses de datos, las dos versiones, tres idiomas, letra grande, tableta y dispositivo que solo enseña. Página o ajuste nuevo: añadirlo a sus listas |
| Aviso para permitir las calorías | `AllowCalories` en `ui/ActivityViews.kt` | Solo si falta ese permiso; «Ahora no» lo quita para siempre en ese dispositivo |
| Zonas de pulso (suave, moderado, intenso) | `think/Efforts.kt` | Con la edad: máximo 208 − 0,7 × edad; límites en 64 % y 77 %. Sin cumpleaños no hay zonas |
| Sobre ti: nombre, foto, cumpleaños y altura; saludo en Hoy | `ui/ProfilePage.kt`, `data/Portrait.kt` | Todo opcional. Se ve lo guardado y la caja solo sale al tocar, con «Guardar». La foto es un ajuste más (JPEG pequeño en base64): va en la copia y a los otros dispositivos |
| Guarda todo lo que lee, para siempre, en `body.json`; Health Connect vacío o una app quitada no borran nada aquí | `data/BodyStore.kt` (`BodyData.with`) | Lo corregido o borrado allí sí cambia, desde el primer dato que esa app aún tenga |
| Copia automática: 7 últimos días y una al mes del último año; la tarjeta «Guárdalo bien» de Hoy la ofrece hasta que se enciende o se dice «Ahora no» | CeKit `AutoBackup`, `CefitApp.kt`, `ui/TodayTab.kt` | Los datos no se mezclan entre dispositivos: restaurar sustituye |
| Copia de seguridad, aviso diario, seis diseños, tableta, en/es/de | CeKit y `ui/SettingsScreen.kt` | |
| Otros dispositivos: uno escribe, los demás son espejo de solo lectura; código QR, cifrado de punta a punta, fotos incluidas | `share/Share.kt`, `share/ShareWorker.kt`, `ui/SharePage.kt`; `Box` de CeKit; servidor en `Ce/sync-worker` | Envía a los 4 s de un cambio, al salir y cada hora. El espejo mira al abrir y cada minuto. Dirección y clave en `local.properties` (`SYNC_URL`, `SYNC_APP_KEY`) |

## Parece un fallo y no lo es
- **El widget no enseña nada con el bloqueo puesto**: es a propósito, la pantalla de inicio la ve cualquiera.
- **El widget no se entera de la noche hasta abrir Cefit**: Health Connect solo se lee con la app abierta (salvo en el dispositivo que envía a los otros, si tiene el permiso de leer en segundo plano; sin él ni lo intenta).
- **Una sesión sin pulso o sin calorías**: el reloj no estaba puesto, o su app no las apuntó. En «Tus semanas» sale como «Sin pulso».
- **Las sesiones antiguas van teniendo pulso poco a poco**: se miran 200 en cada lectura.
- **La semana empieza en domingo** con el móvil en inglés de Estados Unidos: sigue al idioma y región.
- **Un número que se escribe se guarda con su botón**: no hay cajas de texto siempre abiertas en Ajustes (César, 25-dic-2026). Lo nuevo sigue esto.
- **En un dispositivo que enseña no hay botones para apuntar, ni «De dónde llegan tus datos»**: es a propósito, se apunta en el que escribe. El diseño y «Tranquila / Con números» sí son de cada uno.
- **Una clave de Hevy puesta en un dispositivo que enseña no se usa** mientras enseña: todo llega del que escribe.
- **Cefit dice menos sueño que Samsung Health**: Samsung suma las siestas (a veces inventadas) al total del día; Cefit solo cuenta la noche.
- **El peso se queda parado en una fecha**: solo se cree a la app de la báscula. Mirar si Renpho tiene la sesión abierta en ese móvil: sin ella no escribe en Health Connect, aunque Samsung Health enseñe pesos más nuevos.
- **Tras restaurar una copia**, lo borrado en Health Connect antes de ese día sigue en Cefit: es para no perder lo que ese móvil nunca tuvo.
- **Relaciones vacías**: con pocos días, o si nada se distingue de la casualidad, no se dice nada.
- **«Tu semana» no habla del peso** si ha subido: es a propósito.
- **«Hoy» y «Tu semana» pueden decir cosas distintas del peso**: la semana mira hasta su domingo.
- **Una receta sale en otro idioma que la app**: no lleva sus palabras en ese idioma (escrita a mano, traída de internet o cambiada después). La lista de la compra se queda en el idioma en que se apuntó.
- **Al volver a cocinar una receta** se sigue por el paso en que se dejó.
- **La app pesa unos 30 MB**: es el traductor; sin él eran 2,5.
- **La traducción suena a máquina** y el título puede salir en inglés: se corrige con el lápiz.
