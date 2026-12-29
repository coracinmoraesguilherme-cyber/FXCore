package bz.fxcore.modules.team;

import bz.fxcore.FXCore;
import bz.fxcore.core.config.ConfigIO;
import bz.fxcore.core.config.FXCoreConfig;
import bz.fxcore.core.otimi.server.FXTaskExecutor;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import java.io.File;
import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.atomic.AtomicReference;
import java.lang.reflect.Type;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class TeamManager {
   private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
   private static final File FILE = new File("config/fxcore/data/teams.json");
   private static final Map<String, TeamData> TEAMS = new ConcurrentHashMap<>();
   private static final Map<UUID, String> PLAYER_TEAM_MAP = new ConcurrentHashMap<>();
   private static final Map<UUID, TeamManager.PendingInvite> PENDING_INVITES = new ConcurrentHashMap<>();
   private static final java.util.Set<String> RESERVED_NAMES = java.util.Set.of(
      "adm", "admin", "administrador", "staff", "mod", "moderador", "owner", "dono", "fx", "fxsmp", "helper", "ajudante", "server", "servidor", "console"
   );

   private static final class PendingInvite {
      final String teamId;
      final long expiresAt;

      PendingInvite(String teamId, long expiresAt) {
         this.teamId = teamId;
         this.expiresAt = expiresAt;
      }
   }
   private static final AtomicReference<String> PENDING_JSON = new AtomicReference<>();

   public static void init() {
      if (!FILE.getParentFile().exists()) {
         FILE.getParentFile().mkdirs();
      }

      if (FILE.exists()) {
         try (BufferedReader reader = Files.newBufferedReader(FILE.toPath(), StandardCharsets.UTF_8)) {
            Type type = (new TypeToken<Map<String, TeamData>>() {}).getType();
            Map<String, TeamData> loaded = (Map<String, TeamData>)GSON.fromJson(reader, type);
            if (loaded != null) {
               TEAMS.putAll(loaded);

               for (TeamData team : TEAMS.values()) {
                  for (UUID member : team.members) {
                     PLAYER_TEAM_MAP.put(member, team.id);
                  }
               }
            }
         } catch (Exception e) {
            FXCore.LOGGER.error("[FXCore] Erro ao ler teams.json (cópia do arquivo guardada)", e);
            ConfigIO.keepCopy(FILE);
         }
      }
   }

   public static void invitePlayer(UUID player, String teamId) {
      long ttlMillis = Math.max(10, FXCoreConfig.DATA.teamInviteExpireSeconds) * 1000L;
      PENDING_INVITES.put(player, new TeamManager.PendingInvite(teamId, System.currentTimeMillis() + ttlMillis));
   }

   /** Retorna o id do time do convite, ou null se não houver convite ou ele já expirou. */
   public static String getPendingInvite(UUID player) {
      TeamManager.PendingInvite invite = PENDING_INVITES.get(player);
      if (invite == null) {
         return null;
      }

      if (System.currentTimeMillis() > invite.expiresAt) {
         PENDING_INVITES.remove(player);
         return null;
      }

      return invite.teamId;
   }

   public static void removeInvite(UUID player) {
      PENDING_INVITES.remove(player);
   }

   public static boolean isFull(TeamData team) {
      int max = FXCoreConfig.DATA.teamMaxMembers;
      return max > 0 && team.members.size() >= max;
   }

   /**
    * Valida nome e tag de um time. Retorna a mensagem de erro, ou null se estiver tudo certo.
    * excludeTeamId: time que está sendo editado (para não conflitar consigo mesmo). staff pode usar nomes reservados.
    */
   public static String validateNameAndTag(String name, String tag, String excludeTeamId, boolean staff) {
      if (name == null || name.length() < 2 || name.length() > 16 || !name.matches("[\\p{L}\\p{N}_]+")) {
         return "§c[FXCore] O nome do time deve ter de 2 a 16 caracteres (letras, números ou _).";
      }

      if (tag == null || tag.length() < 2 || tag.length() > 5 || !tag.matches("[\\p{L}\\p{N}_]+")) {
         return "§c[FXCore] A tag do time deve ter de 2 a 5 caracteres (letras, números ou _).";
      }

      if (!staff && (RESERVED_NAMES.contains(name.toLowerCase()) || RESERVED_NAMES.contains(tag.toLowerCase()))) {
         return "§c[FXCore] Esse nome ou tag é reservado.";
      }

      for (TeamData other : TEAMS.values()) {
         if (excludeTeamId == null || !other.id.equals(excludeTeamId)) {
            if (other.tag != null && other.tag.equalsIgnoreCase(tag)) {
               return "§c[FXCore] Já existe um time com essa tag.";
            }

            if (other.name != null && other.name.equalsIgnoreCase(name)) {
               return "§c[FXCore] Já existe um time com esse nome.";
            }
         }
      }

      return null;
   }

   public static boolean hasTeam(UUID player) {
      return PLAYER_TEAM_MAP.containsKey(player);
   }

   public static TeamData getPlayerTeam(UUID player) {
      String id = PLAYER_TEAM_MAP.get(player);
      return id != null ? TEAMS.get(id) : null;
   }

   public static TeamData createTeam(String name, String tag, UUID owner, String ownerName) {
      if (hasTeam(owner)) {
         return null;
      }

      String baseId = "fx_" + ownerName.toLowerCase();
      String id = baseId;
      int suffix = 2;
      while (TEAMS.containsKey(id)) {
         id = baseId + "_" + suffix++;
      }

      TeamData team = new TeamData(id, name, tag, owner);
      TEAMS.put(id, team);
      PLAYER_TEAM_MAP.put(owner, id);
      save();
      return team;
   }

   public static void addMember(TeamData team, UUID player) {
      if (!team.members.contains(player)) {
         team.members.add(player);
      }

      PLAYER_TEAM_MAP.put(player, team.id);
      save();
   }

   public static boolean removeMember(TeamData team, UUID player) {
      boolean removed = team.members.remove(player);
      PLAYER_TEAM_MAP.remove(player);
      if (removed) {
         save();
      }

      return removed;
   }

   public static void deleteTeam(String teamId) {
      TeamData team = TEAMS.remove(teamId);
      if (team != null) {
         for (UUID member : team.members) {
            PLAYER_TEAM_MAP.remove(member);
         }

         save();
      }
   }

   public static Collection<TeamData> getAllTeams() {
      return TEAMS.values();
   }

   public static void save() {
      // O JSON é gerado na thread atual (os dados podem mudar depois) e só a gravação em disco é assíncrona.
      PENDING_JSON.set(GSON.toJson(TEAMS));
      FXTaskExecutor.runAsync(TeamManager::flush);
   }

   private static void flush() {
      synchronized (FILE) {
         String json = PENDING_JSON.getAndSet(null);
         if (json == null) {
            return;
         }

         try {
            if (!FILE.getParentFile().exists()) {
               FILE.getParentFile().mkdirs();
            }

            Path target = FILE.toPath();
            Path temp = new File(FILE.getParentFile(), FILE.getName() + ".tmp").toPath();
            Files.writeString(temp, json, StandardCharsets.UTF_8);

            try {
               Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
               Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
         } catch (IOException e) {
            FXCore.LOGGER.error("[FXCore] Erro ao salvar teams.json", e);
         }
      }
   }
}
