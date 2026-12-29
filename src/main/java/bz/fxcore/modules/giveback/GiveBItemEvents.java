package bz.fxcore.modules.giveback;

import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

@EventBusSubscriber(modid = "fxcore")
public class GiveBItemEvents {
   @SubscribeEvent
   public static void onItemSpawn(EntityJoinLevelEvent event) {
      if (!event.getLevel().isClientSide()) {
         if (event.getEntity() instanceof ItemEntity itemEntity) {
            ItemStack stack = itemEntity.getItem();
            if (!stack.isEmpty() && isShulkerOrBackpackItem(stack)) {
               itemEntity.setInvulnerable(true);
               itemEntity.lifespan = Integer.MAX_VALUE;
            }
         }
      }
   }

   private static boolean isShulkerOrBackpackItem(ItemStack stack) {
      if (stack.getItem() instanceof BlockItem blockItem && blockItem.getBlock() instanceof ShulkerBoxBlock) {
         return true;
      } else {
         if (stack.getItem() instanceof ArmorItem) {
            return false;
         }

         String name = stack.getItem().toString().toLowerCase();
         return name.contains("chestplate") ? false : name.contains("shulker") || name.contains("backpack");
      }
   }
}
