package bz.fxcore.core.lag;

import bz.fxcore.FXCore;
import bz.fxcore.core.config.FXCoreConfig;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent.Post;

/** Vigia o servidor e avisa a staff (com botões de ação rápida) quando alguma chunk passa dos limites ou o MSPT sobe. */
@EventBusSubscriber(modid = "fxcore")
public class LagMonitor {
   private static final Map<String, Long> COOLDOWNS = new HashMap<>();
   private static final Set<UUID> ALERTS_OFF = ConcurrentHashMap.newKeySet();
   private static long lastCheck = 0L;
   private static long lastGlobalAlert = 0L;

   public static boolean alertsEnabled(UUID staff) {
      return !ALERTS_OFF.contains(staff);
   }

   public static void setAlerts(UUID staff, boolean enabled) {
      if (enabled) {
         ALERTS_OFF.remove(staff);
      } else {
         ALERTS_OFF.add(staff);
      }
   }

   @SubscribeEvent
   public static void onPlayerLogout(PlayerLoggedOutEvent event) {
      // o aviso silenciado vale só até a pessoa sair
      ALERTS_OFF.remove(event.getEntity().getUUID());
   }

   /** Botão clicável de chat que executa um comando. */
   public static MutableComponent button(String label, String command, String hover) {
      return Component.literal(label)
         .withStyle(
            style -> style.withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command))
               .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(hover)))
         );
   }

   /** Botões [Ir] e [Detalhes] de uma chunk. */
   public static MutableComponent chunkButtons(ResourceLocation dimension, int chunkX, int chunkZ) {
      String where = chunkX + " " + chunkZ + " " + dimension;
      return button("§a[Ir]", "/fxcore lag tp " + where, "Teleportar até esta chunk")
         .append(Component.literal(" "))
         .append(button("§b[Detalhes]", "/fxcore lag info " + where, "Ver o que existe nesta chunk"));
   }

   @SubscribeEvent
   public static void onServerTick(Post event) {
      FXCoreConfig.ConfigData.LagSettings cfg = FXCoreConfig.DATA.lag;
      if (!cfg.enabled) {
         lastCheck = 0L;
         return;
      }

      long now = System.currentTimeMillis();
      if (lastCheck == 0L) {
         lastCheck = now;
      } else if (now - lastCheck >= cfg.checkIntervalSeconds * 1000L) {
         lastCheck = now;
         runCheck(event.getServer(), cfg, now);
      }
   }

   private static List<ServerPlayer> alertRecipients(MinecraftServer server, FXCoreConfig.ConfigData.LagSettings cfg) {
      List<ServerPlayer> list = new ArrayList<>();
      for (ServerPlayer player : server.getPlayerList().getPlayers()) {
         if (player.hasPermissions(cfg.alertPermissionLevel) && alertsEnabled(player.getUUID())) {
            list.add(player);
         }
      }

      return list;
   }

   private static void runCheck(MinecraftServer server, FXCoreConfig.ConfigData.LagSettings cfg, long now) {
      List<ServerPlayer> staff = alertRecipients(server, cfg);
      if (staff.isEmpty()) {
         return; // ninguém para avisar: não gasta tempo escaneando
      }

      long cooldownMillis = cfg.alertCooldownSeconds * 1000L;
      COOLDOWNS.values().removeIf(time -> now - time > cooldownMillis * 2L);
      double mspt = LagScanner.mspt(server);
      List<ChunkLagStats> all = new ArrayList<>();
      List<ChunkLagStats> offenders = new ArrayList<>();

      for (ServerLevel level : server.getAllLevels()) {
         for (ChunkLagStats stats : LagScanner.scanLevel(level)) {
            all.add(stats);
            if (!stats.reasons(cfg).isEmpty()) {
               offenders.add(stats);
            }
         }
      }

      offenders.sort((a, b) -> Double.compare(b.score, a.score));
      int sent = 0;

      for (ChunkLagStats stats : offenders) {
         Long last = COOLDOWNS.get(stats.key());
         if (last == null || now - last >= cooldownMillis) {
            COOLDOWNS.put(stats.key(), now);
            sendChunkAlert(server, staff, stats, cfg);
            if (++sent >= cfg.maxAlertsPerCheck) {
               break;
            }
         }
      }

      if (mspt >= cfg.msptAlert && now - lastGlobalAlert >= cooldownMillis) {
         lastGlobalAlert = now;
         all.sort((a, b) -> Double.compare(b.score, a.score));
         sendGlobalAlert(server, staff, mspt, all);
      }
   }

   private static void sendChunkAlert(MinecraftServer server, List<ServerPlayer> staff, ChunkLagStats stats, FXCoreConfig.ConfigData.LagSettings cfg) {
      String reasons = String.join("§7, §f", stats.reasons(cfg));
      String where = stats.pos.x + " " + stats.pos.z + " " + stats.dimension;
      MutableComponent message = Component.literal(
         "§c§l[FXCore ⚠] §fChunk §e(" + stats.pos.x + ", " + stats.pos.z + ") §7" + stats.dimension.getPath() + "§f: " + reasons
      );
      MutableComponent actions = Component.literal("§8 » ").append(chunkButtons(stats.dimension, stats.pos.x, stats.pos.z));
      if (stats.itemEntities > 0) {
         actions.append(Component.literal(" "))
            .append(button("§e[Limpar itens]", "/fxcore lag clearitems " + where, "Remove os " + stats.itemEntities + " itens soltos desta chunk"));
      }

      Map.Entry<ResourceLocation, Integer> top = stats.topEntityType();
      if (top != null && top.getValue() >= 10) {
         String typeName = ChunkLagStats.shortName(top.getKey());
         actions.append(Component.literal(" "))
            .append(button("§6[Remover " + typeName + "]", "/fxcore lag kill " + where + " " + top.getKey(), "Remove os " + top.getValue() + "× " + typeName + " desta chunk (menos nomeados/domesticados)"));
      }

      actions.append(Component.literal(" ")).append(button("§7[Silenciar]", "/fxcore lag alerts off", "Parar de receber estes avisos"));
      FXCore.LOGGER.warn("[Lag] Chunk ({}, {}) {}: {}", stats.pos.x, stats.pos.z, stats.dimension, ChatFormatting.stripFormatting(reasons));

      for (ServerPlayer player : staff) {
         player.sendSystemMessage(message);
         player.sendSystemMessage(actions);
      }
   }

   private static void sendGlobalAlert(MinecraftServer server, List<ServerPlayer> staff, double mspt, List<ChunkLagStats> ranking) {
      MutableComponent header = Component.literal(
         String.format("§c§l[FXCore ⚠] §fServidor lento: §c%.1f ms/tick §7(TPS %.1f)§f. Mais pesadas agora:", mspt, LagScanner.tps(mspt))
      );
      FXCore.LOGGER.warn("[Lag] MSPT alto: {} ms", String.format("%.1f", mspt));

      for (ServerPlayer player : staff) {
         player.sendSystemMessage(header);
         int limit = Math.min(3, ranking.size());

         for (int i = 0; i < limit; i++) {
            ChunkLagStats stats = ranking.get(i);
            player.sendSystemMessage(
               Component.literal(
                     String.format(
                        "§8 #%d §e(%d, %d) §7%s §c%.0f pts §7[E %d | Itens %d | TE %d] ",
                        i + 1,
                        stats.pos.x,
                        stats.pos.z,
                        stats.dimension.getPath(),
                        stats.score,
                        stats.entities,
                        stats.itemEntities,
                        stats.blockEntities
                     )
                  )
                  .append(chunkButtons(stats.dimension, stats.pos.x, stats.pos.z))
            );
         }

         player.sendSystemMessage(
            Component.literal("§8 » ")
               .append(button("§e[Ranking completo]", "/fxcore lag top", "Lista as chunks mais pesadas"))
               .append(Component.literal(" "))
               .append(button("§d[Medir 15s]", "/fxcore lag profile 15", "Mede o tempo real gasto por tipo de entidade e as atualizações de blocos"))
         );
      }
   }
}
