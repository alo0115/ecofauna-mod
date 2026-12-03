package mx.escuela.ecofauna.juego;

import mx.escuela.ecofauna.core.Modelo.Accion;
import mx.escuela.ecofauna.core.Modelo.Decision;
import mx.escuela.ecofauna.core.Modelo.TipoEvento;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.pathfinder.Path;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;

/** Adaptación de esqueletos ante ataques desde altura (RF-04). */
public class MetaEsqueleto extends Goal {
    private final AbstractSkeleton mob;
    private final Gestor gestor;
    private Accion accion;
    private Path ruta;
    private long siguiente;
    private int ticks;

    public MetaEsqueleto(AbstractSkeleton mob, Gestor gestor) {
        this.mob = mob;
        this.gestor = gestor;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        long ahora = mob.level().getGameTime();
        if (ahora < siguiente) return false;
        siguiente = ahora + gestor.config.intervaloDecisionTicks;

        double riesgo = gestor.memoria(mob.getUUID()).riesgo(ahora, TipoEvento.DANO_DESDE_ALTURA);
        LivingEntity objetivo = mob.getTarget();
        if (objetivo == null || !objetivo.isAlive()) {
            gestor.actualizarEtiqueta(mob, Accion.PATRULLAR, riesgo);
            return false;
        }

        long inicio = System.nanoTime();
        boolean elevado = objetivo.getY() - mob.getY() >= gestor.config.alturaMinima;
        // La búsqueda de cobertura es costosa: solo se hace si de verdad hace falta.
        Path cobertura = gestor.adaptativo && elevado && riesgo >= gestor.config.umbralTactica
                ? buscarCobertura(objetivo) : null;

        Decision reglas = gestor.cerebro.esqueleto(gestor.adaptativo, true, elevado, cobertura != null, riesgo);
        Decision d = gestor.resolver(mob, reglas, inicio,
                reglas.accion() == Accion.ATACAR ? null : ParticleTypes.SMOKE);
        accion = d.accion();

        ruta = switch (accion) {
            case BUSCAR_COBERTURA -> cobertura;
            case REPOSICIONAR -> rutaAlternativa();
            case ACERCARSE -> mob.getNavigation().createPath(objetivo, 1);
            default -> null;
        };
        boolean quiereAdaptarse = accion != Accion.ATACAR && accion != Accion.PATRULLAR;
        if (quiereAdaptarse && ruta == null) {
            gestor.fallosRuta++;      // PT-05: respaldo
            ruta = rutaAlternativa(); // si tampoco hay, sigue con su ataque normal
        }
        return quiereAdaptarse && ruta != null;
    }

    @Override
    public void start() {
        ticks = 0;
        gestor.adaptaciones++;
        mob.stopUsingItem();
        mob.getNavigation().moveTo(ruta, 1.25);
    }

    @Override
    public boolean canContinueToUse() {
        LivingEntity objetivo = mob.getTarget();
        // PT-02: no permanece escondido indefinidamente.
        if (!gestor.adaptativo || objetivo == null || !objetivo.isAlive()
                || ticks >= gestor.config.maxTicksAdaptacion
                || objetivo.getY() - mob.getY() < 1) {
            return false;
        }
        // En REPOSICIONAR o ACERCARSE vuelve a atacar en cuanto llega a su destino.
        if (accion != Accion.BUSCAR_COBERTURA && mob.getNavigation().isDone()) {
            return false;
        }
        return true;
    }

    @Override
    public boolean requiresUpdateEveryTick() { return true; }

    @Override
    public void tick() { ticks++; }

    @Override
    public void stop() {
        mob.getNavigation().stop();
        siguiente = mob.level().getGameTime() + gestor.config.enfriamientoTicks;
    }

    private Path rutaAlternativa() {
        Vec3 destino = LandRandomPos.getPos(mob, 10, 5);
        if (destino == null) return null;
        Path p = mob.getNavigation().createPath(BlockPos.containing(destino), 0);
        return p != null && p.canReach() ? p : null;
    }

    /** Busca un punto cercano y alcanzable que el jugador no pueda ver. */
    private Path buscarCobertura(LivingEntity objetivo) {
        BlockPos base = mob.blockPosition();
        List<BlockPos> candidatos = new ArrayList<>();
        for (int dx = -10; dx <= 10; dx += 2) {
            for (int dz = -10; dz <= 10; dz += 2) {
                for (int dy = -2; dy <= 2; dy++) {
                    BlockPos p = base.offset(dx, dy, dz);
                    if (transitable(p) && oculto(objetivo, p)) candidatos.add(p);
                }
            }
        }
        candidatos.sort(Comparator.comparingDouble(base::distSqr));
        for (int i = 0; i < Math.min(5, candidatos.size()); i++) {
            Path ruta = mob.getNavigation().createPath(candidatos.get(i), 0);
            if (ruta != null && ruta.canReach()) return ruta;
        }
        return null;
    }

    private boolean transitable(BlockPos p) {
        var nivel = mob.level();
        return !nivel.getBlockState(p.below()).getCollisionShape(nivel, p.below()).isEmpty()
                && nivel.getBlockState(p).getCollisionShape(nivel, p).isEmpty()
                && nivel.getBlockState(p.above()).getCollisionShape(nivel, p.above()).isEmpty()
                && nivel.getFluidState(p).isEmpty();
    }

    private boolean oculto(LivingEntity objetivo, BlockPos p) {
        Vec3 ojos = objetivo.getEyePosition();
        for (double altura : new double[] {0.4, 1.6}) {
            Vec3 punto = new Vec3(p.getX() + 0.5, p.getY() + altura, p.getZ() + 0.5);
            HitResult r = mob.level().clip(new ClipContext(ojos, punto,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mob));
            if (r.getType() == HitResult.Type.MISS) return false;
        }
        return true;
    }
}
