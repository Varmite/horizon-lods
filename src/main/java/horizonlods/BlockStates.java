package horizonlods;

import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;

/** How Horizon's far terrain draws each block state, by the rules of its own summaries (state_kinds in lod.rs). */
record BlockStates(int id, boolean opaque, boolean fluid, int emission) {
	private static final BlockStates AIR = new BlockStates(TileEncoder.SKIP, false, false, 0);
	private static final ConcurrentHashMap<BlockState, BlockStates> KNOWN = new ConcurrentHashMap<>();

	/** {@code state} is null for Distant Horizons' air. */
	static BlockStates of(BlockState state) {
		return state == null ? AIR : KNOWN.computeIfAbsent(state, BlockStates::classify);
	}

	private static BlockStates classify(BlockState state) {
		if (state.isAir()) return AIR;
		Identifier name = BuiltInRegistries.BLOCK.getKey(state.getBlock());
		boolean fluid = state.getBlock() instanceof LiquidBlock;
		boolean kept = fluid
				|| state.isSolidRender()
				|| state.isCollisionShapeFullBlock(EmptyBlockGetter.INSTANCE, BlockPos.ZERO)
				|| state.getBlock() instanceof LeavesBlock
				|| drawnAsFull(name.getPath());
		if (!kept) {
			// Kelp, seagrass and the like are drawn as the water they stand in.
			return state.getFluidState().is(FluidTags.WATER) ? of(Blocks.WATER.defaultBlockState()) : AIR;
		}
		// The client drops a whole tile over one state it does not know, and it knows only vanilla's.
		boolean vanilla = name.getNamespace().equals(Identifier.DEFAULT_NAMESPACE);
		BlockState shown = vanilla ? state : fluid ? Blocks.WATER.defaultBlockState() : Blocks.STONE.defaultBlockState();
		return new BlockStates(Block.getId(shown), state.isSolidRender(), fluid, state.getLightEmission());
	}

	private static boolean drawnAsFull(String path) {
		return switch (path) {
			case "powder_snow", "dirt_path", "farmland", "honey_block", "chorus_plant", "chorus_flower" -> true;
			default -> path.endsWith("_stairs") || path.endsWith("_slab") || path.contains("fence")
					|| path.contains("_wall") || path.contains("bars") || path.contains("_pane")
					|| path.contains("chain") || path.contains("ladder");
		};
	}
}
