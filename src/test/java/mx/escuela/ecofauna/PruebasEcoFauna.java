package mx.escuela.ecofauna;

import com.sun.net.httpserver.HttpServer;
import mx.escuela.ecofauna.core.*;
import mx.escuela.ecofauna.core.Modelo.*;

import java.net.InetSocketAddress;
import java.util.UUID;

/** Escenarios de la lógica de IA (no necesitan Minecraft). */
public class PruebasEcoFauna {
    private static int total, fallas;

    public static void main(String[] args) throws Exception {
        Config c = new Config();
        Cerebro cerebro = new Cerebro(c);

        Memoria m = new Memoria(c.maxRecuerdos, c);
        for (int i = 0; i < 25; i++) m.registrar(evento(TipoEvento.DANO_DESDE_ALTURA, i, 0.8));
        probar("RNF-02 la memoria no supera el límite", m.recuerdos().size() == c.maxRecuerdos);
        probar("Eventos inválidos se descartan", !m.registrar(evento(null, 30, 1)) && !m.registrar(evento(TipoEvento.CAZA, 30, 0)));
        m.limpiar();
        probar("RF-08 limpiar memoria", m.recuerdos().isEmpty());

        m.registrar(evento(TipoEvento.DANO_DESDE_ALTURA, 0, 0.8));
        probar("Un solo ataque no cambia la táctica",
                cerebro.esqueleto(true, true, true, true, m.riesgo(0, TipoEvento.DANO_DESDE_ALTURA)).accion() == Accion.ATACAR);
        m.registrar(evento(TipoEvento.DANO_DESDE_ALTURA, 20, 0.8));
        double r = m.riesgo(20, TipoEvento.DANO_DESDE_ALTURA);
        probar("PT-01 busca cobertura", cerebro.esqueleto(true, true, true, true, r).accion() == Accion.BUSCAR_COBERTURA);
        probar("PT-02 jugador baja: vuelve a atacar", cerebro.esqueleto(true, true, false, true, r).accion() == Accion.ATACAR);
        probar("PT-05 sin cobertura: se reposiciona", cerebro.esqueleto(true, true, true, false, r).accion() == Accion.REPOSICIONAR);
        probar("Modo estático no se adapta", cerebro.esqueleto(false, true, true, true, r).accion() == Accion.ATACAR);

        Memoria zona = new Memoria(c.maxRecuerdosZona, c);
        zona.registrar(evento(TipoEvento.CAZA, 0, 1));
        probar("PT-03 una caza: cautela", cerebro.animal(true, true, zona.riesgo(0, TipoEvento.CAZA)).accion() == Accion.CAUTELA);
        zona.registrar(evento(TipoEvento.CAZA, 10, 1));
        probar("PT-03 caza repetida: migra", cerebro.animal(true, true, zona.riesgo(10, TipoEvento.CAZA)).accion() == Accion.MIGRAR);
        probar("PT-05 sin zona segura: huye", cerebro.animal(true, false, zona.riesgo(10, TipoEvento.CAZA)).accion() == Accion.HUIR);
        probar("PT-04 el riesgo desaparece con el tiempo", zona.riesgo(c.vidaMediaTicks * 10L, TipoEvento.CAZA) == 0);

        Decision d = cerebro.animal(true, true, 0.8);
        probar("RNF-03 misma entrada, misma decisión", d.equals(cerebro.animal(true, true, 0.8)));

        // Ollama simulado: no requiere tener Ollama instalado.
        HttpServer falso = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        falso.createContext("/api/generate", x -> {
            byte[] b = "{\"response\":\"{\\\"accion\\\":\\\"CAUTELA\\\"}\",\"done\":true}".getBytes();
            x.sendResponseHeaders(200, b.length);
            x.getResponseBody().write(b);
            x.close();
        });
        falso.start();
        c.ollamaUrl = "http://127.0.0.1:" + falso.getAddress().getPort();
        AsesorOllama asesor = new AsesorOllama(c);
        probar("Ollama: se interpreta la respuesta", asesor.consultar("vaca", d).get().orElse(null) == Accion.CAUTELA);
        UUID id = UUID.randomUUID();
        probar("Ollama: no bloquea, primero responden las reglas", asesor.asesorar(id, "vaca", d, 0).accion() == Accion.MIGRAR);
        Thread.sleep(1500);
        probar("Ollama: después se aplica su elección", asesor.asesorar(id, "vaca", d, 1).accion() == Accion.CAUTELA);
        Decision soloAtaque = new Cerebro(c).esqueleto(true, true, true, true, 0.8);
        probar("Ollama: rechaza acciones no permitidas", asesor.consultar("esqueleto", soloAtaque).get().isEmpty());
        falso.stop(0);
        AsesorOllama apagado = new AsesorOllama(c);
        apagado.asesorar(id, "vaca", d, 0);
        Thread.sleep(2500);
        probar("Ollama apagado: se usan las reglas", apagado.asesorar(id, "vaca", d, 500).accion() == Accion.MIGRAR);

        System.out.println((total - fallas) + "/" + total + " pruebas correctas");
        if (fallas > 0) System.exit(1);
    }

    private static Evento evento(TipoEvento t, long tick, double intensidad) {
        return new Evento(t, 0, 64, 0, tick, intensidad);
    }

    private static void probar(String nombre, boolean ok) {
        total++;
        if (!ok) fallas++;
        System.out.println((ok ? "OK    " : "FALLA ") + nombre);
    }
}
