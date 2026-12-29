package bz.fxcore.core.config;

import bz.fxcore.FXCore;
import com.google.gson.Gson;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Leitura e gravação segura dos arquivos de configuração (JSON). */
public final class ConfigIO {
   private ConfigIO() {
   }

   /**
    * Lê o arquivo. Se o JSON estiver quebrado (vírgula faltando, aspas...) o erro vai para o log e uma cópia
    * "arquivo.corrompido-HORA" é guardada, para que um save posterior com valores padrão não apague o que você escreveu.
    * Retorna null se não conseguiu ler.
    */
   public static <T> T read(File file, Class<T> type, Gson gson) {
      try (BufferedReader reader = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
         return gson.fromJson(reader, type);
      } catch (Exception e) {
         FXCore.LOGGER.error("[FXCore] Não foi possível ler " + file.getName() + ". Usando os valores padrão (cópia do arquivo guardada).", e);
         keepCopy(file);
         return null;
      }
   }

   public static void keepCopy(File file) {
      try {
         Path copy = new File(file.getParentFile(), file.getName() + ".corrompido-" + System.currentTimeMillis()).toPath();
         Files.copy(file.toPath(), copy, StandardCopyOption.REPLACE_EXISTING);
      } catch (IOException e) {
         FXCore.LOGGER.error("[FXCore] Não foi possível copiar " + file.getName(), e);
      }
   }

   /** Grava em arquivo temporário e troca de uma vez, para nunca deixar a config pela metade. */
   public static void write(File file, Object data, Gson gson) {
      try {
         File dir = file.getParentFile();
         if (dir != null && !dir.exists()) {
            dir.mkdirs();
         }

         Path temp = new File(dir, file.getName() + ".tmp").toPath();
         Files.writeString(temp, gson.toJson(data), StandardCharsets.UTF_8);

         try {
            Files.move(temp, file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
         } catch (AtomicMoveNotSupportedException e) {
            Files.move(temp, file.toPath(), StandardCopyOption.REPLACE_EXISTING);
         }
      } catch (IOException e) {
         FXCore.LOGGER.error("[FXCore] Erro ao salvar " + file.getName(), e);
      }
   }
}
