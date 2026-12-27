package name.yasm.client.mixin;

import name.yasm.client.SvenTracker;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.util.ARGB;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Runs at TAIL with high priority so YASM's boss/possessed-chief outline colors
 * and non-possessed chief glow suppression cleanly take effect even alongside
 * other SkyBlock mods (such as Skyblocker).
 */
@Mixin(value = EntityRenderer.class, priority = 2000)
public abstract class EntityRendererOutlineMixin<T extends Entity, S extends EntityRenderState> {
	@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void yasm$overrideOutlineColor(T entity, S state, float partialTick, CallbackInfo ci) {
		SvenTracker tracker = SvenTracker.getInstance();
		int before = state.outlineColor;
		boolean suppressed = false;
		boolean highlighted = false;

		if (tracker.shouldSuppressGlow(entity)) {
			state.outlineColor = EntityRenderState.NO_OUTLINE;
			suppressed = true;
		} else {
			int color = tracker.getVisibleHighlightColor(entity);
			if (color >= 0) {
				state.outlineColor = ARGB.opaque(color);
				highlighted = true;
			}
		}

		tracker.logOutlineRenderState(entity, before, state.outlineColor, suppressed, highlighted);
	}
}
