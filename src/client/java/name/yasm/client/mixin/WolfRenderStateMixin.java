package name.yasm.client.mixin;

import name.yasm.client.render.YasmHighlightRenderState;
import net.minecraft.client.renderer.entity.state.WolfRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/**
 * Adds {@link YasmHighlightRenderState} fields to {@link WolfRenderState} to carry
 * per-frame highlight, tint, and beacon-beam flags during wolf rendering.
 */
@Mixin(WolfRenderState.class)
public abstract class WolfRenderStateMixin implements YasmHighlightRenderState {
	@Unique
	private boolean yasm$highlighted;

	@Unique
	private int yasm$highlightColor;

	@Unique
	private boolean yasm$tintEnabled;

	@Unique
	private boolean yasm$beamEnabled;

	@Override
	public boolean yasm$isHighlighted() {
		return this.yasm$highlighted;
	}

	@Override
	public void yasm$setHighlighted(boolean value) {
		this.yasm$highlighted = value;
	}

	@Override
	public int yasm$getHighlightColor() {
		return this.yasm$highlightColor;
	}

	@Override
	public void yasm$setHighlightColor(int rgb) {
		this.yasm$highlightColor = rgb;
	}

	@Override
	public boolean yasm$isTintEnabled() {
		return this.yasm$tintEnabled;
	}

	@Override
	public void yasm$setTintEnabled(boolean value) {
		this.yasm$tintEnabled = value;
	}

	@Override
	public boolean yasm$isBeamEnabled() {
		return this.yasm$beamEnabled;
	}

	@Override
	public void yasm$setBeamEnabled(boolean value) {
		this.yasm$beamEnabled = value;
	}
}
