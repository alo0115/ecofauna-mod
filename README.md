# EcoFauna: mod de Minecraft con memoria e IA local

Minecraft Java 1.21.1 · Fabric · Java 21 · Gradle · IntelliJ IDEA · Ollama

## 1. Instalar
1. **JDK 21** (por ejemplo Eclipse Temurin 21).
2. **IntelliJ IDEA** (la versión gratuita sirve). Opcional: plugin *Minecraft Development*.
3. **Ollama** (https://ollama.com). En una terminal:
   ```
   ollama pull llama3.2:3b
   ollama list
   ```
   Si Ollama no está abierto, ejecuta `ollama serve`.

## 2. Abrir el proyecto
1. Descomprime la carpeta (de preferencia en una ruta sin acentos ni espacios).
2. IntelliJ > **Open** > carpeta `ecofauna` > **Trust Project**.
3. Settings > Build, Execution, Deployment > Build Tools > Gradle > **Gradle JVM: 21**.
4. Espera la sincronización. La primera vez descarga Minecraft y tarda varios minutos (requiere internet).

## 3. Comandos de Gradle (terminal de IntelliJ)
En Windows usa `gradlew.bat` o `.\gradlew`; en Mac/Linux `./gradlew`.

| Comando | Para qué |
|---|---|
| `gradlew pruebas` | Prueba la lógica de IA sin abrir el juego |
| `gradlew runClient` | Abre Minecraft con el mod |
| `gradlew build` | Genera el mod en `build/libs/` (usa el `.jar` que no dice `sources`) |

Para instalarlo en tu Minecraft: Fabric Loader 1.21.1 y copia en `mods/` ese `.jar` junto con Fabric API.

## 4. Dependencias y versiones
Todo está en `gradle/libs.versions.toml`. La versión de Gradle está en
`gradle/wrapper/gradle-wrapper.properties` (8.14.3).

Control de versiones sugerido:
```
git init
git add .
git commit -m "Primera versión de EcoFauna"
```

## 5. Estructura
```
src/main/java/mx/escuela/ecofauna/
  core/    Modelo, Config, Memoria, Cerebro (reglas), AsesorOllama   (Java puro)
  juego/   EcoFaunaMod (percepción y comandos), Gestor, MetaEsqueleto, MetaAnimal
  mixin/   MobAccessor
src/test/  PruebasEcoFauna
```
Flujo: evento → percepción → memoria → riesgo → reglas (+ Ollama) → acción → navegación.

### Cómo participa Ollama
Las reglas deciden al instante. Cuando hay más de una acción válida, se consulta a Ollama
en segundo plano y solo puede elegir entre esas opciones. Si falla, el juego sigue con las reglas.
Ollama no se entrena ni aprende: la adaptación viene de la memoria.

## 6. Demostración
Crea un mundo en creativo **con trucos activados**, dificultad distinta de pacífico y de noche
(`/time set night`). Ejecuta `/ecofauna depurar` para ver acción y riesgo sobre cada criatura.

| Caso | Pasos | Resultado esperado |
|---|---|---|
| PT-01 | Sube a una torre de 5+ bloques con muros cercanos abajo, cambia a supervivencia y dispara 2-3 flechas a un esqueleto | Busca cobertura |
| PT-02 | Baja de la torre | Vuelve a atacar |
| PT-03 | Elimina 2 vacas en una misma zona con pasto | Las demás tienen cautela o migran |
| PT-04 | Espera varios minutos sin cazar | Baja el riesgo |
| PT-05 | Repite PT-01 en terreno plano sin cobertura | Cambia de posición o se acerca |

En creativo los mobs no te atacan: usa supervivencia para los esqueletos.

Comandos: `/ecofauna estado | reiniciar | adaptativo | estatico | ollama | depurar`

Para comparar: `reiniciar`, `estatico`, haz la prueba; luego `reiniciar`, `adaptativo` y repite.
Para resultados reproducibles apaga Ollama (`/ecofauna ollama`), porque el momento en que llega
su respuesta varía.

## 7. Configuración
`run/config/ecofauna.json` se crea al primer arranque (límite de recuerdos, umbrales, modelo, etc.).
Reinicia el juego después de editarlo.

## 8. Problemas comunes
- **Error de versión de Java:** revisa que Gradle JVM sea 21.
- **No encuentra una dependencia:** revisa internet y pulsa *Reload Gradle Project*.
- **Ollama sin respuesta:** comprueba `ollama list` y que el modelo coincida con la configuración.
- **El juego va lento:** usa un modelo más pequeño o desactiva Ollama.
- **No aparecen cambios:** `/ecofauna estado` muestra si se registran eventos y decisiones.
