package bz.fxcore.core.otimi.chunk;

import bz.fxcore.FXCore;
import bz.fxcore.core.otimi.server.FXTaskExecutor;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.AABB;

public class FXChunkBan {
   private static final Gson GSON = new Gson();
   private static final File BACKUP_DIR = new File("config/fxcore/backups");
   private static final long CONFIRM_WINDOW_MS = 15_000L;
   private static final Map<String, Long> PENDING_CONFIRMATIONS = new ConcurrentHashMap<>();

   // ---------------------------------------------------------------- arquivos de backup

   private static String baseName(ServerLevel level, ChunkPos pos) {
      String dimensionName = level.dimension().location().getPath();
      String safeX = String.valueOf(pos.x).replace("-", "neg");
      String safeZ = String.valueOf(pos.z).replace("-", "neg");
      return String.format("chunk_%s_%s_%s", dimensionName, safeX, safeZ);
   }

   /** Formato novo: JSON comprimido (.json.gz). */
   private static File getBackupFile(ServerLevel level, ChunkPos pos) {
      return new File(BACKUP_DIR, baseName(level, pos) + ".json.gz");
   }

   /** Formato antigo (versões 2.0.x): JSON puro, ainda lido no rollback. */
   private static File getLegacyBackupFile(ServerLevel level, ChunkPos pos) {
      return new File(BACKUP_DIR, baseName(level, pos) + ".json");
   }

   // ---------------------------------------------------------------- confirmação

   /** Retorna true se o comando deve parar aqui (primeira chamada) e esperar a repetição para confirmar. */
   private static boolean needsConfirmation(String action, ServerLevel level, ChunkPos pos, CommandFeedback callback, String warning) {
      long now = System.currentTimeMillis();
      PENDING_CONFIRMATIONS.values().removeIf(time -> now - time > CONFIRM_WINDOW_MS);
      String key = action + ":" + level.dimension().location() + ":" + pos.x + ":" + pos.z;
      Long first = PENDING_CONFIRMATIONS.get(key);
      if (first != null && now - first <= CONFIRM_WINDOW_MS) {
         PENDING_CONFIRMATIONS.remove(key);
         return false;
      }

      PENDING_CONFIRMATIONS.put(key, now);
      callback.send("§e[FXCore] " + warning + " §fRepita o mesmo comando em até 15 segundos para confirmar.");
      return true;
   }

   // ---------------------------------------------------------------- delete

   private static final class BackupData {
      final JsonObject root = new JsonObject();
      int blocks;
      int entities;
   }

   /**
    * Lê todos os blocos (com estado completo e dados extras) e entidades da chunk para um backup.
    * Se clear = true, também remove tudo da chunk (usado pelo delete).
    */
   private static BackupData capture(ServerLevel level, LevelChunk chunk, ChunkPos pos, boolean clear) {
      BackupData data = new BackupData();
      JsonArray blocksArray = new JsonArray();
      JsonArray entitiesArray = new JsonArray();
      int minY = level.getMinBuildHeight();
      int maxY = level.getMaxBuildHeight();

      // entidades: itens soltos e orbs não valem o backup
      AABB area = new AABB(pos.getMinBlockX(), minY, pos.getMinBlockZ(), pos.getMaxBlockX() + 1, maxY, pos.getMaxBlockZ() + 1);
      List<Entity> chunkEntities = new ArrayList<>(level.getEntities((Entity)null, area, entity -> !(entity instanceof Player)));
      for (Entity entity : chunkEntities) {
         if (!entity.isRemoved() && !(entity instanceof ItemEntity) && !(entity instanceof ExperienceOrb) && entity.getType().canSerialize()) {
            try {
               CompoundTag entityTag = new CompoundTag();
               if (entity.save(entityTag)) {
                  entitiesArray.add(entityTag.toString());
               }
            } catch (Exception e) {
               FXCore.LOGGER.warn("[FXCore] Não foi possível guardar a entidade " + entity.getType() + " no backup", e);
            }
         }
      }

      if (clear) {
         chunkEntities.forEach(Entity::discard);
      }

      for (int x = 0; x < 16; x++) {
         for (int z = 0; z < 16; z++) {
            for (int y = minY; y < maxY; y++) {
               BlockPos bPos = new BlockPos(pos.getMinBlockX() + x, y, pos.getMinBlockZ() + z);
               BlockState state = chunk.getBlockState(bPos);
               if (!state.isAir()) {
                  JsonObject bObj = new JsonObject();
                  bObj.addProperty("x", bPos.getX());
                  bObj.addProperty("y", bPos.getY());
                  bObj.addProperty("z", bPos.getZ());
                  bObj.addProperty("block", BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString());
                  bObj.addProperty("state", NbtUtils.writeBlockState(state).toString());
                  BlockEntity be = chunk.getBlockEntity(bPos);
                  if (be != null) {
                     CompoundTag tag = be.saveWithFullMetadata(level.registryAccess());
                     bObj.addProperty("nbt", tag.toString());
                     if (clear) {
                        chunk.removeBlockEntity(bPos);
                     }
                  }

                  blocksArray.add(bObj);
                  if (clear) {
                     level.setBlock(bPos, Blocks.AIR.defaultBlockState(), 2);
                  }
               }
            }
         }
      }

      data.root.add("blocks", blocksArray);
      data.root.add("entities", entitiesArray);
      data.blocks = blocksArray.size();
      data.entities = entitiesArray.size();
      return data;
   }

