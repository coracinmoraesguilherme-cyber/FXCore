package bz.fxcore.modules.clear;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

public class FXClearManager {
   public static int clearEntities(MinecraftServer server) {
      int removedCount = 0;
      if (server == null) {
         return 0;
      }

      int minItemTicks = Math.max(0, FXClearConfig.DATA.minItemAgeSeconds) * 20;

      for (ServerLevel level : server.getAllLevels()) {
         if (level != null) {
            List<Entity> toDiscard = new ArrayList<>();

            for (Entity entity : level.getAllEntities()) {
               if (entity != null && !entity.isRemoved() && entity.getType() != null && !isProtected(entity)) {
                  ResourceLocation entityTypeId = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
                  if (entityTypeId != null && FXClearConfig.DATA.entityTargetList.contains(entityTypeId.toString())) {
                     if (entity instanceof ItemEntity itemEntity) {
                        // Itens recém-soltos (drops de morte, por exemplo) ganham um tempo para serem pegos.
                        if (itemEntity.tickCount < minItemTicks) {
                           continue;
                        }

                        ItemStack stack = itemEntity.getItem();
                        if (stack != null && !stack.isEmpty()) {
                           ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
                           if (itemId != null && FXClearConfig.DATA.itemWhitelist.contains(itemId.toString())) {
                              continue;
                           }
                        }
                     }

                     toDiscard.add(entity);
                  }
               }
            }

            for (Entity entity : toDiscard) {
               if (!entity.isRemoved()) {
                  entity.discard();
                  removedCount++;
               }
            }
         }
      }

      return removedCount;
   }

   /** Nunca limpa jogadores, nem mobs com nome, domesticados, presos em corda, montados ou marcados como persistentes. */
   public static boolean isProtected(Entity entity) {
      if (entity instanceof Player) {
         return true;
      } else if (entity instanceof ItemEntity) {
         return false;
      } else if (entity.hasCustomName() || entity.isVehicle() || entity.isPassenger()) {
         return true;
      } else if (entity instanceof TamableAnimal tamable && tamable.isTame()) {
         return true;
      } else if (entity instanceof AbstractHorse horse && horse.isTamed()) {
         return true;
      } else {
         return entity instanceof Mob mob && (mob.isPersistenceRequired() || mob.isLeashed());
      }
   }
}
