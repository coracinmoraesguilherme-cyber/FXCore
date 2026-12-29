package bz.fxcore.modules.build;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock;

@EventBusSubscriber(modid = "fxcore")
public class FXBuildManager {
   private static final Set<UUID> BUILD_MODE_PLAYERS = ConcurrentHashMap.newKeySet();

   public static boolean isBuildMode(ServerPlayer player) {
      return BUILD_MODE_PLAYERS.contains(player.getUUID());
   }

   public static void toggleBuildMode(ServerPlayer player, boolean enable) {
      UUID uuid = player.getUUID();
      if (enable) {
         BUILD_MODE_PLAYERS.add(uuid);
         player.sendSystemMessage(Component.literal(FXBuildConfig.DATA.buildEnableMsg));
      } else {
         BUILD_MODE_PLAYERS.remove(uuid);
         player.sendSystemMessage(Component.literal(FXBuildConfig.DATA.buildDisableMsg));
      }
   }

   @SubscribeEvent
   public static void onPlayerLogout(PlayerLoggedOutEvent event) {
      if (event.getEntity() instanceof ServerPlayer player) {
         BUILD_MODE_PLAYERS.remove(player.getUUID());
      }
   }

   /**
    * Coloca o bloco da mão ignorando as regras de posicionamento (grama no ar, botão sem apoio, etc.).
    * O estado do bloco vem da própria lógica de colocação do Minecraft (troncos na horizontal, escadas, lajes, dispensers...)
    * e só cai no cálculo manual quando o Minecraft recusaria a posição.
    */
   @SubscribeEvent(priority = EventPriority.HIGHEST)
   public static void onRightClickBlock(RightClickBlock event) {
      if (FXBuildConfig.DATA.enableBuildModule) {
         if (!event.getLevel().isClientSide()) {
            if (event.getEntity() instanceof ServerPlayer player && player.hasPermissions(2)) {
               if (!isBuildMode(player)) {
                  return;
               }

               ItemStack heldItem = player.getItemInHand(event.getHand());
               if (heldItem.getItem() instanceof BlockItem blockItem) {
                  ServerLevel level = (ServerLevel)event.getLevel();
                  BlockHitResult hit = event.getHitVec();
                  BlockPlaceContext context = new BlockPlaceContext(player, event.getHand(), heldItem, hit);
                  BlockPos targetPos = context.getClickedPos();
                  BlockState stateToPlace = resolveState(blockItem.getBlock(), heldItem, context, hit.getDirection(), player);
                  boolean placed = level.setBlock(targetPos, stateToPlace, 82);
                  if (placed) {
                     // SUCCESS: impede o Minecraft de tratar a mão secundária (colocaria um segundo bloco).
                     event.setCanceled(true);
                     event.setCancellationResult(InteractionResult.SUCCESS);
                     level.playSound(null, targetPos, stateToPlace.getSoundType().getPlaceSound(), SoundSource.BLOCKS, 1.0F, 0.8F);
                     if (!player.isCreative()) {
                        heldItem.shrink(1);
                     }
                  }
               }
            }
         }
      }
   }

   private static BlockState resolveState(Block block, ItemStack heldItem, BlockPlaceContext context, Direction face, ServerPlayer player) {
      Item item = heldItem.getItem();
      BlockState state;
      if (item == Items.TORCH) {
         state = face.getAxis().isHorizontal()
            ? Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, face)
            : Blocks.TORCH.defaultBlockState();
      } else if (item == Items.REDSTONE_TORCH) {
         state = face.getAxis().isHorizontal()
            ? Blocks.REDSTONE_WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, face)
            : Blocks.REDSTONE_TORCH.defaultBlockState();
      } else if (item == Items.LEVER) {
         state = orientAttached(Blocks.LEVER.defaultBlockState(), face, player);
      } else {
         // Lógica oficial de colocação do bloco (eixo dos troncos, metade de lajes/escadas, direção de dispensers...)
         state = block.getStateForPlacement(context);
         if (state == null) {
            // O Minecraft recusou (ex.: botão sem apoio): monta o estado pela face clicada.
            state = orientFallback(block.defaultBlockState(), face, player);
         }
      }

      if (block instanceof LeavesBlock && state.hasProperty(LeavesBlock.PERSISTENT)) {
         state = state.setValue(LeavesBlock.PERSISTENT, true);
      }

      return state;
   }

   private static BlockState orientFallback(BlockState state, Direction face, ServerPlayer player) {
      if (state.hasProperty(BlockStateProperties.ATTACH_FACE) && state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
         return orientAttached(state, face, player);
      } else if (state.hasProperty(BlockStateProperties.FACING)) {
         return state.setValue(BlockStateProperties.FACING, face);
      } else {
         return state.hasProperty(HorizontalDirectionalBlock.FACING)
            ? state.setValue(HorizontalDirectionalBlock.FACING, player.getDirection().getOpposite())
            : state;
      }
   }

   /** Alavancas, botões e similares: chão/teto olham para onde o jogador olha; na parede, para fora da face clicada. */
   private static BlockState orientAttached(BlockState state, Direction face, ServerPlayer player) {
      Direction playerFacing = player.getDirection();
      if (face == Direction.UP) {
         return state.setValue(BlockStateProperties.ATTACH_FACE, AttachFace.FLOOR).setValue(BlockStateProperties.HORIZONTAL_FACING, playerFacing);
      } else {
         return face == Direction.DOWN
            ? state.setValue(BlockStateProperties.ATTACH_FACE, AttachFace.CEILING).setValue(BlockStateProperties.HORIZONTAL_FACING, playerFacing)
            : state.setValue(BlockStateProperties.ATTACH_FACE, AttachFace.WALL).setValue(BlockStateProperties.HORIZONTAL_FACING, face);
      }
   }
}
