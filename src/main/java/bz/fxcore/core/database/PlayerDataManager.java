package bz.fxcore.core.database;

import bz.fxcore.FXCore;
import bz.fxcore.core.otimi.server.FXTaskExecutor;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.authlib.GameProfile;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

public class PlayerDataManager {
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
   private static final File DATA_DIR = new File("config/fxcore/data/players");
   private static final Map<UUID, FXPlayerData> CACHE = new ConcurrentHashMap<>();
   private static final Map<String, UUID> NAME_TO_UUID_CACHE = new ConcurrentHashMap<>();
   // Último JSON ainda não gravado de cada jogador (evita gravar versões antigas e perder dados).
   private static final Map<UUID, String> PENDING_WRITES = new ConcurrentHashMap<>();
   private static final Object WRITE_LOCK = new Object();
   // Nomes (minúsculos) de jogadores banidos: em servidor pirata, "Fulano" e "fulano" têm UUIDs diferentes.
   private static final Map<String, UUID> BANNED_NAMES = new ConcurrentHashMap<>();

   public static void init() {
      if (!DATA_DIR.exists()) {
         DATA_DIR.mkdirs();
      }

      FXTaskExecutor.runAsync(PlayerDataManager::preloadNameCache);
   }

   private static File[] listPlayerFiles() {
      File[] files = DATA_DIR.listFiles((dir, name) -> name.endsWith(".json"));
      return files != null ? files : new File[0];
   }

   /** Lê um arquivo de jogador. Retorna null (e loga) se estiver ausente, ilegível ou corrompido. */
   private static FXPlayerData readFile(File file) {
      try (BufferedReader reader = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
         return GSON.fromJson(reader, FXPlayerData.class);
      } catch (Exception e) {
         FXCore.LOGGER.error("[FXCore] Falha ao ler dados do jogador: " + file.getName(), e);
         return null;
      }
   }

   private static void preloadNameCache() {
      for (File file : listPlayerFiles()) {
         FXPlayerData data = readFile(file);
         if (data != null && data.uuid != null && data.lastName != null && !data.lastName.isEmpty()) {
            NAME_TO_UUID_CACHE.put(data.lastName.toLowerCase(), data.uuid);
            if (data.isBanned) {
               BANNED_NAMES.put(data.lastName.toLowerCase(), data.uuid);
            }
         }
      }
   }

   public static void loadPlayerData(UUID uuid) {
      get(uuid);
   }

   public static void savePlayerData(UUID uuid) {
      FXPlayerData data = CACHE.get(uuid);
      if (data != null) {
         save(data);
         CACHE.remove(uuid);
      }
   }

   public static void evict(UUID uuid) {
      CACHE.remove(uuid);
   }

   /** Retorna os dados só se o jogador já estiver carregado em memória (nunca lê do disco). */
   public static FXPlayerData getCached(UUID uuid) {
      return CACHE.get(uuid);
   }

   /** UUID de um jogador banido com esse nome (ignora maiúsculas/minúsculas), ou null. */
   public static UUID findBannedUuidByName(String name) {
      return name == null ? null : BANNED_NAMES.get(name.toLowerCase());
   }

   /** Lê os dados sem guardar no cache (consulta rápida de jogador offline). */
   public static FXPlayerData peek(UUID uuid) {
      FXPlayerData cached = CACHE.get(uuid);
      return cached != null ? cached : loadFromDisk(uuid);
   }

   public static FXPlayerData get(UUID uuid) {
      return CACHE.computeIfAbsent(uuid, PlayerDataManager::loadFromDisk);
   }

   private static FXPlayerData loadFromDisk(UUID uuid) {
      FXPlayerData data = null;

      // Se acabou de sair e a gravação ainda não terminou, usa a versão mais nova (em memória).
      String pending = PENDING_WRITES.get(uuid);
      if (pending != null) {
         try {
            data = GSON.fromJson(pending, FXPlayerData.class);
         } catch (Exception e) {
            data = null;
         }
      }

      File file = new File(DATA_DIR, uuid.toString() + ".json");
      if (data == null && file.exists()) {
         data = readFile(file);
         if (data == null) {
            keepCorruptCopy(file);
         }
      }

      if (data == null) {
         data = new FXPlayerData();
      }

      if (data.uuid == null) {
         data.uuid = uuid;
      }

      if (data.lastName != null && !data.lastName.isEmpty()) {
         NAME_TO_UUID_CACHE.put(data.lastName.toLowerCase(), data.uuid);
      }

      return data;
   }