   public static void deleteChunk(ServerLevel level, ChunkPos pos, FXChunkBan.CommandFeedback callback) {
      // create=false: não gera uma chunk nova só porque alguém errou a coordenada
      ChunkAccess access = level.getChunk(pos.x, pos.z, ChunkStatus.FULL, false);
      if (!(access instanceof LevelChunk chunk)) {
         callback.send("§c[FXCore] A chunk (" + pos.x + ", " + pos.z + ") não existe ou não está gerada.");
         return;
      }

      if (needsConfirmation("delete", level, pos, callback, "Isso vai apagar TODOS os blocos e entidades da chunk (" + pos.x + ", " + pos.z + ").")) {
         return;
      }

      ensureBackupDirExists();
      teleportPlayersOut(level, pos);
      BackupData data = capture(level, chunk, pos, true);
      refreshChunkForPlayers(level, chunk);
      callback.send("§a[FXCore] Chunk (" + pos.x + ", " + pos.z + ") deletada e limpada com sucesso! §7(" + data.blocks + " blocos, " + data.entities + " entidades)");
      if (data.blocks == 0 && data.entities == 0) {
         callback.send("§7 Chunk já estava vazia: o backup anterior foi mantido.");
         return;
      }

      writeBackupAsync(level, pos, data.root, callback);
   }

   private static void writeBackupAsync(ServerLevel level, ChunkPos pos, JsonObject rootJson, FXChunkBan.CommandFeedback callback) {
      File backupFile = getBackupFile(level, pos);
      File legacyFile = getLegacyBackupFile(level, pos);
      FXTaskExecutor.runAsync(() -> {
         try {
            // nunca sobrescreve um backup existente: o antigo vira ".<hora>.old"
            archiveIfExists(backupFile);
            archiveIfExists(legacyFile);
            writeGzipJson(backupFile, GSON.toJson(rootJson));
            level.getServer().execute(() -> callback.send("§7 Backup salvo em: §e" + backupFile.getName()));
         } catch (Exception e) {
            String errorMessage = String.valueOf(e.getMessage());
            level.getServer().execute(() -> callback.send("§c[FXCore] Erro ao salvar backup no disco: " + errorMessage));
         }
      });
   }

   private static void archiveIfExists(File file) throws IOException {
      if (file.exists()) {
         File archived = new File(file.getParentFile(), file.getName() + "." + System.currentTimeMillis() + ".old");
         Files.move(file.toPath(), archived.toPath(), StandardCopyOption.REPLACE_EXISTING);
      }
   }

