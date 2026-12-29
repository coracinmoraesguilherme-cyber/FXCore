package bz.fxcore.modules.build.particles;

import bz.fxcore.FXCore;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.File;
import java.io.FileReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ParticleShapeJson {
   public String name;
   public List<List<Double>> points;
   public List<List<List<Double>>> frames;
   private static final Map<String, ParticleShapeJson> SHAPES = new HashMap<>();
   private static final Gson GSON = new GsonBuilder().create();

   public static void loadShapes(Path configDir) {
      SHAPES.clear();
      Path shapeDir = configDir.resolve("fxcore/particles/shapes");

      try {
         if (!Files.exists(shapeDir)) {
            Files.createDirectories(shapeDir);
            return;
         }

         File[] files = shapeDir.toFile().listFiles((dir, name) -> name.endsWith(".json"));
         if (files != null) {
            for (File file : files) {
               try (FileReader reader = new FileReader(file)) {
                  ParticleShapeJson shape = (ParticleShapeJson)GSON.fromJson(reader, ParticleShapeJson.class);
                  if (shape != null && shape.name != null) {
                     SHAPES.put(shape.name.toLowerCase(), shape);
                  }
               } catch (Exception e) {
                  FXCore.LOGGER.error("[FXCore] Erro ao ler forma JSON: " + file.getName(), e);
               }
            }
         }

         FXCore.LOGGER.info("[FXCore] Carregadas " + SHAPES.size() + " formas JSON com sucesso!");
      } catch (Exception e) {
         FXCore.LOGGER.error("[FXCore] Erro inesperado", e);
      }
   }

   public static ParticleShapeJson get(String name) {
      return SHAPES.get(name.toLowerCase());
   }
}
