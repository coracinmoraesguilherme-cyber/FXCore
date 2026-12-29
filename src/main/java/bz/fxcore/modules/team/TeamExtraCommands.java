package bz.fxcore.modules.team;

import bz.fxcore.core.database.PlayerDataManager;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/** Comandos de time acrescentados depois: /fxteam transfer <jogador> (repassar a liderança). */
public class TeamExtraCommands {
   public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
      for (String label : new String[]{"fxteam", "fxteams"}) {
         dispatcher.register(
            Commands.literal(label)
               .then(
                  Commands.literal("transfer")
                     .then(
                        Commands.argument("jogador", StringArgumentType.word())
                           .executes(ctx -> transfer(ctx.getSource(), StringArgumentType.getString(ctx, "jogador")))
                     )
               )
         );
      }
   }

   private static int transfer(CommandSourceStack source, String targetName) {
      try {
         ServerPlayer player = source.getPlayerOrException();
         TeamData team = TeamManager.getPlayerTeam(player.getUUID());
         if (team == null || !team.owner.equals(player.getUUID())) {
            source.sendFailure(Component.literal("§c[FXCore] Apenas o dono do time pode repassar a liderança."));
            return 0;
         }

         UUID targetUuid = PlayerDataManager.getUUIDByName(source.getServer(), targetName);
         if (targetUuid == null || !team.members.contains(targetUuid)) {
            source.sendFailure(Component.literal("§c[FXCore] O jogador precisa ser membro do seu time."));
            return 0;
         }

         if (targetUuid.equals(player.getUUID())) {
            source.sendFailure(Component.literal("§c[FXCore] Você já é o dono do time."));
            return 0;
         }

         team.owner = targetUuid;
         TeamManager.save();
         source.sendSuccess(() -> Component.literal("§a[FXCore] A liderança do time §f" + team.name + " §afoi repassada para §f" + targetName + "§a."), false);
         ServerPlayer target = source.getServer().getPlayerList().getPlayer(targetUuid);
         if (target != null) {
            target.sendSystemMessage(Component.literal("§a[FXCore] Você agora é o dono do time §f" + team.name + "§a!"));
         }

         return 1;
      } catch (CommandSyntaxException e) {
         source.sendFailure(Component.literal("§c[FXCore] Este comando só pode ser executado por um jogador."));
         return 0;
      }
   }
}
