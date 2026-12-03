package mx.escuela.ecofauna.juego;

import mx.escuela.ecofauna.core.AsesorOllama;
import mx.escuela.ecofauna.core.Cerebro;
import mx.escuela.ecofauna.core.Config;
import mx.escuela.ecofauna.core.Memoria;
import mx.escuela.ecofauna.core.Modelo.Accion;
import mx.escuela.ecofauna.core.Modelo.Decision;
import mx.escuela.ecofauna.core.Modelo.Evento;
import mx.escuela.ecofauna.core.Modelo.TipoEvento;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Estado de la IA durante la partida. Solo se usa desde el hilo del servidor. */
public class Gestor {
    public static final Logger LOG = LoggerFactory.getLogger("EcoFauna");

    public final Config config;
    public final Cerebro cerebro;
    public final AsesorOllama ollama;
    private final Map<UUID, Memoria> criaturas = new HashMap<>();
    private final Map<String, Memoria> zonas = new HashMap<>();
    private final Set<UUID> etiquetados = new HashSet<>();

    public boolean adaptativo = true;
    public boolean depurar = false;

    // Métricas para la evaluación
    public long eventos, decisiones, adaptaciones, migraciones, fallosRuta, nanosDecision;

    public Gestor(Config config) {
        this.config = config;
        this.cerebro = new Cerebro(config);
        this.ollama = new AsesorOllama(config);
    }

    public Memoria memoria(UUID id) {
        return criaturas.computeIfAbsent(id, k -> new Memoria(config.maxRecuerdos, config));
    }

    public String claveZona(ServerLevel nivel, BlockPos pos) {
        return nivel.dimension().location() + ":" + Math.floorDiv(pos.getX(), config.tamanoZona)
                + ":" + Math.floorDiv(pos.getZ(), config.tamanoZona);
    }

    public double riesgoZona(ServerLevel nivel, BlockPos pos) {
        Memoria m = zonas.get(claveZona(nivel, pos));
        return m == null ? 0 : m.riesgo(nivel.getGameTime(), TipoEvento.CAZA);
    }

    public void recordar(Mob mob, TipoEvento tipo, BlockPos pos, double intensidad) {
        Evento e = new Evento(tipo, pos.getX(), pos.getY(), pos.getZ(), mob.level().getGameTime(), intensidad);
        if (memoria(mob.getUUID()).registrar(e)) {
            eventos++;
            if (depurar) LOG.info("Evento {} en {} para {}", tipo, pos.toShortString(), mob.getUUID());
        }
    }

    public void recordarZona(ServerLevel nivel, BlockPos pos, double intensidad) {
        zonas.computeIfAbsent(claveZona(nivel, pos), k -> new Memoria(config.maxRecuerdosZona, config))
                .registrar(new Evento(TipoEvento.CAZA, pos.getX(), pos.getY(), pos.getZ(),
                        nivel.getGameTime(), intensidad));
        eventos++;
    }

    /** Actualiza el nombre flotante de depuración sin sobrescribir etiquetas puestas por el jugador. */
    public void actualizarEtiqueta(Mob mob, Accion accion, double riesgo) {
        if (!depurar) return;
        UUID id = mob.getUUID();
        if (mob.hasCustomName() && !etiquetados.contains(id)) return;
        etiquetados.add(id);
        mob.setCustomName(Component.literal(String.format("%s %.2f", accion, riesgo)));
        mob.setCustomNameVisible(true);
    }

    /** Limpia únicamente las etiquetas de depuración colocadas por EcoFauna en todas las dimensiones. */
    public void limpiarEtiquetas(MinecraftServer servidor) {
        for (ServerLevel nivel : servidor.getAllLevels()) {
            for (Entity e : nivel.getAllEntities()) {
                if (etiquetados.remove(e.getUUID())) {
                    e.setCustomName(null);
                    e.setCustomNameVisible(false);
                }
            }
        }
        etiquetados.clear();
    }

    /** Aplica Ollama (si procede), registra métricas y muestra señales en el mundo (RNF-04). */
    public Decision resolver(Mob mob, Decision reglas, long inicioNanos, ParticleOptions senal) {
        Decision d = ollama.asesorar(mob.getUUID(), mob.getType().getDescription().getString(),
                reglas, mob.level().getGameTime());
        decisiones++;
        nanosDecision += System.nanoTime() - inicioNanos;
        if (depurar) {
            actualizarEtiqueta(mob, d.accion(), d.riesgo());
            LOG.info("{} -> {} (riesgo {}, {})", mob.getUUID(), d.accion(),
                    String.format("%.2f", d.riesgo()), d.motivo());
        }
        if (senal != null && mob.level() instanceof ServerLevel nivel) {
            nivel.sendParticles(senal, mob.getX(), mob.getY() + mob.getBbHeight() + 0.3, mob.getZ(),
                    4, 0.2, 0.1, 0.2, 0.0);
        }
        return d;
    }

    public void olvidarCriatura(UUID id) {
        criaturas.remove(id);
        ollama.olvidar(id);
        etiquetados.remove(id);
    }

    /** RF-08 */
    public void reiniciar() {
        criaturas.clear();
        zonas.clear();
        etiquetados.clear();
        ollama.limpiar();
        eventos = decisiones = adaptaciones = migraciones = fallosRuta = nanosDecision = 0;
    }

    public String resumen() {
        double ms = decisiones == 0 ? 0 : nanosDecision / 1e6 / decisiones;
        return String.format("modo=%s | eventos=%d | decisiones=%d | adaptaciones=%d | migraciones=%d | "
                        + "sin ruta=%d | ms por decisión=%.3f | Ollama: %s",
                adaptativo ? "adaptativo" : "estático", eventos, decisiones, adaptaciones, migraciones,
                fallosRuta, ms, ollama.estado());
    }
}
