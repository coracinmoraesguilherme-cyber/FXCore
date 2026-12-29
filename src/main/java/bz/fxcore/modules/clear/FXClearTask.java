package bz.fxcore.modules.clear;

import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent.Post;

@EventBusSubscriber
public class FXClearTask {
   private static int counter = -1;

   public static String getFormattedTimeRemaining() {
      if (!FXClearConfig.DATA.enableAutoClear) {
         return "§cDesativado";
      }

      if (counter < 0) {
         counter = limitSeconds();
      }

      int minutes = counter / 60;
      int seconds = counter % 60;
      return String.format("§e%02d:%02d", minutes, seconds);
   }

   private static long lastTickMillis = 0L;

   private static int limitSeconds() {
      return Math.max(1, FXClearConfig.DATA.clearRectIntervalMinutes) * 60;
   }

   /**
    * Conta por relógio real (e não por ticks): se o servidor estiver com lag, o tempo do aviso continua correto.
    */
   @SubscribeEvent
   public static void onServerTick(Post event) {
      if (!FXClearConfig.DATA.enableAutoClear) {
         lastTickMillis = 0L;
         return;
      }

      MinecraftServer server = event.getServer();
      if (server != null) {
         long now = System.currentTimeMillis();
         if (lastTickMillis == 0L) {
            lastTickMillis = now;
         }

         long elapsedSeconds = (now - lastTickMillis) / 1000L;
         if (elapsedSeconds > 0L) {
            lastTickMillis += elapsedSeconds * 1000L;
            int limit = limitSeconds();
            if (counter < 0 || counter > limit) {
               counter = limit;
            }

            for (long i = 0L; i < Math.min(elapsedSeconds, 120L); i++) {
               counter--;
               if (FXClearConfig.DATA.warningSeconds.contains(counter)) {
                  String msg = FXClearConfig.DATA.warningMsg.replace("{time}", String.valueOf(counter));
                  server.getPlayerList().broadcastSystemMessage(Component.literal(msg), false);
               }

               if (counter <= 0) {
                  int count = FXClearManager.clearEntities(server);
                  String successMsg = FXClearConfig.DATA.clearSuccessMsg.replace("{count}", String.valueOf(count));
                  server.getPlayerList().broadcastSystemMessage(Component.literal(successMsg), false);
                  counter = limit;
                  break;
               }
            }
         }
      }
   }
}
