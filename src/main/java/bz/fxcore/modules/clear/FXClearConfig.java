package bz.fxcore.modules.clear;

import bz.fxcore.core.config.ConfigIO;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.util.ArrayList;
import java.util.List;
import net.neoforged.fml.loading.FMLPaths;

public class FXClearConfig {
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
   private static final File CONFIG_DIR = FMLPaths.CONFIGDIR.get().resolve("fxcore").toFile();
   private static final File CONFIG_FILE = new File(CONFIG_DIR, "fxclear.json");
   public static FXClearConfig.ConfigData DATA = new FXClearConfig.ConfigData();

   public static void load() {
      if (!CONFIG_DIR.exists()) {
         CONFIG_DIR.mkdirs();
      }

      if (!CONFIG_FILE.exists()) {
         save();
      } else {
         FXClearConfig.ConfigData loaded = ConfigIO.read(CONFIG_FILE, FXClearConfig.ConfigData.class, GSON);
         if (loaded != null) {
            DATA = loaded;
         }

         sanitize();
      }
   }

   public static void save() {
      ConfigIO.write(CONFIG_FILE, DATA, GSON);
   }

   /** Evita intervalo zero (limpar a cada segundo), listas nulas e jogadores na lista de limpeza. */
   private static void sanitize() {
      FXClearConfig.ConfigData defaults = new FXClearConfig.ConfigData();
      FXClearConfig.ConfigData data = DATA;
      if (data.clearRectIntervalMinutes < 1) {
         data.clearRectIntervalMinutes = 1;
      }

      int limitSeconds = data.clearRectIntervalMinutes * 60;
      if (data.warningSeconds == null) {
         data.warningSeconds = new ArrayList<>(defaults.warningSeconds);
      } else {
         data.warningSeconds = new ArrayList<>(data.warningSeconds.stream().filter(s -> s != null && s > 0 && s < limitSeconds).distinct().toList());
      }

      if (data.itemWhitelist == null) {
         data.itemWhitelist = new ArrayList<>(defaults.itemWhitelist);
      } else {
         data.itemWhitelist = new ArrayList<>(data.itemWhitelist.stream().filter(s -> s != null && !s.isEmpty()).toList());
      }

      if (data.entityTargetList == null) {
         data.entityTargetList = new ArrayList<>(defaults.entityTargetList);
      } else {
         data.entityTargetList = new ArrayList<>(
            data.entityTargetList.stream().filter(s -> s != null && !s.isEmpty() && !s.equals("minecraft:player")).toList()
         );
      }

      if (data.minItemAgeSeconds < 0) {
         data.minItemAgeSeconds = 0;
      }

      if (data.warningMsg == null) {
         data.warningMsg = defaults.warningMsg;
      }

      if (data.clearSuccessMsg == null) {
         data.clearSuccessMsg = defaults.clearSuccessMsg;
      }
   }

   public static class ConfigData {
      public boolean enableAutoClear = true;
      public int clearRectIntervalMinutes = 5;
      public List<Integer> warningSeconds = new ArrayList<>(List.of(60, 30, 10, 5, 4, 3, 2, 1));
      public String warningMsg = "§e[FXClear] §fA limpeza do chão ocorrerá em §c{time} §fsegundos!";
      public List<String> itemWhitelist = new ArrayList<>(List.of("minecraft:netherite_block", "minecraft:diamond_block"));
      public List<String> entityTargetList = new ArrayList<>(List.of("minecraft:item", "minecraft:experience_orb"));
      // Itens soltos há menos que isto (ex.: drops de morte) não são apagados na limpeza.
      public int minItemAgeSeconds = 30;
      public String clearSuccessMsg = "§a[FXClear] §fRemovidos §e{count} §fitens/entidades do chão!";
   }
}
