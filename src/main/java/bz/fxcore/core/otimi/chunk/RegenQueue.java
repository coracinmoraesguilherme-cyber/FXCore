package bz.fxcore.core.otimi.chunk;

import bz.fxcore.FXCore;
import bz.fxcore.core.config.ConfigIO;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/**
 * Fila de regeneração de chunks. O Minecraft não permite regerar uma chunk que está carregada com segurança, então
 * o pedido fica salvo em config/fxcore/regen_queue.json e é aplicado com o mundo FECHADO (ao parar o servidor ou antes de
 * ele abrir): os dados da chunk são apagados dos arquivos de região e o próprio gerador do mundo cria uma chunk
 * nova, com terreno, estruturas e decoração, na próxima vez que ela for carregada.
 */
@EventBusSubscriber(modid = "fxcore")
public class RegenQueue {
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
   private static final File FILE = new File("config/fxcore/regen_queue.json");
   private static final Type LIST_TYPE = new TypeToken<List<RegenQueue.Entry>>() {
   }.getType();
   private static final List<RegenQueue.Entry> QUEUE = new ArrayList<>();
   private static boolean loaded = false;

   public static class Entry {
      public String dimension;
      public int x;
      public int z;
      public String requestedBy;
      public long requestedAt;
   }

   private static synchronized void ensureLoaded() {
      if (!loaded) {
         loaded = true;
         if (FILE.exists()) {
            List<RegenQueue.Entry> read = readList();
            if (read != null) {
               QUEUE.addAll(read);
            } else {
               ConfigIO.keepCopy(FILE);
            }
         }
      }
   }

   private static List<RegenQueue.Entry> readList() {
      try (java.io.BufferedReader reader = Files.newBufferedReader(FILE.toPath(), java.nio.charset.StandardCharsets.UTF_8)) {
         List<RegenQueue.Entry> list = GSON.fromJson(reader, LIST_TYPE);
         return list != null ? list : new ArrayList<>();
      } catch (Exception e) {
         FXCore.LOGGER.error("[FXCore] Não foi possível ler a fila de regeneração", e);
         return null;
      }
   }

   private static synchronized void save() {
      ConfigIO.write(FILE, QUEUE, GSON);
   }

   public static synchronized boolean contains(String dimension, int x, int z) {
      ensureLoaded();
      return QUEUE.stream().anyMatch(e -> e.dimension.equals(dimension) && e.x == x && e.z == z);
   }

   public static synchronized boolean add(String dimension, int x, int z, String requestedBy) {
      ensureLoaded();
      if (contains(dimension, x, z)) {
         return false;
      }

      RegenQueue.Entry entry = new RegenQueue.Entry();
      entry.dimension = dimension;
      entry.x = x;
      entry.z = z;
      entry.requestedBy = requestedBy;
      entry.requestedAt = System.currentTimeMillis();
      QUEUE.add(entry);
      save();
      return true;
   }

   public static synchronized boolean remove(String dimension, int x, int z) {
      ensureLoaded();
      boolean removed = QUEUE.removeIf(e -> e.dimension.equals(dimension) && e.x == x && e.z == z);
      if (removed) {
         save();
      }

      return removed;
   }

   public static synchronized List<RegenQueue.Entry> list() {
      ensureLoaded();
      return new ArrayList<>(QUEUE);
   }

   @SubscribeEvent
   public static void onServerStopped(ServerStoppedEvent event) {
      process(event.getServer());
   }

   // Se o servidor caiu sem passar pelo desligamento normal, a fila é aplicada antes de o mundo abrir.
   @SubscribeEvent
   public static void onServerAboutToStart(ServerAboutToStartEvent event) {
      process(event.getServer());
   }

   private static synchronized void process(MinecraftServer server) {
      ensureLoaded();
      if (QUEUE.isEmpty()) {
         return;
      }

      Path root = server.getWorldPath(LevelResource.ROOT);
      List<RegenQueue.Entry> done = new ArrayList<>();

      for (RegenQueue.Entry entry : QUEUE) {
         try {
            Path dimensionFolder = dimensionFolder(root, entry.dimension);
            boolean any = false;

            for (String folder : new String[]{"region", "entities", "poi"}) {
               any |= eraseChunk(dimensionFolder.resolve(folder), entry.x, entry.z);
            }

            FXCore.LOGGER.info("[FXCore] Regeneração da chunk ({}, {}) em {}: {}", entry.x, entry.z, entry.dimension, any ? "dados apagados" : "nada para apagar");
            done.add(entry);
         } catch (Exception e) {
            FXCore.LOGGER.error("[FXCore] Falha ao regerar a chunk (" + entry.x + ", " + entry.z + ") em " + entry.dimension + " (continua na fila)", e);
         }
      }

      QUEUE.removeAll(done);
      save();
   }

   private static Path dimensionFolder(Path root, String dimension) {
      ResourceLocation id = ResourceLocation.parse(dimension);
      if (id.equals(ResourceLocation.parse("minecraft:overworld"))) {
         return root;
      } else if (id.equals(ResourceLocation.parse("minecraft:the_nether"))) {
         return root.resolve("DIM-1");
      } else {
         return id.equals(ResourceLocation.parse("minecraft:the_end")) ? root.resolve("DIM1") : root.resolve("dimensions").resolve(id.getNamespace()).resolve(id.getPath());
      }
   }

   /** Zera a entrada da chunk no cabeçalho do arquivo .mca (formato Anvil) e apaga o arquivo externo .mcc, se existir. */
   private static boolean eraseChunk(Path folder, int chunkX, int chunkZ) throws IOException {
      boolean changed = false;
      Path external = folder.resolve("c." + chunkX + "." + chunkZ + ".mcc");
      if (Files.deleteIfExists(external)) {
         changed = true;
      }

      Path regionFile = folder.resolve("r." + (chunkX >> 5) + "." + (chunkZ >> 5) + ".mca");
      if (Files.exists(regionFile)) {
         long index = (chunkX & 31) + (chunkZ & 31) * 32L;

         try (RandomAccessFile file = new RandomAccessFile(regionFile.toFile(), "rw")) {
            if (file.length() >= 8192L) {
               file.seek(index * 4L);
               int location = file.readInt();
               file.seek(index * 4L);
               file.writeInt(0);
               file.seek(4096L + index * 4L);
               file.writeInt(0);
               changed |= location != 0;
            }
         }
      }

      return changed;
   }
}
