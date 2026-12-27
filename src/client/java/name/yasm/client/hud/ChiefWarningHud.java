package name.yasm.client.hud;

import java.util.Locale;
import name.yasm.client.SvenTracker;
import name.yasm.client.config.YasmConfig;
import name.yasm.client.sven.ChiefType;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import org.joml.Matrix3x2fStack;

/**
 * Renders the possessed Alpha Chief alert: a large top banner on initial detection,
 * followed by a compact corner badge until the chief is cleared.
 */
public final class ChiefWarningHud {
	private static final float BIG_BANNER_SCALE = 2.0f;
	private static final int BANNER_PADDING_X = 10;
	private static final int BANNER_PADDING_Y = 6;
	private static final int BADGE_PADDING_X = 6;
	private static final int BADGE_PADDING_Y = 4;
	private static final int ACCENT_BAR_WIDTH = 3;
	private static final int BORDER_HIGHLIGHT_COLOR = 0xFFFFFFFF;

	private ChiefWarningHud() {
	}

	public record HudBounds(int x, int y, int width, int height) {
		public boolean contains(double mouseX, double mouseY) {
			return mouseX >= x && mouseX <= x + width && mouseY >= y && mouseY <= y + height;
		}
	}

	public static void extractRenderState(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
		YasmConfig config = YasmConfig.get();
		if (!config.isModEnabled() || !config.isHudWarningEnabled()) {
			return;
		}

		SvenTracker tracker = SvenTracker.getInstance();
		ChiefType chief = tracker.getActiveHudChiefType();
		if (chief == null) {
			return;
		}

		Minecraft client = Minecraft.getInstance();
		if (client.player == null) {
			return;
		}

		Font font = client.font;
		int screenW = graphics.guiWidth();
		int screenH = graphics.guiHeight();
		long elapsedMs = SvenTracker.monotonicMillis() - tracker.getActiveHudDetectedAtMillis();

		if (elapsedMs < config.getBannerDurationMs()) {
			renderBigTopBanner(graphics, font, screenW, screenH, chief, config.getBannerX(), config.getBannerY(), false);
		} else {
			renderCornerBadge(graphics, font, screenW, screenH, chief, config.getHudX(), config.getHudY(), false);
		}
	}

	public static HudBounds getBannerBounds(
			Font font,
			int screenW,
			int screenH,
			ChiefType chief,
			float normCenterX,
			float normTopY
	) {
		Component bannerText = formatBannerText(chief);
		int scaledWidth = Math.round(font.width(bannerText) * BIG_BANNER_SCALE);
		int scaledHeight = Math.round(font.lineHeight * BIG_BANNER_SCALE);
		int totalWidth = scaledWidth + BANNER_PADDING_X * 2;
		int totalHeight = scaledHeight + BANNER_PADDING_Y * 2;

		int halfW = totalWidth / 2;
		int minCenterX = Math.min(halfW, screenW / 2);
		int maxCenterX = Math.max(minCenterX, screenW - halfW);
		int centerX = Math.clamp(Math.round(normCenterX * screenW), minCenterX, maxCenterX);
		int x = Math.max(0, centerX - halfW);
		int maxY = Math.max(0, screenH - totalHeight);
		int y = Math.clamp(Math.round(normTopY * screenH), 0, maxY);
		return new HudBounds(x, y, totalWidth, totalHeight);
	}

	public static HudBounds renderBigTopBanner(
			GuiGraphicsExtractor graphics,
			Font font,
			int screenW,
			int screenH,
			ChiefType chief,
			float normCenterX,
			float normTopY,
			boolean highlightBorder
	) {
		Component bannerText = formatBannerText(chief);
		HudBounds bounds = getBannerBounds(font, screenW, screenH, chief, normCenterX, normTopY);
		int x = bounds.x();
		int y = bounds.y();
		int w = bounds.width();
		int h = bounds.height();

		graphics.fill(x, y, x + w, y + h, 0xB0121212);
		graphics.fill(x, y, x + w, y + 2, chief.accentColor());

		if (highlightBorder) {
			drawBorder(graphics, x, y, w, h, BORDER_HIGHLIGHT_COLOR);
		}

		Matrix3x2fStack pose = graphics.pose();
		pose.pushMatrix();
		pose.translate(x + w / 2.0f, y + BANNER_PADDING_Y);
		pose.scale(BIG_BANNER_SCALE, BIG_BANNER_SCALE);
		graphics.centeredText(font, bannerText, 0, 0, chief.accentColor());
		pose.popMatrix();

		return bounds;
	}

	public static HudBounds getBadgeBounds(
			Font font,
			int screenW,
			int screenH,
			ChiefType chief,
			float normX,
			float normY
	) {
		String label = formatBadgeLabel(chief);
		int width = ACCENT_BAR_WIDTH + BADGE_PADDING_X * 2 + font.width(label);
		int height = BADGE_PADDING_Y * 2 + font.lineHeight;
		int maxX = Math.max(0, screenW - width);
		int maxY = Math.max(0, screenH - height);
		int x = Math.clamp(Math.round(normX * screenW), 0, maxX);
		int y = Math.clamp(Math.round(normY * screenH), 0, maxY);
		return new HudBounds(x, y, width, height);
	}

	public static HudBounds renderCornerBadge(
			GuiGraphicsExtractor graphics,
			Font font,
			int screenW,
			int screenH,
			ChiefType chief,
			float normX,
			float normY,
			boolean highlightBorder
	) {
		HudBounds bounds = getBadgeBounds(font, screenW, screenH, chief, normX, normY);
		int x = bounds.x();
		int y = bounds.y();
		int w = bounds.width();
		int h = bounds.height();

		graphics.fill(x, y, x + w, y + h, 0xB0141414);
		graphics.fill(x, y, x + ACCENT_BAR_WIDTH, y + h, chief.accentColor());

		if (highlightBorder) {
			drawBorder(graphics, x, y, w, h, BORDER_HIGHLIGHT_COLOR);
		}

		graphics.text(
				font,
				formatBadgeLabel(chief),
				x + ACCENT_BAR_WIDTH + BADGE_PADDING_X,
				y + BADGE_PADDING_Y,
				chief.accentColor()
		);

		return bounds;
	}

	private static void drawBorder(GuiGraphicsExtractor graphics, int x, int y, int w, int h, int color) {
		graphics.fill(x, y, x + w, y + 1, color);
		graphics.fill(x, y + h - 1, x + w, y + h, color);
		graphics.fill(x, y, x + 1, y + h, color);
		graphics.fill(x + w - 1, y, x + w, y + h, color);
	}

	private static Component formatBannerText(ChiefType chief) {
		return Component.literal("POSSESSED: " + chief.displayName().toUpperCase(Locale.ROOT));
	}

	private static String formatBadgeLabel(ChiefType chief) {
		return "Chief: " + chief.displayName();
	}
}
