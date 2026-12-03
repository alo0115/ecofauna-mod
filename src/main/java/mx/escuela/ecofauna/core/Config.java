package mx.escuela.ecofauna.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Parámetros editables en config/ecofauna.json sin tocar el código (RNF-05). */
public class Config {
    // Memoria (RNF-02)
    public int maxRecuerdos = 10;
    public int maxRecuerdosZona = 20;
    public int vidaMediaTicks = 2400;        // 20 ticks = 1 s; cada 2 min el recuerdo pesa la mitad
    public double pesoMinimo = 0.05;
    public double saturacionRiesgo = 3.0;

    // Umbrales de decisión
    public double umbralTactica = 0.45;      // esqueletos: unos 2 flechazos desde altura
    public double umbralCautela = 0.30;      // animales: 1 caza
    public double umbralMigracion = 0.60;    // animales: 2 cazas
    public int alturaMinima = 3;
    public int tamanoZona = 32;
    public int radioGrupo = 12;

    // Ritmo
    public int intervaloDecisionTicks = 20;
    public int maxTicksAdaptacion = 100;
    public int enfriamientoTicks = 60;

    // Ollama (IA local)
    public boolean ollamaActivo = true;
    public String ollamaUrl = "http://localhost:11434";
    public String ollamaModelo = "llama3.2:3b";
    public int ollamaTimeoutSegundos = 30;
    public int ollamaEsperaTicks = 100;      // mínimo entre consultas por criatura

    public static Config cargar(Path archivo) {
        Gson gson = new GsonBuilder().setPrettyPrinting().create();
        try {
            if (Files.exists(archivo)) {
                Config leida = gson.fromJson(Files.readString(archivo, StandardCharsets.UTF_8), Config.class);
                if (leida != null) return leida;
            } else {
                Files.createDirectories(archivo.toAbsolutePath().getParent());
                Files.writeString(archivo, gson.toJson(new Config()), StandardCharsets.UTF_8);
            }
        } catch (IOException | RuntimeException e) {
            System.err.println("[EcoFauna] No se pudo leer la configuración, se usan valores base: " + e.getMessage());
        }
        return new Config();
    }
}
