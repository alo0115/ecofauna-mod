package mx.escuela.ecofauna.core;

import mx.escuela.ecofauna.core.Modelo.Evento;
import mx.escuela.ecofauna.core.Modelo.TipoEvento;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Memoria limitada con olvido gradual (RF-02, RF-03). */
public class Memoria {
    private final List<Evento> eventos = new ArrayList<>();
    private final int limite;
    private final Config config;

    public Memoria(int limite, Config config) {
        this.limite = Math.max(1, limite);
        this.config = config;
    }

    /** Guarda el evento si es válido. Si se llena, elimina el recuerdo con menor peso. */
    public boolean registrar(Evento e) {
        if (e == null || e.tipo() == null || Double.isNaN(e.intensidad()) || e.intensidad() <= 0) return false;
        Evento limpio = new Evento(e.tipo(), e.x(), e.y(), e.z(), e.tick(), Math.min(1.0, e.intensidad()));
        olvidar(e.tick());
        eventos.add(limpio);
        if (eventos.size() > limite) {
            eventos.remove(eventos.stream()
                    .min(Comparator.comparingDouble((Evento ev) -> peso(ev, e.tick())))
                    .orElseThrow());
        }
        return true;
    }

    /** peso = intensidad x factor de antigüedad (decae a la mitad cada vida media). */
    public double peso(Evento e, long ahora) {
        long edad = Math.max(0, ahora - e.tick());
        return e.intensidad() * Math.pow(0.5, (double) edad / Math.max(1, config.vidaMediaTicks));
    }

    public void olvidar(long ahora) {
        eventos.removeIf(e -> peso(e, ahora) < config.pesoMinimo);
    }

    /** riesgo = suma de pesos (la frecuencia es el número de sumandos), limitado de 0 a 1. */
    public double riesgo(long ahora, TipoEvento tipo) {
        olvidar(ahora);
        double suma = eventos.stream().filter(e -> e.tipo() == tipo).mapToDouble(e -> peso(e, ahora)).sum();
        return Math.min(1.0, suma / config.saturacionRiesgo);
    }

    public List<Evento> recuerdos() { return List.copyOf(eventos); }

    public void limpiar() { eventos.clear(); }
}
