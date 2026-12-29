package bz.fxcore.modules.build;

import bz.fxcore.core.config.ConfigIO;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import net.neoforged.fml.loading.FMLPaths;

public class FXBuildConfig {
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
   private static final File CONFIG_DIR = FMLPaths.CONFIGDIR.get().resolve("fxcore").toFile();
   private static final File CONFIG_FILE = new File(CONFIG_DIR, "fxbuild.json");
   public static FXBuildConfig.ConfigData DATA = new FXBuildConfig.ConfigData();

   public static void load() {
      if (!CONFIG_DIR.exists()) {
         CONFIG_DIR.mkdirs();
      }

      if (!CONFIG_FILE.exists()) {
         save();
      } else {
         FXBuildConfig.ConfigData loaded = ConfigIO.read(CONFIG_FILE, FXBuildConfig.ConfigData.class, GSON);
         if (loaded != null) {
            DATA = loaded;
         }

         sanitize();
      }
   }

   public static void save() {
      ConfigIO.write(CONFIG_FILE, DATA, GSON);
   }

   private static void sanitize() {
      FXBuildConfig.ConfigData defaults = new FXBuildConfig.ConfigData();
      if (DATA.buildEnableMsg == null) {
         DATA.buildEnableMsg = defaults.buildEnableMsg;
      }

      if (DATA.buildDisableMsg == null) {
         DATA.buildDisableMsg = defaults.buildDisableMsg;
      }
   }

   public static class ConfigData {
      public boolean enableBuildModule = true;
      public String buildEnableMsg = "§a[FXBuild] §fModo de construção sem físicas §aATIVADO§f!";
      public String buildDisableMsg = "§c[FXBuild] §fModo de construção sem físicas §cDESATIVADO§f!";
   }
}