   /** Guarda uma cópia do arquivo ilegível antes de ele ser sobrescrito por dados novos. */
   private static void keepCorruptCopy(File file) {
      try {
         Path copy = new File(file.getParentFile(), file.getName() + ".corrompido-" + System.currentTimeMillis()).toPath();
         Files.copy(file.toPath(), copy, StandardCopyOption.REPLACE_EXISTING);
         FXCore.LOGGER.warn("[FXCore] Cópia do arquivo ilegível salva em " + copy.getFileName());
      } catch (IOException e) {
         FXCore.LOGGER.error("[FXCore] Não foi possível copiar o arquivo corrompido " + file.getName(), e);
      }
   }

   public static void save(FXPlayerData data) {
      if (data != null && data.uuid != null) {
         if (data.lastName != null && !data.lastName.isEmpty()) {
            String lowerName = data.lastName.toLowerCase();
            NAME_TO_UUID_CACHE.put(lowerName, data.uuid);
            if (data.isBanned) {
               BANNED_NAMES.put(lowerName, data.uuid);
            } else {
               BANNED_NAMES.remove(lowerName, data.uuid);
            }
         }

         // O JSON é gerado agora, na thread que chamou, para não ler o objeto enquanto outra thread o altera.
         UUID uuid = data.uuid;
         PENDING_WRITES.put(uuid, GSON.toJson(data));
         FXTaskExecutor.runAsync(() -> flush(uuid));
      }
   }

   public static void saveSync(FXPlayerData data) {
      if (data != null && data.uuid != null) {
         PENDING_WRITES.put(data.uuid, GSON.toJson(data));
         flush(data.uuid);
      }
   }

