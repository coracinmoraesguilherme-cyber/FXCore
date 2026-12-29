package bz.fxcore.modules.giveback;

import bz.fxcore.FXCore;
import bz.fxcore.core.database.FXPlayerData;
import bz.fxcore.core.database.PlayerDataManager;
import bz.fxcore.core.otimi.server.FXTaskExecutor;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent.Post;

@EventBusSubscriber(modid = "fxcore")
public class GiveBManager {
   public static final Map<UUID, List<GiveBManager.StoredDrop>> RECOVERABLE_DROPS = new ConcurrentHashMap<>();
   private static final File DATA_DIR = new File("config/fxcore/data/giveback");
   // Último conteúdo ainda não gravado de cada jogador ("" = apagar o arquivo).
   private static final Map<UUID, String> PENDING_WRITES = new ConcurrentHashMap<>();
   private static final Object WRITE_LOCK = new Object();
   private static volatile MinecraftServer server;
   private static int tickCounter = 0;

   // ---------------------------------------------------------------- ciclo de vida

   @SubscribeEvent
   public static void onServerStarted(ServerStartedEvent event) {
      server = event.getServer();
      loadAll(event.getServer());
   }

   @SubscribeEvent
   public static void onServerStopping(ServerStoppingEvent event) {
      // Grava tudo o que ainda estiver pendente antes de o servidor fechar.
      for (UUID uuid : new ArrayList<>(RECOVERABLE_DROPS.keySet())) {
         persist(uuid);
      }

      for (UUID uuid : new ArrayList<>(PENDING_WRITES.keySet())) {
         flush(uuid);
      }
   }

   @SubscribeEvent
   public static void onServerTick(Post event) {
      if (++tickCounter % 100 == 0) {
         cleanAllExpiredDrops();
      }
   }

   // ---------------------------------------------------------------- operações

   public static void addDrop(UUID playerUUID, ItemStack stack, long amount) {
      if (!stack.isEmpty() && amount > 0L) {
         List<GiveBManager.StoredDrop> drops = RECOVERABLE_DROPS.computeIfAbsent(playerUUID, k -> Collections.synchronizedList(new ArrayList<>()));
         synchronized (drops) {
            boolean updated = false;

            for (GiveBManager.StoredDrop drop : drops) {
               if (ItemStack.isSameItemSameComponents(drop.item, stack)) {
                  long maxAllowed = GiveBConfig.DATA.maxItemsPerType;
                  if (drop.count < maxAllowed) {
                     drop.count = Math.min(maxAllowed, drop.count + amount);
                  }

                  // Juntar itens renova o prazo, para os novos não expirarem junto com o stack antigo.
                  drop.timestamp = System.currentTimeMillis();

                  updated = true;
                  break;
               }
            }

            if (!updated) {
               long initialAmount = Math.min(GiveBConfig.DATA.maxItemsPerType, amount);
               drops.add(new GiveBManager.StoredDrop(stack.copy(), initialAmount));
            }
         }

         FXCore.LOGGER.info("[GiveBack] Guardado para {}: {}x {}", playerUUID, amount, BuiltInRegistries.ITEM.getKey(stack.getItem()));
         updateGivebackStatus(playerUUID);
         persist(playerUUID);
      }
   }

   public static void cleanExpiredDrops(UUID playerUUID) {
      List<GiveBManager.StoredDrop> drops = RECOVERABLE_DROPS.get(playerUUID);
      if (drops != null) {
         long retentionMillis = GiveBConfig.DATA.retentionTimeMinutes * 60L * 1000L;
         long now = System.currentTimeMillis();
         boolean changed;
         synchronized (drops) {
            changed = drops.removeIf(drop -> now - drop.timestamp > retentionMillis);
            if (drops.isEmpty()) {
               RECOVERABLE_DROPS.remove(playerUUID);
            }
         }

         updateGivebackStatus(playerUUID);
         if (changed) {
            persist(playerUUID);
         }
      }
   }

   public static void cleanAllExpiredDrops() {
      if (!RECOVERABLE_DROPS.isEmpty()) {
         long retentionMillis = GiveBConfig.DATA.retentionTimeMinutes * 60L * 1000L;
         long now = System.currentTimeMillis();

         for (Map.Entry<UUID, List<GiveBManager.StoredDrop>> entry : RECOVERABLE_DROPS.entrySet()) {
            UUID uuid = entry.getKey();
            List<GiveBManager.StoredDrop> drops = entry.getValue();
            if (drops != null) {
               boolean changed;
               boolean empty;
               synchronized (drops) {
                  changed = drops.removeIf(drop -> now - drop.timestamp > retentionMillis);
                  empty = drops.isEmpty();
               }

               if (empty) {
                  RECOVERABLE_DROPS.remove(uuid, drops);
               }

               if (changed) {
                  FXCore.LOGGER.info("[GiveBack] Itens expirados removidos de {}.", uuid);
                  updateGivebackStatus(uuid);
                  persist(uuid);
               }
            }
         }
      }
   }

   public static boolean canAccessGiveback(ServerPlayer player) {
      FXPlayerData data = PlayerDataManager.get(player.getUUID());
      if (data != null && data.isFrozen) {
         player.sendSystemMessage(Component.literal("§c[FXCore] Você está congelado e não pode acessar o Giveback."));
         return false;
      } else {
         return true;
      }
   }

