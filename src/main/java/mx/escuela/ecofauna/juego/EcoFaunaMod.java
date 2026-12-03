package mx.escuela.ecofauna.juego;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import mx.escuela.ecofauna.core.Config;
import mx.escuela.ecofauna.core.Modelo.TipoEvento;
import mx.escuela.ecofauna.mixin.MobAccessor;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.monster.AbstractSkeleton;
import net.minecraft.world.entity.projectile.Projectile;

/** Punto de entrada: percepción de eventos, registro de la IA y comandos. */
public class EcoFaunaMod implements ModInitializer {
    private Gestor gestor;

    @Override
    public void onInitialize() {
        gestor = new Gestor(Config.cargar(FabricLoader.getInstance().getConfigDir().resolve("ecofauna.json")));

        ServerEntityEvents.ENTITY_LOAD.register((entidad, nivel) -> {
            if (entidad instanceof AbstractSkeleton esqueleto) {
                ((MobAccessor) esqueleto).ecofauna$goalSelector()
                        .addGoal(2, new MetaEsqueleto(esqueleto, gestor));
            } else if (esFauna(entidad)) {
                Animal animal = (Animal) entidad;
                ((MobAccessor) animal).ecofauna$goalSelector().addGoal(2, new MetaAnimal(animal, gestor));
            }
        });
        ServerEntityEvents.ENTITY_UNLOAD.register((entidad, nivel) -> gestor.olvidarCriatura(entidad.getUUID()));

        // RF-01: percepción de daño y caza
        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entidad, fuente, cantidad) -> {
            percibirDano(entidad, fuente);
            return true; // EcoFauna solo observa; no cambia el daño
        });
        ServerLivingEntityEvents.AFTER_DEATH.register((entidad, fuente) -> {
            if (esFauna(entidad) && fuente.getEntity() instanceof ServerPlayer
                    && entidad.level() instanceof ServerLevel nivel) {
                gestor.recordarZona(nivel, entidad.blockPosition(), 1.0);
            }
        });

        ServerLifecycleEvents.SERVER_STOPPED.register(servidor -> gestor.reiniciar());

        CommandRegistrationCallback.EVENT.register((dispatcher, registro, entorno) -> dispatcher.register(comandos()));
        Gestor.LOG.info("EcoFauna listo");
    }

    private static boolean esFauna(Object e) {
        return e instanceof Cow || e instanceof Sheep || e instanceof Pig || e instanceof Chicken;
    }

    private void percibirDano(LivingEntity victima, DamageSource fuente) {
        if (!(fuente.getEntity() instanceof ServerPlayer jugador)) return;
        if (victima instanceof AbstractSkeleton esqueleto) {
            boolean desdeAltura = fuente.getDirectEntity() instanceof Projectile
                    && jugador.getY() - esqueleto.getY() >= gestor.config.alturaMinima;
            TipoEvento tipo = desdeAltura ? TipoEvento.DANO_DESDE_ALTURA : TipoEvento.DANO_RECIBIDO;
            // Memoria de grupo: los esqueletos cercanos también se enteran.
            esqueleto.level().getEntitiesOfClass(AbstractSkeleton.class,
                            esqueleto.getBoundingBox().inflate(gestor.config.radioGrupo))
                    .forEach(otro -> gestor.recordar(otro, tipo, jugador.blockPosition(),
                            otro == esqueleto ? 0.8 : 0.4));
        } else if (esFauna(victima) && victima.level() instanceof ServerLevel nivel) {
            gestor.recordar((Animal) victima, TipoEvento.DANO_RECIBIDO, jugador.blockPosition(), 0.6);
            gestor.recordarZona(nivel, victima.blockPosition(), 0.2);
        }
    }

    private LiteralArgumentBuilder<CommandSourceStack> comandos() {
        return Commands.literal("ecofauna")
                .requires(s -> s.hasPermission(2))
                .then(Commands.literal("estado").executes(c -> decir(c.getSource(), gestor.resumen())))
                .then(Commands.literal("reiniciar").executes(c -> {
                    gestor.reiniciar();
                    return decir(c.getSource(), "Memoria y métricas borradas");
                }))
                .then(Commands.literal("adaptativo").executes(c -> {
                    gestor.adaptativo = true;
                    return decir(c.getSource(), "IA adaptativa activada");
                }))
                .then(Commands.literal("estatico").executes(c -> {
                    gestor.adaptativo = false;
                    return decir(c.getSource(), "IA estática (para comparar)");
                }))
                .then(Commands.literal("ollama").executes(c -> {
                    gestor.config.ollamaActivo = !gestor.config.ollamaActivo;
                    return decir(c.getSource(), "Ollama " + (gestor.config.ollamaActivo ? "activado" : "desactivado"));
                }))
                .then(Commands.literal("depurar").executes(c -> {
                    gestor.depurar = !gestor.depurar;
                    if (!gestor.depurar) {
                        gestor.limpiarEtiquetas(c.getSource().getServer());
                    }
                    return decir(c.getSource(), "Depuración " + (gestor.depurar ? "activada" : "desactivada"));
                }));
    }

    private static int decir(CommandSourceStack origen, String texto) {
        origen.sendSuccess(() -> Component.literal("[EcoFauna] " + texto), false);
        return 1;
    }
}
