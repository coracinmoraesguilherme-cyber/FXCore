package bz.fxcore.core.otimi;

import bz.fxcore.FXCore;
import bz.fxcore.core.database.FXPlayerData;
import bz.fxcore.core.database.PlayerDataManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedInEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;

/**
 * Limpeza de restos do antigo módulo OFF RP (removido): o time "off_rp_team" ficava salvo no scoreboard do mundo
 * e deixava o prefixo [OFF RP] nos jogadores. Pode apagar esta classe depois que todos tiverem logado uma vez.
 */
@EventBusSubscriber
public class LegacyCleanup {
   @SubscribeEvent
   public static void onServerStarted(ServerStartedEvent event) {
      Scoreboard scoreboard = event.getServer().getScoreboard();
      PlayerTeam team = scoreboard.getPlayerTeam("off_rp_team");
      if (team != null) {
         scoreboard.removePlayerTeam(team);
         FXCore.LOGGER.info("[FXCore] Time antigo do módulo OFF RP removido do scoreboard.");
      }
   }

   /** Devolve o jogador ao time de scoreboard em que estava antes de ativar o OFF RP. */
   @SubscribeEvent
   public static void onPlayerLogin(PlayerLoggedInEvent event) {
      if (event.getEntity() instanceof ServerPlayer player && player.getServer() != null) {
         FXPlayerData data = PlayerDataManager.get(player.getUUID());
         if (data != null && data.previousTeam != null && !data.previousTeam.isEmpty()) {
            Scoreboard scoreboard = player.getServer().getScoreboard();
            PlayerTeam previous = scoreboard.getPlayerTeam(data.previousTeam);
            if (previous != null && scoreboard.getPlayersTeam(player.getScoreboardName()) == null) {
               scoreboard.addPlayerToTeam(player.getScoreboardName(), previous);
            }

            data.previousTeam = "";
            PlayerDataManager.save(data);
         }
      }
   }
}