   private static void writeGzipJson(File target, String json) throws IOException {
      Path temp = new File(target.getParentFile(), target.getName() + ".tmp").toPath();
      try (Writer writer = new OutputStreamWriter(new GZIPOutputStream(Files.newOutputStream(temp)), StandardCharsets.UTF_8)) {
         writer.write(json);
      }

      try {
         Files.move(temp, target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
      } catch (AtomicMoveNotSupportedException e) {
         Files.move(temp, target.toPath(), StandardCopyOption.REPLACE_EXISTING);
      }
   }

   // ---------------------------------------------------------------- rollback

   public static void restoreChunk(ServerLevel level, ChunkPos pos, FXChunkBan.CommandFeedback callback) {
      File gzFile = getBackupFile(level, pos);
      File legacyFile = getLegacyBackupFile(level, pos);
      File backupFile = gzFile.exists() ? gzFile : legacyFile;
      if (!backupFile.exists()) {
         callback.send("§c[FXCore] Nenhum backup encontrado para a chunk (" + pos.x + ", " + pos.z + ").");
         return;
      }

      if (needsConfirmation("restore", level, pos, callback, "O rollback vai sobrescrever os blocos atuais da chunk (" + pos.x + ", " + pos.z + ") com o backup.")) {
         return;
      }

      LevelChunk chunk = (LevelChunk)level.getChunk(pos.x, pos.z, ChunkStatus.FULL, true);

      try (BufferedReader reader = openBackup(backupFile)) {
         JsonObject rootJson = GSON.fromJson(reader, JsonObject.class);
         JsonArray blocksArray = rootJson.getAsJsonArray("blocks");
         int restoredBlocks = 0;
         int restoredEntities = 0;

         for (JsonElement elem : blocksArray) {
            JsonObject bObj = elem.getAsJsonObject();
            int x = bObj.get("x").getAsInt();
            int y = bObj.get("y").getAsInt();
            int z = bObj.get("z").getAsInt();
            BlockPos bPos = new BlockPos(x, y, z);
            BlockState state = readState(level, bObj);
            if (state != null) {
               level.setBlock(bPos, state, 2);
               if (bObj.has("nbt")) {
                  try {
                     CompoundTag tag = TagParser.parseTag(bObj.get("nbt").getAsString());
                     BlockEntity be = level.getBlockEntity(bPos);
                     if (be != null) {
                        be.loadWithComponents(tag, level.registryAccess());
                        be.setChanged();
                     }
                  } catch (Exception e) {
                     FXCore.LOGGER.warn("[FXCore] Dados extras do bloco em " + bPos + " não puderam ser restaurados", e);
                  }
               }

               restoredBlocks++;
            }
         }

         if (rootJson.has("entities")) {
            for (JsonElement elem : rootJson.getAsJsonArray("entities")) {
               try {
                  CompoundTag entityTag = TagParser.parseTag(elem.getAsString());
                  Entity entity = EntityType.loadEntityRecursive(entityTag, level, Function.identity());
                  if (entity != null && level.getEntity(entity.getUUID()) == null) {
                     level.addFreshEntityWithPassengers(entity);
                     restoredEntities++;
                  }
               } catch (Exception e) {
                  FXCore.LOGGER.warn("[FXCore] Uma entidade do backup não pôde ser restaurada", e);
               }
            }
         }

         if (chunk != null) {
            refreshChunkForPlayers(level, chunk);
         }

         callback.send("§a[FXCore] Chunk (" + pos.x + ", " + pos.z + ") restaurada com sucesso!");
         callback.send("§7 Blocos restaurados: §e" + restoredBlocks + "§7 | Entidades restauradas: §e" + restoredEntities);
      } catch (Exception e) {
         FXCore.LOGGER.error("[FXCore] Falha ao restaurar o backup " + backupFile.getName(), e);
         callback.send("§c[FXCore] Falha ao restaurar o backup: " + e.getMessage());
      }
   }

   private static BufferedReader openBackup(File file) throws IOException {
      if (file.getName().endsWith(".gz")) {
         return new BufferedReader(new InputStreamReader(new GZIPInputStream(Files.newInputStream(file.toPath())), StandardCharsets.UTF_8));
      }

      return Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8);
   }

