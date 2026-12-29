package bz.fxcore.modules.giveback;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.Map.Entry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities.ItemHandler;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.level.BlockEvent.BreakEvent;
import net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent.Detonate;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.IItemHandlerModifiable;

@EventBusSubscriber(modid = "fxcore")
public class GiveBBlockEvents {
   private static final String OWNER_NBT_KEY = "GiveBack_OwnerUUID";

   @SubscribeEvent
   public static void onBlockPlace(EntityPlaceEvent event) {
      if (!event.getLevel().isClientSide()) {
         if (event.getEntity() instanceof ServerPlayer player) {
            BlockEntity blockEntity = event.getLevel().getBlockEntity(event.getPos());
            if (blockEntity != null) {
               blockEntity.getPersistentData().putUUID("GiveBack_OwnerUUID", player.getUUID());
            }
         }
      }
   }

   // LOWEST: roda depois de mods de proteção (FTB Chunks etc.). Se a quebra foi cancelada, o evento nem chega aqui.
   @SubscribeEvent(priority = EventPriority.LOWEST)
   public static void onBlockBreak(BreakEvent event) {
      if (event.getLevel() instanceof ServerLevel serverLevel && event.getPlayer() instanceof ServerPlayer player && !(player instanceof FakePlayer)) {
         BlockPos brokenPos = event.getPos();
         processContainerProtection(serverLevel, brokenPos, player, "Quebrado pelo jogador");
      }
   }

   // LOWEST: a lista de blocos já veio filtrada pelas proteções de claim.
   @SubscribeEvent(priority = EventPriority.LOWEST)
   public static void onExplosionDetonate(Detonate event) {
      if (event.getLevel() instanceof ServerLevel serverLevel) {
         for (BlockPos pos : event.getAffectedBlocks()) {
            processContainerProtection(serverLevel, pos, null, "Explosão");
         }
      }
   }

   private static void processContainerProtection(ServerLevel serverLevel, BlockPos pos, ServerPlayer breakerPlayer, String reason) {
      BlockEntity blockEntity = serverLevel.getBlockEntity(pos);
      if (blockEntity != null && !(isShulkerOrBackpack(blockEntity) | isIgnoredContainer(blockEntity))) {
         UUID targetOwnerUUID = null;
         if (breakerPlayer != null) {
            targetOwnerUUID = breakerPlayer.getUUID();
         } else if (blockEntity.getPersistentData().contains("GiveBack_OwnerUUID")) {
            targetOwnerUUID = blockEntity.getPersistentData().getUUID("GiveBack_OwnerUUID");
         }

         IItemHandler handler = (IItemHandler)serverLevel.getCapability(ItemHandler.BLOCK, pos, null);
         if (handler != null) {
            long totalItems = 0L;
            long dropEntities = 0L;
            Map<GiveBBlockEvents.ItemStackHolder, Long> consolidatedDrops = new HashMap<>();

            for (int i = 0; i < handler.getSlots(); i++) {
               ItemStack stack = handler.getStackInSlot(i);
               if (!stack.isEmpty()) {
                  int count = stack.getCount();
                  long maxStack = Math.max(1, stack.getMaxStackSize());
                  dropEntities += (count + maxStack - 1L) / maxStack;
                  totalItems = totalItems >= 0L && totalItems + count >= 0L ? totalItems + count : Long.MAX_VALUE;
                  GiveBBlockEvents.ItemStackHolder holder = new GiveBBlockEvents.ItemStackHolder(stack);
                  consolidatedDrops.put(holder, consolidatedDrops.getOrDefault(holder, 0L) + count);
               }
            }

            if (dropEntities >= GiveBConfig.DATA.maxDropEntitiesBeforeTransfer) {
               if (targetOwnerUUID == null) {
                  // Sem dono não há para quem guardar: não mexe no container, os itens caem normalmente (nada é apagado).
                  notifyStaffUnowned(serverLevel, pos, reason, totalItems);
                  return;
               }

               for (Entry<GiveBBlockEvents.ItemStackHolder, Long> entry : consolidatedDrops.entrySet()) {
                  GiveBManager.addDrop(targetOwnerUUID, entry.getKey().stack, entry.getValue());
               }

               ServerPlayer recipient = serverLevel.getServer().getPlayerList().getPlayer(targetOwnerUUID);
               if (recipient != null) {
                  String msg = GiveBConfig.DATA.lagProtectionMessage.replace("%count%", String.valueOf(totalItems));
                  recipient.sendSystemMessage(GiveBManager.parseColor(msg));
               }

               for (int i = 0; i < handler.getSlots(); i++) {
                  if (!handler.getStackInSlot(i).isEmpty()) {
                     if (handler instanceof IItemHandlerModifiable modifiable) {
                        modifiable.setStackInSlot(i, ItemStack.EMPTY);
                     } else {
                        handler.extractItem(i, handler.getStackInSlot(i).getCount(), false);
                     }
                  }
               }

               if (blockEntity instanceof Container container) {
                  container.clearContent();
               }

               notifyStaff(serverLevel, breakerPlayer, pos, reason, totalItems);
            }
         }
      }
   }

   private static boolean isShulkerOrBackpack(BlockEntity entity) {
      if (entity.getBlockState().getBlock() instanceof ShulkerBoxBlock) {
         return true;
      }

      String className = entity.getClass().getName().toLowerCase();
      return className.contains("shulker") || className.contains("backpack") || className.contains("portable");
   }

   private static void notifyStaff(ServerLevel level, ServerPlayer player, BlockPos pos, String reason, long count) {
      String alertMsg = player != null
         ? GiveBConfig.DATA.staffAlertMessage.replace("%player%", player.getScoreboardName()).replace("%count%", String.valueOf(count))
         : GiveBConfig.DATA
            .staffWorldAlertMessage
            .replace("%pos%", pos.getX() + ", " + pos.getY() + ", " + pos.getZ())
            .replace("%reason%", reason)
            .replace("%count%", String.valueOf(count));

      for (ServerPlayer online : level.getServer().getPlayerList().getPlayers()) {
         if (online.hasPermissions(2)) {
            online.sendSystemMessage(GiveBManager.parseColor(alertMsg));
         }
      }
   }

   private static void notifyStaffUnowned(ServerLevel level, BlockPos pos, String reason, long count) {
      String alertMsg = "§c[FXCore] §7Container sem dono em §e" + pos.getX() + ", " + pos.getY() + ", " + pos.getZ()
         + "§7 (" + reason + ") com §e" + count + "§7 itens: a proteção de lag não foi aplicada e os itens vão cair no chão.";

      for (ServerPlayer online : level.getServer().getPlayerList().getPlayers()) {
         if (online.hasPermissions(2)) {
            online.sendSystemMessage(GiveBManager.parseColor(alertMsg));
         }
      }
   }

   private static boolean isIgnoredContainer(BlockEntity blockEntity) {
      return GiveBConfig.isContainerIgnored(BuiltInRegistries.BLOCK.getKey(blockEntity.getBlockState().getBlock()).toString());
   }

   private record ItemStackHolder(ItemStack stack) {
      @Override
      public boolean equals(Object o) {
         if (this == o) {
            return true;
         } else {
            return o instanceof GiveBBlockEvents.ItemStackHolder other ? ItemStack.isSameItemSameComponents(this.stack, other.stack) : false;
         }
      }

      @Override
      public int hashCode() {
         return ItemStack.hashItemAndComponents(this.stack);
      }
   }
}
