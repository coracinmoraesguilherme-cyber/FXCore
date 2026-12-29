package bz.fxcore.core.lag;

import bz.fxcore.core.config.FXCoreConfig;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Retrato de uma chunk carregada: o que existe nela e quanto isso pesa. */
public class ChunkLagStats {
   private static final ResourceLocation HOPPER = ResourceLocation.parse("minecraft:hopper");
   private static final ResourceLocation UNKNOWN = ResourceLocation.parse("unknown:unknown");

   public final ResourceLocation dimension;
   public final ChunkPos pos;
   /** Entidades que não são item nem orb de XP. */
   public int entities;
   public int itemEntities;
   public long itemTotal;
   public int orbs;
   public int blockEntities;
   public double score;
   public final Map<ResourceLocation, Integer> entityTypes = new HashMap<>();
   public final Map<ResourceLocation, Long> itemTypes = new HashMap<>();
   public final Map<ResourceLocation, Integer> blockEntityTypes = new HashMap<>();

   public ChunkLagStats(ResourceLocation dimension, ChunkPos pos) {
      this.dimension = dimension;
      this.pos = pos;
   }

   public void addEntity(Entity entity) {
      if (entity instanceof ItemEntity itemEntity) {
         this.itemEntities++;
         this.score += LagWeights.ITEM;
         ItemStack stack = itemEntity.getItem();
         if (!stack.isEmpty()) {
            this.itemTotal += stack.getCount();
            ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
            this.itemTypes.merge(itemId, (long)stack.getCount(), Long::sum);
         }
      } else if (entity instanceof ExperienceOrb) {
         this.orbs++;
         this.score += LagWeights.ORB;
      } else {
         this.entities++;
         ResourceLocation id = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
         this.entityTypes.merge(id, 1, Integer::sum);
         this.score += LagWeights.entity(id);
      }
   }

   public void addBlockEntity(BlockEntity blockEntity) {
      ResourceLocation id = BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(blockEntity.getType());
      if (id == null) {
         id = UNKNOWN;
      }

      this.blockEntities++;
      this.blockEntityTypes.merge(id, 1, Integer::sum);
      this.score += LagWeights.blockEntity(id);
   }

   public int hoppers() {
      return this.blockEntityTypes.getOrDefault(HOPPER, 0);
   }

   public String key() {
      return this.dimension + ":" + this.pos.x + ":" + this.pos.z;
   }

   public Map.Entry<ResourceLocation, Integer> topEntityType() {
      Map.Entry<ResourceLocation, Integer> best = null;
      for (Map.Entry<ResourceLocation, Integer> entry : this.entityTypes.entrySet()) {
         if (best == null || entry.getValue() > best.getValue()) {
            best = entry;
         }
      }

      return best;
   }

   public static String shortName(ResourceLocation id) {
      return id.getNamespace().equals("minecraft") ? id.getPath() : id.toString();
   }

   /** Motivos pelos quais esta chunk passou dos limites configurados (lista vazia = tudo normal). */
   public List<String> reasons(FXCoreConfig.ConfigData.LagSettings cfg) {
      List<String> list = new ArrayList<>();
      if (this.entities >= cfg.entitiesPerChunkWarn) {
         list.add(this.entities + " entidades");
      }

      for (Map.Entry<ResourceLocation, Integer> entry : this.entityTypes.entrySet()) {
         if (entry.getValue() >= cfg.sameTypePerChunkWarn) {
            list.add(entry.getValue() + "× " + shortName(entry.getKey()));
         }
      }

      if (this.itemEntities >= cfg.itemEntitiesPerChunkWarn) {
         list.add(this.itemEntities + " itens soltos");
      }

      if (this.hoppers() >= cfg.hoppersPerChunkWarn) {
         list.add(this.hoppers() + " hoppers");
      }

      if (this.blockEntities >= cfg.blockEntitiesPerChunkWarn) {
         list.add(this.blockEntities + " block entities");
      }

      return list;
   }
}
