package bz.fxcore.core.otimi;

import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

import bz.fxcore.core.config.FXCoreConfig;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent.Open;
import net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent.Post;

@EventBusSubscriber(modid = "fxcore")
public class SmartAFKFarm {
   private static final Map<UUID, SmartAFKFarm.PlayerData> PLAYER_MAP = new ConcurrentHashMap<>();

   @SubscribeEvent
   public static void onPlayerLogin(PlayerLoggedInEvent event) {
      if (event.getEntity() instanceof ServerPlayer player) {
         PLAYER_MAP.put(player.getUUID(), new SmartAFKFarm.PlayerData());
      }
   }

   @SubscribeEvent
   public static void onPlayerLogout(PlayerLoggedOutEvent event) {
      if (event.getEntity() instanceof ServerPlayer player) {
         PLAYER_MAP.remove(player.getUUID());
      }
   }

   @SubscribeEvent
   public static void onChat(ServerChatEvent event) {
      ServerPlayer player = event.getPlayer();
      if (player != null) {
         SmartAFKFarm.PlayerData data = PLAYER_MAP.get(player.getUUID());
         if (data != null) {
            data.resetActivity(player);
         }
      }
   }

   @SubscribeEvent
   public static void onContainerOpen(Open event) {
      if (event.getEntity() instanceof ServerPlayer player) {
         SmartAFKFarm.PlayerData data = PLAYER_MAP.get(player.getUUID());
         if (data != null) {
            data.resetActivity(player);
         }
      }
   }

   @SubscribeEvent
   public static void onPlayerTick(Post event) {
      if (event.getEntity() instanceof ServerPlayer idlePlayer && !FXCoreConfig.DATA.afk.enabled) {
         // Sistema desligado: mantém todos "ativos", para não kickar ninguém em massa quando for religado.
         SmartAFKFarm.PlayerData idleData = PLAYER_MAP.get(idlePlayer.getUUID());
         if (idleData != null) {
            idleData.lastActivityTime = System.currentTimeMillis();
            idleData.inCountdown = false;
            idleData.countdownSeconds = FXCoreConfig.DATA.afk.countdownSeconds;
         }

         return;
      }

      if (FXCoreConfig.DATA.afk.enabled && event.getEntity() instanceof ServerPlayer player) {
         if (!FXCoreConfig.DATA.afk.ignoreStaffAfk || !player.hasPermissions(2)) {
            if (!player.isCreative() && !player.isSpectator()) {
               SmartAFKFarm.PlayerData data = PLAYER_MAP.computeIfAbsent(player.getUUID(), k -> new SmartAFKFarm.PlayerData());
               long now = System.currentTimeMillis();
               Vec3 currentPos = player.position();
               float currentYaw = player.getYRot();
               float currentPitch = player.getXRot();
               boolean isPassenger = player.isPassenger();
               boolean isInWater = player.isInWater() || player.isInFluidType();
               boolean cameraMoved = Math.abs(currentYaw - data.lastYaw) > 0.5F || Math.abs(currentPitch - data.lastPitch) > 0.5F;
               boolean wasManualMove = currentPos.distanceToSqr(data.lastPos) > 0.002 && !isPassenger && !isInWater || cameraMoved || player.isSleeping();
               data.lastPos = currentPos;
               data.lastYaw = currentYaw;
               data.lastPitch = currentPitch;
               if (wasManualMove) {
                  data.resetActivity(player);
               } else {
                  long idleTime = now - data.lastActivityTime;
                  long maxIdleMs = FXCoreConfig.DATA.afk.maxAfkSeconds * 1000L;
                  if (idleTime >= maxIdleMs) {
                     data.inCountdown = true;
                     if (now - data.lastCountdownTick >= 1000L) {
                        data.lastCountdownTick = now;
                        if (data.countdownSeconds > 0) {
                           String formattedMsg = safeFormat(FXCoreConfig.DATA.afk.afkHudMessage, data.countdownSeconds);
                           player.displayClientMessage(Component.literal(formattedMsg), true);
                           player.playNotifySound((SoundEvent)SoundEvents.NOTE_BLOCK_PLING.value(), SoundSource.PLAYERS, 1.0F, 1.5F);
                           data.countdownSeconds--;
                        } else {
                           kickAndNotifyStaff(player);
                        }
                     }
                  }
               }
            }
         }
      }
   }

   private static void markAction(net.minecraft.world.entity.player.Player player) {
      if (FXCoreConfig.DATA.afk.countActionsAsActivity && player instanceof ServerPlayer serverPlayer) {
         SmartAFKFarm.PlayerData data = PLAYER_MAP.get(serverPlayer.getUUID());
         if (data != null) {
            data.resetActivity(serverPlayer);
         }
      }
   }

   @SubscribeEvent
   public static void onBlockBreak(BlockEvent.BreakEvent event) {
      markAction(event.getPlayer());
   }

   @SubscribeEvent
   public static void onBlockPlace(BlockEvent.EntityPlaceEvent event) {
      if (event.getEntity() instanceof net.minecraft.world.entity.player.Player player) {
         markAction(player);
      }
   }

   @SubscribeEvent
   public static void onAttack(AttackEntityEvent event) {
      markAction(event.getEntity());
   }

   @SubscribeEvent
   public static void onUseBlock(PlayerInteractEvent.RightClickBlock event) {
      markAction(event.getEntity());
   }

   @SubscribeEvent
   public static void onUseItem(PlayerInteractEvent.RightClickItem event) {
      markAction(event.getEntity());
   }

   /** Evita derrubar o servidor se alguém editar a mensagem no core.json e quebrar o %s. */
   private static String safeFormat(String template, Object value) {
      try {
         return String.format(template, value);
      } catch (RuntimeException e) {
         return template;
      }
   }

   private static void kickAndNotifyStaff(ServerPlayer player) {
      player.connection.disconnect(Component.literal(FXCoreConfig.DATA.afk.afkKickMessage));
      String formattedStaffAlert = safeFormat(FXCoreConfig.DATA.afk.staffAfkAlert, player.getScoreboardName());
      Component staffAlert = Component.literal(formattedStaffAlert);
      if (player.getServer() != null) {
         player.getServer().getPlayerList().getPlayers().forEach(p -> {
            if (p.hasPermissions(2)) {
               p.sendSystemMessage(staffAlert);
            }
         });
      }
   }

   private static class PlayerData {
      long lastActivityTime = System.currentTimeMillis();
      int countdownSeconds = FXCoreConfig.DATA.afk.countdownSeconds;
      long lastCountdownTick = 0L;
      boolean inCountdown = false;
      Vec3 lastPos = Vec3.ZERO;
      float lastYaw = 0.0F;
      float lastPitch = 0.0F;

      void resetActivity(ServerPlayer player) {
         this.lastActivityTime = System.currentTimeMillis();
         if (this.inCountdown && player != null) {
            player.displayClientMessage(Component.literal(FXCoreConfig.DATA.afk.afkCancelMessage), true);
         }

         this.countdownSeconds = FXCoreConfig.DATA.afk.countdownSeconds;
         this.inCountdown = false;
      }
   }
}
