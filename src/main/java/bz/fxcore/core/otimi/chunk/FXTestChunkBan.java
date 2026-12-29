package bz.fxcore.core.otimi.chunk;

import bz.fxcore.core.lag.LagTestSpawner;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

/** Mantido por compatibilidade: /fxcore chunkban spawn_test (sem opção) = teste pesado completo. */
public class FXTestChunkBan {
   public static void spawnTestChunkBan(ServerLevel level, ChunkPos pos, FXChunkBan.CommandFeedback callback) {
      LagTestSpawner.spawnAll(level, pos, callback);
   }
}
