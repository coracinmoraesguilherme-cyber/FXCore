package bz.fxcore.core.lag;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;

/** Coleta o que existe nas chunks carregadas (entidades, itens, block entities e blocos "pesados"). */
public final class LagScanner {
   private static final Map<Block, String> HEAVY_BLOCKS = new HashMap<>();

   static {
      HEAVY_BLOCKS.put(Blocks.HOPPER, "Hopper");
      HEAVY_BLOCKS.put(Blocks.DROPPER, "Dropper");
      HEAVY_BLOCKS.put(Blocks.DISPENSER, "Dispenser");
      HEAVY_BLOCKS.put(Blocks.OBSERVER, "Observer");
      HEAVY_BLOCKS.put(Blocks.PISTON, "Pistão");
      HEAVY_BLOCKS.put(Blocks.STICKY_PISTON, "Pistão grudento");
      HEAVY_BLOCKS.put(Blocks.COMPARATOR, "Comparador");
      HEAVY_BLOCKS.put(Blocks.REPEATER, "Repetidor");
      HEAVY_BLOCKS.put(Blocks.REDSTONE_WIRE, "Fio de redstone");
      HEAVY_BLOCKS.put(Blocks.REDSTONE_LAMP, "Lâmpada de redstone");
      HEAVY_BLOCKS.put(Blocks.REDSTONE_TORCH, "Tocha de redstone");
      HEAVY_BLOCKS.put(Blocks.REDSTONE_WALL_TORCH, "Tocha de redstone");
      HEAVY_BLOCKS.put(Blocks.TNT, "TNT");
      HEAVY_BLOCKS.put(Blocks.SCULK_SENSOR, "Sensor sculk");
      HEAVY_BLOCKS.put(Blocks.SPAWNER, "Spawner");
      HEAVY_BLOCKS.put(Blocks.COMMAND_BLOCK, "Command block");
      HEAVY_BLOCKS.put(Blocks.REPEATING_COMMAND_BLOCK, "Command block (repetitivo)");
      HEAVY_BLOCKS.put(Blocks.CHAIN_COMMAND_BLOCK, "Command block (corrente)");
   }

   private LagScanner() {
   }

   public static double mspt(MinecraftServer server) {
      return server.getAverageTickTimeNanos() / 1_000_000.0;
   }

   public static double tps(double mspt) {
      return mspt <= 50.0 ? 20.0 : 1000.0 / mspt;
   }

   /** Estatísticas de todas as chunks com algo relevante: as que têm entidades e as ao redor dos jogadores. */
   public static List<ChunkLagStats> scanLevel(ServerLevel level) {
      Map<Long, ChunkLagStats> map = new HashMap<>();
      ResourceLocation dimension = level.dimension().location();

      for (Entity entity : level.getAllEntities()) {
         if (entity != null && !entity.isRemoved() && !(entity instanceof Player)) {
            ChunkPos chunkPos = entity.chunkPosition();
            map.computeIfAbsent(chunkPos.toLong(), k -> new ChunkLagStats(dimension, chunkPos)).addEntity(entity);
         }
      }

      Set<Long> keys = new HashSet<>(map.keySet());
      int radius = Math.min(level.getServer().getPlayerList().getSimulationDistance(), 8);

      for (ServerPlayer player : level.players()) {
         ChunkPos playerChunk = player.chunkPosition();

         for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
               keys.add(ChunkPos.asLong(playerChunk.x + dx, playerChunk.z + dz));
            }
         }
      }

      for (long key : keys) {
         int chunkX = ChunkPos.getX(key);
         int chunkZ = ChunkPos.getZ(key);
         LevelChunk chunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
         if (chunk != null && !chunk.getBlockEntities().isEmpty()) {
            ChunkLagStats stats = map.computeIfAbsent(key, k -> new ChunkLagStats(dimension, new ChunkPos(chunkX, chunkZ)));

            for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
               if (!blockEntity.isRemoved()) {
                  stats.addBlockEntity(blockEntity);
               }
            }
         }
      }

      return new ArrayList<>(map.values());
   }

   /** Estatísticas de uma chunk (null se não estiver carregada). */
   public static ChunkLagStats scanChunk(ServerLevel level, ChunkPos pos) {
      LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x, pos.z);
      if (chunk == null) {
         return null;
      }

      ChunkLagStats stats = new ChunkLagStats(level.dimension().location(), pos);
      AABB box = new AABB(
         pos.getMinBlockX(), level.getMinBuildHeight(), pos.getMinBlockZ(), pos.getMaxBlockX() + 1, level.getMaxBuildHeight(), pos.getMaxBlockZ() + 1
      );

      for (Entity entity : level.getEntities((Entity)null, box, e -> !e.isRemoved() && !(e instanceof Player) && e.chunkPosition().equals(pos))) {
         stats.addEntity(entity);
      }

      for (BlockEntity blockEntity : chunk.getBlockEntities().values()) {
         if (!blockEntity.isRemoved()) {
            stats.addBlockEntity(blockEntity);
         }
      }

      return stats;
   }

   /** Conta os blocos "pesados" (hoppers, redstone, pistões, líquido fluindo...) de uma chunk. Mais lento: use sob demanda. */
   public static Map<String, Integer> scanBlocks(LevelChunk chunk) {
      Map<String, Integer> counts = new HashMap<>();

      for (LevelChunkSection section : chunk.getSections()) {
         if (section != null && !section.hasOnlyAir()) {
            for (int y = 0; y < 16; y++) {
               for (int z = 0; z < 16; z++) {
                  for (int x = 0; x < 16; x++) {
                     BlockState state = section.getBlockState(x, y, z);
                     if (!state.isAir()) {
                        String label = HEAVY_BLOCKS.get(state.getBlock());
                        if (label != null) {
                           counts.merge(label, 1, Integer::sum);
                        } else {
                           FluidState fluid = state.getFluidState();
                           if (!fluid.isEmpty() && !fluid.isSource()) {
                              counts.merge("Líquido fluindo", 1, Integer::sum);
                           }
                        }
                     }
                  }
               }
            }
         }
      }

      Map<String, Integer> sorted = new LinkedHashMap<>();
      counts.entrySet().stream().sorted((a, b) -> Integer.compare(b.getValue(), a.getValue())).forEach(e -> sorted.put(e.getKey(), e.getValue()));
      return sorted;
   }
}
