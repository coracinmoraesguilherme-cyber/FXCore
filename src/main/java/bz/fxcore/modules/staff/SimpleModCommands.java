package bz.fxcore.modules.staff;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.Set;
import java.util.function.BiFunction;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;

/**
 * Comandos curtos no lugar dos do Minecraft (mesmos nomes), todos passando pelo sistema do FXCore:
 * hierarquia, histórico com data e lista de banimentos do Minecraft sincronizada.
 *
 *   /ban <jogador> [tempo] [motivo...]     /unban <jogador>  (ou /pardon)
 *   /mute <jogador> <tempo> [motivo...]    /unmute <jogador>
 *   /kick <jogador> [motivo...]
 * Tempo: 30m, 2h, 7d, 1w, 1d12h ou perm. Sem tempo no /ban = permanente.
 */
public class SimpleModCommands {
   private static final String DEFAULT_REASON = "Sem motivo informado";

   public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
      // Remove os comandos do Minecraft com esses nomes para os do FXCore assumirem.
      Set<String> replaced = Set.of("ban", "pardon", "kick");
      dispatcher.getRoot().getChildren().removeIf(node -> replaced.contains(node.getName()));

      dispatcher.register(punishment("ban", true));
      dispatcher.register(punishment("mute", false));
      dispatcher.register(kick());
      dispatcher.register(nameOnly("unban", StaffCommands::executeUnban, true));
      dispatcher.register(nameOnly("pardon", StaffCommands::executeUnban, true));
      dispatcher.register(nameOnly("unmute", StaffCommands::executeUnmute, false));
   }

   private static LiteralArgumentBuilder<CommandSourceStack> punishment(String name, boolean durationOptional) {
      return Commands.literal(name)
         .requires(source -> source.hasPermission(2))
         .then(
            Commands.argument("jogador", StringArgumentType.word())
               .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(ctx.getSource().getServer().getPlayerNames(), builder))
               .executes(ctx -> apply(ctx.getSource(), name, StringArgumentType.getString(ctx, "jogador"), "", durationOptional))
               .then(
                  Commands.argument("detalhes", StringArgumentType.greedyString())
                     .executes(
                        ctx -> apply(
                           ctx.getSource(),
                           name,
                           StringArgumentType.getString(ctx, "jogador"),
                           StringArgumentType.getString(ctx, "detalhes").trim(),
                           durationOptional
                        )
                     )
               )
         );
   }

   /** Separa "[tempo] [motivo...]": se a primeira palavra parece um tempo (30m, 7d, perm...), ela é o tempo. */
   private static int apply(CommandSourceStack source, String command, String player, String details, boolean durationOptional) {
      String duration = "perm";
      String reason = details;
      boolean hasDuration = false;
      if (!details.isEmpty()) {
         String[] parts = details.split("\\s+", 2);
         if (TimeUtil.looksLikeDuration(parts[0])) {
            duration = parts[0];
            reason = parts.length > 1 ? parts[1].trim() : "";
            hasDuration = true;
         }
      }

      if (!hasDuration && !durationOptional) {
         source.sendFailure(Component.literal("§c[FXCore] Informe o tempo: /" + command + " <jogador> <tempo> [motivo]  (ex.: 30m, 2h, 7d, perm)"));
         return 0;
      }

      if (reason.isEmpty()) {
         reason = DEFAULT_REASON;
      }

      return command.equals("ban")
         ? StaffCommands.executeBan(source, player, reason, duration)
         : StaffCommands.executeMute(source, player, reason, duration);
   }

   private static LiteralArgumentBuilder<CommandSourceStack> kick() {
      return Commands.literal("kick")
         .requires(source -> source.hasPermission(2))
         .then(
            Commands.argument("jogador", StringArgumentType.word())
               .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(ctx.getSource().getServer().getPlayerNames(), builder))
               .executes(ctx -> StaffCommands.executeKick(ctx.getSource(), StringArgumentType.getString(ctx, "jogador"), DEFAULT_REASON))
               .then(
                  Commands.argument("motivo", StringArgumentType.greedyString())
                     .executes(
                        ctx -> StaffCommands.executeKick(
                           ctx.getSource(), StringArgumentType.getString(ctx, "jogador"), StringArgumentType.getString(ctx, "motivo").trim()
                        )
                     )
               )
         );
   }

   private static LiteralArgumentBuilder<CommandSourceStack> nameOnly(
      String name, BiFunction<CommandSourceStack, String, Integer> action, boolean suggestBanned
   ) {
      return Commands.literal(name)
         .requires(source -> source.hasPermission(2))
         .then(
            Commands.argument("jogador", StringArgumentType.word())
               .suggests(
                  (ctx, builder) -> SharedSuggestionProvider.suggest(
                     suggestBanned ? ctx.getSource().getServer().getPlayerList().getBans().getUserList() : ctx.getSource().getServer().getPlayerNames(),
                     builder
                  )
               )
               .executes(ctx -> action.apply(ctx.getSource(), StringArgumentType.getString(ctx, "jogador")))
         );
   }
}
