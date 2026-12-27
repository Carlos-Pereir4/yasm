package name.yasm.client.render;

/**
 * Duck interface mixed into {@code WolfRenderState} to pass visible, LOS-checked
 * boss and possessed-chief highlight options from {@code extractRenderState} to tint/beam rendering.
 */
public interface YasmHighlightRenderState {
	boolean yasm$isHighlighted();

	void yasm$setHighlighted(boolean value);

	int yasm$getHighlightColor();

	void yasm$setHighlightColor(int rgb);

	boolean yasm$isTintEnabled();

	void yasm$setTintEnabled(boolean value);

	boolean yasm$isBeamEnabled();

	void yasm$setBeamEnabled(boolean value);
}
