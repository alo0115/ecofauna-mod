package mx.escuela.ecofauna.core;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import mx.escuela.ecofauna.core.Modelo.Accion;
import mx.escuela.ecofauna.core.Modelo.Decision;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Consulta a Ollama (IA local) SIN detener el juego. Las reglas deciden al instante; Ollama
 * solo puede elegir entre las acciones permitidas y su respuesta se usa en la siguiente decisión.
 * Si Ollama está apagado, tarda o contesta mal, se mantiene la acción de las reglas.
 */
public class AsesorOllama {
    private record Consejo(Accion accion, long recibidoMs) {}
    private static final long VIGENCIA_MS = 15_000;

    private final Config config;
    private final HttpClient http = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(2)).build();
    private final Map<UUID, Consejo> consejos = new ConcurrentHashMap<>();
    private final Map<UUID, Long> ultimaConsulta = new ConcurrentHashMap<>();
    private final AtomicBoolean ocupado = new AtomicBoolean();
    private volatile String estado = "sin consultas todavía";

    public AsesorOllama(Config config) { this.config = config; }

    /** Devuelve la decisión final y, si conviene, lanza una consulta en segundo plano. */
    public Decision asesorar(UUID id, String criatura, Decision reglas, long tick) {
        if (!config.ollamaActivo || reglas.permitidas().size() < 2) return reglas;

        Long ultima = ultimaConsulta.get(id);
        if ((ultima == null || tick - ultima >= config.ollamaEsperaTicks || tick < ultima)
                && ocupado.compareAndSet(false, true)) {
            ultimaConsulta.put(id, tick);
            consultar(criatura, reglas).whenComplete((accion, error) -> {
                if (error == null && accion.isPresent()) {
                    consejos.put(id, new Consejo(accion.get(), System.currentTimeMillis()));
                    estado = "última respuesta: " + accion.get();
                } else {
                    estado = "sin respuesta válida" + (error == null ? "" : ": " + error.getMessage());
                }
                ocupado.set(false);
            });
        }

        Consejo c = consejos.get(id);
        if (c != null && System.currentTimeMillis() - c.recibidoMs() <= VIGENCIA_MS
                && reglas.permitidas().contains(c.accion())) {
            return reglas.conAccion(c.accion(), reglas.motivo() + " (elegida por Ollama)");
        }
        return reglas;
    }

    /** Petición a POST /api/generate con salida JSON estructurada. */
    public CompletableFuture<Optional<Accion>> consultar(String criatura, Decision d) {
        try {
            HttpRequest peticion = HttpRequest.newBuilder(URI.create(config.ollamaUrl + "/api/generate"))
                    .timeout(Duration.ofSeconds(config.ollamaTimeoutSegundos))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(cuerpo(criatura, d)))
                    .build();
            return http.sendAsync(peticion, HttpResponse.BodyHandlers.ofString())
                    .thenApply(r -> r.statusCode() == 200 ? interpretar(r.body(), d) : Optional.<Accion>empty());
        } catch (RuntimeException e) {
            return CompletableFuture.failedFuture(e);
        }
    }

    String cuerpo(String criatura, Decision d) {
        JsonArray opciones = new JsonArray();
        d.permitidas().forEach(a -> opciones.add(a.name()));

        JsonObject accion = new JsonObject();
        accion.addProperty("type", "string");
        accion.add("enum", opciones);
        JsonObject propiedades = new JsonObject();
        propiedades.add("accion", accion);
        JsonArray requeridos = new JsonArray();
        requeridos.add("accion");
        JsonObject formato = new JsonObject();
        formato.addProperty("type", "object");
        formato.add("properties", propiedades);
        formato.add("required", requeridos);

        JsonObject opcionesModelo = new JsonObject();
        opcionesModelo.addProperty("temperature", 0);
        opcionesModelo.addProperty("seed", 42);

        JsonObject cuerpo = new JsonObject();
        cuerpo.addProperty("model", config.ollamaModelo);
        cuerpo.addProperty("system", "Controlas una criatura de un videojuego. Responde solo en JSON.");
        cuerpo.addProperty("prompt", String.format(java.util.Locale.ROOT,
                "Criatura: %s. Situación: %s. Riesgo: %.2f (0 a 1). Acción sugerida: %s. Elige una acción de: %s.",
                criatura, d.motivo(), d.riesgo(), d.accion(), d.permitidas()));
        cuerpo.add("format", formato);
        cuerpo.add("options", opcionesModelo);
        cuerpo.addProperty("stream", false);
        cuerpo.addProperty("keep_alive", "10m");
        return new Gson().toJson(cuerpo);
    }

    static Optional<Accion> interpretar(String respuesta, Decision d) {
        try {
            String texto = JsonParser.parseString(respuesta).getAsJsonObject().get("response").getAsString();
            Accion a = Accion.valueOf(JsonParser.parseString(texto).getAsJsonObject().get("accion").getAsString());
            return d.permitidas().contains(a) ? Optional.of(a) : Optional.empty();
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    public String estado() { return config.ollamaActivo ? estado : "desactivado"; }

    public void olvidar(UUID id) {
        consejos.remove(id);
        ultimaConsulta.remove(id);
    }

    public void limpiar() {
        consejos.clear();
        ultimaConsulta.clear();
    }
}
