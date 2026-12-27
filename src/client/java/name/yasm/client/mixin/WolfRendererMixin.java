package name.yasm.client.mixin;

import name.yasm.client.SvenTracker;
import name.yasm.client.config.YasmConfig;
import name.yasm.client.render.YasmHighlightRenderState;
import net.minecraft.client.renderer.entity.WolfRenderer;
import net.minecraft.client.renderer.entity.state.WolfRenderState;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.entity.animal.wolf.Wolf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Enhances visibility of the player's visible, line-of-sight T5 Sven Packmaster boss
 * and possessed Alpha Chief by making their wolf models fullbright and vividly tinted
 * in their configured colors. Strictly visual/render-side; never reveals invisible or occluded entities.
 */
@Mixin(WolfRenderer.class)
public abstract class WolfRendererMixin {
	@Inject(
			method = "extractRenderState(Lnet/minecraft/world/entity/animal/wolf/Wolf;Lnet/minecraft/client/renderer/entity/state/WolfRenderState;F)V",
			at = @At("TAIL")
	)
	private void yasm$extractHighlightState(Wolf wolf, WolfRenderState state, float partialTick, CallbackInfo ci) {
		YasmHighlightRenderState access = (YasmHighlightRenderState) state;
		SvenTracker tracker = SvenTracker.getInstance();
		YasmConfig config = YasmConfig.get();

		if (tracker.shouldHighlightBoss(wolf)) {
			access.yasm$setHighlighted(true);
			access.yasm$setHighlightColor(config.getBossColor());
			access.yasm$setTintEnabled(config.isBossModelTint());
			access.yasm$setBeamEnabled(config.isBossBeaconBeam());
			if (config.isBossModelTint()) {
				state.lightCoords = LightCoordsUtil.FULL_BRIGHT;
			}
		} else if (tracker.shouldHighlightPossessedChief(wolf)) {
			access.yasm$setHighlighted(true);
			access.yasm$setHighlightColor(config.getChiefColor());
			access.yasm$setTintEnabled(config.isChiefModelTint());
			access.yasm$setBeamEnabled(config.isChiefBeaconBeam());
			if (config.isChiefModelTint()) {
				state.lightCoords = LightCoordsUtil.FULL_BRIGHT;
			}
		} else {
			access.yasm$setHighlighted(false);
			access.yasm$setTintEnabled(false);
			access.yasm$setBeamEnabled(false);
		}
	}

	@Inject(
			method = "getModelTint(Lnet/minecraft/client/renderer/entity/state/WolfRenderState;)I",
			at = @At("RETURN"),
			cancellable = true
	)
	private void yasm$applyHighlightModelTint(WolfRenderState state, CallbackInfoReturnable<Integer> cir) {
		YasmHighlightRenderState access = (YasmHighlightRenderState) state;
		if (access.yasm$isHighlighted() && access.yasm$isTintEnabled()) {
			cir.setReturnValue(ARGB.opaque(access.yasm$getHighlightColor()));
		}
	}
}
