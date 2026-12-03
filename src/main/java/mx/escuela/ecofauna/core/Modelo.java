package mx.escuela.ecofauna.core;

import java.util.List;

/** Tipos de datos de EcoFauna. No depende de Minecraft. */
public final class Modelo {
    private Modelo() {}

    public enum TipoEvento { DANO_RECIBIDO, DANO_DESDE_ALTURA, JUGADOR_VISTO, CAZA, ZONA_PELIGROSA }

    /** Estados / acciones de la máquina de estados finitos. */
    public enum Accion { PATRULLAR, ATACAR, BUSCAR_COBERTURA, REPOSICIONAR, ACERCARSE, PASTAR, CAUTELA, MIGRAR, HUIR }

    /** Un recuerdo: qué ocurrió, dónde, cuándo (tick del juego) y cuánto peligro (0 a 1). */
    public record Evento(TipoEvento tipo, int x, int y, int z, long tick, double intensidad) {}

    /** Resultado de decidir: acción por reglas, opciones válidas, riesgo y motivo. */
    public record Decision(Accion accion, List<Accion> permitidas, double riesgo, String motivo) {
        public Decision conAccion(Accion nueva, String nuevoMotivo) {
            return new Decision(nueva, permitidas, riesgo, nuevoMotivo);
        }
    }
}
