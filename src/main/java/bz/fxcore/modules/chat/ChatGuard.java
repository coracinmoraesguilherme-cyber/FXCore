package bz.fxcore.modules.chat;

import bz.fxcore.core.database.FXPlayerData;
import bz.fxcore.core.database.PlayerDataManager;
import bz.fxcore.modules.staff.FXStaffData;
import bz.fxcore.modules.staff.TimeUtil;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * Regras que valem para QUALQUER forma de falar (chat normal, /g, /l, canais criados, mensagens privadas).
 * Ficam num lugar só para não existir atalho que escape do mute ou do slow mode.
 */
public final class ChatGuard {
   private static final Map<UUID, Map<String, Long>> LAST_MESSAGE = new ConcurrentHashMap<>();

   private ChatGuard() {
   }

   /** Barra jogador mutado ou congelado. Retorna true se pode falar; senão já avisa o jogador. */
   public static boolean canSpeak(ServerPlayer player) {
      UUID uuid = player.getUUID();
      if (FXStaffData.isMuted(uuid)) {
         long remaining = FXStaffData.getMuteRemainingTime(uuid);
         String timeText = remaining > 0L && remaining != Long.MAX_VALUE ? TimeUtil.formatTime(remaining) : "Permanente";
         player.sendSystemMessage(Component.literal("§c[FXCore] Você está mutado! Tempo restante: §f" + timeText));
         return false;
      }

      FXPlayerData data = PlayerDataManager.get(uuid);
      if (data != null && data.isFrozen) {
         player.sendSystemMessage(Component.literal("§c[FXCore] Você está congelado e não pode enviar mensagens."));
         return false;
      }

      return true;
   }

   /** Slow mode por canal (staff nível 2+ é isento). Retorna true se pode enviar agora. */
   public static boolean passesSlowMode(ServerPlayer player, ChatChannel canal) {
      if (canal.getSlow() <= 0.0 || player.hasPermissions(2)) {
         return true;
      }

      long now = System.currentTimeMillis();
      long waitMillis = (long)(canal.getSlow() * 1000.0);
      Map<String, Long> perChannel = LAST_MESSAGE.computeIfAbsent(player.getUUID(), k -> new ConcurrentHashMap<>());
      String key = canal.getCommand().toLowerCase();
      long last = perChannel.getOrDefault(key, 0L);
      if (now - last < waitMillis) {
         double remaining = (waitMillis - (now - last)) / 1000.0;
         player.sendSystemMessage(Component.literal(String.format("§c[Chat] Aguarde %.1fs para enviar outra mensagem neste canal!", remaining)));
         return false;
      }

      perChannel.put(key, now);
      return true;
   }

   public static void forget(UUID uuid) {
      LAST_MESSAGE.remove(uuid);
   }
}
