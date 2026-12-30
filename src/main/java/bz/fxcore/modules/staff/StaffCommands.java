package bz.fxcore.modules.staff;

import bz.fxcore.core.database.FXPlayerData;
import bz.fxcore.core.database.PlayerDataManager;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.UUIDUtil;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import bz.fxcore.core.otimi.server.FXTaskExecutor;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.UserBanListEntry;

public class StaffCommands {
   private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").withZone(ZoneId.systemDefault());

   public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
      dispatcher.register(
         (LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)Commands.literal(
                                                      "fxs"
                                                   )
                                                   .requires(source -> source.hasPermission(2)))
                                                .then(
                                                   Commands.literal("ban")
                                                      .then(
                                                         Commands.argument("player", StringArgumentType.word())
                                                            .suggests(
                                                               (ctx, builder) -> SharedSuggestionProvider.suggest(
                                                                  ((CommandSourceStack)ctx.getSource()).getServer().getPlayerNames(), builder
                                                               )
                                                            )
                                                            .then(
                                                               ((RequiredArgumentBuilder)Commands.argument("motivo", StringArgumentType.string())
                                                                     .executes(
                                                                        ctx -> executeBan(
                                                                           (CommandSourceStack)ctx.getSource(),
                                                                           StringArgumentType.getString(ctx, "player"),
                                                                           StringArgumentType.getString(ctx, "motivo"),
                                                                           "Permanente"
                                                                        )
                                                                     ))
                                                                  .then(
                                                                     Commands.argument("tempo", StringArgumentType.word())
                                                                        .executes(
                                                                           ctx -> executeBan(
                                                                              (CommandSourceStack)ctx.getSource(),
                                                                              StringArgumentType.getString(ctx, "player"),
                                                                              StringArgumentType.getString(ctx, "motivo"),
                                                                              StringArgumentType.getString(ctx, "tempo")
                                                                           )
                                                                        )
                                                                  )
                                                            )
                                                      )
                                                ))
                                             .then(Commands.literal("banlist").executes(ctx -> executeBanList((CommandSourceStack)ctx.getSource()))))
                                          .then(
                                             Commands.literal("unban")
                                                .then(
                                                   Commands.argument("player_name", StringArgumentType.word())
                                                      .executes(
                                                         ctx -> executeUnban(
                                                            (CommandSourceStack)ctx.getSource(), StringArgumentType.getString(ctx, "player_name")
                                                         )
                                                      )
                                                )
                                          ))
                                       .then(
                                          Commands.literal("kick")
                                             .then(
                                                Commands.argument("player", StringArgumentType.word())
                                                   .suggests(
                                                      (ctx, builder) -> SharedSuggestionProvider.suggest(
                                                         ((CommandSourceStack)ctx.getSource()).getServer().getPlayerNames(), builder
                                                      )
                                                   )
                                                   .then(
                                                      Commands.argument("motivo", StringArgumentType.greedyString())
                                                         .executes(
                                                            ctx -> executeKick(
                                                               (CommandSourceStack)ctx.getSource(),
                                                               StringArgumentType.getString(ctx, "player"),
                                                               StringArgumentType.getString(ctx, "motivo")
                                                            )
                                                         )
                                                   )
                                             )
                                       ))
                                    .then(
                                       Commands.literal("mute")
                                          .then(
                                             Commands.argument("player", StringArgumentType.word())
                                                .suggests(
                                                   (ctx, builder) -> SharedSuggestionProvider.suggest(
                                                      ((CommandSourceStack)ctx.getSource()).getServer().getPlayerNames(), builder
                                                   )
                                                )
                                                .then(
                                                   Commands.argument("motivo", StringArgumentType.string())
                                                      .then(
                                                         Commands.argument("tempo", StringArgumentType.word())
                                                            .executes(
                                                               ctx -> executeMute(
                                                                  (CommandSourceStack)ctx.getSource(),
                                                                  StringArgumentType.getString(ctx, "player"),
                                                                  StringArgumentType.getString(ctx, "motivo"),
                                                                  StringArgumentType.getString(ctx, "tempo")
                                                               )
                                                            )
                                                      )
                                                )
                                          )
                                    ))
                                 .then(
                                    Commands.literal("unmute")
                                       .then(
                                          Commands.argument("player", StringArgumentType.word())
                                             .suggests(
                                                (ctx, builder) -> SharedSuggestionProvider.suggest(
                                                   ((CommandSourceStack)ctx.getSource()).getServer().getPlayerNames(), builder
                                                )
                                             )
                                             .executes(ctx -> executeUnmute((CommandSourceStack)ctx.getSource(), StringArgumentType.getString(ctx, "player")))
                                       )
                                 ))
                              .then(
                                 Commands.literal("alt")
                                    .then(
                                       Commands.argument("player", StringArgumentType.word())
                                          .suggests(
                                             (ctx, builder) -> SharedSuggestionProvider.suggest(
                                                ((CommandSourceStack)ctx.getSource()).getServer().getPlayerNames(), builder
                                             )
                                          )
                                          .executes(ctx -> executeAlt((CommandSourceStack)ctx.getSource(), StringArgumentType.getString(ctx, "player")))
                                    )
                              ))
                           .then(
                              Commands.literal("history")
                                 .then(
                                    Commands.argument("player", StringArgumentType.word())
                                       .suggests(
                                          (ctx, builder) -> SharedSuggestionProvider.suggest(
                                             ((CommandSourceStack)ctx.getSource()).getServer().getPlayerNames(), builder
                                          )
                                       )
                                       .executes(ctx -> executeHistory((CommandSourceStack)ctx.getSource(), StringArgumentType.getString(ctx, "player")))
                                 )
                           ))
                        .then(
                           ((LiteralArgumentBuilder)Commands.literal("note")
                                 .then(
                                    Commands.literal("add")
                                       .then(
                                          Commands.argument("player", StringArgumentType.word())
                                             .suggests(
                                                (ctx, builder) -> SharedSuggestionProvider.suggest(
                                                   ((CommandSourceStack)ctx.getSource()).getServer().getPlayerNames(), builder
                                                )
                                             )
                                             .then(
                                                Commands.argument("texto", StringArgumentType.greedyString())
                                                   .executes(
                                                      ctx -> executeNoteAdd(
                                                         (CommandSourceStack)ctx.getSource(),
                                                         StringArgumentType.getString(ctx, "player"),
                                                         StringArgumentType.getString(ctx, "texto")
                                                      )
                                                   )
                                             )
                                       )
                                 ))
                              .then(
                                 Commands.literal("remove")
                                    .then(
                                       Commands.argument("player", StringArgumentType.word())
                                          .suggests(
                                             (ctx, builder) -> SharedSuggestionProvider.suggest(
                                                ((CommandSourceStack)ctx.getSource()).getServer().getPlayerNames(), builder
                                             )
                                          )
                                          .then(
                                             Commands.argument("id", IntegerArgumentType.integer(1))
                                                .executes(
                                                   ctx -> executeNoteRemove(
                                                      (CommandSourceStack)ctx.getSource(),
                                                      StringArgumentType.getString(ctx, "player"),
                                                      IntegerArgumentType.getInteger(ctx, "id")
                                                   )
                                                )
                                          )
                                    )
                              )
                        ))
                     .then(
                        Commands.literal("info")
                           .then(
                              Commands.argument("player", StringArgumentType.word())
                                 .suggests(
                                    (ctx, builder) -> SharedSuggestionProvider.suggest(
                                       ((CommandSourceStack)ctx.getSource()).getServer().getPlayerNames(), builder
                                    )
                                 )
                                 .executes(ctx -> executeInfo((CommandSourceStack)ctx.getSource(), StringArgumentType.getString(ctx, "player")))
                           )
                     ))
                  .then(Commands.literal("spy").executes(context -> {
                     ServerPlayer player = ((CommandSourceStack)context.getSource()).getPlayerOrException();
                     FXPlayerData data = PlayerDataManager.get(player.getUUID());
                     data.spyEnabled = !data.spyEnabled;
                     if (data.spyEnabled) {
                        player.sendSystemMessage(Component.literal("§a[FXStaff] Modo Spy ATIVADO."));
                     } else {
                        player.sendSystemMessage(Component.literal("§c[FXStaff] Modo Spy DESATIVADO."));
                     }

                     return 1;
                  })))
               .then(
                  Commands.literal("freeze")
                     .then(
                        Commands.argument("player", StringArgumentType.word())
                           .suggests(
                              (ctx, builder) -> SharedSuggestionProvider.suggest(((CommandSourceStack)ctx.getSource()).getServer().getPlayerNames(), builder)
                           )
                           .executes(ctx -> executeFreeze((CommandSourceStack)ctx.getSource(), StringArgumentType.getString(ctx, "player")))
                     )
               ))
            .then(
               Commands.literal("unfreeze")
                  .then(
                     Commands.argument("player", StringArgumentType.word())
                        .suggests(
                           (ctx, builder) -> SharedSuggestionProvider.suggest(((CommandSourceStack)ctx.getSource()).getServer().getPlayerNames(), builder)
                        )
                        .executes(ctx -> executeUnfreeze((CommandSourceStack)ctx.getSource(), StringArgumentType.getString(ctx, "player")))
                  )
            )
      );
   }

   private static int executeInfo(CommandSourceStack source, String targetName) {
      MinecraftServer server = source.getServer();
      UUID uuid = PlayerDataManager.getUUIDByName(server, targetName);
      if (uuid == null) {
         source.sendFailure(Component.literal("§c[FXCore] O jogador '" + targetName + "' nunca entrou no servidor."));
         return 0;
      }

      FXPlayerData data = PlayerDataManager.get(uuid);
      ServerPlayer target = server.getPlayerList().getPlayerByName(targetName);
      source.sendSuccess(() -> Component.literal("§8§m--------------------------------------------------"), false);
      source.sendSuccess(() -> Component.literal("§e§lINFORMAÇÕES DO JOGADOR: §f" + targetName), false);
      if (target != null) {
         String pos = String.format("X: %d | Y: %d | Z: %d", target.getBlockX(), target.getBlockY(), target.getBlockZ());
         source.sendSuccess(
            () -> Component.literal(
               "§7 Status (Online): §aVida: §f"
                  + String.format("%.1f", target.getHealth())
                  + "/"
                  + (int)target.getMaxHealth()
                  + " ❤ §7| §bArmadura: §f"
                  + target.getArmorValue()
            ),
            false
         );
         source.sendSuccess(() -> Component.literal("§7 Posição: §e" + pos), false);
         source.sendSuccess(() -> Component.literal("§7 Conexão: §aPing: §f" + target.connection.latency() + "ms"), false);
      } else {
         source.sendSuccess(() -> Component.literal("§7 Status: §c[OFFLINE]"), false);
      }

      String lastConn = data.lastConnectionTimestamp > 0L ? DATE_FORMATTER.format(Instant.ofEpochMilli(data.lastConnectionTimestamp)) : "Primeiro acesso";
      source.sendSuccess(() -> Component.literal("§7 Último login: §f" + lastConn), false);
      String banStatus = data.isBanned
         ? "§cSIM §7(" + data.banReason + ")"
         : (isVanillaBanned(server, uuid, targetName) ? "§cSIM §7(lista do Minecraft)" : "§aNÃO");
      source.sendSuccess(() -> Component.literal("§7 Banido: " + banStatus), false);
      String muteStatus = FXStaffData.isMuted(uuid) ? "§cSIM §7(" + TimeUtil.formatTime(FXStaffData.getMuteRemainingTime(uuid)) + ")" : "§aNÃO";
      source.sendSuccess(() -> Component.literal("§7 Mutado: " + muteStatus), false);
      source.sendSuccess(() -> Component.literal("§7 Giveback Ativo: " + (hasGiveback(data.uuid) ? "§aSIM" : "§cNÃO")), false);
      source.sendSuccess(() -> Component.literal("§7 Anotações Ativas: §f" + data.notes.size() + " §8(Use /fxs history para ler)"), false);
      source.sendSuccess(() -> Component.literal("§8§m--------------------------------------------------"), false);
      return 1;
   }

   // O GiveBack agora é do mod FXClearItems; o arquivo do jogador só existe enquanto há itens guardados.
   private static boolean hasGiveback(UUID uuid) {
      return new java.io.File("config/fxcore/data/giveback", uuid + ".snbt").exists();
   }

   private static boolean isVanillaBanned(MinecraftServer server, UUID uuid, String name) {
      return server.getPlayerList().getBans().isBanned(new GameProfile(uuid, name));
   }

   private static int executeHistory(CommandSourceStack source, String targetName) {
      MinecraftServer server = source.getServer();
      UUID uuid = PlayerDataManager.getUUIDByName(server, targetName);
      if (uuid == null) {
         source.sendFailure(Component.literal("§c[FXCore] O jogador '" + targetName + "' nunca entrou no servidor."));
         return 0;
      }

      FXPlayerData data = PlayerDataManager.get(uuid);
      source.sendSuccess(() -> Component.literal("§8§m--------------------------------------------------"), false);
      source.sendSuccess(() -> Component.literal("§c§lHISTÓRICO & REGISTROS: §f" + targetName), false);
      source.sendSuccess(() -> Component.literal("§e[Anotações Cadastradas]"), false);
      if (data.notes.isEmpty()) {
         source.sendSuccess(() -> Component.literal(" §7Nenhuma anotação registrada."), false);
      } else {
         for (FXPlayerData.NoteEntry note : data.notes) {
            source.sendSuccess(() -> Component.literal(" §8[#" + note.id + "] §f" + note.text + " §8(Autor: " + note.author + ")"), false);
         }
      }

      source.sendSuccess(() -> Component.literal("§c[Histórico de Punições]"), false);
      if (data.history.isEmpty()) {
         source.sendSuccess(() -> Component.literal(" §7Nenhuma punição registrada."), false);
      } else {
         for (FXPlayerData.HistoryEntry entry : data.history) {
            String when = entry.timestamp > 0L ? DATE_FORMATTER.format(Instant.ofEpochMilli(entry.timestamp)) : "--/--/---- --:--";
            source.sendSuccess(
               () -> Component.literal(
                  " §8" + when + " §7- §c" + entry.type + " §7| Motivo: §f" + entry.reason + " §7| Autor: §f" + entry.author + " §7| Duração: §f" + entry.duration
               ),
               false
            );
         }
      }

      source.sendSuccess(() -> Component.literal("§8§m--------------------------------------------------"), false);
      return 1;
   }

   static int executeKick(CommandSourceStack source, String targetName, String reason) {
      ServerPlayer target = source.getServer().getPlayerList().getPlayerByName(targetName);
      if (target == null) {
         source.sendFailure(Component.literal("§c[FXCore] O jogador '" + targetName + "' precisa estar online para ser expulso."));
         return 0;
      } else if (!StaffRules.canPunish(source, target.getUUID(), targetName)) {
         return 0;
      } else {
         PlayerDataManager.addHistory(target.getUUID(), "KICK", reason, source.getTextName(), "-");
         Component kickMsg = Component.literal("§c[FXCore] Você foi expulso do servidor.\n§7Motivo: " + reason);
         target.connection.disconnect(kickMsg);
         source.getServer()
            .getPlayerList()
            .broadcastSystemMessage(Component.literal("§c[ANÚNCIO STAFF] §f" + targetName + " §7foi expulso do servidor. Motivo: §f" + reason), false);
         return 1;
      }
   }

   private static int executeFreeze(CommandSourceStack source, String targetName) {
      ServerPlayer target = source.getServer().getPlayerList().getPlayerByName(targetName);
      if (target == null) {
         source.sendFailure(Component.literal("§c[FXCore] O jogador precisa estar online para ser congelado."));
         return 0;
      } else if (!StaffRules.canPunish(source, target.getUUID(), targetName)) {
         return 0;
      } else {
         FXPlayerData data = PlayerDataManager.get(target.getUUID());
         data.isFrozen = true;
         target.sendSystemMessage(Component.literal("§c§l[FXCore] VOCÊ FOI CONGELADO POR UM ADMINISTRADOR!\n§7Não desconecte do servidor."));
         source.sendSuccess(() -> Component.literal("§a[FXCore] Jogador §f" + targetName + " §afoi congelado com sucesso."), false);
         return 1;
      }
   }

   private static int executeUnfreeze(CommandSourceStack source, String targetName) {
      ServerPlayer target = source.getServer().getPlayerList().getPlayerByName(targetName);
      if (target == null) {
         source.sendFailure(Component.literal("§c[FXCore] O jogador precisa estar online para ser descongelado."));
         return 0;
      } else {
         FXPlayerData data = PlayerDataManager.get(target.getUUID());
         data.isFrozen = false;
         target.sendSystemMessage(Component.literal("§a[FXCore] Você foi descongelado."));
         source.sendSuccess(() -> Component.literal("§a[FXCore] Jogador §f" + targetName + " §afoi descongelado."), false);
         return 1;
      }
   }

   private static int executeBanList(CommandSourceStack source) {
      source.sendSuccess(() -> Component.literal("§e[FXCore] §7Carregando lista de banimentos..."), false);
      FXTaskExecutor.runAsync(() -> {
         List<String> bannedPlayers = PlayerDataManager.getBannedList();
         source.getServer().execute(() -> {
            List<String> all = new ArrayList<>(bannedPlayers);
            Set<String> known = new HashSet<>();
            for (String line : bannedPlayers) {
               known.add(line.split(" §7\\(")[0].toLowerCase());
            }

            // Bans feitos direto na lista do Minecraft (sem passar pelo FXCore) também aparecem aqui.
            for (UserBanListEntry entry : source.getServer().getPlayerList().getBans().getEntries()) {
               String name = entry.getDisplayName().getString();
               if (!known.contains(name.toLowerCase())) {
                  all.add(name + " §7(Motivo: " + entry.getReason() + " | Por: " + entry.getSource() + ") §8[lista do Minecraft]");
               }
            }

            source.sendSuccess(() -> Component.literal("§c[FXCore] Lista de Banimentos Ativos:"), false);
            if (all.isEmpty()) {
               source.sendSuccess(() -> Component.literal(" §7Nenhum jogador banido no momento."), false);
            } else {
               for (String banInfo : all) {
                  source.sendSuccess(() -> Component.literal(" §8- §f" + banInfo), false);
               }
            }
         });
      });
      return 1;
   }

   static int executeUnban(CommandSourceStack source, String playerName) {
      source.sendSuccess(() -> Component.literal("§e[FXCore] §7Processando desbanimento de §f" + playerName + "§7..."), false);
      MinecraftServer server = source.getServer();
      UUID knownUuid = PlayerDataManager.getUUIDByName(server, playerName);
      Optional<GameProfile> cached = server.getProfileCache().get(playerName);
      GameProfile profile = cached.orElse(knownUuid != null ? new GameProfile(knownUuid, playerName) : null);
      boolean vanillaRemoved = false;
      if (profile != null && server.getPlayerList().getBans().isBanned(profile)) {
         server.getPlayerList().getBans().remove(profile);
         vanillaRemoved = true;
      }

      boolean removedFromMinecraftList = vanillaRemoved;
      String author = source.getTextName();
      FXTaskExecutor.runAsync(() -> {
         boolean fxRemoved = PlayerDataManager.unbanPlayer(playerName, author);
         server.execute(() -> {
            if (fxRemoved || removedFromMinecraftList) {
               source.sendSuccess(() -> Component.literal("§a[FXCore] Jogador §f" + playerName + " §adesbanido com sucesso."), false);
            } else {
               source.sendFailure(Component.literal("§c[FXCore] O jogador '" + playerName + "' não está banido."));
            }
         });
      });
      return 1;
   }

   private static int executeAlt(CommandSourceStack source, String targetName) {
      MinecraftServer server = source.getServer();
      UUID uuid = PlayerDataManager.getUUIDByName(server, targetName);
      if (uuid == null) {
         source.sendFailure(Component.literal("§c[FXCore] O jogador '" + targetName + "' nunca entrou no servidor."));
         return 0;
      }

      FXPlayerData data = PlayerDataManager.get(uuid);
      String playerIp = null;
      ServerPlayer target = server.getPlayerList().getPlayerByName(targetName);
      if (target != null) {
         playerIp = target.getIpAddress();
      } else if (data.ipHistory != null && !data.ipHistory.isEmpty()) {
         playerIp = data.ipHistory.get(data.ipHistory.size() - 1);
      }

      if (playerIp == null) {
         source.sendFailure(Component.literal("§c[FXCore] Não foi possível encontrar o IP registrado para este jogador."));
         return 0;
      } else {
         String finalIp = playerIp;
         source.sendSuccess(() -> Component.literal("§e[FXCore] §7Buscando contas vinculadas ao IP de §f" + targetName + "§7..."), false);
         FXTaskExecutor.runAsync(() -> {
            List<String> alts = PlayerDataManager.findAlts(finalIp);
            server.execute(() -> {
               source.sendSuccess(() -> Component.literal("§e[FXCore] §7Contas associadas ao IP §f" + finalIp + "§7:"), false);
               if (alts.isEmpty()) {
                  source.sendSuccess(() -> Component.literal(" §7Nenhuma outra conta encontrada."), false);
               } else {
                  for (String altName : alts) {
                     source.sendSuccess(() -> Component.literal(" §8- §f" + altName), false);
                  }
               }
            });
         });
         return 1;
      }
   }

   private static int executeNoteAdd(CommandSourceStack source, String targetName, String text) {
      MinecraftServer server = source.getServer();
      UUID uuid = PlayerDataManager.getUUIDByName(server, targetName);
      if (uuid == null) {
         source.sendFailure(Component.literal("§c[FXCore] O jogador '" + targetName + "' nunca entrou no servidor."));
         return 0;
      } else {
         String author = source.getTextName();
         PlayerDataManager.addNote(uuid, author, text);
         source.sendSuccess(() -> Component.literal("§a[FXCore] Nota adicionada com sucesso para §f" + targetName), false);
         return 1;
      }
   }

   private static int executeNoteRemove(CommandSourceStack source, String targetName, int noteId) {
      MinecraftServer server = source.getServer();
      UUID uuid = PlayerDataManager.getUUIDByName(server, targetName);
      if (uuid == null) {
         source.sendFailure(Component.literal("§c[FXCore] O jogador '" + targetName + "' nunca entrou no servidor."));
         return 0;
      }

      boolean removed = PlayerDataManager.removeNote(uuid, noteId);
      if (removed) {
         source.sendSuccess(() -> Component.literal("§a[FXCore] Nota #" + noteId + " removida."), false);
      } else {
         source.sendFailure(Component.literal("§c[FXCore] Nota #" + noteId + " não encontrada para este jogador."));
      }

      return 1;
   }

   static int executeBan(CommandSourceStack source, String targetName, String reason, String duration) {
      MinecraftServer server = source.getServer();
      UUID uuid = PlayerDataManager.getUUIDByName(server, targetName);
      boolean preventive = false;
      if (uuid == null && !server.usesAuthentication() && targetName.matches("[A-Za-z0-9_]{3,16}")) {
         // Servidor pirata: o UUID vem do nome, então dá para banir antes de a pessoa entrar pela primeira vez.
         uuid = UUIDUtil.createOfflinePlayerUUID(targetName);
         preventive = true;
      }

      if (uuid == null) {
         source.sendFailure(Component.literal("§c[FXCore] O jogador '" + targetName + "' nunca entrou no servidor."));
         return 0;
      }

      if (!StaffRules.canPunish(source, uuid, targetName)) {
         return 0;
      }

      long durationMillis = TimeUtil.parseTime(duration);
      if (durationMillis == TimeUtil.INVALID) {
         source.sendFailure(Component.literal("§c[FXCore] Tempo inválido: '" + duration + "'. Use por exemplo 30m, 2h, 7d, 1d12h ou perm."));
         return 0;
      }

      boolean permanent = durationMillis == TimeUtil.PERMANENT;
      long expireTimestamp = permanent ? 0L : System.currentTimeMillis() + durationMillis;
      String durationLabel = permanent ? "Permanente" : TimeUtil.formatTime(durationMillis);
      PlayerDataManager.banPlayer(uuid, source.getTextName(), reason, durationLabel, expireTimestamp);

      // Também entra na lista do Minecraft: assim o banido é barrado antes mesmo de entrar no mundo.
      FXPlayerData banData = PlayerDataManager.get(uuid);
      if (preventive && (banData.lastName == null || banData.lastName.isEmpty())) {
         banData.lastName = targetName;
         PlayerDataManager.save(banData);
      }

      String realName = banData.lastName != null && !banData.lastName.isEmpty() ? banData.lastName : targetName;
      GameProfile banProfile = server.getProfileCache().get(realName).orElse(new GameProfile(uuid, realName));
      UserBanListEntry banEntry = new UserBanListEntry(
         banProfile, new Date(), source.getTextName(), permanent ? null : new Date(expireTimestamp), reason
      );
      server.getPlayerList().getBans().add(banEntry);

      ServerPlayer target = server.getPlayerList().getPlayerByName(targetName);
      if (target != null) {
         target.connection.disconnect(Component.literal("§c[FXCore] Você foi banido!\n§7Motivo: " + reason + "\n§7Duração: " + durationLabel));
      }

      source.sendSuccess(() -> Component.literal("§a[FXCore] §f" + targetName + " §afoi banido (§f" + durationLabel + "§a). Motivo: §f" + reason), false);
      if (preventive) {
         source.sendSuccess(() -> Component.literal("§7 (ban preventivo: esse jogador ainda não tinha entrado no servidor)"), false);
      }
      return 1;
   }

   static int executeMute(CommandSourceStack source, String targetName, String reason, String duration) {
      MinecraftServer server = source.getServer();
      UUID uuid = PlayerDataManager.getUUIDByName(server, targetName);
      if (uuid == null) {
         source.sendFailure(Component.literal("§c[FXCore] O jogador '" + targetName + "' nunca entrou no servidor."));
         return 0;
      }

      if (!StaffRules.canPunish(source, uuid, targetName)) {
         return 0;
      }

      long timeMillis = TimeUtil.parseTime(duration);
      if (timeMillis == TimeUtil.INVALID) {
         source.sendFailure(Component.literal("§c[FXCore] Tempo inválido: '" + duration + "'. Use por exemplo 30m, 2h, 7d, 1d12h ou perm."));
         return 0;
      }

      boolean permanent = timeMillis == TimeUtil.PERMANENT;
      long expireTimestamp = permanent ? 0L : System.currentTimeMillis() + timeMillis;
      String durationFormatted = permanent ? "Permanente" : TimeUtil.formatTime(timeMillis);
      PlayerDataManager.mutePlayer(uuid, source.getTextName(), reason, durationFormatted, expireTimestamp);
      ServerPlayer target = server.getPlayerList().getPlayerByName(targetName);
      if (target != null) {
         target.sendSystemMessage(Component.literal("§c[FXCore] Você foi mutado por §f" + durationFormatted + "§c. Motivo: §f" + reason));
      }

      source.sendSuccess(() -> Component.literal("§a[FXCore] Jogador §f" + targetName + " §afoi mutado por §f" + durationFormatted + "§a."), false);
      return 1;
   }

   static int executeUnmute(CommandSourceStack source, String targetName) {
      MinecraftServer server = source.getServer();
      UUID uuid = PlayerDataManager.getUUIDByName(server, targetName);
      if (uuid == null) {
         source.sendFailure(Component.literal("§c[FXCore] O jogador '" + targetName + "' nunca entrou no servidor."));
         return 0;
      }

      boolean unmuted = PlayerDataManager.unmutePlayer(uuid, source.getTextName());
      if (unmuted) {
         ServerPlayer target = server.getPlayerList().getPlayerByName(targetName);
         if (target != null) {
            target.sendSystemMessage(Component.literal("§a[FXCore] Você foi desmutado por um administrador."));
         }

         source.sendSuccess(() -> Component.literal("§a[FXCore] Jogador §f" + targetName + " §afoi desmutado com sucesso."), false);
      } else {
         source.sendFailure(Component.literal("§c[FXCore] Este jogador não está mutado."));
      }

      return 1;
   }
}
