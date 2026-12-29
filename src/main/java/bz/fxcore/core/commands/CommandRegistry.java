package bz.fxcore.core.commands;

import bz.fxcore.core.lag.LagCommands;
import bz.fxcore.core.otimi.FXCoreCommand;
import bz.fxcore.core.util.SimpleCommand;
import bz.fxcore.modules.build.FXBuildCommand;
import bz.fxcore.modules.chat.ChatCommand;
import bz.fxcore.modules.chat.TeamChatCommand;
import bz.fxcore.modules.clear.FXClearCommand;
import bz.fxcore.modules.giveback.GiveBCommand;
import bz.fxcore.modules.staff.SimpleModCommands;
import bz.fxcore.modules.staff.StaffCommands;
import bz.fxcore.modules.team.TeamCommands;
import bz.fxcore.modules.team.TeamExtraCommands;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;

public class CommandRegistry {
   public static void register(CommandDispatcher<CommandSourceStack> dispatcher, CommandBuildContext context) {
      StaffCommands.register(dispatcher);
      SimpleModCommands.register(dispatcher);
      FXCoreCommand.register(dispatcher);
      LagCommands.register(dispatcher);
      ChatCommand.register(dispatcher);
      TeamCommands.register(dispatcher);
      TeamExtraCommands.register(dispatcher);
      TeamChatCommand.register(dispatcher);
      FXClearCommand.register(dispatcher);
      FXBuildCommand.register(dispatcher, context);
      GiveBCommand.register(dispatcher);
      SimpleCommand.register(dispatcher);
   }
}
