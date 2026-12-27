package name.yasm.client.mixin;

import name.yasm.client.SvenTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Enables line-of-sight glow for the T5 Sven boss and possessed Alpha Chief, and suppresses
 * glow on non-possessed chiefs or invisible boss entities.
 */
@Mixin(value = Minecraft.class, priority = 2000)
public abstract class MinecraftGlowMixin {
	@Inject(method = "shouldEntityAppearGlowing", at = @At("RETURN"), cancellable = true)
	private void yasm$shouldEntityAppearGlowing(Entity entity, CallbackInfoReturnable<Boolean> cir) {
		SvenTracker tracker = SvenTracker.getInstance();
		if (tracker.shouldSuppressGlow(entity)) {
			cir.setReturnValue(false);
		} else if (tracker.shouldHighlight(entity)) {
			cir.setReturnValue(true);
		}
	}
}
