package name.yasm.client.mixin;

import name.yasm.client.SvenTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Read-only hook on client block updates used to detect orange terracotta spawned
 * by the Howling Alpha Chief.
 */
@Mixin(ClientLevel.class)
public abstract class ClientLevelBlockUpdateMixin {
	@Inject(method = "sendBlockUpdated", at = @At("TAIL"))
	private void yasm$onBlockUpdated(BlockPos pos, BlockState oldState, BlockState newState, int flags, CallbackInfo ci) {
		if (oldState != newState) {
			SvenTracker.getInstance().onBlockStateChanged(pos, newState);
		}
	}
}
