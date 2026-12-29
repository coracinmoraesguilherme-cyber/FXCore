package bz.fxcore.core.otimi.server;

import bz.fxcore.FXCore;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public class FXTaskExecutor {
   private static final ExecutorService ASYNC_EXECUTOR = Executors.newFixedThreadPool(
      Math.max(2, Runtime.getRuntime().availableProcessors() / 2), new ThreadFactory() {
         private final AtomicInteger count = new AtomicInteger(1);

         @Override
         public Thread newThread(Runnable r) {
            Thread thread = new Thread(r, "FXCore-AsyncThread-" + this.count.getAndIncrement());
            thread.setDaemon(true);
            return thread;
         }
      }
   );

   public static void runAsync(Runnable task) {
      Runnable safeTask = () -> {
         try {
            task.run();
         } catch (Exception e) {
            FXCore.LOGGER.error("Erro ao executar tarefa assíncrona no FXCore:", e);
         }
      };

      if (!ASYNC_EXECUTOR.isShutdown() && !ASYNC_EXECUTOR.isTerminated()) {
         try {
            ASYNC_EXECUTOR.execute(safeTask);
            return;
         } catch (RejectedExecutionException ignored) {
            // cai para a execução direta abaixo
         }
      }

      // Servidor desligando: o executor já parou, mas os saves de logout ainda precisam acontecer.
      safeTask.run();
   }

   public static void shutdown() {
      ASYNC_EXECUTOR.shutdown();

      try {
         if (!ASYNC_EXECUTOR.awaitTermination(5L, TimeUnit.SECONDS)) {
            ASYNC_EXECUTOR.shutdownNow();
         }
      } catch (InterruptedException e) {
         ASYNC_EXECUTOR.shutdownNow();
         Thread.currentThread().interrupt();
      }
   }
}