   public static void clearDrops(UUID playerUUID) {
      List<GiveBManager.StoredDrop> removed = RECOVERABLE_DROPS.remove(playerUUID);
      if (removed != null && !removed.isEmpty()) {
         FXCore.LOGGER.info("[GiveBack] Itens de {} removidos da lista ({} pilhas).", playerUUID, removed.size());
      }

      updateGivebackStatus(playerUUID);
      persist(playerUUID);
   }

   public static boolean hasDrops(UUID playerUUID) {
      List<GiveBManager.StoredDrop> drops = RECOVERABLE_DROPS.get(playerUUID);
      return drops != null && !drops.isEmpty();
   }

   public static void updateGivebackStatus(UUID playerUUID) {
      // Só atualiza quem já está carregado (online); não cria cache para jogadores offline.
      FXPlayerData data = PlayerDataManager.getCached(playerUUID);
      if (data != null) {
         data.hasGivebackActive = hasDrops(playerUUID);
      }
   }

   public static Component parseColor(String text) {
      return Component.literal(text.replace("&", "§"));
   }

   // ---------------------------------------------------------------- persistência em disco

   /**
    * Grava os itens recuperáveis do jogador em config/fxcore/data/giveback/&lt;uuid&gt;.snbt.
    * Deve ser chamado sempre que a lista mudar (na thread do servidor).
    */
   public static void persist(UUID playerUUID) {
      MinecraftServer srv = server;
      if (srv == null) {
         return;
      }

      String text = "";
      List<GiveBManager.StoredDrop> drops = RECOVERABLE_DROPS.get(playerUUID);
      if (drops != null) {
         ListTag list = new ListTag();
         synchronized (drops) {
            for (GiveBManager.StoredDrop drop : drops) {
               try {
                  CompoundTag entry = new CompoundTag();
                  entry.put("item", drop.item.save(srv.registryAccess()));
                  entry.putLong("count", drop.count);
                  entry.putLong("time", drop.timestamp);
                  list.add(entry);
               } catch (Exception e) {
                  FXCore.LOGGER.error("[FXCore] Não foi possível gravar um item do giveback de " + playerUUID, e);
               }
            }
         }

         if (!list.isEmpty()) {
            CompoundTag root = new CompoundTag();
            root.put("drops", list);
            text = root.toString();
         }
      }

      PENDING_WRITES.put(playerUUID, text);
      FXTaskExecutor.runAsync(() -> flush(playerUUID));
   }

   private static void flush(UUID playerUUID) {
      synchronized (WRITE_LOCK) {
         String text = PENDING_WRITES.remove(playerUUID);
         if (text == null) {
            return;
         }

         File file = new File(DATA_DIR, playerUUID.toString() + ".snbt");
         try {
            if (text.isEmpty()) {
               Files.deleteIfExists(file.toPath());
               return;
            }

            if (!DATA_DIR.exists()) {
               DATA_DIR.mkdirs();
            }

            Path temp = new File(DATA_DIR, playerUUID.toString() + ".snbt.tmp").toPath();
            Files.writeString(temp, text, StandardCharsets.UTF_8);

            try {
               Files.move(temp, file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
               Files.move(temp, file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
         } catch (IOException e) {
            FXCore.LOGGER.error("[FXCore] Erro ao salvar o giveback de " + playerUUID, e);
         }
      }
   }

   private static void loadAll(MinecraftServer srv) {
      File[] files = DATA_DIR.listFiles((dir, name) -> name.endsWith(".snbt"));
      if (files == null) {
         return;
      }

      int totalStacks = 0;
      for (File file : files) {
         String fileName = file.getName();
         UUID uuid;
         try {
            uuid = UUID.fromString(fileName.substring(0, fileName.length() - ".snbt".length()));
         } catch (IllegalArgumentException e) {
            continue;
         }

         try {
            CompoundTag root = TagParser.parseTag(Files.readString(file.toPath(), StandardCharsets.UTF_8));
            ListTag list = root.getList("drops", Tag.TAG_COMPOUND);
            List<GiveBManager.StoredDrop> drops = Collections.synchronizedList(new ArrayList<>());

            for (int i = 0; i < list.size(); i++) {
               try {
                  CompoundTag entry = list.getCompound(i);
                  Optional<ItemStack> parsed = ItemStack.parse(srv.registryAccess(), entry.get("item"));
                  if (parsed.isPresent() && !parsed.get().isEmpty()) {
                     drops.add(new GiveBManager.StoredDrop(parsed.get(), entry.getLong("count"), entry.getLong("time")));
                  }
               } catch (Exception e) {
                  FXCore.LOGGER.error("[FXCore] Item inválido ignorado em " + fileName, e);
               }
            }

            if (!drops.isEmpty()) {
               RECOVERABLE_DROPS.put(uuid, drops);
               totalStacks += drops.size();
            }
         } catch (Exception e) {
            FXCore.LOGGER.error("[FXCore] Não foi possível carregar o giveback " + fileName, e);
         }
      }

      if (totalStacks > 0) {
         FXCore.LOGGER.info("[FXCore] Giveback: " + totalStacks + " pilhas recuperadas do disco.");
      }
   }

   public static class StoredDrop {
      public final ItemStack item;
      public long count;
      public volatile long timestamp;

      public StoredDrop(ItemStack item, long count) {
         this(item, count, System.currentTimeMillis());
      }

      public StoredDrop(ItemStack item, long count, long timestamp) {
         this.item = item;
         this.count = count;
         this.timestamp = timestamp;
      }
   }
}
