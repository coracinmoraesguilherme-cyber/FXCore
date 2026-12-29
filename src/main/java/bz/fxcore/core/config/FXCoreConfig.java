package bz.fxcore.core.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import net.neoforged.fml.loading.FMLPaths;

public class FXCoreConfig {
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
   private static final File CONFIG_DIR = FMLPaths.CONFIGDIR.get().resolve("fxcore").toFile();
   private static final File CONFIG_FILE = new File(CONFIG_DIR, "core.json");
   public static FXCoreConfig.ConfigData DATA = new FXCoreConfig.ConfigData();

   public static void load() {
      if (!CONFIG_DIR.exists()) {
         CONFIG_DIR.mkdirs();
      }

      if (!CONFIG_FILE.exists()) {
         save();
      } else {
         FXCoreConfig.ConfigData loaded = ConfigIO.read(CONFIG_FILE, FXCoreConfig.ConfigData.class, GSON);
         if (loaded != null) {
            DATA = loaded;
         }

         sanitize();
      }
   }

   public static void save() {
      ConfigIO.write(CONFIG_FILE, DATA, GSON);
   }

   /** Corrige valores impossíveis ou ausentes (nulos, zero, negativos) para o servidor nunca quebrar por causa da config. */
   private static void sanitize() {
      ConfigData data = DATA;
      FXCoreConfig.ConfigData.AfkSettings defaults = new FXCoreConfig.ConfigData.AfkSettings();
      if (data.afk == null) {
         data.afk = new FXCoreConfig.ConfigData.AfkSettings();
      }

      FXCoreConfig.ConfigData.AfkSettings afk = data.afk;
      if (afk.maxAfkSeconds < 10) {
         afk.maxAfkSeconds = 10;
      }

      if (afk.countdownSeconds < 1) {
         afk.countdownSeconds = 1;
      }

      if (afk.afkHudMessage == null) {
         afk.afkHudMessage = defaults.afkHudMessage;
      }

      if (afk.afkKickMessage == null) {
         afk.afkKickMessage = defaults.afkKickMessage;
      }

      if (afk.staffAfkAlert == null) {
         afk.staffAfkAlert = defaults.staffAfkAlert;
      }

      if (afk.afkCancelMessage == null) {
         afk.afkCancelMessage = defaults.afkCancelMessage;
      }

      if (data.lag == null) {
         data.lag = new FXCoreConfig.ConfigData.LagSettings();
      }

      FXCoreConfig.ConfigData.LagSettings lagDefaults = new FXCoreConfig.ConfigData.LagSettings();
      if (data.lag.checkIntervalSeconds < 5) {
         data.lag.checkIntervalSeconds = 5;
      }

      if (data.lag.msptAlert < 10.0) {
         data.lag.msptAlert = lagDefaults.msptAlert;
      }

      if (data.lag.entitiesPerChunkWarn < 1) {
         data.lag.entitiesPerChunkWarn = lagDefaults.entitiesPerChunkWarn;
      }

      if (data.lag.itemEntitiesPerChunkWarn < 1) {
         data.lag.itemEntitiesPerChunkWarn = lagDefaults.itemEntitiesPerChunkWarn;
      }

      if (data.lag.sameTypePerChunkWarn < 1) {
         data.lag.sameTypePerChunkWarn = lagDefaults.sameTypePerChunkWarn;
      }

      if (data.lag.hoppersPerChunkWarn < 1) {
         data.lag.hoppersPerChunkWarn = lagDefaults.hoppersPerChunkWarn;
      }

      if (data.lag.blockEntitiesPerChunkWarn < 1) {
         data.lag.blockEntitiesPerChunkWarn = lagDefaults.blockEntitiesPerChunkWarn;
      }

      if (data.lag.alertCooldownSeconds < 10) {
         data.lag.alertCooldownSeconds = 10;
      }

      if (data.lag.maxAlertsPerCheck < 1) {
         data.lag.maxAlertsPerCheck = 1;
      }

      if (data.lag.alertPermissionLevel < 1 || data.lag.alertPermissionLevel > 4) {
         data.lag.alertPermissionLevel = 2;
      }

      if (data.teamMaxMembers < 0) {
         data.teamMaxMembers = 0;
      }

      if (data.teamInviteExpireSeconds < 10) {
         data.teamInviteExpireSeconds = 10;
      }
   }

   public static class ConfigData {
      public boolean warningsEnabled = true;
      // Times: 0 = sem limite de membros. Convites expiram depois de teamInviteExpireSeconds.
      public int teamMaxMembers = 0;
      public int teamInviteExpireSeconds = 60;
      public FXCoreConfig.ConfigData.AfkSettings afk = new FXCoreConfig.ConfigData.AfkSettings();
      public FXCoreConfig.ConfigData.LagSettings lag = new FXCoreConfig.ConfigData.LagSettings();

      public static class LagSettings {
         public boolean enabled = true;
         // de quantos em quantos segundos o servidor é examinado
         public int checkIntervalSeconds = 30;
         // aviso geral quando o MSPT médio passa disso (50 ms = limite dos 20 TPS)
         public double msptAlert = 45.0;
         public int entitiesPerChunkWarn = 150;
         public int itemEntitiesPerChunkWarn = 200;
         public int sameTypePerChunkWarn = 80;
         public int hoppersPerChunkWarn = 40;
         public int blockEntitiesPerChunkWarn = 300;
         // a mesma chunk só volta a avisar depois deste tempo
         public int alertCooldownSeconds = 300;
         public int maxAlertsPerCheck = 3;
         // quem recebe os avisos
         public int alertPermissionLevel = 2;
      }

      public static class AfkSettings {
         public boolean enabled = true;
         public int maxAfkSeconds = 300;
         public boolean ignoreStaffAfk = true;
         // false = só movimento/câmera/chat/inventário contam como atividade (anti AFK-farm com auto-clicker).
         // true  = quebrar/colocar bloco, atacar e usar item também contam (quem minera ou pesca parado não é kickado).
         public boolean countActionsAsActivity = false;
         public int countdownSeconds = 15;
         public String afkHudMessage = "§c§l[AFK] §fVocê será desconectado em §e§l%s§fs! Mova-se!";
         public String afkKickMessage = "§c[FXCore AntiLag]\n\n§fVocê foi desconectado por inatividade / Farm AFK.";
         public String staffAfkAlert = "§c§l[FXCore] §fO jogador §e%s §ffoi desconectado por §cAFK§f.";
         public String afkCancelMessage = "§a[FXCore] Contagem AFK cancelada!";
      }
   }
}
