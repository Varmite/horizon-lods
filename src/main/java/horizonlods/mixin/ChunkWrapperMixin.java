package horizonlods.mixin;

import com.seibel.distanthorizons.common.wrappers.block.BiomeWrapper;
import com.seibel.distanthorizons.common.wrappers.chunk.ChunkWrapper;
import com.seibel.distanthorizons.core.wrapperInterfaces.world.IBiomeWrapper;
import com.seibel.distanthorizons.core.wrapperInterfaces.world.ILevelWrapper;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Distant Horizons 3.4.1 passes quarter-scale coordinates to Minecraft 26.4's getBiome, which takes block
 * coordinates, so the surface gets the biome of the caves below it. Harmless once Distant Horizons fixes it.
 */
@Mixin(value = ChunkWrapper.class, remap = false)
abstract class ChunkWrapperMixin {
	@Shadow @Final private ChunkAccess chunk;
	@Shadow @Final private ILevelWrapper wrappedLevel;

	@Inject(method = "getBiome", at = @At("HEAD"), cancellable = true)
	private void horizonlods$blockCoordinates(int x, int y, int z, CallbackInfoReturnable<IBiomeWrapper> result) {
		result.setReturnValue(BiomeWrapper.getBiomeWrapper(chunk.getBiome(x, y, z), wrappedLevel));
	}
}
