package bz.fxcore.core.database;

import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent;

@EventBusSubscriber(modid = "fxcore")
public class PlayerConnectionHandler {
   private static boolean isActiveBan(FXPlayerData data) {
      return data != null && data.isBanned && (data.banExpireTimestamp <= 0L || System.currentTimeMillis() <= data.banExpireTimestamp);
   }

   /**
    * Servidor pirata: o UUID depende das maiúsculas/minúsculas do nome, então "Fulano" e "fulano" são contas diferentes.
    * Para o ban valer também para quem troca a caixa das letras, o nome banido é conferido aqui.
    * (Em servidor premium isso não é feito: lá o nome pode mudar de dono.)
    */
   private static FXPlayerData findBanByNameVariant(ServerPlayer player) {
      MinecraftServer server = player.getServer();
      if (server == null || server.usesAuthentication()) {
         return null;
      }

      UUID bannedUuid = PlayerDataManager.findBannedUuidByName(player.getGameProfile().getName());
      if (bannedUuid == null || bannedUuid.equals(player.getUUID())) {
         return null;
      }

      FXPlayerData other = PlayerDataManager.peek(bannedUuid);
      return isActiveBan(other) ? other : null;
   }

   @SubscribeEvent
   public static void onPlayerLogin(PlayerLoggedInEvent event) {
      if (event.getEntity() instanceof ServerPlayer player) {
         FXPlayerData data = PlayerDataManager.get(player.getUUID());
         FXPlayerData activeBan = isActiveBan(data) ? data : findBanByNameVariant(player);
         if (activeBan != null) {
            String reason = activeBan.banReason != null && !activeBan.banReason.isEmpty() ? activeBan.banReason : "Não especificado";
            String author = activeBan.banAuthor != null && !activeBan.banAuthor.isEmpty() ? activeBan.banAuthor : "Administração";
            player.connection.disconnect(Component.literal("§c[FXCore] Você está banido deste servidor!\n§7Motivo: §f" + reason + "\n§7Autor: §f" + author));
            return;
         }

         if (data.isBanned) {
            // ban temporário que já expirou
            data.isBanned = false;
            data.banReason = "";
            data.banAuthor = "";
            data.banExpireTimestamp = 0L;
         }

         data.lastConnectionTimestamp = System.currentTimeMillis();
         String currentIp = player.getIpAddress();
         String currentName = player.getName().getString();
         data.lastName = currentName;
         if (!data.ipHistory.contains(currentIp)) {
            data.ipHistory.add(currentIp);
         }

         PlayerDataManager.save(data);
      }
   }

   @SubscribeEvent
   public static void onPlayerLogout(PlayerLoggedOutEvent event) {
      if (event.getEntity() instanceof ServerPlayer player) {
         PlayerDataManager.savePlayerData(player.getUUID());
      }
   }
}
