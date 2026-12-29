package bz.fxcore;

import bz.fxcore.core.commands.CommandRegistry;
import bz.fxcore.core.config.FXCoreConfig;
import bz.fxcore.core.database.PlayerDataManager;
import bz.fxcore.core.otimi.server.FXTaskExecutor;
import bz.fxcore.modules.build.particles.ParticleShapeJson;
import bz.fxcore.modules.chat.ChannelManager;
import bz.fxcore.modules.team.TeamManager;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

@Mod("fxcore")
public class FXCore {
   public static final String MODID = "fxcore";
   public static final Logger LOGGER = LogManager.getLogger("fxcore");

   public FXCore(IEventBus modEventBus) {
      modEventBus.addListener(this::setup);
      ChannelManager.loadChannels();
      NeoForge.EVENT_BUS.addListener(this::onRegisterCommands);
      NeoForge.EVENT_BUS.addListener(this::onServerStopping);
      ParticleShapeJson.loadShapes(FMLPaths.CONFIGDIR.get());
   }

   private void setup(FMLCommonSetupEvent event) {
      LOGGER.info("==============================================================");
      LOGGER.info("");
      LOGGER.info("  ________    __       _______   _______   ______    _______ ");
      LOGGER.info(" |  ____\\ \\  / /      / ____| | |  __  | |  __  \\  |  ____|");
      LOGGER.info(" | |__   \\ \\/ /      | |      | | |  | | | |__) | | |__    ");
      LOGGER.info(" |  __|  /   \\       | |      | | |  | | |  _  /  |  __|   ");
      LOGGER.info(" | |    / /\\  \\      | |____  | | |__| | | | \\ \\  | |____  ");
      LOGGER.info(" |_|   /_/   \\_/      \\_____| |_|______/ |_|  \\_\\ |______| ");
      LOGGER.info("");
      LOGGER.info("                    FXCore Framework v2");
      LOGGER.info("==============================================================");
      LOGGER.info("");
      LOGGER.info("[Modules]");
      LOGGER.info(" + FXChat");
      LOGGER.info(" + FXTeams");
      LOGGER.info(" + FXClearItems");
      LOGGER.info(" + FXStaff");
      LOGGER.info(" + FXGiveBack");
      LOGGER.info(" + FXBuild");
      LOGGER.info(" + FXAFK");
      LOGGER.info("");
      LOGGER.info("[Status] Initializing...");
      LOGGER.info("==============================================================");
      FXCoreConfig.load();
      PlayerDataManager.init();
      TeamManager.init();
   }

   private void onRegisterCommands(RegisterCommandsEvent event) {
      CommandRegistry.register(event.getDispatcher(), event.getBuildContext());
   }

   private void onServerStopping(ServerStoppingEvent event) {
      FXTaskExecutor.shutdown();
   }
}
