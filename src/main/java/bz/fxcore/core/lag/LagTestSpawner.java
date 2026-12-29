package bz.fxcore.core.lag;

import bz.fxcore.core.otimi.chunk.FXChunkBan;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.vehicle.MinecartHopper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Gera carga artificial para testar a detecção de lag. Tudo o que é criado aqui é marcado (entidades com a tag
 * "fxcore_test") ou registrado (blocos) para poder ser removido com "limpar". Blocos só são colocados em posições vazias.
 */
public final class LagTestSpawner {
   public static final String TEST_TAG = "fxcore_test";
   public static final Set<ResourceLocation> ALLOWED_BLOCKS = Set.of(
      id("hopper"),
      id("dropper"),
      id("dispenser"),
      id("observer"),
      id("piston"),
      id("sticky_piston"),
      id("comparator"),
      id("repeater"),
      id("redstone_lamp"),
      id("furnace"),
      id("blast_furnace"),
      id("smoker"),
      id("chest"),
      id("barrel")
   );
   private static final Set<ResourceLocation> DENIED_ENTITIES = Set.of(
      id("player"), id("ender_dragon"), id("wither"), id("warden"), id("lightning_bolt"), id("fishing_bobber")
   );
   private static final Map<ResourceKey<Level>, Map<BlockPos, Block>> TEST_BLOCKS = new ConcurrentHashMap<>();

   private LagTestSpawner() {
   }

   private static ResourceLocation id(String path) {
      return ResourceLocation.parse("minecraft:" + path);
   }

   public static void trackBlock(ServerLevel level, BlockPos pos, Block block) {
      TEST_BLOCKS.computeIfAbsent(level.dimension(), k -> new ConcurrentHashMap<>()).put(pos.immutable(), block);
   }

   private static ItemEntity createUniqueItem(ServerLevel level, double x, double y, double z, ItemStack base, int index) {
      ItemStack stack = base.copy();
      CompoundTag tag = new CompoundTag();
      tag.putInt("FXTest", index); // item único: não junta com os vizinhos
      stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
      ItemEntity item = new ItemEntity(level, x, y, z, stack);
      item.setPickUpDelay(32767);
      item.setNeverPickUp();
      item.setUnlimitedLifetime();
      item.setDeltaMovement(Vec3.ZERO);
      item.addTag(TEST_TAG);
      return item;
   }

   /** Itens soltos espalhados pela chunk. */
   public static int spawnItems(ServerLevel level, ChunkPos pos, double baseY, int amount) {
      ItemStack[] kinds = new ItemStack[]{
         new ItemStack(Items.COBBLESTONE), new ItemStack(Items.DIRT), new ItemStack(Items.WHEAT_SEEDS), new ItemStack(Items.ROTTEN_FLESH), new ItemStack(Items.BONE)
      };

      for (int i = 0; i < amount; i++) {
         double x = pos.getMinBlockX() + 1 + level.random.nextInt(14);
         double z = pos.getMinBlockZ() + 1 + level.random.nextInt(14);
         level.addFreshEntity(createUniqueItem(level, x + 0.5, baseY, z + 0.5, kinds[i % kinds.length], i));
      }

      return amount;
   }

   /** Entidades de um tipo espalhadas pela chunk. Mobs ficam sem IA e persistentes (não somem sozinhos). */
   public static String spawnEntities(ServerLevel level, ChunkPos pos, double baseY, ResourceLocation typeId, int amount) {
      if (!BuiltInRegistries.ENTITY_TYPE.containsKey(typeId)) {
         return "Entidade desconhecida: " + typeId;
      }

      EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(typeId);
      if (DENIED_ENTITIES.contains(typeId) || !type.canSummon()) {
         return "Esse tipo de entidade não pode ser usado no teste: " + typeId;
      }

      int created = 0;

      for (int i = 0; i < amount; i++) {
         Entity entity = type.create(level);
         if (entity == null) {
            break;
         }

         double x = pos.getMinBlockX() + 1 + level.random.nextInt(14);
         double z = pos.getMinBlockZ() + 1 + level.random.nextInt(14);
         entity.moveTo(x + 0.5, baseY, z + 0.5, level.random.nextFloat() * 360.0F, 0.0F);
         if (entity instanceof Mob mob) {
            mob.setNoAi(true);
            mob.setPersistenceRequired();
         }

         entity.addTag(TEST_TAG);
         level.addFreshEntity(entity);
         created++;
      }

      return created > 0 ? null : "Não foi possível criar " + typeId;
   }

