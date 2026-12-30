package bz.fxcore.modules.staff;

import bz.fxcore.core.database.FXPlayerData;
import bz.fxcore.core.database.PlayerDataManager;
import java.io.File;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.CommandEvent;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent.Open;
import net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.EntityInteract;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.LeftClickBlock;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickItem;
import net.neoforged.neoforge.event.tick.PlayerTickEvent.Post;

@EventBusSubscriber
public class StaffEvents {
   // As mensagens dos canais (/g, /l, canais criados...) e mensagens privadas já são barradas dentro do próprio chat.
   // Esta lista cobre comandos que NÃO passam pelo chat do FXCore.
   private static final Set<String> CHAT_COMMANDS = Set.of("g", "l", "tell", "msg", "w", "r", "me", "tc", "teammsg", "tm");
   // Posição onde cada jogador congelado deve ficar.
   private static final Map<UUID, Vec3> FROZEN_ANCHOR = new ConcurrentHashMap<>();

   private static boolean isFrozen(ServerPlayer player) {
      FXPlayerData data = PlayerDataManager.get(player.getUUID());
      return data != null && data.isFrozen;
   }

   @SubscribeEvent
   public static void onCommand(CommandEvent event) {
      if (((CommandSourceStack)event.getParseResults().getContext().getSource()).getEntity() instanceof ServerPlayer player) {
         String commandName = event.getParseResults().getReader().getString().toLowerCase();
         if (commandName.startsWith("/")) {
            commandName = commandName.substring(1);
         }

         String baseCommand = commandName.split(" ")[0];
         FXPlayerData data = PlayerDataManager.get(player.getUUID());
         if (data != null && data.isFrozen) {
            event.setCanceled(true);
            player.sendSystemMessage(Component.literal("§c[FXCore] Você está congelado e não pode usar comandos."));
            return;
         }

         if ((CHAT_COMMANDS.contains(baseCommand) || isChatChannel(commandName)) && FXStaffData.isMuted(player.getUUID())) {
            event.setCanceled(true);
            long remaining = FXStaffData.getMuteRemainingTime(player.getUUID());
            String timeText = TimeUtil.formatTime(remaining);
            player.sendSystemMessage(Component.literal("§c[FXCore] Você está mutado! Tempo restante: §f" + timeText));
         }
      }
   }

   // Canais criados no FXChat também são comandos de fala (ex.: /vendas mensagem).
   private static boolean isChatChannel(String command) {
      String[] parts = command.split(" ", 2);
      return parts.length == 2 && parts[0].matches("[a-z0-9_.+-]+") && new File("config/fxcore/channels", parts[0] + ".json").isFile();
   }

   // HIGH: cancela antes de o FXChat (prioridade normal) receber a mensagem.
   @SubscribeEvent(priority = EventPriority.HIGH)
   public static void onChat(ServerChatEvent event) {
      ServerPlayer player = event.getPlayer();
      if (isFrozen(player)) {
         event.setCanceled(true);
         player.sendSystemMessage(Component.literal("§c[FXCore] Você está congelado e não pode enviar mensagens."));
      } else if (FXStaffData.isMuted(player.getUUID())) {
         event.setCanceled(true);
         long remaining = FXStaffData.getMuteRemainingTime(player.getUUID());
         String timeText = remaining > 0L && remaining != Long.MAX_VALUE ? TimeUtil.formatTime(remaining) : "Permanente";
         player.sendSystemMessage(Component.literal("§c[FXCore] Você está mutado! Tempo restante: §f" + timeText));
      }
   }

   /**
    * Congelamento de verdade: o servidor aceita a posição que o cliente envia, então só zerar a velocidade não prende
    * ninguém. Aqui o jogador é devolvido à posição congelada sempre que se afasta ou sobe. Cair é permitido
    * (evita kick por "voando") e, ao pousar, a posição congelada passa a ser o chão.
    */
   @SubscribeEvent
   public static void onPlayerTick(Post event) {
      if (event.getEntity() instanceof ServerPlayer player) {
         UUID uuid = player.getUUID();
         if (isFrozen(player)) {
            if (player.isPassenger()) {
               player.stopRiding();
            }

            Vec3 anchor = FROZEN_ANCHOR.computeIfAbsent(uuid, k -> player.position());
            if (player.onGround() && player.getY() < anchor.y) {
               anchor = new Vec3(anchor.x, player.getY(), anchor.z);
               FROZEN_ANCHOR.put(uuid, anchor);
            }

            double dx = player.getX() - anchor.x;
            double dz = player.getZ() - anchor.z;
            double dy = player.getY() - anchor.y;
            if (dx * dx + dz * dz > 0.04 || dy > 0.1) {
               player.connection.teleport(anchor.x, anchor.y, anchor.z, player.getYRot(), player.getXRot());
               player.setDeltaMovement(Vec3.ZERO);
               player.hurtMarked = true;
            }
         } else if (!FROZEN_ANCHOR.isEmpty()) {
            FROZEN_ANCHOR.remove(uuid);
         }
      }
   }

   @SubscribeEvent
   public static void onPlayerLogout(PlayerLoggedOutEvent event) {
      FROZEN_ANCHOR.remove(event.getEntity().getUUID());
   }

   @SubscribeEvent
   public static void onOpenContainer(Open event) {
      if (event.getEntity() instanceof ServerPlayer player && isFrozen(player)) {
         player.closeContainer();
         player.sendSystemMessage(Component.literal("§c[FXCore] Você está congelado e não pode abrir inventários ou mochilas."));
      }
   }

   @SubscribeEvent
   public static void onRightClickBlock(RightClickBlock event) {
      if (event.getEntity() instanceof ServerPlayer player && isFrozen(player)) {
         event.setCanceled(true);
         player.sendSystemMessage(Component.literal("§c[FXCore] Você está congelado e não pode interagir!"));
      }
   }

   @SubscribeEvent
   public static void onRightClickItem(RightClickItem event) {
      if (event.getEntity() instanceof ServerPlayer player && isFrozen(player)) {
         event.setCanceled(true);
         player.sendSystemMessage(Component.literal("§c[FXCore] Você está congelado e não pode interagir!"));
      }
   }

   @SubscribeEvent
   public static void onLeftClickBlock(LeftClickBlock event) {
      if (event.getEntity() instanceof ServerPlayer player && isFrozen(player)) {
         event.setCanceled(true);
         player.sendSystemMessage(Component.literal("§c[FXCore] Você está congelado e não pode interagir!"));
      }
   }

   @SubscribeEvent
   public static void onAttackEntity(AttackEntityEvent event) {
      if (event.getEntity() instanceof ServerPlayer player && isFrozen(player)) {
         event.setCanceled(true);
         player.sendSystemMessage(Component.literal("§c[FXCore] Você está congelado e não pode atacar!"));
      }
   }

   @SubscribeEvent
   public static void onEntityInteract(EntityInteract event) {
      if (event.getEntity() instanceof ServerPlayer player && isFrozen(player)) {
         event.setCanceled(true);
         player.sendSystemMessage(Component.literal("§c[FXCore] Você está congelado e não pode interagir!"));
      }
   }

   @SubscribeEvent
   public static void onItemToss(ItemTossEvent event) {
      if (event.getPlayer() instanceof ServerPlayer player && isFrozen(player)) {
         event.setCanceled(true);
         player.sendSystemMessage(Component.literal("§c[FXCore] Você está congelado e não pode largar itens!"));
      }
   }
}
