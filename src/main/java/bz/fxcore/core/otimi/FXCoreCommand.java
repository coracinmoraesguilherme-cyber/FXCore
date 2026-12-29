package bz.fxcore.core.otimi;

import bz.fxcore.FXCore;

import bz.fxcore.core.config.FXCoreConfig;
import bz.fxcore.core.database.PlayerDataManager;
import bz.fxcore.core.lag.LagCommands;
import bz.fxcore.core.otimi.chunk.FXChunkBan;
import bz.fxcore.core.otimi.chunk.FXTestChunkBan;
import bz.fxcore.core.staff.FXJustStaff;
import bz.fxcore.modules.build.FXBuildConfig;
import bz.fxcore.modules.build.particles.ParticleShapeJson;
import bz.fxcore.modules.chat.ChannelManager;
import bz.fxcore.modules.clear.FXClearConfig;
import bz.fxcore.modules.giveback.GiveBConfig;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.DimensionArgument;
import net.minecraft.commands.arguments.coordinates.Vec2Argument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec2;
import net.neoforged.fml.loading.FMLPaths;

public class FXCoreCommand {
   public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
      dispatcher.register(
         (LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)Commands.literal(
                                    "fxcore"
                                 )
                                 .requires(source -> source.hasPermission(2)))
                              .then(Commands.literal("reload").executes(context -> {
                                 CommandSourceStack source = (CommandSourceStack)context.getSource();

                                 try {
                                    FXCoreConfig.load();
                                    FXBuildConfig.load();
                                    FXClearConfig.load();
                                    ParticleShapeJson.loadShapes(FMLPaths.CONFIGDIR.get());
                                    ChannelManager.load();
                                    GiveBConfig.load();

                                    for (ServerPlayer player : source.getServer().getPlayerList().getPlayers()) {
                                       PlayerDataManager.save(PlayerDataManager.get(player.getUUID()));
                                    }

                                    source.sendSuccess(
                                       () -> Component.literal("§a[FXCore] Configurações e dados dos jogadores recarregados com sucesso!"), true
                                    );
                                    return 1;
                                 } catch (Exception e) {
                                    source.sendFailure(Component.literal("§c[FXCore] Ocorreu um erro ao recarregar as configurações. Verifique o console."));
                                    FXCore.LOGGER.error("[FXCore] Erro inesperado", e);
                                    return 0;
                                 }
                              })))
                           .then(Commands.literal("lagview").then(Commands.argument("dimension", DimensionArgument.dimension()).executes(context -> {
                              ServerLevel level = DimensionArgument.getDimension(context, "dimension");
                              LagCommands.sendTop((CommandSourceStack)context.getSource(), level, 10);
                              return 1;
                           }))))
                        .then(((LiteralArgumentBuilder)Commands.literal("chunklag").executes(context -> {
                           if (((CommandSourceStack)context.getSource()).getEntity() instanceof ServerPlayer player) {
                              ChunkPos cPos = player.chunkPosition();
                              ServerLevel level = player.serverLevel();
                              LagCommands.sendInfo((CommandSourceStack)context.getSource(), level, cPos);
                           } else {
                              ((CommandSourceStack)context.getSource())
                                 .sendFailure(Component.literal("§cConsole deve especificar as coordenadas: /fxcore chunklag <x z>"));
                           }

                           return 1;
                        })).then(Commands.argument("chunkpos", Vec2Argument.vec2(true)).executes(context -> {
                           Vec2 pos = Vec2Argument.getVec2(context, "chunkpos");
                           ChunkPos cPos = new ChunkPos((int)pos.x, (int)pos.y);
                           ServerLevel level = ((CommandSourceStack)context.getSource()).getLevel();
                           LagCommands.sendInfo((CommandSourceStack)context.getSource(), level, cPos);
                           return 1;
                        }))))
                     .then(
                        ((LiteralArgumentBuilder)((LiteralArgumentBuilder)((LiteralArgumentBuilder)Commands.literal("chunkban").requires(s3 -> s3.hasPermission(3))
                                    .then(
                                       Commands.literal("delete")
                                          .then(
                                             Commands.argument("chunkX", IntegerArgumentType.integer())
                                                .then(Commands.argument("chunkZ", IntegerArgumentType.integer()).executes(context -> {
                                                   int x = IntegerArgumentType.getInteger(context, "chunkX");
                                                   int z = IntegerArgumentType.getInteger(context, "chunkZ");
                                                   ChunkPos cPos = new ChunkPos(x, z);
                                                   ServerLevel level = ((CommandSourceStack)context.getSource()).getLevel();
                                                   FXChunkBan.deleteChunk(
                                                      level,
                                                      cPos,
                                                      msg -> ((CommandSourceStack)context.getSource()).sendSuccess(() -> Component.literal(msg), true)
                                                   );
                                                   return 1;
                                                }))
                                          )
                                    ))
                                 .then(
                                    Commands.literal("rollback")
                                       .then(
                                          Commands.argument("chunkX", IntegerArgumentType.integer())
                                             .then(Commands.argument("chunkZ", IntegerArgumentType.integer()).executes(context -> {
                                                int x = IntegerArgumentType.getInteger(context, "chunkX");
                                                int z = IntegerArgumentType.getInteger(context, "chunkZ");
                                                ChunkPos cPos = new ChunkPos(x, z);
                                                ServerLevel level = ((CommandSourceStack)context.getSource()).getLevel();
                                                FXChunkBan.restoreChunk(
                                                   level,
                                                   cPos,
                                                   msg -> ((CommandSourceStack)context.getSource()).sendSuccess(() -> Component.literal(msg), true)
                                                );
                                                return 1;
                                             }))
                                       )
                                 ))
                              .then(
                                 Commands.literal("regen")
                                    .then(
                                       Commands.argument("chunkX", IntegerArgumentType.integer())
                                          .then(Commands.argument("chunkZ", IntegerArgumentType.integer()).executes(context -> {
                                             int x = IntegerArgumentType.getInteger(context, "chunkX");
                                             int z = IntegerArgumentType.getInteger(context, "chunkZ");
                                             ChunkPos cPos = new ChunkPos(x, z);
                                             ServerLevel level = ((CommandSourceStack)context.getSource()).getLevel();
                                             FXChunkBan.regenerateChunk(
                                                level, cPos, msg -> ((CommandSourceStack)context.getSource()).sendSuccess(() -> Component.literal(msg), true)
                                             );
                                             return 1;
                                          }))
                                    )
                              ))
                           .then(
                              Commands.literal("spawn_test")
                                 .requires(s -> s.hasPermission(4))
                                 .executes(
                                    context -> {
                                       if (((CommandSourceStack)context.getSource()).getEntity() instanceof Player player) {
                                          ServerLevel level = (ServerLevel)player.level();
                                          ChunkPos cPos = player.chunkPosition();
                                          FXTestChunkBan.spawnTestChunkBan(
                                             level, cPos, msg -> ((CommandSourceStack)context.getSource()).sendSuccess(() -> Component.literal(msg), true)
                                          );
                                       } else {
                                          ((CommandSourceStack)context.getSource())
                                             .sendFailure(Component.literal("Este comando só pode ser executado por jogadores!"));
                                       }

                                       return 1;
                                    }
                                 )
                           )
                     ))
                  .then(
                     ((LiteralArgumentBuilder)Commands.literal("chunkpos")
                           .executes(
                              context -> {
                                 if (((CommandSourceStack)context.getSource()).getEntity() instanceof ServerPlayer player) {
                                    ChunkPos cPos = player.chunkPosition();
                                    BlockPos bPos = player.blockPosition();
                                    ((CommandSourceStack)context.getSource())
                                       .sendSuccess(
                                          () -> Component.literal(
                                             "§a[FXCore] §fSua Chunk Atual: §eX: "
                                                + cPos.x
                                                + " | Z: "
                                                + cPos.z
                                                + " §7(Bloco X: "
                                                + bPos.getX()
                                                + " Y: "
                                                + bPos.getY()
                                                + " Z: "
                                                + bPos.getZ()
                                                + ")"
                                          ),
                                          false
                                       );
                                 } else {
                                    ((CommandSourceStack)context.getSource())
                                       .sendFailure(Component.literal("§c[FXCore] O console deve especificar as coordenadas: /fxcore chunkpos <x> <z>"));
                                 }

                                 return 1;
                              }
                           ))
                        .then(
                           Commands.argument("x", IntegerArgumentType.integer())
                              .then(
                                 Commands.argument("z", IntegerArgumentType.integer())
                                    .executes(
                                       context -> {
                                          int x = IntegerArgumentType.getInteger(context, "x");
                                          int z = IntegerArgumentType.getInteger(context, "z");
                                          ChunkPos cPos = new ChunkPos(new BlockPos(x, 0, z));
                                          ((CommandSourceStack)context.getSource())
                                             .sendSuccess(
                                                () -> Component.literal(
                                                   "§a[FXCore] §fCoordenadas §eX: "
                                                      + x
                                                      + " | Z: "
                                                      + z
                                                      + " §fpertencem à Chunk: §eX: "
                                                      + cPos.x
                                                      + " | Z: "
                                                      + cPos.z
                                                ),
                                                false
                                             );
                                          return 1;
                                       }
                                    )
                              )
                        )
                  ))
               .then(
                  ((LiteralArgumentBuilder)Commands.literal("juststaff")
                        .then(
                           Commands.literal("on")
                              .executes(
                                 context -> {
                                    FXJustStaff.toggleJustStaff(
                                       ((CommandSourceStack)context.getSource()).getServer(),
                                       true,
                                       msg -> ((CommandSourceStack)context.getSource()).sendSuccess(() -> Component.literal(msg), true)
                                    );
                                    return 1;
                                 }
                              )
                        ))
                     .then(
                        Commands.literal("off")
                           .executes(
                              context -> {
                                 FXJustStaff.toggleJustStaff(
                                    ((CommandSourceStack)context.getSource()).getServer(),
                                    false,
                                    msg -> ((CommandSourceStack)context.getSource()).sendSuccess(() -> Component.literal(msg), true)
                                 );
                                 return 1;
                              }
                           )
                     )
               ))
            .then(
               ((LiteralArgumentBuilder)Commands.literal("afk")
                     .executes(context -> {
                        FXCoreConfig.ConfigData.AfkSettings afk = FXCoreConfig.DATA.afk;
                        CommandSourceStack src = (CommandSourceStack)context.getSource();
                        src.sendSuccess(() -> Component.literal("§e[FXCore] AFK kick: " + (afk.enabled ? "§aATIVADO" : "§cDESATIVADO")), false);
                        src.sendSuccess(
                           () -> Component.literal(
                              "§7 Tempo parado: §f" + afk.maxAfkSeconds + "s §7| Contagem: §f" + afk.countdownSeconds + "s §7| Staff ignorada: §f"
                                 + (afk.ignoreStaffAfk ? "sim" : "não") + " §7| Ações contam como atividade: §f" + (afk.countActionsAsActivity ? "sim" : "não")
                           ),
                           false
                        );
                        src.sendSuccess(() -> Component.literal("§7 Use /fxcore afk <true|false> para ligar ou desligar."), false);
                        return 1;
                     })
                     .then(Commands.literal("acoes").then(Commands.argument("valor", BoolArgumentType.bool()).executes(context -> {
                        boolean value = BoolArgumentType.getBool(context, "valor");
                        FXCoreConfig.DATA.afk.countActionsAsActivity = value;
                        FXCoreConfig.save();
                        ((CommandSourceStack)context.getSource())
                           .sendSuccess(() -> Component.literal("§a[FXCore] Ações (quebrar, colocar, atacar, usar item) contam como atividade: " + (value ? "§aSIM" : "§cNÃO")), true);
                        return 1;
                     })))
                     .then(Commands.literal("tempo").then(Commands.argument("valorEmS", IntegerArgumentType.integer(10)).executes(context -> {
                        int segundos = IntegerArgumentType.getInteger(context, "valorEmS");
                        FXCoreConfig.DATA.afk.maxAfkSeconds = segundos;
                        FXCoreConfig.save();
                        ((CommandSourceStack)context.getSource())
                           .sendSuccess(() -> Component.literal("§a[FXCore] Tempo AFK ajustado para: " + segundos + "s"), true);
                        return 1;
                     }))))
                  .then(Commands.argument("state", BoolArgumentType.bool()).executes(context -> {
                     boolean state = BoolArgumentType.getBool(context, "state");
                     FXCoreConfig.DATA.afk.enabled = state;
                     FXCoreConfig.save();
                     String statusStr = state ? "§aATIVADO" : "§cDESATIVADO";
                     ((CommandSourceStack)context.getSource()).sendSuccess(() -> Component.literal("§a[FXCore] Sistema AFK alterado para: " + statusStr), true);
                     return 1;
                  }))
            )
      );
   }
}
