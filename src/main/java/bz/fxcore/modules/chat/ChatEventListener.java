package bz.fxcore.modules.chat;

import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent;

@EventBusSubscriber(modid = "fxcore")
public class ChatEventListener {
   @SubscribeEvent
   public static void onServerChat(ServerChatEvent event) {
      event.setCanceled(true);
      ServerPlayer player = event.getPlayer();
      String canalAtual = ChatCommand.CANAL_ATUAL_JOGADOR.getOrDefault(player.getUUID(), "l");
      // Mute, congelamento e slow mode são checados dentro de enviarMensagemCanal (valem também para /g, /l etc.).
      ChatCommand.enviarMensagemCanal(player, canalAtual, event.getRawText());
   }

   @SubscribeEvent
   public static void onPlayerLogout(PlayerLoggedOutEvent event) {
      if (event.getEntity() instanceof ServerPlayer player) {
         UUID uuid = player.getUUID();
         ChatGuard.forget(uuid);
         ChatCommand.CANAL_ATUAL_JOGADOR.remove(uuid);
         ChatCommand.ULTIMA_CONVERSA.remove(uuid);
      }
   }
}
