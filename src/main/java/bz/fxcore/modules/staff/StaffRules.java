package bz.fxcore.modules.staff;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/** Regras de hierarquia: quem pode punir quem. */
public final class StaffRules {
   private StaffRules() {
   }

   public static int levelOf(CommandSourceStack source) {
      for (int level = 4; level >= 1; level--) {
         if (source.hasPermission(level)) {
            return level;
         }
      }

      return 0;
   }

   public static int levelOf(MinecraftServer server, UUID uuid, String name) {
      ServerPlayer online = server.getPlayerList().getPlayer(uuid);
      if (online != null) {
         for (int level = 4; level >= 1; level--) {
            if (online.hasPermissions(level)) {
               return level;
            }
         }

         return 0;
      }

      return server.getProfilePermissions(new GameProfile(uuid, name));
   }

   /**
    * Console e command blocks podem tudo. Jogadores não podem punir a si mesmos, nem alguém da staff (nível 2+)
    * com nível igual ou maior que o seu. Em caso de bloqueio, já envia o motivo ao executor.
    */
   public static boolean canPunish(CommandSourceStack source, UUID targetUuid, String targetName) {
      ServerPlayer self = source.getPlayer();
      if (self == null) {
         return true;
      }

      if (self.getUUID().equals(targetUuid)) {
         source.sendFailure(Component.literal("§c[FXCore] Você não pode aplicar essa punição em si mesmo."));
         return false;
      }

      int targetLevel = levelOf(source.getServer(), targetUuid, targetName);
      if (targetLevel >= 2 && targetLevel >= levelOf(source)) {
         source.sendFailure(Component.literal("§c[FXCore] Você não pode punir alguém da staff com cargo igual ou superior ao seu."));
         return false;
      }

      return true;
   }
}
