package bz.fxcore.modules.chat;

import bz.fxcore.FXCore;
import bz.fxcore.core.database.FXPlayerData;
import bz.fxcore.core.database.PlayerDataManager;
import bz.fxcore.modules.team.TeamCommands;
import bz.fxcore.modules.team.TeamData;
import bz.fxcore.modules.team.TeamManager;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

public class ChatCommand {
   public static final Map<UUID, String> CANAL_ATUAL_JOGADOR = new ConcurrentHashMap<>();
   public static final Map<UUID, UUID> ULTIMA_CONVERSA = new ConcurrentHashMap<>();

   public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
      dispatcher.getRoot()
         .getChildren()
         .removeIf(node -> node.getName().equalsIgnoreCase("msg") || node.getName().equalsIgnoreCase("tell") || node.getName().equalsIgnoreCase("w"));
      String[] comandosTell = new String[]{"msg", "tell", "w"};

      for (String cmd : comandosTell) {
         dispatcher.register(
            (LiteralArgumentBuilder)Commands.literal(cmd)
               .then(
                  Commands.argument("jogador", EntityArgument.player())
                     .then(Commands.argument("mensagem", StringArgumentType.greedyString()).executes(context -> {
                        ServerPlayer remetente = ((CommandSourceStack)context.getSource()).getPlayerOrException();
                        ServerPlayer destinatario = EntityArgument.getPlayer(context, "jogador");
                        String texto = StringArgumentType.getString(context, "mensagem");
                        enviarMensagemPrivada(remetente, destinatario, texto);
                        return 1;
                     }))
               )
         );
      }

      for (ChatChannel canal : ChannelManager.CHANNELS.values()) {
         registrarCanalUnico(dispatcher, canal);
      }

