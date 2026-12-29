package bz.fxcore.modules.build.particles;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent.Post;

@EventBusSubscriber(modid = "fxcore")
public class FXParticleManager {
   private static final Map<UUID, FXParticleManager.ParticleTask> ACTIVE_TASKS = new ConcurrentHashMap<>();

   public static void startTask(ServerPlayer player, String presetName, ParticleOptions particle, float[] delta, int durationSeconds, String animType) {
      startTaskAt(player, presetName, particle, null, delta, durationSeconds, animType);
   }

   public static void startTaskAt(ServerPlayer player, String presetName, ParticleOptions particleOpt, Vec3 pos, float[] delta, int durationSec, String anim) {
      ParticleShapeJson shape = ParticleShapeJson.get(presetName);
      if (shape == null) {
         player.sendSystemMessage(Component.literal("§c[FXCore] Preset de forma '" + presetName + "' não encontrado em config/fxcore/particles/shapes/!"));
      } else {
         ACTIVE_TASKS.put(
            player.getUUID(),
            new FXParticleManager.ParticleTask(
               player.serverLevel(), player, pos, shape, particleOpt, delta, durationSec * 20, anim != null ? anim.toLowerCase() : "default"
            )
         );
      }
   }

   @SubscribeEvent
   public static void onServerTick(Post event) {
      if (!ACTIVE_TASKS.isEmpty()) {
         ACTIVE_TASKS.entrySet().removeIf(entry -> {
            FXParticleManager.ParticleTask task = entry.getValue();
            boolean finished = task.tick();
            return finished || !task.player.isAlive() || task.player.hasDisconnected();
         });
      }
   }

   private static class ParticleTask {
      private final ServerLevel level;
      private final ServerPlayer player;
      private final Vec3 fixedPos;
      private final ParticleShapeJson shape;
      private final ParticleOptions particle;
      private final float[] delta;
      private int remainingTicks;
      private final String animType;
      private int tickCounter = 0;

      public ParticleTask(
         ServerLevel level,
         ServerPlayer player,
         Vec3 fixedPos,
         ParticleShapeJson shape,
         ParticleOptions particle,
         float[] delta,
         int totalTicks,
         String animType
      ) {
         this.level = level;
         this.player = player;
         this.fixedPos = fixedPos;
         this.shape = shape;
         this.particle = particle;
         this.delta = delta;
         this.remainingTicks = totalTicks;
         this.animType = animType;
      }

      public boolean tick() {
         this.remainingTicks--;
         this.tickCounter++;
         Vec3 pos = this.fixedPos != null ? this.fixedPos : this.player.position().add(0.0, 0.1, 0.0);
         if (this.shape.frames != null && !this.shape.frames.isEmpty()) {
            int frameIndex = this.tickCounter / 5 % this.shape.frames.size();
            List<List<Double>> currentFrame = this.shape.frames.get(frameIndex);
            this.renderPoints(currentFrame, pos, 0.0, 0.0);
         } else if (this.shape.points != null && !this.shape.points.isEmpty()) {
            double rotAngle = 0.0;
            double scaleOffset = 1.0;
            if ("rotate".equals(this.animType) || "s".equals(this.animType) || "true".equals(this.animType)) {
               rotAngle = this.tickCounter * 0.1;
            } else if ("pulse".equals(this.animType) || "pulsar".equals(this.animType)) {
               scaleOffset = 1.0 + Math.sin(this.tickCounter * 0.2) * 0.2;
            }

            this.renderPoints(this.shape.points, pos, rotAngle, scaleOffset);
         }

         return this.remainingTicks <= 0;
      }

      private void renderPoints(List<List<Double>> points, Vec3 center, double rotAngle, double scale) {
         double cos = Math.cos(rotAngle);
         double sin = Math.sin(rotAngle);

         for (List<Double> pt : points) {
            if (pt.size() >= 3) {
               double px = pt.get(0) * scale;
               double py = pt.get(1) * scale;
               double pz = pt.get(2) * scale;
               double finalX = px * cos - pz * sin;
               double finalZ = px * sin + pz * cos;
               double spawnX = center.x + finalX;
               double spawnY = center.y + py;
               double spawnZ = center.z + finalZ;
               this.level.sendParticles(this.particle, spawnX, spawnY, spawnZ, 1, this.delta[0], this.delta[1], this.delta[2], 0.0);
            }
         }
      }
   }
}