   /** Backups novos têm o estado completo; os antigos só o id do bloco (estado padrão). */
   private static BlockState readState(ServerLevel level, JsonObject bObj) {
      if (bObj.has("state")) {
         try {
            CompoundTag stateTag = TagParser.parseTag(bObj.get("state").getAsString());
            return NbtUtils.readBlockState(level.holderLookup(Registries.BLOCK), stateTag);
         } catch (Exception e) {
            // cai para o id do bloco
         }
      }

      Block block = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(bObj.get("block").getAsString()));
      return block != null ? block.defaultBlockState() : null;
   }

   // ---------------------------------------------------------------- regen

   /**
    * Agenda a regeneração. A chunk atual é salva em backup (dá para voltar com rollback) e, no próximo desligamento ou
    * reinício do servidor, os dados dela são apagados dos arquivos do mundo: o gerador cria uma chunk nova (terreno,
    * estruturas, minérios e árvores originais da seed). Regerar com o jogo aberto não é seguro, por isso fica na fila.
    */
   public static void regenerateChunk(ServerLevel level, ChunkPos pos, FXChunkBan.CommandFeedback callback) {
      String dimension = level.dimension().location().toString();
      ChunkAccess access = level.getChunk(pos.x, pos.z, ChunkStatus.FULL, false);
      if (!(access instanceof LevelChunk chunk)) {
         callback.send("§c[FXCore] A chunk (" + pos.x + ", " + pos.z + ") não existe ou não está gerada: não há o que regerar.");
         return;
      }

      if (RegenQueue.contains(dimension, pos.x, pos.z)) {
         callback.send("§e[FXCore] Essa chunk já está na fila de regeneração. Use §f/fxcore chunkban regen lista§e para ver a fila.");
         return;
      }

      if (needsConfirmation(
         "regen", level, pos, callback,
         "A chunk (" + pos.x + ", " + pos.z + ") será regerada do zero no PRÓXIMO REINÍCIO do servidor (construções dela serão perdidas; um backup é salvo)."
      )) {
         return;
      }

      ensureBackupDirExists();
      BackupData data = capture(level, chunk, pos, false);
      if (data.blocks > 0 || data.entities > 0) {
         writeBackupAsync(level, pos, data.root, callback);
      }

      RegenQueue.add(dimension, pos.x, pos.z, "staff");
      callback.send("§a[FXCore] Chunk (" + pos.x + ", " + pos.z + ") agendada para regeneração. §7Reinicie o servidor para aplicar.");
      callback.send("§7 Cancelar: §f/fxcore chunkban regen cancelar " + pos.x + " " + pos.z + " §7| Voltar o conteúdo antigo depois: §f/fxcore chunkban rollback " + pos.x + " " + pos.z);
   }

   // ---------------------------------------------------------------- utilitários

   private static void refreshChunkForPlayers(ServerLevel level, LevelChunk chunk) {
      ChunkPos pos = chunk.getPos();
      ClientboundLevelChunkWithLightPacket packet = new ClientboundLevelChunkWithLightPacket(chunk, level.getLightEngine(), null, null);

      for (ServerPlayer player : level.players()) {
         if (player.chunkPosition().getChessboardDistance(pos) <= 8) {
            player.connection.send(packet);
         }
      }
   }

   private static void teleportPlayersOut(ServerLevel level, ChunkPos pos) {
      for (ServerPlayer player : new ArrayList<>(level.players())) {
         if (player.chunkPosition().equals(pos)) {
            int destX = player.getBlockX() + 16;
            int destZ = player.getBlockZ() + 16;
            level.getChunk(destX >> 4, destZ >> 4);
            Double safeY = findSafeY(level, destX, destZ, player.getBlockY());
            if (safeY != null) {
               player.teleportTo(level, destX + 0.5, safeY, destZ + 0.5, player.getYRot(), player.getXRot());
            } else {
               BlockPos spawn = level.getSharedSpawnPos();
               player.teleportTo(level, spawn.getX() + 0.5, spawn.getY(), spawn.getZ() + 0.5, player.getYRot(), player.getXRot());
            }

            player.sendSystemMessage(Component.literal("§c[FXCore] Você foi movido pois a chunk onde estava entrou em manutenção."));
         }
      }
   }

   /** Procura (até 64 blocos acima/abaixo) um lugar para ficar em pé, sem líquido nem fogo, em qualquer dimensão. */
   public static Double findSafeY(ServerLevel level, int x, int z, int startY) {
      int minY = level.getMinBuildHeight() + 1;
      int maxY = level.getMaxBuildHeight() - 3;
      BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

      for (int offset = 0; offset <= 64; offset++) {
         for (int dir = 0; dir < 2; dir++) {
            if (offset != 0 || dir != 1) {
               int y = dir == 0 ? startY + offset : startY - offset;
               if (y >= minY && y <= maxY) {
                  cursor.set(x, y, z);
                  if (isStandable(level, cursor)) {
                     return (double)y;
                  }
               }
            }
         }
      }

      return null;
   }

   private static boolean isStandable(ServerLevel level, BlockPos feetPos) {
      BlockPos pos = feetPos.immutable();
      BlockPos head = pos.above();
      BlockPos below = pos.below();
      BlockState feet = level.getBlockState(pos);
      BlockState headState = level.getBlockState(head);
      BlockState ground = level.getBlockState(below);
      return feet.getCollisionShape(level, pos).isEmpty()
         && headState.getCollisionShape(level, head).isEmpty()
         && level.getFluidState(pos).isEmpty()
         && level.getFluidState(head).isEmpty()
         && level.getFluidState(below).isEmpty()
         && !feet.is(BlockTags.FIRE)
         && !ground.is(Blocks.MAGMA_BLOCK)
         && ground.isFaceSturdy(level, below, Direction.UP);
   }

   private static void ensureBackupDirExists() {
      if (!BACKUP_DIR.exists()) {
         BACKUP_DIR.mkdirs();
      }
   }

   @FunctionalInterface
   public interface CommandFeedback {
      void send(String message);
   }
}