      dispatcher.register(
         (LiteralArgumentBuilder)Commands.literal("r").then(Commands.argument("mensagem", StringArgumentType.greedyString()).executes(context -> {
            ServerPlayer remetente = ((CommandSourceStack)context.getSource()).getPlayerOrException();
            UUID ultimoUuid = ULTIMA_CONVERSA.get(remetente.getUUID());
            if (ultimoUuid == null) {
               remetente.sendSystemMessage(Component.literal("§cVocê não tem ninguém para responder."));
               return 1;
            } else {
               ServerPlayer destinatario = remetente.server.getPlayerList().getPlayer(ultimoUuid);
               if (destinatario == null) {
                  remetente.sendSystemMessage(Component.literal("§cO jogador está offline."));
                  return 1;
               } else {
                  String texto = StringArgumentType.getString(context, "mensagem");
                  enviarMensagemPrivada(remetente, destinatario, texto);
                  return 1;
               }
            }
         }))
      );
      dispatcher.register(
         (LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)Commands.literal("fxchat").requires(source -> source.hasPermission(2)))
               .then(
                  Commands.literal("slow")
                     .then(
                        Commands.argument("comando", StringArgumentType.word())
                           .then(
                              Commands.argument("segundos", DoubleArgumentType.doubleArg(0.0))
                                 .executes(
                                    context -> {
                                       String cmdx = StringArgumentType.getString(context, "comando").toLowerCase();
                                       double segundos = DoubleArgumentType.getDouble(context, "segundos");
                                       ChatChannel canal = ChannelManager.CHANNELS.get(cmdx);
                                       if (canal != null) {
                                          canal.setSlow(segundos);
                                          ChannelManager.salvarCanal(canal);
                                          ((CommandSourceStack)context.getSource())
                                             .sendSuccess(
                                                () -> Component.literal("§a[FXChat] Slow do canal /" + cmdx + " definido para " + segundos + "s."), true
                                             );
                                       } else {
                                          ((CommandSourceStack)context.getSource()).sendFailure(Component.literal("§cCanal não encontrado."));
                                       }

                                       return 1;
                                    }
                                 )
                           )
                     )
               ))
            .then(
               ((LiteralArgumentBuilder)Commands.literal("channel")
                     .then(
                        Commands.literal("create")
                           .then(
                              Commands.argument("nome", StringArgumentType.word())
                                 .then(
                                    Commands.argument("comando", StringArgumentType.word())
                                       .then(
                                          Commands.argument("raio", DoubleArgumentType.doubleArg(-1.0))
                                             .then(
                                                Commands.argument("permissao", IntegerArgumentType.integer(0, 4))
                                                   .executes(
                                                      context -> {
                                                         String nome = StringArgumentType.getString(context, "nome");
                                                         String cmdx = StringArgumentType.getString(context, "comando").toLowerCase();
                                                         double raio = DoubleArgumentType.getDouble(context, "raio");
                                                         int perm = IntegerArgumentType.getInteger(context, "permissao");
                                                         String formatoPadrao = "§7[" + nome + "] {prefix}§f{player}§8: §f{msg}";
                                                         ChatChannel novoCanal = new ChatChannel(nome, cmdx, formatoPadrao, raio, perm, 0.0);
                                                         ChannelManager.salvarCanal(novoCanal);
                                                         CommandDispatcher<CommandSourceStack> serverDispatcher = ((CommandSourceStack)context.getSource())
                                                            .getServer()
                                                            .getCommands()
                                                            .getDispatcher();
                                                         registrarCanalUnico(serverDispatcher, novoCanal);
                                                         ((CommandSourceStack)context.getSource())
                                                            .sendSuccess(() -> Component.literal("§a[FXChat] Canal /" + cmdx + " criado com sucesso!"), true);
                                                         return 1;
                                                      }
                                                   )
                                             )
                                       )
                                 )
                           )
                     ))
                  .then(Commands.literal("remove").then(Commands.argument("comando", StringArgumentType.word()).executes(context -> {
                     String cmdx = StringArgumentType.getString(context, "comando").toLowerCase();
                     if (ChannelManager.deletarCanal(cmdx)) {
                        ChannelManager.loadChannels();
                        CommandDispatcher<CommandSourceStack> disp = ((CommandSourceStack)context.getSource()).getServer().getCommands().getDispatcher();
                        if (disp.getRoot().getChild(cmdx) != null) {
                           disp.getRoot().getChildren().removeIf(node -> node.getName().equalsIgnoreCase(cmdx));
                        }

                        ((CommandSourceStack)context.getSource()).sendSuccess(() -> Component.literal("§a[FXChat] Canal /" + cmdx + " removido!"), true);
                     } else {
                        ((CommandSourceStack)context.getSource()).sendFailure(Component.literal("§cCanal não encontrado."));
                     }

                     return 1;
                  })))
            )
      );
   }

   public static void registrarCanalUnico(CommandDispatcher<CommandSourceStack> dispatcher, ChatChannel canal) {
      String cmdName = canal.getCommand().startsWith("/") ? canal.getCommand().substring(1) : canal.getCommand();
      LiteralArgumentBuilder<CommandSourceStack> cmdNode = (LiteralArgumentBuilder<CommandSourceStack>)((LiteralArgumentBuilder)((LiteralArgumentBuilder)Commands.literal(
                  cmdName
               )
               .requires(source -> source.hasPermission(canal.getPermissionLevel())))
            .executes(context -> {
               ServerPlayer player = ((CommandSourceStack)context.getSource()).getPlayerOrException();
               CANAL_ATUAL_JOGADOR.put(player.getUUID(), cmdName);
               player.sendSystemMessage(Component.literal("§aVocê entrou no canal: " + canal.getName()));
               return 1;
            }))
         .then(Commands.argument("mensagem", StringArgumentType.greedyString()).executes(context -> {
            ServerPlayer player = ((CommandSourceStack)context.getSource()).getPlayerOrException();
            String texto = StringArgumentType.getString(context, "mensagem");
            enviarMensagemCanal(player, cmdName, texto);
            return 1;
         }));
      dispatcher.register(cmdNode);
   }

   public static void enviarMensagemPrivada(ServerPlayer remetente, ServerPlayer destinatario, String texto) {
      if (!ChatGuard.canSpeak(remetente)) {
         return;
      }

      String msgColorida = formatarCores(texto);
      FXCore.LOGGER.info("[PM] {} -> {}: {}", remetente.getScoreboardName(), destinatario.getScoreboardName(), ChatFormatting.stripFormatting(msgColorida));
      String txtRemetente = "§7[§6Eu §8-> §f" + destinatario.getScoreboardName() + "§7] §f" + msgColorida;
      String txtDestinatario = "§7[§f" + remetente.getScoreboardName() + " §8-> §6Eu§7] §f" + msgColorida;
      remetente.sendSystemMessage(Component.literal(txtRemetente));
      destinatario.sendSystemMessage(Component.literal(txtDestinatario));
      ULTIMA_CONVERSA.put(destinatario.getUUID(), remetente.getUUID());
      ULTIMA_CONVERSA.put(remetente.getUUID(), destinatario.getUUID());
      enviarParaSpies(remetente, destinatario, msgColorida);
   }

   public static void enviarParaSpies(ServerPlayer remetente, ServerPlayer destinatario, String texto) {
      String txtSpy = "§e[SPY] §7" + remetente.getScoreboardName() + " -> " + destinatario.getScoreboardName() + ": §f" + texto;
      Component msgSpy = Component.literal(txtSpy);

      for (ServerPlayer admin : remetente.server.getPlayerList().getPlayers()) {
         if (!admin.getUUID().equals(remetente.getUUID()) && !admin.getUUID().equals(destinatario.getUUID())) {
            FXPlayerData adminData = PlayerDataManager.get(admin.getUUID());
            if (adminData != null && adminData.spyEnabled) {
               admin.sendSystemMessage(msgSpy);
            }
         }
      }
   }

   public static void enviarMensagemCanal(ServerPlayer player, String comandoCanal, String texto) {
      String cmdLower = comandoCanal.toLowerCase();
      ChatChannel canal = ChannelManager.CHANNELS.get(cmdLower);
      if (canal == null) {
         canal = ChannelManager.CHANNELS.get("l");
      }

      if (canal == null) {
         canal = ChannelManager.CHANNELS.values().stream().findFirst().orElse(null);
      }

      if (canal == null) {
         canal = new ChatChannel("Local", "l", "§e[L] {prefix}§f{player}§8: §f{msg}", 100.0, 0, 0.0);
      }

      if (!player.hasPermissions(canal.getPermissionLevel())) {
         CANAL_ATUAL_JOGADOR.put(player.getUUID(), "l");
         player.sendSystemMessage(Component.literal("§c[Chat] Você não tem permissão para falar neste canal. Voltando ao chat local."));
         return;
      }

      // Mute, congelamento e slow mode valem para qualquer caminho: chat normal, /g, /l, canais criados...
      if (!ChatGuard.canSpeak(player) || !ChatGuard.passesSlowMode(player, canal)) {
         return;
      }

      String tagTime = "";
      TeamData team = TeamManager.getPlayerTeam(player.getUUID());
      if (team != null) {
         tagTime = TeamCommands.parseColor(team.tagColor) + "[" + team.tag + "] ";
      }

      String mensagemColorida = formatarCores(texto);
      String formatoFinal = canal.getFormat().replace("{prefix}", tagTime).replace("{player}", player.getScoreboardName()).replace("{msg}", mensagemColorida);
      Component componente = Component.literal(formatoFinal);
      // Registro no console/log: antes o chat era cancelado e reenviado sem deixar rastro para a moderação.
      FXCore.LOGGER.info("[Chat/{}] {}: {}", canal.getCommand(), player.getScoreboardName(), ChatFormatting.stripFormatting(mensagemColorida));
      if (canal.getRadius() < 0.0) {
         for (ServerPlayer destinatario : player.getServer().getPlayerList().getPlayers()) {
            if (destinatario.hasPermissions(canal.getPermissionLevel())) {
               destinatario.sendSystemMessage(componente);
            }
         }
      } else {
         double raioQuadrado = canal.getRadius() * canal.getRadius();
         int ouvintesProximos = 0;

         for (ServerPlayer destinatario : player.getServer().getPlayerList().getPlayers()) {
            boolean isSameLevel = destinatario.level() == player.level();
            boolean isNearby = isSameLevel && destinatario.distanceToSqr(player) <= raioQuadrado;
            if (isNearby) {
               if (destinatario.hasPermissions(canal.getPermissionLevel())) {
                  destinatario.sendSystemMessage(componente);
                  if (!destinatario.getUUID().equals(player.getUUID())) {
                     ouvintesProximos++;
                  }
               }
            } else {
               FXPlayerData targetData = PlayerDataManager.get(destinatario.getUUID());
               if (targetData != null && targetData.spyEnabled) {
                  Component spyMsg = Component.literal(
                     "§8[SPY-" + canal.getCommand().toUpperCase() + "] §7" + player.getScoreboardName() + ": §f" + mensagemColorida
                  );
                  destinatario.sendSystemMessage(spyMsg);
               }
            }
         }

         if (ouvintesProximos == 0) {
            player.sendSystemMessage(Component.literal("§cNinguém ouviu você."));
         }
      }
   }

   public static String formatarCores(String texto) {
      return texto == null ? "" : texto.replaceAll("&([0-9a-fk-orA-FK-OR])", "§$1");
   }
}
