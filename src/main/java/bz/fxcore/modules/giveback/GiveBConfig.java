package bz.fxcore.modules.giveback;

import bz.fxcore.core.config.ConfigIO;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.neoforged.fml.loading.FMLPaths;

public class GiveBConfig {
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
   private static final File CONFIG_DIR = FMLPaths.CONFIGDIR.get().resolve("fxcore").toFile();
   private static final File CONFIG_FILE = new File(CONFIG_DIR, "givebconfig.json");
   public static GiveBConfig.Data DATA = new GiveBConfig.Data();
   private static volatile Set<String> ignoredExact = Set.of();
   private static volatile Set<String> ignoredNamespaces = Set.of();

   public static void load() {
      if (!CONFIG_DIR.exists()) {
         CONFIG_DIR.mkdirs();
      }

      if (CONFIG_FILE.exists()) {
         GiveBConfig.Data loaded = ConfigIO.read(CONFIG_FILE, GiveBConfig.Data.class, GSON);
         if (loaded != null) {
            DATA = loaded;
         }
      }

      sanitize();
      rebuildIgnoredCache();
      save();
   }

   public static void save() {
      ConfigIO.write(CONFIG_FILE, DATA, GSON);
   }

   private static void sanitize() {
      GiveBConfig.Data defaults = new GiveBConfig.Data();
      if (DATA.ignoredContainers == null) {
         DATA.ignoredContainers = new ArrayList<>();
      }

      if (DATA.retentionTimeMinutes < 1) {
         DATA.retentionTimeMinutes = 1;
      }

      if (DATA.maxItemsPerType < 1L) {
         DATA.maxItemsPerType = defaults.maxItemsPerType;
      }

      if (DATA.maxDropEntitiesBeforeTransfer < 1) {
         DATA.maxDropEntitiesBeforeTransfer = defaults.maxDropEntitiesBeforeTransfer;
      }

      if (DATA.playerGuiTitle == null) {
         DATA.playerGuiTitle = defaults.playerGuiTitle;
      }

      if (DATA.staffGuiTitle == null) {
         DATA.staffGuiTitle = defaults.staffGuiTitle;
      }

      if (DATA.emptyInventoryMessage == null) {
         DATA.emptyInventoryMessage = defaults.emptyInventoryMessage;
      }

      if (DATA.staffNoItemsMessage == null) {
         DATA.staffNoItemsMessage = defaults.staffNoItemsMessage;
      }

      if (DATA.staffClearSuccessMessage == null) {
         DATA.staffClearSuccessMessage = defaults.staffClearSuccessMessage;
      }

      if (DATA.lagProtectionMessage == null) {
         DATA.lagProtectionMessage = defaults.lagProtectionMessage;
      }

      if (DATA.staffAlertMessage == null) {
         DATA.staffAlertMessage = defaults.staffAlertMessage;
      }

      if (DATA.staffWorldAlertMessage == null) {
         DATA.staffWorldAlertMessage = defaults.staffWorldAlertMessage;
      }
   }

   public static boolean isContainerIgnored(String containerId) {
      if (ignoredExact.contains(containerId)) {
         return true;
      }

      int colonIndex = containerId.indexOf(58);
      return colonIndex > 0 && ignoredNamespaces.contains(containerId.substring(0, colonIndex));
   }

   private static void rebuildIgnoredCache() {
      Set<String> exact = new HashSet<>();
      Set<String> namespaces = new HashSet<>();

      for (String entry : DATA.ignoredContainers) {
         if (entry != null) {
            String normalized = entry.trim().toLowerCase(Locale.ROOT);
            if (!normalized.isEmpty()) {
               if (normalized.endsWith(":*")) {
                  String namespace = normalized.substring(0, normalized.length() - 2);
                  if (!namespace.isEmpty()) {
                     namespaces.add(namespace);
                  }
               } else if (normalized.indexOf(58) < 0) {
                  exact.add("minecraft:" + normalized);
               } else {
                  exact.add(normalized);
               }
            }
         }
      }

      ignoredExact = exact;
      ignoredNamespaces = namespaces;
   }

   static {
      load();
   }

   public static class Data {
      public int retentionTimeMinutes = 60;
      // Antigo (por quantidade de itens). Não é mais usado: o limite agora conta pilhas, veja abaixo.
      public int maxItemsBeforeTransfer = 1000;
      // O que causa lag são as ENTIDADES de item criadas ao quebrar o container (1 por pilha), não a quantidade de itens.
      // 1728 pedras = 27 entidades (sem problema); 1000 itens que não empilham = 1000 entidades.
      public int maxDropEntitiesBeforeTransfer = 128;
      public long maxItemsPerType = 262144L;
      public List<String> ignoredContainers = new ArrayList<>();
      public String playerGuiTitle = "&8Seus Itens Recuperáveis (Pág. %page%/%max%)";
      public String staffGuiTitle = "&8Itens de %player% (Pág. %page%/%max%)";
      public String emptyInventoryMessage = "&cVocê não possui itens para resgatar.";
      public String staffNoItemsMessage = "&cO jogador %player% não possui itens para resgatar.";
      public String staffClearSuccessMessage = "&aOs itens de %player% foram limpos com sucesso.";
      public String lagProtectionMessage = "&e[AntiLag] Este container continha mais de %count% itens. Eles foram movidos com segurança para o seu /fxgiveback!";
      public String staffAlertMessage = "&c[AntiLag Staff] O jogador %player% quebrou um container com %count% itens. Movidos para o /fxgiveback.";
      public String staffWorldAlertMessage = "&c[AntiLag Staff] Um container em %pos% foi destruído por %reason% com %count% itens. Itens enviados para o /fxgiveback do dono/último criador.";
   }
}
