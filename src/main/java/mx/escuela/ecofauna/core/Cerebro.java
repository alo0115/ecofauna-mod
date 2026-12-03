package mx.escuela.ecofauna.core;

import mx.escuela.ecofauna.core.Modelo.Accion;
import mx.escuela.ecofauna.core.Modelo.Decision;

import java.util.List;

/** Reglas de decisión (RF-07). Son deterministas: misma entrada, misma salida (RNF-03). */
public class Cerebro {
    private final Config config;

    public Cerebro(Config config) { this.config = config; }

    public Decision esqueleto(boolean adaptativo, boolean hayObjetivo, boolean jugadorElevado,
                              boolean hayCobertura, double riesgoAltura) {
        if (!hayObjetivo) return unica(Accion.PATRULLAR, riesgoAltura, "sin objetivo");
        if (!adaptativo) return unica(Accion.ATACAR, riesgoAltura, "modo estático");
        if (!jugadorElevado || riesgoAltura < config.umbralTactica) {
            return unica(Accion.ATACAR, riesgoAltura, "sin táctica repetida");
        }
        if (hayCobertura) {
            return new Decision(Accion.BUSCAR_COBERTURA,
                    List.of(Accion.BUSCAR_COBERTURA, Accion.REPOSICIONAR, Accion.ACERCARSE),
                    riesgoAltura, "ataques repetidos desde altura");
        }
        return new Decision(Accion.REPOSICIONAR, List.of(Accion.REPOSICIONAR, Accion.ACERCARSE),
                riesgoAltura, "ataques desde altura y no hay cobertura");
    }

    public Decision animal(boolean adaptativo, boolean hayZonaSegura, double riesgoZona) {
        if (!adaptativo) return unica(Accion.PASTAR, riesgoZona, "modo estático");
        if (riesgoZona >= config.umbralMigracion) {
            if (hayZonaSegura) {
                return new Decision(Accion.MIGRAR, List.of(Accion.MIGRAR, Accion.CAUTELA),
                        riesgoZona, "caza frecuente en la zona");
            }
            return unica(Accion.HUIR, riesgoZona, "peligro alto sin zona segura");
        }
        if (riesgoZona >= config.umbralCautela) return unica(Accion.CAUTELA, riesgoZona, "caza reciente");
        return unica(Accion.PASTAR, riesgoZona, "zona tranquila");
    }

    private static Decision unica(Accion a, double riesgo, String motivo) {
        return new Decision(a, List.of(a), riesgo, motivo);
    }
}