   private static void flush(UUID uuid) {
      synchronized (WRITE_LOCK) {
         String json = PENDING_WRITES.remove(uuid);
         if (json == null) {
            return;
         }

         try {
            if (!DATA_DIR.exists()) {
               DATA_DIR.mkdirs();
            }

            Path target = new File(DATA_DIR, uuid.toString() + ".json").toPath();
            Path temp = new File(DATA_DIR, uuid.toString() + ".json.tmp").toPath();
            Files.writeString(temp, json, StandardCharsets.UTF_8);

            try {
               Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
               Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
         } catch (IOException e) {
            FXCore.LOGGER.error("[FXCore] Erro ao salvar dados do jogador " + uuid, e);
         }
      }
   }

   public static UUID getUUIDByName(MinecraftServer server, String playerName) {
      if (playerName != null && !playerName.isEmpty()) {
         ServerPlayer onlinePlayer = server.getPlayerList().getPlayerByName(playerName);
         if (onlinePlayer != null) {
            UUID uuid = onlinePlayer.getUUID();
            NAME_TO_UUID_CACHE.put(playerName.toLowerCase(), uuid);
            return uuid;
         }

         UUID cachedUuid = NAME_TO_UUID_CACHE.get(playerName.toLowerCase());
         if (cachedUuid != null) {
            return cachedUuid;
         }

         for (FXPlayerData cached : CACHE.values()) {
            if (cached.lastName != null && cached.lastName.equalsIgnoreCase(playerName)) {
               NAME_TO_UUID_CACHE.put(playerName.toLowerCase(), cached.uuid);
               return cached.uuid;
            }
         }

         Optional<GameProfile> profileOpt = server.getProfileCache().get(playerName);
         if (profileOpt.isPresent()) {
            UUID uuid = profileOpt.get().getId();
            NAME_TO_UUID_CACHE.put(playerName.toLowerCase(), uuid);
            return uuid;
         }

         for (File file : listPlayerFiles()) {
            FXPlayerData data = readFile(file);
            if (data != null && data.lastName != null && data.lastName.equalsIgnoreCase(playerName)) {
               NAME_TO_UUID_CACHE.put(playerName.toLowerCase(), data.uuid);
               return data.uuid;
            }
         }

         return null;
      } else {
         return null;
      }
   }

   public static void banPlayer(UUID targetUuid, String author, String reason, String duration, long expireTimestamp) {
      FXPlayerData data = get(targetUuid);
      data.isBanned = true;
      data.banReason = reason;
      data.banAuthor = author;
      data.banExpireTimestamp = expireTimestamp;
      data.history.add(new FXPlayerData.HistoryEntry("BAN", reason, author, duration));
      save(data);
   }

   public static void mutePlayer(UUID targetUuid, String author, String reason, String duration, long expireTimestamp) {
      FXPlayerData data = get(targetUuid);
      data.isMuted = true;
      data.muteReason = reason;
      data.muteAuthor = author;
      data.muteExpireTimestamp = expireTimestamp;
      data.history.add(new FXPlayerData.HistoryEntry("MUTE", reason, author, duration));
      save(data);
   }

   public static boolean unmutePlayer(UUID targetUuid) {
      FXPlayerData data = get(targetUuid);
      if (data.isMuted) {
         data.isMuted = false;
         data.muteReason = "";
         data.muteAuthor = "";
         data.muteExpireTimestamp = 0L;
         save(data);
         return true;
      } else {
         return false;
      }
   }

   public static boolean unmutePlayer(UUID targetUuid, String author) {
      boolean unmuted = unmutePlayer(targetUuid);
      if (unmuted) {
         addHistory(targetUuid, "UNMUTE", "", author, "-");
      }

      return unmuted;
   }

   public static void addHistory(UUID targetUuid, String type, String reason, String author, String duration) {
      FXPlayerData data = get(targetUuid);
      data.history.add(new FXPlayerData.HistoryEntry(type, reason, author, duration));
      save(data);
   }

   public static boolean isPlayerMuted(UUID targetUuid) {
      FXPlayerData data = get(targetUuid);
      if (!data.isMuted) {
         return false;
      } else if (data.muteExpireTimestamp > 0L && System.currentTimeMillis() > data.muteExpireTimestamp) {
         data.isMuted = false;
         data.muteReason = "";
         data.muteAuthor = "";
         data.muteExpireTimestamp = 0L;
         save(data);
         return false;
      } else {
         return true;
      }
   }

   public static long getMuteRemainingMillis(UUID targetUuid) {
      FXPlayerData data = get(targetUuid);
      if (!isPlayerMuted(targetUuid)) {
         return 0L;
      } else {
         return data.muteExpireTimestamp > 0L && data.muteExpireTimestamp != Long.MAX_VALUE
            ? Math.max(0L, data.muteExpireTimestamp - System.currentTimeMillis())
            : Long.MAX_VALUE;
      }
   }

   public static boolean unbanPlayer(String playerName) {
      return unbanPlayer(playerName, "Console");
   }

   public static boolean unbanPlayer(String playerName, String author) {
      for (FXPlayerData cached : CACHE.values()) {
         if (cached.lastName != null && cached.lastName.equalsIgnoreCase(playerName) && cached.isBanned) {
            cached.isBanned = false;
            cached.banReason = "";
            cached.banAuthor = "";
            cached.banExpireTimestamp = 0L;
            cached.history.add(new FXPlayerData.HistoryEntry("UNBAN", "", author, "-"));
            save(cached);
            return true;
         }
      }

      for (File file : listPlayerFiles()) {
         FXPlayerData data = readFile(file);
         if (data != null && data.lastName != null && data.lastName.equalsIgnoreCase(playerName) && data.isBanned) {
            data.isBanned = false;
            data.banReason = "";
            data.banAuthor = "";
            data.banExpireTimestamp = 0L;
            data.history.add(new FXPlayerData.HistoryEntry("UNBAN", "", author, "-"));
            save(data);
            return true;
         }
      }

      return false;
   }

   public static List<String> getBannedList() {
      List<String> banned = new ArrayList<>();

      for (File file : listPlayerFiles()) {
         FXPlayerData data = readFile(file);
         if (data != null && data.isBanned) {
            String name = data.lastName != null ? data.lastName : String.valueOf(data.uuid);
            banned.add(name + " §7(Motivo: " + data.banReason + " | Por: " + data.banAuthor + ")");
         }
      }

      return banned;
   }

   public static void addNote(UUID targetUuid, String author, String text) {
      FXPlayerData data = get(targetUuid);
      int nextId = data.notes.stream().mapToInt(n -> n.id).max().orElse(0) + 1;
      data.notes.add(new FXPlayerData.NoteEntry(nextId, author, text, System.currentTimeMillis()));
      save(data);
   }

   public static boolean removeNote(UUID targetUuid, int noteId) {
      FXPlayerData data = get(targetUuid);
      boolean removed = data.notes.removeIf(n -> n.id == noteId);
      if (removed) {
         save(data);
      }

      return removed;
   }

   public static List<String> findAlts(String ip) {
      List<String> alts = new ArrayList<>();

      for (File file : listPlayerFiles()) {
         FXPlayerData data = readFile(file);
         if (data != null && data.ipHistory != null && data.ipHistory.contains(ip) && data.lastName != null) {
            alts.add(data.lastName);
         }
      }

      return alts;
   }
}
