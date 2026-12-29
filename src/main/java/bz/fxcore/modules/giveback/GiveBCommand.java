package bz.fxcore.modules.giveback;

import bz.fxcore.FXCore;

import bz.fxcore.core.database.PlayerDataManager;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public class GiveBCommand {
   private static final int ITEMS_PER_PAGE = 45;

   public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
      dispatcher.register(
         (LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)Commands.literal("fxgiveback").executes(context -> {
                  if (((CommandSourceStack)context.getSource()).getEntity() instanceof ServerPlayer player) {
                     return !GiveBManager.canAccessGiveback(player) ? 0 : openForPlayer(player, player.getUUID(), player.getScoreboardName(), 0);
                  } else {
                     return 0;
                  }
               }))
               .then(
                  ((LiteralArgumentBuilder)Commands.literal("view").requires(source -> source.hasPermission(2)))
                     .then(Commands.argument("target", StringArgumentType.word()).executes(context -> {
                        ServerPlayer staff = ((CommandSourceStack)context.getSource()).getPlayerOrException();
                        String targetName = StringArgumentType.getString(context, "target");
                        MinecraftServer server = ((CommandSourceStack)context.getSource()).getServer();
                        UUID targetUuid = PlayerDataManager.getUUIDByName(server, targetName);
                        if (targetUuid == null) {
                           staff.sendSystemMessage(Component.literal("§c[FXCore] O jogador '" + targetName + "' nunca entrou no servidor."));
                           return 0;
                        } else {
                           return openForPlayer(staff, targetUuid, targetName, 0);
                        }
                     }))
               ))
            .then(
               ((LiteralArgumentBuilder)Commands.literal("clear").requires(source -> source.hasPermission(2)))
                  .then(Commands.argument("target", StringArgumentType.word()).executes(context -> {
                     String targetName = StringArgumentType.getString(context, "target");
                     MinecraftServer server = ((CommandSourceStack)context.getSource()).getServer();
                     UUID targetUuid = PlayerDataManager.getUUIDByName(server, targetName);
                     if (targetUuid == null) {
                        ((CommandSourceStack)context.getSource())
                           .sendFailure(Component.literal("§c[FXCore] O jogador '" + targetName + "' nunca entrou no servidor."));
                        return 0;
                     } else {
                        GiveBManager.clearDrops(targetUuid);
                        String clearMsg = GiveBConfig.DATA.staffClearSuccessMessage.replace("%player%", targetName);
                        ((CommandSourceStack)context.getSource()).sendSuccess(() -> GiveBManager.parseColor(clearMsg), true);
                        return 1;
                     }
                  }))
            )
      );
   }

   private static int openForPlayer(ServerPlayer viewer, UUID ownerUuid, String ownerName, int page) {
      GiveBManager.cleanExpiredDrops(ownerUuid);
      List<GiveBManager.StoredDrop> drops = GiveBManager.RECOVERABLE_DROPS.get(ownerUuid);
      if (drops != null && !drops.isEmpty()) {
         openRecoveryMenu(viewer, ownerUuid, ownerName, drops, page);
         return 1;
      } else {
         boolean isSelf = viewer.getUUID().equals(ownerUuid);
         String msg = isSelf ? GiveBConfig.DATA.emptyInventoryMessage : GiveBConfig.DATA.staffNoItemsMessage.replace("%player%", ownerName);
         viewer.sendSystemMessage(GiveBManager.parseColor(msg));
         return 1;
      }
   }

   private static void populateContainer(SimpleContainer container, List<GiveBManager.StoredDrop> drops, int currentPage, int maxPages) {
      container.clearContent();
      int startIndex = currentPage * 45;
      int endIndex = Math.min(startIndex + 45, drops.size());

      for (int i = startIndex; i < endIndex; i++) {
         GiveBManager.StoredDrop drop = drops.get(i);
         ItemStack displayStack = drop.item.copyWithCount((int)Math.min(drop.count, 64L));
         displayStack.set(DataComponents.CUSTOM_NAME, GiveBManager.parseColor("&a" + drop.item.getHoverName().getString() + " &7(x" + drop.count + ")"));
         container.setItem(i - startIndex, displayStack);
      }

      if (currentPage > 0) {
         ItemStack prev = new ItemStack(Items.ARROW);
         prev.set(DataComponents.CUSTOM_NAME, GiveBManager.parseColor("&e← Página Anterior"));
         container.setItem(45, prev);
      }

      ItemStack info = new ItemStack(Items.PAPER);
      info.set(DataComponents.CUSTOM_NAME, GiveBManager.parseColor("&fPágina &a" + (currentPage + 1) + "&f de &a" + maxPages));
      container.setItem(49, info);
      if (currentPage < maxPages - 1) {
         ItemStack next = new ItemStack(Items.ARROW);
         next.set(DataComponents.CUSTOM_NAME, GiveBManager.parseColor("&ePróxima Página →"));
         container.setItem(53, next);
      }
   }

   private static List<GiveBManager.StoredDrop> snapshotPage(List<GiveBManager.StoredDrop> drops, int page) {
      synchronized (drops) {
         int start = page * 45;
         return start >= drops.size() ? new ArrayList<>() : new ArrayList<>(drops.subList(start, Math.min(start + 45, drops.size())));
      }
   }

   private static void openRecoveryMenu(ServerPlayer viewer, UUID ownerUuid, String ownerName, List<GiveBManager.StoredDrop> drops, int page) {
      int maxPages = (int)Math.ceil(drops.size() / 45.0);
      int currentPage = Math.max(0, Math.min(page, maxPages - 1));
      SimpleContainer container = new SimpleContainer(54);
      populateContainer(container, drops, currentPage, maxPages);
      boolean isSelf = viewer.getUUID().equals(ownerUuid);
      String rawTitle = isSelf ? GiveBConfig.DATA.playerGuiTitle : GiveBConfig.DATA.staffGuiTitle.replace("%player%", ownerName);
      rawTitle = rawTitle.replace("%page%", String.valueOf(currentPage + 1)).replace("%max%", String.valueOf(maxPages));
      Component title = GiveBManager.parseColor(rawTitle);
      viewer.openMenu(
         new SimpleMenuProvider((containerId, playerInventory, p) -> new ChestMenu(MenuType.GENERIC_9x6, containerId, playerInventory, container, 6) {
            // Exatamente os itens que estão sendo mostrados nesta página (para resgatar o item certo mesmo se a lista mudar).
            private List<GiveBManager.StoredDrop> pageDrops = GiveBCommand.snapshotPage(drops, currentPage);

            public ItemStack quickMoveStack(Player player, int index) {
               return ItemStack.EMPTY;
            }

            public void clicked(int slotId, int button, ClickType clickType, Player clickPlayer) {
               if (slotId >= 0 && slotId < 54) {
                  int currentMaxPages = Math.max(1, (int)Math.ceil(drops.size() / 45.0));
                  if (slotId == 45 && currentPage > 0) {
                     GiveBCommand.openRecoveryMenu((ServerPlayer)clickPlayer, ownerUuid, ownerName, drops, currentPage - 1);
                  } else if (slotId == 53 && currentPage < currentMaxPages - 1) {
                     GiveBCommand.openRecoveryMenu((ServerPlayer)clickPlayer, ownerUuid, ownerName, drops, currentPage + 1);
                  } else if (slotId < 45) {
                     if (!viewer.getUUID().equals(ownerUuid)) {
                        viewer.sendSystemMessage(Component.literal("§c[FXCore] Você está apenas visualizando o inventário deste jogador offline/online."));
                     } else {
                        synchronized (drops) {
                           if (GiveBManager.RECOVERABLE_DROPS.get(ownerUuid) != drops) {
                              clickPlayer.closeContainer();
                              viewer.sendSystemMessage(Component.literal("§c[FXCore] Seus itens recuperáveis mudaram. Abra o /fxgiveback novamente."));
                              return;
                           }

                           GiveBManager.StoredDrop drop = slotId < this.pageDrops.size() ? this.pageDrops.get(slotId) : null;
                           if (drop != null) {
                              int realIndex = drops.indexOf(drop);
                              if (realIndex < 0) {
                                 viewer.sendSystemMessage(Component.literal("§e[FXCore] Esse item não está mais disponível. A lista foi atualizada."));
                                 GiveBCommand.openRecoveryMenu((ServerPlayer)clickPlayer, ownerUuid, ownerName, drops, currentPage);
                                 return;
                              }

                              long initialCount = drop.count;
                              long toGiveCount = drop.count;

                              while (toGiveCount > 0L) {
                                 int amount = (int)Math.min(toGiveCount, drop.item.getMaxStackSize());
                                 ItemStack giveStack = drop.item.copyWithCount(amount);
                                 if (!clickPlayer.getInventory().add(giveStack)) {
                                    break;
                                 }

                                 int given = amount - giveStack.getCount();
                                 toGiveCount -= given;
                                 if (given == 0) {
                                    break;
                                 }
                              }

                              drop.count = toGiveCount;
                              long delivered = initialCount - toGiveCount;
                              if (delivered > 0L) {
                                 FXCore.LOGGER.info(
                                    "[GiveBack] {} resgatou {}x {} (restam {})",
                                    clickPlayer.getScoreboardName(),
                                    delivered,
                                    BuiltInRegistries.ITEM.getKey(drop.item.getItem()),
                                    drop.count
                                 );
                              }

                              if (drop.count <= 0L) {
                                 drops.remove(realIndex);
                              }

                              GiveBManager.persist(ownerUuid);

                              if (drops.isEmpty()) {
                                 GiveBManager.clearDrops(ownerUuid);
                                 clickPlayer.closeContainer();
                                 viewer.sendSystemMessage(GiveBManager.parseColor(GiveBConfig.DATA.emptyInventoryMessage));
                                 return;
                              }

                              int updatedMaxPages = (int)Math.ceil(drops.size() / 45.0);
                              int targetPage = Math.min(currentPage, updatedMaxPages - 1);
                              if (targetPage != currentPage) {
                                 GiveBCommand.openRecoveryMenu((ServerPlayer)clickPlayer, ownerUuid, ownerName, drops, targetPage);
                              } else {
                                 GiveBCommand.populateContainer(container, drops, targetPage, updatedMaxPages);
                                 this.pageDrops = GiveBCommand.snapshotPage(drops, targetPage);
                                 this.broadcastChanges();
                              }
                           }
                        }
                     }
                  }
               } else {
                  super.clicked(slotId, button, clickType, clickPlayer);
               }
            }
         }, title)
      );
   }
}
