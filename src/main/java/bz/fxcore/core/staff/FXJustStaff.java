package bz.fxcore.core.staff;

import java.util.ArrayList;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent;

@EventBusSubscriber(modid = "fxcore")
public class FXJustStaff {
   private static boolean enabled = false;

   public static boolean isEnabled() {
      return enabled;
   }

   public static void setEnabled(boolean value) {
      enabled = value;
   }

   public static void toggleJustStaff(MinecraftServer server, boolean state, FXJustStaff.CommandFeedback callback) {
      enabled = state;
      if (enabled) {
         kickNonOps(server);
         callback.send("§a[FXCore] Modo JustStaff (Manutenção) §lATIVADO§a! Apenas OPs podem entrar.");
      } else {
         callback.send("§c[FXCore] Modo JustStaff (Manutenção) §lDESATIVADO§c! Entrada liberada para todos.");
      }
   }

   private static void kickNonOps(MinecraftServer server) {
      if (server != null) {
         Component kickMessage = Component.literal("§c[FXCore] O servidor entrou em modo de manutenção (JustStaff).\n§7Tente novamente mais tarde!");

         for (ServerPlayer player : new ArrayList<>(server.getPlayerList().getPlayers())) {
            if (!server.getPlayerList().isOp(player.getGameProfile())) {
               player.connection.disconnect(kickMessage);
            }
         }
      }
   }

   @SubscribeEvent
   public static void onPlayerLogin(PlayerLoggedInEvent event) {
      if (enabled) {
         if (event.getEntity() instanceof ServerPlayer player) {
            MinecraftServer server = player.getServer();
            if (server != null && !server.getPlayerList().isOp(player.getGameProfile())) {
               player.connection.disconnect(Component.literal("§c[FXCore] Servidor em manutenção exclusiva para a Staff (JustStaff)."));
            }
         }
      }
   }

   @FunctionalInterface
   public interface CommandFeedback {
      void send(String message);
   }
}
