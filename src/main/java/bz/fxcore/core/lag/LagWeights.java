package bz.fxcore.core.lag;

import java.util.Map;
import net.minecraft.resources.ResourceLocation;

/** Quanto cada coisa pesa na pontuação de lag de uma chunk (1.0 = uma entidade comum). */
public final class LagWeights {
   public static final double ITEM = 0.4;
   public static final double ORB = 0.3;
   private static final double DEFAULT_ENTITY = 1.0;
   private static final double DEFAULT_BLOCK_ENTITY = 1.0;

   private static final Map<String, Double> ENTITIES = Map.ofEntries(
      Map.entry("minecraft:villager", 3.0),
      Map.entry("minecraft:hopper_minecart", 3.0),
      Map.entry("minecraft:furnace_minecart", 1.5),
      Map.entry("minecraft:slime", 1.5),
      Map.entry("minecraft:magma_cube", 1.5),
      Map.entry("minecraft:piglin", 2.0),
      Map.entry("minecraft:hoglin", 2.0),
      Map.entry("minecraft:falling_block", 1.0),
      Map.entry("minecraft:tnt", 2.0),
      Map.entry("minecraft:armor_stand", 0.5),
      Map.entry("minecraft:item_frame", 0.2),
      Map.entry("minecraft:glow_item_frame", 0.2),
      Map.entry("minecraft:painting", 0.2)
   );
   private static final Map<String, Double> BLOCK_ENTITIES = Map.ofEntries(
      Map.entry("minecraft:hopper", 5.0),
      Map.entry("minecraft:mob_spawner", 4.0),
      Map.entry("minecraft:trial_spawner", 4.0),
      Map.entry("minecraft:furnace", 2.0),
      Map.entry("minecraft:blast_furnace", 2.0),
      Map.entry("minecraft:smoker", 2.0),
      Map.entry("minecraft:beacon", 3.0),
      Map.entry("minecraft:brewing_stand", 1.5),
      Map.entry("minecraft:dispenser", 1.5),
      Map.entry("minecraft:dropper", 1.5),
      Map.entry("minecraft:sculk_sensor", 1.5),
      Map.entry("minecraft:calibrated_sculk_sensor", 1.5),
      Map.entry("minecraft:chest", 0.2),
      Map.entry("minecraft:trapped_chest", 0.5),
      Map.entry("minecraft:barrel", 0.2),
      Map.entry("minecraft:ender_chest", 0.1),
      Map.entry("minecraft:shulker_box", 0.2),
      Map.entry("minecraft:sign", 0.1),
      Map.entry("minecraft:hanging_sign", 0.1),
      Map.entry("minecraft:banner", 0.1),
      Map.entry("minecraft:bed", 0.1)
   );

   private LagWeights() {
   }

   public static double entity(ResourceLocation id) {
      return ENTITIES.getOrDefault(id.toString(), DEFAULT_ENTITY);
   }

   public static double blockEntity(ResourceLocation id) {
      return BLOCK_ENTITIES.getOrDefault(id.toString(), DEFAULT_BLOCK_ENTITY);
   }
}
