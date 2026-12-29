package bz.fxcore.core.lag;

import bz.fxcore.FXCore;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent.NeighborNotifyEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent.Post;

/**
 * Medição de verdade por alguns segundos: mede o tempo gasto no tick de cada entidade (por tipo e por chunk) e conta
 * as atualizações de blocos (redstone/observers/pistões) por chunk. Fica desligado fora do /fxcore lag profile
 * para não pesar no servidor.
 */
@EventBusSubscriber(modid = "fxcore")
public class LagProfiler {
   private static volatile boolean active = false;
   private static long endAtMillis;
   private static long ticks;
   private static long entityStartNanos;
   private static UUID requester;
   private static int durationSeconds;
   private static final Map<ResourceLocation, long[]> TYPE_STATS = new HashMap<>();
   private static final Map<String, long[]> CHUNK_ENTITY_NANOS = new HashMap<>();
   private static final Map<String, int[]> CHUNK_UPDATES = new HashMap<>();

   public static boolean isActive() {
      return active;
   }

   /** Retorna false se já houver uma medição em andamento. */
   public static boolean start(MinecraftServer server, ServerPlayer requestedBy, int seconds) {
      if (active) {
         return false;
      }

      TYPE_STATS.clear();
      CHUNK_ENTITY_NANOS.clear();
      CHUNK_UPDATES.clear();
      ticks = 0L;
      durationSeconds = seconds;
      requester = requestedBy != null ? requestedBy.getUUID() : null;
      endAtMillis = System.currentTimeMillis() + seconds * 1000L;
      active = true;
      FXCore.LOGGER.info("[Lag] Medição de {}s iniciada.", seconds);
      return true;
   }

   private static String chunkKey(Entity entity) {
      return entity.level().dimension().location() + "|" + entity.chunkPosition().x + "|" + entity.chunkPosition().z;
   }

   @SubscribeEvent
   public static void onEntityPre(EntityTickEvent.Pre event) {
      if (active && !event.getEntity().level().isClientSide()) {
         entityStartNanos = System.nanoTime();
      }
   }

   @SubscribeEvent
   public static void onEntityPost(EntityTickEvent.Post event) {
      if (active && !event.getEntity().level().isClientSide() && entityStartNanos != 0L) {
         long elapsed = System.nanoTime() - entityStartNanos;
         Entity entity = event.getEntity();
         ResourceLocation type = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
         long[] stats = TYPE_STATS.computeIfAbsent(type, k -> new long[2]);
         stats[0] += elapsed;
         stats[1]++;
         CHUNK_ENTITY_NANOS.computeIfAbsent(chunkKey(entity), k -> new long[1])[0] += elapsed;
         entityStartNanos = 0L;
      }
   }

   @SubscribeEvent
   public static void onNeighborNotify(NeighborNotifyEvent event) {
      if (active && event.getLevel() instanceof ServerLevel level) {
         String key = level.dimension().location() + "|" + (event.getPos().getX() >> 4) + "|" + (event.getPos().getZ() >> 4);
         CHUNK_UPDATES.computeIfAbsent(key, k -> new int[1])[0]++;
      }
   }

   @SubscribeEvent
   public static void onServerTick(Post event) {
      if (active) {
         ticks++;
         if (System.currentTimeMillis() >= endAtMillis) {
            active = false;
            report(event.getServer());
         }
      }
   }

   private static void report(MinecraftServer server) {
      List<Component> lines = new ArrayList<>();
      double mspt = LagScanner.mspt(server);
      double tickCount = Math.max(1L, ticks);
      lines.add(Component.literal(String.format("§e==== [Medição de lag — %ds, %d ticks] ====", durationSeconds, ticks)));
      lines.add(Component.literal(String.format("§7MSPT médio recente: §f%.1f ms §7(TPS %.1f)", mspt, LagScanner.tps(mspt))));

      long totalNanos = 0L;
      for (long[] stats : TYPE_STATS.values()) {
         totalNanos += stats[0];
      }

      lines.add(Component.literal(String.format("§7Tempo total gasto com entidades: §f%.2f ms/tick", totalNanos / tickCount / 1_000_000.0)));

      List<Map.Entry<ResourceLocation, long[]>> types = new ArrayList<>(TYPE_STATS.entrySet());
      types.sort((a, b) -> Long.compare(b.getValue()[0], a.getValue()[0]));
      lines.add(Component.literal("§e> Tipos de entidade que mais gastam tempo:"));
      if (types.isEmpty()) {
         lines.add(Component.literal("  §7(nenhuma entidade foi processada)"));
      }

      for (int i = 0; i < Math.min(8, types.size()); i++) {
         Map.Entry<ResourceLocation, long[]> entry = types.get(i);
         long[] stats = entry.getValue();
         double perTick = stats[0] / tickCount / 1_000_000.0;
         double perEntityMicros = stats[1] > 0L ? stats[0] / (double)stats[1] / 1000.0 : 0.0;
         lines.add(
            Component.literal(
               String.format(
                  "  §7- §f%s §c%.3f ms/tick §7(%d ticks de entidade, %.1f µs cada)",
                  ChunkLagStats.shortName(entry.getKey()),
                  perTick,
                  stats[1],
                  perEntityMicros
               )
            )
         );
      }

      List<Map.Entry<String, long[]>> chunks = new ArrayList<>(CHUNK_ENTITY_NANOS.entrySet());
      chunks.sort((a, b) -> Long.compare(b.getValue()[0], a.getValue()[0]));
      lines.add(Component.literal("§e> Chunks onde as entidades mais gastam tempo:"));

      for (int i = 0; i < Math.min(5, chunks.size()); i++) {
         Map.Entry<String, long[]> entry = chunks.get(i);
         lines.add(chunkLine(entry.getKey(), String.format("§c%.3f ms/tick", entry.getValue()[0] / tickCount / 1_000_000.0)));
      }

      List<Map.Entry<String, int[]>> updates = new ArrayList<>(CHUNK_UPDATES.entrySet());
      updates.sort((a, b) -> Integer.compare(b.getValue()[0], a.getValue()[0]));
      lines.add(Component.literal("§e> Chunks com mais atualizações de blocos (redstone, observers, pistões, líquidos):"));
      if (updates.isEmpty()) {
         lines.add(Component.literal("  §7(nenhuma atualização registrada)"));
      }

      for (int i = 0; i < Math.min(5, updates.size()); i++) {
         Map.Entry<String, int[]> entry = updates.get(i);
         lines.add(chunkLine(entry.getKey(), String.format("§c%.0f atualizações/s", entry.getValue()[0] / (double)Math.max(1, durationSeconds))));
      }

      ServerPlayer target = requester != null ? server.getPlayerList().getPlayer(requester) : null;
      for (Component line : lines) {
         if (target != null) {
            target.sendSystemMessage(line);
         }

         FXCore.LOGGER.info("[Lag] {}", line.getString());
      }

      TYPE_STATS.clear();
      CHUNK_ENTITY_NANOS.clear();
      CHUNK_UPDATES.clear();
   }

   /** chave no formato dimensao|x|z */
   private static MutableComponent chunkLine(String key, String value) {
      String[] parts = key.split("\\|");
      ResourceLocation dimension = ResourceLocation.parse(parts[0]);
      int chunkX = Integer.parseInt(parts[1]);
      int chunkZ = Integer.parseInt(parts[2]);
      return Component.literal("  §7- §f(" + chunkX + ", " + chunkZ + ") §7" + dimension.getPath() + " " + value + " ")
         .append(LagMonitor.chunkButtons(dimension, chunkX, chunkZ));
   }
}
