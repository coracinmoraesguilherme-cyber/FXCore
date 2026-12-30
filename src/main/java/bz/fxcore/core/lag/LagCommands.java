package bz.fxcore.core.lag;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.Mob;
import bz.fxcore.FXCore;
import bz.fxcore.core.otimi.chunk.FXChunkBan;
import bz.fxcore.core.otimi.chunk.RegenQueue;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.DimensionArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

/**
 * /fxcore lag ...  (relatórios, medição e ações rápidas)
 * /fxcore chunkban spawn_test items|entities|blocks|all|limpar  (carga artificial para testar a detecção)
 * /fxcore chunkban regen lista|cancelar  (fila de regeneração)
 */
public class LagCommands {
   @FunctionalInterface
   private interface ChunkAction {
      int run(CommandSourceStack source, ServerLevel level, ChunkPos pos) throws CommandSyntaxException;
   }

   public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
      // /fxcore lag ...
      dispatcher.register(
         Commands.literal("fxcore")
            .then(
               Commands.literal("lag")
                  .requires(source -> source.hasPermission(2))
                  .executes(ctx -> sendStatus(ctx.getSource()))
                  .then(Commands.literal("status").executes(ctx -> sendStatus(ctx.getSource())))
                  .then(
                     Commands.literal("top")
                        .executes(ctx -> sendTop(ctx.getSource(), ctx.getSource().getLevel(), 10))
                        .then(
                           Commands.argument("quantidade", IntegerArgumentType.integer(1, 50))
                              .executes(ctx -> sendTop(ctx.getSource(), ctx.getSource().getLevel(), IntegerArgumentType.getInteger(ctx, "quantidade")))
                        )
                  )
                  .then(Commands.literal("items").executes(ctx -> sendItems(ctx.getSource(), ctx.getSource().getLevel())))
                  .then(Commands.literal("entities").executes(ctx -> sendEntities(ctx.getSource(), ctx.getSource().getLevel())))
                  .then(Commands.literal("blocks").executes(ctx -> sendBlocks(ctx.getSource(), ctx.getSource().getLevel())))
                  .then(
                     Commands.literal("info")
                        .executes(ctx -> {
                           ServerPlayer player = ctx.getSource().getPlayerOrException();
                           return sendInfo(ctx.getSource(), player.serverLevel(), player.chunkPosition());
                        })
                  )
                  .then(chunkCommand("info", LagCommands::sendInfo))
                  .then(
                     Commands.literal("profile")
                        .then(
                           Commands.argument("segundos", IntegerArgumentType.integer(3, 60))
                              .executes(ctx -> startProfile(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "segundos")))
                        )
                  )
                  .then(
                     Commands.literal("alerts")
                        .then(Commands.literal("on").executes(ctx -> setAlerts(ctx.getSource(), true)))
                        .then(Commands.literal("off").executes(ctx -> setAlerts(ctx.getSource(), false)))
                  )
                  .then(chunkCommand("tp", LagCommands::teleportToChunk))
                  .then(chunkCommand("clearitems", LagCommands::clearItems))
                  .then(
                     Commands.literal("kill")
                        .then(
                           Commands.argument("x", IntegerArgumentType.integer())
                              .then(
                                 Commands.argument("z", IntegerArgumentType.integer())
                                    .then(
                                       Commands.argument("dim", DimensionArgument.dimension())
                                          .then(
                                             Commands.argument("tipo", ResourceLocationArgument.id())
                                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggestResource(BuiltInRegistries.ENTITY_TYPE.keySet(), builder))
                                                .executes(
                                                   ctx -> killEntities(
                                                      ctx.getSource(),
                                                      DimensionArgument.getDimension(ctx, "dim"),
                                                      new ChunkPos(IntegerArgumentType.getInteger(ctx, "x"), IntegerArgumentType.getInteger(ctx, "z")),
                                                      ResourceLocationArgument.getId(ctx, "tipo")
                                                   )
                                                )
                                          )
                                    )
                              )
                        )
                  )
            )
      );

      // /fxcore chunkban spawn_test <opção>   (o nó spawn_test já existe e exige permissão 4; aqui só entram as opções)
      dispatcher.register(
         Commands.literal("fxcore")
            .then(
               Commands.literal("chunkban")
                  .then(
                     Commands.literal("spawn_test")
                        .then(
                           Commands.literal("items")
                              .executes(ctx -> testItems(ctx.getSource(), 500))
                              .then(
                                 Commands.argument("quantidade", IntegerArgumentType.integer(1, 3000))
                                    .executes(ctx -> testItems(ctx.getSource(), IntegerArgumentType.getInteger(ctx, "quantidade")))
                              )
                        )
                        .then(
                           Commands.literal("entities")
                              .then(
                                 Commands.argument("tipo", ResourceLocationArgument.id())
                                    .suggests((ctx, builder) -> SharedSuggestionProvider.suggestResource(BuiltInRegistries.ENTITY_TYPE.keySet(), builder))
                                    .executes(ctx -> testEntities(ctx.getSource(), ResourceLocationArgument.getId(ctx, "tipo"), 100))
                                    .then(
                                       Commands.argument("quantidade", IntegerArgumentType.integer(1, 500))
                                          .executes(
                                             ctx -> testEntities(
                                                ctx.getSource(), ResourceLocationArgument.getId(ctx, "tipo"), IntegerArgumentType.getInteger(ctx, "quantidade")
                                             )
                                          )
                                    )
                              )
                        )
                        .then(
                           Commands.literal("blocks")
                              .then(
                                 Commands.argument("bloco", ResourceLocationArgument.id())
                                    .suggests((ctx, builder) -> SharedSuggestionProvider.suggestResource(LagTestSpawner.ALLOWED_BLOCKS, builder))
                                    .executes(ctx -> testBlocks(ctx.getSource(), ResourceLocationArgument.getId(ctx, "bloco"), 200))
                                    .then(
                                       Commands.argument("quantidade", IntegerArgumentType.integer(1, 2000))
                                          .executes(
                                             ctx -> testBlocks(
                                                ctx.getSource(), ResourceLocationArgument.getId(ctx, "bloco"), IntegerArgumentType.getInteger(ctx, "quantidade")
                                             )
                                          )
                                    )
                              )
                        )
                        .then(Commands.literal("all").executes(ctx -> testAll(ctx.getSource())))
                        .then(Commands.literal("limpar").executes(ctx -> testCleanup(ctx.getSource())))
                  )
                  // /fxcore chunkban regen lista | cancelar <x> <z>
                  .then(
                     Commands.literal("regen")
                        .then(Commands.literal("lista").executes(ctx -> regenList(ctx.getSource())))
                        .then(
                           Commands.literal("cancelar")
                              .then(
                                 Commands.argument("chunkX", IntegerArgumentType.integer())
                                    .then(
                                       Commands.argument("chunkZ", IntegerArgumentType.integer())
                                          .executes(
                                             ctx -> regenCancel(
                                                ctx.getSource(),
                                                ctx.getSource().getLevel(),
                                                new ChunkPos(IntegerArgumentType.getInteger(ctx, "chunkX"), IntegerArgumentType.getInteger(ctx, "chunkZ"))
                                             )
                                          )
                                    )
                              )
                        )
                  )
            )
      );
   }

   /** literal <nome> <x> <z> [dimensão] */
   private static LiteralArgumentBuilder<CommandSourceStack> chunkCommand(String name, ChunkAction action) {
      return Commands.literal(name)
         .then(
            Commands.argument("x", IntegerArgumentType.integer())
               .then(
                  Commands.argument("z", IntegerArgumentType.integer())
                     .executes(
                        ctx -> action.run(
                           ctx.getSource(),
                           ctx.getSource().getLevel(),
                           new ChunkPos(IntegerArgumentType.getInteger(ctx, "x"), IntegerArgumentType.getInteger(ctx, "z"))
                        )
                     )
                     .then(
                        Commands.argument("dim", DimensionArgument.dimension())
                           .executes(
                              ctx -> action.run(
                                 ctx.getSource(),
                                 DimensionArgument.getDimension(ctx, "dim"),
                                 new ChunkPos(IntegerArgumentType.getInteger(ctx, "x"), IntegerArgumentType.getInteger(ctx, "z"))
                              )
                           )
                     )
               )
         );
   }

   // ---------------------------------------------------------------- saída

   private static void send(CommandSourceStack source, String text) {
      source.sendSuccess(() -> Component.literal(text), false);
   }

   private static void send(CommandSourceStack source, Component component) {
      source.sendSuccess(() -> component, false);
   }

   private static String bar(double score, double max) {
      if (max <= 0.0) {
         return "§7[░░░░░░░░░░]";
      }

      int filled = (int)Math.max(1L, Math.min(10L, Math.round(score / max * 10.0)));
      StringBuilder sb = new StringBuilder("§c[");

      for (int i = 0; i < 10; i++) {
         sb.append(i < filled ? "█" : "§7░");
      }

      return sb.append("§c]").toString();
   }

   private static String dimName(ServerLevel level) {
      return level.dimension().location().getPath();
   }

   private static MutableComponent withButtons(String text, ChunkLagStats stats) {
      return Component.literal(text).append(LagMonitor.chunkButtons(stats.dimension, stats.pos.x, stats.pos.z));
   }

   // ---------------------------------------------------------------- relatórios

   public static int sendStatus(CommandSourceStack source) {
      double mspt = LagScanner.mspt(source.getServer());
      ServerLevel level = source.getLevel();
      List<ChunkLagStats> stats = LagScanner.scanLevel(level);
      int entities = 0;
      int items = 0;
      int blockEntities = 0;

      for (ChunkLagStats s : stats) {
         entities += s.entities;
         items += s.itemEntities;
         blockEntities += s.blockEntities;
      }

      String color = mspt < 35.0 ? "§a" : (mspt < 50.0 ? "§e" : "§c");
      send(source, "§e==== [FXCore • Lag — " + dimName(level) + "] ====");
      send(source, String.format("§7MSPT médio: %s%.1f ms §7(TPS %s%.1f§7)", color, mspt, color, LagScanner.tps(mspt)));
      send(
         source,
         "§7Nesta dimensão: §f" + entities + " §7entidades | §f" + items + " §7itens soltos | §f" + blockEntities + " §7block entities | §f"
            + level.getChunkSource().getLoadedChunksCount() + " §7chunks carregadas"
      );
      boolean mine = source.getPlayer() == null || LagMonitor.alertsEnabled(source.getPlayer().getUUID());
      send(source, "§7Avisos automáticos: " + (bz.fxcore.core.config.FXCoreConfig.DATA.lag.enabled ? "§aligados" : "§cdesligados") + "§7 | para você: " + (mine ? "§asim" : "§cnão"));
      stats.sort((a, b) -> Double.compare(b.score, a.score));
      send(source, "§e> Mais pesadas agora:");
      if (stats.isEmpty()) {
         send(source, "  §aNada pesado por aqui.");
      }

      for (int i = 0; i < Math.min(3, stats.size()); i++) {
         ChunkLagStats s = stats.get(i);
         send(source, withButtons(String.format("  §7#%d §f(%d, %d) §c%.0f pts §7[E %d | Itens %d | TE %d] ", i + 1, s.pos.x, s.pos.z, s.score, s.entities, s.itemEntities, s.blockEntities), s));
      }

      send(
         source,
         Component.literal("§8 » §7Comandos: §f/fxcore lag top §7| §fitems §7| §fentities §7| §fblocks §7| §finfo §7| §fprofile <s> §7| §falerts on|off")
      );
      return 1;
   }

   public static int sendTop(CommandSourceStack source, ServerLevel level, int limit) {
      List<ChunkLagStats> list = LagScanner.scanLevel(level);
      list.sort((a, b) -> Double.compare(b.score, a.score));
      send(source, "§e==== [Chunks mais pesadas — " + dimName(level) + "] ====");
      if (list.isEmpty()) {
         send(source, "§a[FXCore] Nenhuma chunk com carga encontrada nesta dimensão.");
         return 1;
      }

      double max = list.get(0).score;

      for (int i = 0; i < Math.min(limit, list.size()); i++) {
         ChunkLagStats s = list.get(i);
         send(
            source,
            withButtons(
               String.format("§7#%d §f(%d, %d) %s §c%.0f pts §7[E §a%d §7| Itens §e%d §7| TE §b%d§7] ", i + 1, s.pos.x, s.pos.z, bar(s.score, max), s.score, s.entities, s.itemEntities, s.blockEntities),
               s
            )
         );
      }

      return 1;
   }

   public static int sendInfo(CommandSourceStack source, ServerLevel level, ChunkPos pos) {
      ChunkLagStats stats = LagScanner.scanChunk(level, pos);
      if (stats == null) {
         send(source, "§c[FXCore] A chunk (" + pos.x + ", " + pos.z + ") não está carregada na memória!");
         return 0;
      }

      send(source, "§e==== [Chunk (" + pos.x + ", " + pos.z + ") — " + dimName(level) + "] ====");
      send(source, String.format("§7Pontuação: §c%.0f §7| Entidades: §f%d §7| Itens soltos: §f%d §7(§f%d §7no total) | Orbs: §f%d §7| Block entities: §f%d", stats.score, stats.entities, stats.itemEntities, stats.itemTotal, stats.orbs, stats.blockEntities));

      if (!stats.entityTypes.isEmpty()) {
         send(source, "§e> Entidades:");
         stats.entityTypes.entrySet().stream().sorted((a, b) -> Integer.compare(b.getValue(), a.getValue())).limit(8L)
            .forEach(e -> send(source, "  §7- §f" + ChunkLagStats.shortName(e.getKey()) + ": §c" + e.getValue()));
      }

      if (!stats.itemTypes.isEmpty()) {
         send(source, "§e> Itens soltos (por quantidade):");
         stats.itemTypes.entrySet().stream().sorted((a, b) -> Long.compare(b.getValue(), a.getValue())).limit(6L)
            .forEach(e -> send(source, "  §7- §f" + ChunkLagStats.shortName(e.getKey()) + ": §c" + e.getValue()));
      }

      if (!stats.blockEntityTypes.isEmpty()) {
         send(source, "§e> Block entities (máquinas/containers):");
         stats.blockEntityTypes.entrySet().stream().sorted((a, b) -> Integer.compare(b.getValue(), a.getValue())).limit(8L)
            .forEach(e -> send(source, "  §7- §f" + ChunkLagStats.shortName(e.getKey()) + ": §c" + e.getValue()));
      }

      LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x, pos.z);
      if (chunk != null) {
         Map<String, Integer> blocks = LagScanner.scanBlocks(chunk);
         if (!blocks.isEmpty()) {
            send(source, "§e> Blocos que costumam pesar:");
            blocks.entrySet().stream().limit(8L).forEach(e -> send(source, "  §7- §f" + e.getKey() + ": §c" + e.getValue()));
         }
      }

      String where = pos.x + " " + pos.z + " " + stats.dimension;
      MutableComponent actions = Component.literal("§8 » ").append(LagMonitor.chunkButtons(stats.dimension, pos.x, pos.z));
      if (stats.itemEntities > 0) {
         actions.append(Component.literal(" ")).append(LagMonitor.button("§e[Limpar itens]", "/fxcore lag clearitems " + where, "Remove os itens soltos desta chunk"));
      }

      send(source, actions);
      return 1;
   }

   public static int sendItems(CommandSourceStack source, ServerLevel level) {
      List<ChunkLagStats> list = LagScanner.scanLevel(level);
      Map<ResourceLocation, Long> totals = new HashMap<>();
      Map<ResourceLocation, ChunkLagStats> worst = new HashMap<>();

      for (ChunkLagStats s : list) {
         for (Map.Entry<ResourceLocation, Long> e : s.itemTypes.entrySet()) {
            totals.merge(e.getKey(), e.getValue(), Long::sum);
            ChunkLagStats current = worst.get(e.getKey());
            if (current == null || current.itemTypes.getOrDefault(e.getKey(), 0L) < e.getValue()) {
               worst.put(e.getKey(), s);
            }
         }
      }

      send(source, "§e==== [Itens soltos — " + dimName(level) + "] ====");
      if (totals.isEmpty()) {
         send(source, "§a[FXCore] Nenhum item solto encontrado.");
         return 1;
      }

      send(source, "§e> Tipos de item com mais unidades no chão:");
      totals.entrySet().stream().sorted((a, b) -> Long.compare(b.getValue(), a.getValue())).limit(8L).forEach(e -> {
         ChunkLagStats w = worst.get(e.getKey());
         send(source, withButtons("  §7- §f" + ChunkLagStats.shortName(e.getKey()) + " §c" + e.getValue() + " §7(mais em (" + w.pos.x + ", " + w.pos.z + ")) ", w));
      });
      send(source, "§e> Chunks com mais entidades de item:");
      list.stream().filter(s -> s.itemEntities > 0).sorted((a, b) -> Integer.compare(b.itemEntities, a.itemEntities)).limit(5L)
         .forEach(s -> send(source, withButtons("  §7- §f(" + s.pos.x + ", " + s.pos.z + ") §c" + s.itemEntities + " §7itens (" + s.itemTotal + " unidades) ", s)));
      return 1;
   }

   public static int sendEntities(CommandSourceStack source, ServerLevel level) {
      List<ChunkLagStats> list = LagScanner.scanLevel(level);
      Map<ResourceLocation, Integer> totals = new HashMap<>();
      Map<ResourceLocation, ChunkLagStats> worst = new HashMap<>();

      for (ChunkLagStats s : list) {
         for (Map.Entry<ResourceLocation, Integer> e : s.entityTypes.entrySet()) {
            totals.merge(e.getKey(), e.getValue(), Integer::sum);
            ChunkLagStats current = worst.get(e.getKey());
            if (current == null || current.entityTypes.getOrDefault(e.getKey(), 0) < e.getValue()) {
               worst.put(e.getKey(), s);
            }
         }
      }

      send(source, "§e==== [Entidades — " + dimName(level) + "] ====");
      if (totals.isEmpty()) {
         send(source, "§a[FXCore] Nenhuma entidade encontrada.");
         return 1;
      }

      send(source, "§e> Tipos mais numerosos:");
      totals.entrySet().stream().sorted((a, b) -> Integer.compare(b.getValue(), a.getValue())).limit(8L).forEach(e -> {
         ChunkLagStats w = worst.get(e.getKey());
         send(source, withButtons("  §7- §f" + ChunkLagStats.shortName(e.getKey()) + " §c" + e.getValue() + " §7(mais em (" + w.pos.x + ", " + w.pos.z + "): " + w.entityTypes.get(e.getKey()) + ") ", w));
      });
      send(source, "§e> Chunks com mais entidades:");
      list.stream().filter(s -> s.entities > 0).sorted((a, b) -> Integer.compare(b.entities, a.entities)).limit(5L)
         .forEach(s -> send(source, withButtons("  §7- §f(" + s.pos.x + ", " + s.pos.z + ") §c" + s.entities + " §7entidades ", s)));
      return 1;
   }

   public static int sendBlocks(CommandSourceStack source, ServerLevel level) {
      List<ChunkLagStats> list = LagScanner.scanLevel(level);
      Map<ResourceLocation, Integer> totals = new HashMap<>();
      Map<ResourceLocation, ChunkLagStats> worst = new HashMap<>();

      for (ChunkLagStats s : list) {
         for (Map.Entry<ResourceLocation, Integer> e : s.blockEntityTypes.entrySet()) {
            totals.merge(e.getKey(), e.getValue(), Integer::sum);
            ChunkLagStats current = worst.get(e.getKey());
            if (current == null || current.blockEntityTypes.getOrDefault(e.getKey(), 0) < e.getValue()) {
               worst.put(e.getKey(), s);
            }
         }
      }

      send(source, "§e==== [Blocos — " + dimName(level) + "] ====");
      if (totals.isEmpty()) {
         send(source, "§a[FXCore] Nenhuma block entity encontrada perto dos jogadores.");
         return 1;
      }

      send(source, "§e> Block entities por tipo (hoppers, fornalhas, spawners...):");
      totals.entrySet().stream().sorted((a, b) -> Integer.compare(b.getValue(), a.getValue())).limit(8L).forEach(e -> {
         ChunkLagStats w = worst.get(e.getKey());
         send(source, withButtons("  §7- §f" + ChunkLagStats.shortName(e.getKey()) + " §c" + e.getValue() + " §7(mais em (" + w.pos.x + ", " + w.pos.z + "): " + w.blockEntityTypes.get(e.getKey()) + ") ", w));
      });
      send(source, "§e> Varredura de blocos nas 3 chunks com mais block entities (redstone, pistões, líquidos):");
      list.stream().filter(s -> s.blockEntities > 0).sorted((a, b) -> Integer.compare(b.blockEntities, a.blockEntities)).limit(3L).forEach(s -> {
         LevelChunk chunk = level.getChunkSource().getChunkNow(s.pos.x, s.pos.z);
         if (chunk != null) {
            StringBuilder sb = new StringBuilder();
            Map<String, Integer> blocks = LagScanner.scanBlocks(chunk);
            int shown = 0;

            for (Map.Entry<String, Integer> b : blocks.entrySet()) {
               if (shown++ >= 5) {
                  break;
               }

               sb.append(shown > 1 ? "§7, " : "").append("§f").append(b.getKey()).append(" §c").append(b.getValue());
            }

            send(source, withButtons("  §7- §f(" + s.pos.x + ", " + s.pos.z + ") " + (sb.length() > 0 ? sb : "§7nada pesado") + " ", s));
         }
      });
      return 1;
   }

   private static int startProfile(CommandSourceStack source, int seconds) {
      if (!LagProfiler.start(source.getServer(), source.getPlayer(), seconds)) {
         source.sendFailure(Component.literal("§c[FXCore] Já existe uma medição em andamento."));
         return 0;
      }

      send(source, "§e[FXCore] Medindo por §f" + seconds + "s§e... o resultado chega no chat quando terminar.");
      return 1;
   }

   private static int setAlerts(CommandSourceStack source, boolean enabled) {
      ServerPlayer player = source.getPlayer();
      if (player == null) {
         source.sendFailure(Component.literal("§c[FXCore] Só jogadores podem ligar ou desligar os próprios avisos."));
         return 0;
      }

      LagMonitor.setAlerts(player.getUUID(), enabled);
      send(source, "§a[FXCore] Avisos de lag para você: " + (enabled ? "§aligados" : "§cdesligados (voltam a ligar quando você entrar de novo)"));
      return 1;
   }

   // ---------------------------------------------------------------- ações rápidas

   private static int teleportToChunk(CommandSourceStack source, ServerLevel level, ChunkPos pos) throws CommandSyntaxException {
      ServerPlayer player = source.getPlayerOrException();
      int blockX = pos.getMinBlockX() + 8;
      int blockZ = pos.getMinBlockZ() + 8;
      level.getChunk(pos.x, pos.z);
      int startY = level.dimensionType().hasCeiling() ? level.getSeaLevel() : level.getHeight(Heightmap.Types.MOTION_BLOCKING, blockX, blockZ);
      Double safeY = FXChunkBan.findSafeY(level, blockX, blockZ, startY);
      double y = safeY != null ? safeY : (double)startY;
      player.teleportTo(level, blockX + 0.5, y, blockZ + 0.5, player.getYRot(), player.getXRot());
      send(source, "§a[FXCore] Teleportado para a chunk (" + pos.x + ", " + pos.z + ") em " + dimName(level) + ".");
      return 1;
   }

   private static int clearItems(CommandSourceStack source, ServerLevel level, ChunkPos pos) {
      AABB box = chunkBox(level, pos);
      List<Entity> items = new ArrayList<>(level.getEntities((Entity)null, box, e -> e instanceof ItemEntity && !e.isRemoved() && e.chunkPosition().equals(pos)));

      for (Entity item : items) {
         item.discard();
      }

      FXCore.LOGGER.info("[Lag] {} removeu {} itens soltos da chunk ({}, {}) em {}", source.getTextName(), items.size(), pos.x, pos.z, level.dimension().location());
      send(source, "§a[FXCore] " + items.size() + " itens soltos removidos da chunk (" + pos.x + ", " + pos.z + ").");
      return 1;
   }

   private static int killEntities(CommandSourceStack source, ServerLevel level, ChunkPos pos, ResourceLocation typeId) {
      if (!BuiltInRegistries.ENTITY_TYPE.containsKey(typeId) || typeId.toString().equals("minecraft:player") || typeId.toString().equals("minecraft:item")) {
         source.sendFailure(Component.literal("§c[FXCore] Tipo não permitido: " + typeId + " (para itens use /fxcore lag clearitems)."));
         return 0;
      }

      EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.get(typeId);
      AABB box = chunkBox(level, pos);
      List<Entity> targets = new ArrayList<>(
         level.getEntities((Entity)null, box, e -> !e.isRemoved() && e.getType() == type && e.chunkPosition().equals(pos) && !isProtected(e))
      );

      for (Entity entity : targets) {
         entity.discard();
      }

      FXCore.LOGGER.info("[Lag] {} removeu {}× {} da chunk ({}, {}) em {}", source.getTextName(), targets.size(), typeId, pos.x, pos.z, level.dimension().location());
      send(source, "§a[FXCore] " + targets.size() + "× " + ChunkLagStats.shortName(typeId) + " removidos (nomeados, domesticados e presos em corda foram poupados).");
      return 1;
   }

   /** Nunca limpa jogadores, nem mobs com nome, domesticados, presos em corda, montados ou marcados como persistentes. */
   private static boolean isProtected(Entity entity) {
      if (entity instanceof Player) {
         return true;
      } else if (entity.hasCustomName() || entity.isVehicle() || entity.isPassenger()) {
         return true;
      } else if (entity instanceof TamableAnimal tamable && tamable.isTame()) {
         return true;
      } else if (entity instanceof AbstractHorse horse && horse.isTamed()) {
         return true;
      } else {
         return entity instanceof Mob mob && (mob.isPersistenceRequired() || mob.isLeashed());
      }
   }

   private static AABB chunkBox(ServerLevel level, ChunkPos pos) {
      return new AABB(pos.getMinBlockX(), level.getMinBuildHeight(), pos.getMinBlockZ(), pos.getMaxBlockX() + 1, level.getMaxBuildHeight(), pos.getMaxBlockZ() + 1);
   }

   // ---------------------------------------------------------------- spawn_test

   private static int testItems(CommandSourceStack source, int amount) throws CommandSyntaxException {
      ServerPlayer player = source.getPlayerOrException();
      ServerLevel level = player.serverLevel();
      int created = LagTestSpawner.spawnItems(level, player.chunkPosition(), player.getY() + 1.0, amount);
      send(source, "§a[FXCore] " + created + " itens de teste criados na chunk (" + player.chunkPosition().x + ", " + player.chunkPosition().z + ").");
      send(source, "§7 Veja com §f/fxcore lag items §7e remova com §f/fxcore chunkban spawn_test limpar");
      return 1;
   }

   private static int testEntities(CommandSourceStack source, ResourceLocation type, int amount) throws CommandSyntaxException {
      ServerPlayer player = source.getPlayerOrException();
      String error = LagTestSpawner.spawnEntities(player.serverLevel(), player.chunkPosition(), player.getY(), type, amount);
      if (error != null) {
         source.sendFailure(Component.literal("§c[FXCore] " + error));
         return 0;
      }

      send(source, "§a[FXCore] " + amount + "× " + ChunkLagStats.shortName(type) + " de teste criados (sem IA, persistentes).");
      send(source, "§7 Veja com §f/fxcore lag entities §7e remova com §f/fxcore chunkban spawn_test limpar");
      return 1;
   }

   private static int testBlocks(CommandSourceStack source, ResourceLocation blockId, int amount) throws CommandSyntaxException {
      if (!LagTestSpawner.ALLOWED_BLOCKS.contains(blockId)) {
         source.sendFailure(Component.literal("§c[FXCore] Bloco não permitido no teste. Use a lista de sugestões (hopper, observer, piston...)."));
         return 0;
      }

      ServerPlayer player = source.getPlayerOrException();
      Block block = BuiltInRegistries.BLOCK.get(blockId);
      int placed = LagTestSpawner.placeBlocks(player.serverLevel(), player.chunkPosition(), player.getBlockY() + 3, block, amount);
      send(source, "§a[FXCore] " + placed + "× " + ChunkLagStats.shortName(blockId) + " colocados acima de você (só em espaço vazio).");
      send(source, "§7 Veja com §f/fxcore lag blocks §7e remova com §f/fxcore chunkban spawn_test limpar");
      return 1;
   }

   private static int testAll(CommandSourceStack source) throws CommandSyntaxException {
      ServerPlayer player = source.getPlayerOrException();
      LagTestSpawner.spawnAll(player.serverLevel(), player.chunkPosition(), msg -> send(source, msg));
      return 1;
   }

   private static int testCleanup(CommandSourceStack source) {
      int[] removed = LagTestSpawner.cleanup(source.getServer());
      send(source, "§a[FXCore] Teste removido: §f" + removed[0] + " §aentidades e §f" + removed[1] + " §ablocos.");
      send(source, "§7 (blocos de testes feitos antes de o servidor reiniciar não são lembrados: remova-os com /fxcore chunkban delete)");
      return 1;
   }

   // ---------------------------------------------------------------- regen

   private static int regenList(CommandSourceStack source) {
      List<RegenQueue.Entry> queue = RegenQueue.list();
      send(source, "§e==== [Chunks agendadas para regeneração] ====");
      if (queue.isEmpty()) {
         send(source, "§7Nenhuma. Elas são regeradas no próximo reinício do servidor.");
      }

      for (RegenQueue.Entry entry : queue) {
         send(source, "§7- §f(" + entry.x + ", " + entry.z + ") §7" + entry.dimension + " §8(pedido por " + entry.requestedBy + ")");
      }

      return 1;
   }

   private static int regenCancel(CommandSourceStack source, ServerLevel level, ChunkPos pos) {
      if (RegenQueue.remove(level.dimension().location().toString(), pos.x, pos.z)) {
         send(source, "§a[FXCore] Regeneração da chunk (" + pos.x + ", " + pos.z + ") cancelada.");
         return 1;
      }

      source.sendFailure(Component.literal("§c[FXCore] Essa chunk não está na fila de regeneração (use a dimensão em que você está)."));
      return 0;
   }
}
