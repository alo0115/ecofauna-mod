package mx.escuela.ecofauna.juego;

import mx.escuela.ecofauna.core.Modelo.Accion;
import mx.escuela.ecofauna.core.Modelo.Decision;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/** Cautela y migración de animales según el riesgo de su zona (RF-05, RF-06). */
public class MetaAnimal extends Goal {
    private static final int[] MUESTRAS_ZONA = {0, -8, 8};

    private final Animal mob;
    private final Gestor gestor;
    private Accion accion;
    private BlockPos destino;
    private long siguiente;
    private int ticks;

    public MetaAnimal(Animal mob, Gestor gestor) {
        this.mob = mob;
        this.gestor = gestor;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        if (!(mob.level() instanceof ServerLevel nivel)) return false;
        long ahora = nivel.getGameTime();
        if (ahora < siguiente) return false;
        siguiente = ahora + gestor.config.intervaloDecisionTicks;

        long inicio = System.nanoTime();
        double riesgo = gestor.riesgoZona(nivel, mob.blockPosition());
        if (riesgo < gestor.config.umbralCautela) {
            gestor.actualizarEtiqueta(mob, Accion.PASTAR, riesgo);
            return false;
        }

        destino = riesgo >= gestor.config.umbralMigracion ? zonaSegura(nivel, riesgo) : null;

        Decision d = gestor.resolver(mob,
                gestor.cerebro.animal(gestor.adaptativo, destino != null, riesgo),
                inicio, gestor.adaptativo ? ParticleTypes.SPLASH : null);
        accion = d.accion();

        // En cautela solo se mueve si el jugador está cerca; si no, sigue pastando.
        if (accion == Accion.CAUTELA) return jugadorCercano() != null;
        return accion == Accion.MIGRAR || accion == Accion.HUIR;
    }

    @Override
    public void start() {
        ticks = 0;
        gestor.adaptaciones++;
        if (accion == Accion.MIGRAR) gestor.migraciones++;
        avanzar();
    }

    @Override
    public boolean canContinueToUse() {
        if (!gestor.adaptativo || ticks >= gestor.config.maxTicksAdaptacion * 2) return false;
        if (accion == Accion.MIGRAR) return destino != null && !mob.blockPosition().closerThan(destino, 4);
        return !mob.getNavigation().isDone();
    }

    @Override
    public boolean requiresUpdateEveryTick() { return true; }

    @Override
    public void tick() {
        ticks++;
        if (accion == Accion.MIGRAR && mob.getNavigation().isDone() && ticks % 10 == 0) avanzar();
    }

    @Override
    public void stop() {
        mob.getNavigation().stop();
        siguiente = mob.level().getGameTime() + gestor.config.enfriamientoTicks;
    }

    private void avanzar() {
        Vec3 paso = null;
        if (accion == Accion.MIGRAR && destino != null) {
            paso = LandRandomPos.getPosTowards(mob, 16, 7, Vec3.atBottomCenterOf(destino));
        } else {
            Player jugador = jugadorCercano();
            if (jugador != null) paso = DefaultRandomPos.getPosAway(mob, 16, 7, jugador.position());
        }
        if (paso == null) {
            gestor.fallosRuta++;
            paso = LandRandomPos.getPos(mob, 10, 5); // respaldo: alejarse a un punto cualquiera
        }
        if (paso != null) {
            mob.getNavigation().moveTo(paso.x, paso.y, paso.z, accion == Accion.CAUTELA ? 1.1 : 1.35);
        }
    }

    private Player jugadorCercano() {
        return mob.level().getNearestPlayer(mob.getX(), mob.getY(), mob.getZ(), 16, true);
    }

    /** Zona vecina cargada, con pasto y con menor riesgo. */
    private BlockPos zonaSegura(ServerLevel nivel, double riesgoActual) {
        int t = gestor.config.tamanoZona;
        BlockPos mejor = null;
        double mejorRiesgo = riesgoActual;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                int cx = mob.getBlockX() + dx * t;
                int cz = mob.getBlockZ() + dz * t;
                BlockPos punto = buscarPastoEnZona(nivel, cx, cz);
                if (punto == null) continue;
                double r = gestor.riesgoZona(nivel, punto);
                if (r < mejorRiesgo) {
                    mejorRiesgo = r;
                    mejor = punto;
                }
            }
        }
        return mejor;
    }

    /** Prueba varios puntos de la zona para no descartarla si un solo bloque tiene agua, piedra o árbol. */
    private BlockPos buscarPastoEnZona(ServerLevel nivel, int cx, int cz) {
        for (int ox : MUESTRAS_ZONA) {
            for (int oz : MUESTRAS_ZONA) {
                int x = cx + ox;
                int z = cz + oz;
                if (!nivel.hasChunk(x >> 4, z >> 4)) continue;
                BlockPos p = new BlockPos(x, nivel.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
                if (nivel.getBlockState(p.below()).is(Blocks.GRASS_BLOCK) && nivel.getFluidState(p).isEmpty()) {
                    return p;
                }
            }
        }
        return null;
    }
}