   /** Blocos pesados em grade (espaçados de 2 em 2) acima de baseY, só em posições vazias. Retorna quantos foram colocados. */
   public static int placeBlocks(ServerLevel level, ChunkPos pos, int baseY, Block block, int amount) {
      int placed = 0;
      BlockState state = block.defaultBlockState();

      for (int layer = 0; placed < amount && layer < 64; layer++) {
         int y = baseY + layer * 2;
         if (y >= level.getMaxBuildHeight() - 2) {
            break;
         }

         for (int x = 1; x < 16 && placed < amount; x += 2) {
            for (int z = 1; z < 16 && placed < amount; z += 2) {
               BlockPos blockPos = new BlockPos(pos.getMinBlockX() + x, y, pos.getMinBlockZ() + z);
               if (level.isEmptyBlock(blockPos)) {
                  level.setBlock(blockPos, state, 3);
                  trackBlock(level, blockPos, block);
                  placed++;
               }
            }
         }
      }

      return placed;
   }

   /** Remove tudo o que os testes criaram. Retorna {entidades, blocos}. */
   public static int[] cleanup(MinecraftServer server) {
      int entities = 0;
      int blocks = 0;

      for (ServerLevel level : server.getAllLevels()) {
         java.util.List<Entity> toRemove = new java.util.ArrayList<>();

         for (Entity entity : level.getAllEntities()) {
            if (entity.getTags().contains(TEST_TAG)) {
               toRemove.add(entity);
            }
         }

         for (Entity entity : toRemove) {
            entity.discard();
            entities++;
         }

         Map<BlockPos, Block> tracked = TEST_BLOCKS.remove(level.dimension());
         if (tracked != null) {
            for (Map.Entry<BlockPos, Block> entry : tracked.entrySet()) {
               if (level.getBlockState(entry.getKey()).is(entry.getValue())) {
                  level.setBlock(entry.getKey(), Blocks.AIR.defaultBlockState(), 2);
                  blocks++;
               }
            }
         }
      }

      return new int[]{entities, blocks};
   }

   /** O teste pesado completo (antigo spawn_test): hoppers/observers/fornalhas, minecarts, itens únicos e slimes gigantes. */
   public static void spawnAll(ServerLevel level, ChunkPos pos, FXChunkBan.CommandFeedback callback) {
      int startY = Math.max(level.getMinBuildHeight() + 10, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, pos.getMinBlockX() + 8, pos.getMinBlockZ() + 8));
      int maxY = Math.min(startY + 30, level.getMaxBuildHeight() - 10);
      int hoppers = 0;
      int observers = 0;
      int furnaces = 0;

      for (int y = startY; y < maxY; y++) {
         for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
               BlockPos blockPos = new BlockPos(pos.getMinBlockX() + x, y, pos.getMinBlockZ() + z);
               if (level.isEmptyBlock(blockPos)) {
                  int pick = (x + y + z) % 3;
                  Block block = pick == 0 ? Blocks.HOPPER : (pick == 1 ? Blocks.OBSERVER : Blocks.FURNACE);
                  BlockState state = block.defaultBlockState();
                  if (pick == 1) {
                     state = state.setValue(net.minecraft.world.level.block.ObserverBlock.FACING, net.minecraft.core.Direction.UP);
                  }

                  level.setBlock(blockPos, state, 3);
                  trackBlock(level, blockPos, block);
                  if (pick == 0) {
                     hoppers++;
                  } else if (pick == 1) {
                     observers++;
                  } else {
                     furnaces++;
                  }
               }
            }
         }
      }

      BlockPos center = new BlockPos(pos.getMinBlockX() + 8, startY + 32, pos.getMinBlockZ() + 8);
      if (level.isEmptyBlock(center.below())) {
         level.setBlock(center.below(), Blocks.BEDROCK.defaultBlockState(), 3);
         trackBlock(level, center.below(), Blocks.BEDROCK);
      }

      for (int i = 0; i < 400; i++) {
         MinecartHopper cart = new MinecartHopper(level, center.getX() + 0.5, center.getY(), center.getZ() + 0.5);
         cart.setCustomName(Component.literal("§c[LagCart #" + i + "]"));
         cart.addTag(TEST_TAG);
         level.addFreshEntity(cart);
      }

      for (int i = 0; i < 1000; i++) {
         level.addFreshEntity(createUniqueItem(level, center.getX() + 0.5, center.getY() + 1, center.getZ() + 0.5, new ItemStack(Items.DIAMOND_SWORD), i));
      }

      for (int i = 0; i < 30; i++) {
         Slime slime = new Slime(EntityType.SLIME, level);
         slime.setPos(center.getX() + 0.5, center.getY() + 2, center.getZ() + 0.5);
         slime.setSize(16, true);
         slime.setPersistenceRequired();
         slime.addTag(TEST_TAG);
         level.addFreshEntity(slime);
      }

      callback.send("§c[FXCore] Teste pesado gerado na chunk (" + pos.x + ", " + pos.z + ").");
      callback.send("§7 -> Blocos (só em espaço vazio): §e" + hoppers + " hoppers§7, §e" + observers + " observers§7, §e" + furnaces + " fornalhas");
      callback.send("§7 -> 400 minecarts com hopper, 1000 itens únicos e 30 slimes gigantes");
      callback.send("§7 Meça com §f/fxcore lag info " + pos.x + " " + pos.z + "§7 e remova tudo com §f/fxcore chunkban spawn_test limpar");
   }
}
