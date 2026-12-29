package bz.fxcore.core.util;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.util.Locale;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.item.ItemStack;

public class SimpleCommand {
   public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
      dispatcher.register(
         (LiteralArgumentBuilder)Commands.literal("tps")
            .executes(
               context -> {
                  CommandSourceStack source = (CommandSourceStack)context.getSource();
                  MinecraftServer server = source.getServer();
                  double mspt = server.getAverageTickTimeNanos() / 1000000.0;
                  double tps = mspt > 0.0 ? Math.min(20.0, 1000.0 / mspt) : 20.0;
                  String color = tps >= 18.0 ? "§a" : (tps >= 15.0 ? "§e" : "§c");
                  source.sendSuccess(
                     () -> Component.literal(
                        "§e[FXCore] TPS: " + color + String.format(Locale.US, "%.1f", tps) + " §7| MSPT: §f" + String.format(Locale.US, "%.2f", mspt) + "ms"
                     ),
                     false
                  );
                  return 1;
               }
            )
      );
      dispatcher.register((LiteralArgumentBuilder)Commands.literal("playtime").executes(context -> {
         CommandSourceStack source = (CommandSourceStack)context.getSource();
         if (source.getEntity() instanceof ServerPlayer player) {
            int ticksPlayed = player.getStats().getValue(Stats.CUSTOM.get(Stats.PLAY_TIME));
            long totalSeconds = ticksPlayed / 20;
            long hours = totalSeconds / 3600L;
            long minutes = totalSeconds % 3600L / 60L;
            long seconds = totalSeconds % 60L;
            source.sendSuccess(() -> Component.literal("§e[FXCore] Seu tempo de jogo: §a" + hours + "h " + minutes + "m " + seconds + "s"), false);
            return 1;
         } else {
            source.sendFailure(Component.literal("§c[FXCore] Este comando só pode ser executado por jogadores."));
            return 0;
         }
      }));
      dispatcher.register(
         (LiteralArgumentBuilder)((LiteralArgumentBuilder)Commands.literal("repair").requires(source -> source.hasPermission(2))).executes(context -> {
            CommandSourceStack source = (CommandSourceStack)context.getSource();
            if (source.getEntity() instanceof ServerPlayer player) {
               ItemStack itemInHand = player.getMainHandItem();
               if (itemInHand.isEmpty()) {
                  source.sendFailure(Component.literal("§c[FXCore] Você precisa segurar um item na mão principal para repará-lo."));
                  return 0;
               } else if (!itemInHand.isDamaged()) {
                  source.sendFailure(Component.literal("§c[FXCore] O item que você está segurando não está danificado."));
                  return 0;
               } else {
                  itemInHand.setDamageValue(0);
                  source.sendSuccess(() -> Component.literal("§a[FXCore] Item reparado com sucesso!"), false);
                  return 1;
               }
            } else {
               source.sendFailure(Component.literal("§c[FXCore] Este comando só pode ser executado por jogadores."));
               return 0;
            }
         })
      );
   }
}
