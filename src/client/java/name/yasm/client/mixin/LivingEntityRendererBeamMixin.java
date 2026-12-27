package name.yasm.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import name.yasm.client.render.YasmHighlightRenderState;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BeaconRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.ARGB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Renders a sleek, depth-tested vertical beacon marker above the visible, in-LOS
 * Packmaster Soul boss or possessed Alpha Chief so it remains unmistakable inside
 * crowded wolf packs. Never renders through walls (vanilla beacon beam is depth-tested
 * and gated by line-of-sight).
 */
@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererBeamMixin<S extends LivingEntityRenderState> {
	private static final int BEAM_HEIGHT = 6;
	private static final float BEAM_SOLID_RADIUS = 0.09f;
	private static final float BEAM_GLOW_RADIUS = 0.15f;

	@Inject(
			method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
			at = @At("TAIL")
	)
	private void yasm$submitMarkerBeam(
			S state,
			PoseStack poseStack,
			SubmitNodeCollector collector,
			CameraRenderState camera,
			CallbackInfo ci
	) {
		if (!(state instanceof YasmHighlightRenderState access)
				|| !access.yasm$isHighlighted()
				|| !access.yasm$isBeamEnabled()) {
			return;
		}

		poseStack.pushPose();
		// BeaconRenderer.submitBeaconBeam offsets by (+0.5, 0, +0.5) for block centers,
		// so translate by (-0.5, +0.4, -0.5) to center the beam on the wolf.
		poseStack.translate(-0.5, 0.4, -0.5);
		BeaconRenderer.submitBeaconBeam(
				poseStack,
				collector,
				BeaconRenderer.BEAM_LOCATION,
				1.0f,
				state.ageInTicks % 40.0f,
				0,
				BEAM_HEIGHT,
				ARGB.opaque(access.yasm$getHighlightColor()),
				BEAM_SOLID_RADIUS,
				BEAM_GLOW_RADIUS
		);
		poseStack.popPose();
	}
}
