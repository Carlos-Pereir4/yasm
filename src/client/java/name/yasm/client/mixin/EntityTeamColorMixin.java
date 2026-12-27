package name.yasm.client.mixin;

import name.yasm.client.SvenTracker;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Supplies the configured RGB highlight color for the T5 Sven boss and possessed Alpha Chief.
 */
@Mixin(value = Entity.class, priority = 2000)
public abstract class EntityTeamColorMixin {
	@Inject(method = "getTeamColor", at = @At("RETURN"), cancellable = true)
	private void yasm$getTeamColor(CallbackInfoReturnable<Integer> cir) {
		int color = SvenTracker.getInstance().getHighlightColor((Entity) (Object) this);
		if (color >= 0) {
			cir.setReturnValue(color);
		}
	}
}
