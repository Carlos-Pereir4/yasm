package name.yasm.client.config;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;
import name.yasm.client.SvenTracker;
import name.yasm.client.sven.ChiefType;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * Clean, responsive settings menu for Yet Another SkyBlock Mod.
 * Exposes the core user-facing options with scissor-clipped scrolling and
 * automatic text wrapping so labels never overflow their containers.
 */
public final class YasmConfigScreen extends Screen {
	// Palette: dark obsidian surfaces with warm SkyBlock gold accent
	private static final int COL_BACKDROP = 0x90000000;
	private static final int COL_WINDOW_BG = 0xF2151820;
	private static final int COL_HEADER_BG = 0xFF101219;
	private static final int COL_SIDEBAR_BG = 0xFF12151D;
	private static final int COL_CARD_BG = 0xFF1C202B;
	private static final int COL_CARD_HOVER = 0xFF222736;
	private static final int COL_BORDER = 0xFF282D3C;
	private static final int COL_BORDER_STRONG = 0xFF383F54;
	private static final int COL_ACCENT = 0xFFE8B949;
	private static final int COL_ACCENT_SOFT = 0x26E8B949;
	private static final int COL_SIDEBAR_HOVER = 0xFF1B1F2B;
	private static final int COL_TEXT_PRIMARY = 0xFFF2F4F8;
	private static final int COL_TEXT_MUTED = 0xFF949DB2;
	private static final int COL_TOGGLE_ON = 0xFF2D9D62;
	private static final int COL_TOGGLE_OFF = 0xFF393F52;
	private static final int COL_TOGGLE_KNOB = 0xFFF4F6FA;
	private static final int COL_BUTTON_BG = 0xFF262B3A;
	private static final int COL_BUTTON_HOVER = 0xFF31384B;
	private static final int COL_CLOSE_HOVER = 0xFFB83B3B;

	private static final int HEADER_HEIGHT = 32;
	private static final int SIDEBAR_WIDTH = 120;
	private static final int CARD_PAD_X = 10;
	private static final int CARD_PAD_Y = 8;
	private static final int LINE_STEP = 10;
	private static final int ROW_GAP = 6;
	private static final int TOGGLE_W = 34;
	private static final int TOGGLE_H = 16;
	private static final int SWATCH_SIZE = 14;
	private static final int SWATCH_GAP = 4;

	private static final int[] BANNER_DURATION_PRESETS_MS = {1000, 1500, 2000, 2500, 3000};

	private static final int[] COLOR_PRESETS = {
			0xFF3333, // Red
			0x33FF55, // Green
			0x00FFAA, // Mint
			0x33CCFF, // Cyan
			0x4488FF, // Blue
			0xFFEE33, // Yellow
			0xFF8822, // Orange
			0xBB55FF, // Purple
			0xFF55CC, // Pink
			0xFFFFFF  // White
	};

	private enum Category {
		GENERAL("General", "Mod toggle and HUD layout"),
		SLAYERS_WOLF("Wolf Slayer", "T5 Sven Packmaster highlights and alerts");

		final String title;
		final String subtitle;

		Category(String title, String subtitle) {
			this.title = title;
			this.subtitle = subtitle;
		}
	}

	private sealed interface OptionRow {
	}

	private record SectionRow(String label) implements OptionRow {
	}

	private record ToggleRow(
			String title,
			String description,
			BooleanSupplier getter,
			Consumer<Boolean> setter
	) implements OptionRow {
	}

	private record ColorRow(
			String title,
			String description,
			IntSupplier getter,
			IntConsumer setter
	) implements OptionRow {
	}

	private record ActionRow(
			String title,
			String description,
			Supplier<String> buttonLabel,
			Runnable action
	) implements OptionRow {
	}

	private final Screen parent;
	private final Map<Category, List<OptionRow>> rowsByCategory;

	private Category activeCategory = Category.SLAYERS_WOLF;
	private boolean slayersExpanded = true;
	private double scrollOffset = 0.0;

	// Cached layout bounds
	private int winX;
	private int winY;
	private int winW;
	private int winH;
	private int sidebarW;
	private int contentX;
	private int contentY;
	private int contentW;

	public YasmConfigScreen(Screen parent) {
		super(Component.literal("YASM Settings"));
		this.parent = parent;
		this.rowsByCategory = buildCategoryRows();
	}

	private Map<Category, List<OptionRow>> buildCategoryRows() {
		EnumMap<Category, List<OptionRow>> map = new EnumMap<>(Category.class);
		map.put(Category.GENERAL, List.of(
				toggle(
						"Enable Mod",
						"Toggle the mod",
						YasmConfig::isModEnabled,
						YasmConfig::setModEnabled
				),
				action(
						"HUD Layout",
						"Drag the warning banner and chief badge on screen",
						() -> "Edit HUD",
						() -> {
							if (this.minecraft != null) {
								this.minecraft.gui.setScreen(new YasmHudEditorScreen(this));
							}
						}
				),
				toggle(
						"Development Logs",
						"Enable debug logs for development. Warning: logs can use significant storage space over time.",
						YasmConfig::isDebugFileLog,
						YasmConfig::setDebugFileLog
				),
				action(
						"Reset Defaults",
						"Restore default colors, toggles, and HUD positions",
						() -> "Reset",
						YasmConfig::resetDefaults
				)
		));

		map.put(Category.SLAYERS_WOLF, List.of(
				new SectionRow("Boss"),
				toggle(
						"Highlight Boss",
						"Glow outline and fullbright tint on the visible T5 Sven boss",
						YasmConfig::isHighlightBoss,
						YasmConfig::setHighlightBoss
				),
				toggle(
						"Boss Marker Beam",
						"Vertical beacon beam above the visible boss",
						YasmConfig::isBossBeaconBeam,
						YasmConfig::setBossBeaconBeam
				),
				color(
						"Boss Color",
						"Highlight color for the T5 Sven boss",
						YasmConfig::getBossColor,
						YasmConfig::setBossColor
				),
				new SectionRow("Possessed Chief"),
				toggle(
						"Highlight Possessed Chief",
						"Glow outline and tint on the detected possessed chief",
						YasmConfig::isHighlightPossessedChief,
						YasmConfig::setHighlightPossessedChief
				),
				toggle(
						"Chief Marker Beam",
						"Vertical beacon beam above the possessed chief",
						YasmConfig::isChiefBeaconBeam,
						YasmConfig::setChiefBeaconBeam
				),
				toggle(
						"Hide Other Chiefs' Glow",
						"Remove the glow from the 3 non-possessed chiefs",
						YasmConfig::isHideOtherChiefGlow,
						YasmConfig::setHideOtherChiefGlow
				),
				color(
						"Chief Color",
						"Highlight color for the possessed chief",
						YasmConfig::getChiefColor,
						YasmConfig::setChiefColor
				),
				new SectionRow("Alerts"),
				toggle(
						"Chief Warning HUD",
						"Show a top banner and compact badge when detected",
						YasmConfig::isHudWarningEnabled,
						YasmConfig::setHudWarningEnabled
				),
				action(
						"Banner Duration",
						"Time before the top banner switches to the compact badge",
						() -> String.format("%.1fs", YasmConfig.get().getBannerDurationMs() / 1000.0),
						YasmConfigScreen::cycleBannerDuration
				),
				action(
						"Preview Alert",
						"Test the warning banner and chief badge in-game",
						() -> "Preview",
						() -> {
							SvenTracker.getInstance().triggerTestChief(ChiefType.EXPLOSIVE);
							onClose();
						}
				)
		));
		return map;
	}

	private static ToggleRow toggle(
			String title,
			String description,
			Predicate<YasmConfig> getter,
			BiConsumer<YasmConfig, Boolean> setter
	) {
		return new ToggleRow(
				title,
				description,
				() -> getter.test(YasmConfig.get()),
				v -> {
					setter.accept(YasmConfig.get(), v);
					YasmConfig.save();
				}
		);
	}

	private static ColorRow color(
			String title,
			String description,
			ToIntFunction<YasmConfig> getter,
			BiConsumer<YasmConfig, Integer> setter
	) {
		return new ColorRow(
				title,
				description,
				() -> getter.applyAsInt(YasmConfig.get()),
				c -> {
					setter.accept(YasmConfig.get(), c);
					YasmConfig.save();
				}
		);
	}

	private static ActionRow action(
			String title,
			String description,
			Supplier<String> buttonLabel,
			Runnable action
	) {
		return new ActionRow(title, description, buttonLabel, action);
	}

	private static void cycleBannerDuration() {
		YasmConfig config = YasmConfig.get();
		int current = config.getBannerDurationMs();
		int next = BANNER_DURATION_PRESETS_MS[0];
		for (int preset : BANNER_DURATION_PRESETS_MS) {
			if (preset > current) {
				next = preset;
				break;
			}
		}
		config.setBannerDurationMs(next);
		YasmConfig.save();
	}

	@Override
	protected void init() {
		computeLayout();
	}

	private void computeLayout() {
		this.winW = Math.min(520, Math.max(320, this.width - 36));
		this.winH = Math.min(336, Math.max(220, this.height - 36));
		this.winX = (this.width - this.winW) / 2;
		this.winY = (this.height - this.winH) / 2;
		this.sidebarW = Math.min(SIDEBAR_WIDTH, Math.max(92, this.winW / 4));
		this.contentX = this.winX + this.sidebarW + 12;
		this.contentY = this.winY + HEADER_HEIGHT + 12;
		this.contentW = Math.max(120, this.winW - this.sidebarW - 24);
	}

	private int getListTop() {
		return this.contentY + 28;
	}

	private int getListBottom() {
		return this.winY + this.winH - 10;
	}

	private List<OptionRow> getActiveRows() {
		return this.rowsByCategory.getOrDefault(this.activeCategory, List.of());
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		computeLayout();

		// Dimmed backdrop
		graphics.fill(0, 0, this.width, this.height, COL_BACKDROP);

		// Main window frame + surface
		drawOutline(graphics, winX - 1, winY - 1, winW + 2, winH + 2, COL_BORDER_STRONG);
		graphics.fill(winX, winY, winX + winW, winY + winH, COL_WINDOW_BG);

		// Header bar
		graphics.fill(winX, winY, winX + winW, winY + HEADER_HEIGHT, COL_HEADER_BG);
		graphics.fill(winX, winY + HEADER_HEIGHT, winX + winW, winY + HEADER_HEIGHT + 1, COL_BORDER);

		// Header title (clipped safely away from close button)
		int closeX = winX + winW - 25;
		int closeY = winY + 7;
		int maxTitleW = Math.max(40, (closeX - 8) - (winX + 12));
		String headerTitle = this.font.plainSubstrByWidth("Yet Another SkyBlock Mod", maxTitleW);
		graphics.text(this.font, headerTitle, winX + 12, winY + 12, COL_TEXT_PRIMARY);

		// Close [x] button
		boolean hoverClose = isInside(mouseX, mouseY, closeX, closeY, 18, 18);
		graphics.fill(closeX, closeY, closeX + 18, closeY + 18, hoverClose ? COL_CLOSE_HOVER : COL_BUTTON_BG);
		drawOutline(graphics, closeX, closeY, 18, 18, hoverClose ? COL_CLOSE_HOVER : COL_BORDER_STRONG);
		graphics.centeredText(this.font, "x", closeX + 9, closeY + 5, COL_TEXT_PRIMARY);

		// Sidebar
		renderSidebar(graphics, mouseX, mouseY);

		// Category header
		String catTitle = this.font.plainSubstrByWidth(activeCategory.title, contentW);
		String catSub = this.font.plainSubstrByWidth(activeCategory.subtitle, contentW);
		graphics.text(this.font, catTitle, contentX, contentY, COL_TEXT_PRIMARY);
		graphics.text(this.font, catSub, contentX, contentY + 12, COL_TEXT_MUTED);

		// Scrollable option list with true scissor clipping
		int listTop = getListTop();
		int listBottom = getListBottom();
		int listHeight = Math.max(20, listBottom - listTop);

		List<OptionRow> rows = getActiveRows();
		int totalHeight = computeTotalHeight(rows);
		int maxScroll = Math.max(0, totalHeight - listHeight);
		scrollOffset = Math.clamp(scrollOffset, 0.0, maxScroll);

		graphics.enableScissor(contentX, listTop, contentX + contentW, listBottom);
		int y = listTop - (int) scrollOffset;
		for (OptionRow row : rows) {
			int rowH = measureRowHeight(row);
			if (y + rowH >= listTop && y <= listBottom) {
				boolean inViewport = mouseY >= listTop && mouseY <= listBottom;
				renderRow(graphics, row, contentX, y, contentW, rowH, mouseX, mouseY, inViewport);
			}
			y += rowH + ROW_GAP;
		}
		graphics.disableScissor();

		// Minimal scrollbar
		if (maxScroll > 0) {
			int barX = contentX + contentW + 4;
			int barH = Math.max(22, (int) ((double) listHeight * listHeight / totalHeight));
			int barY = listTop + (int) ((scrollOffset / maxScroll) * (listHeight - barH));
			graphics.fill(barX, listTop, barX + 2, listBottom, COL_BORDER);
			graphics.fill(barX, barY, barX + 2, barY + barH, COL_ACCENT);
		}
	}

	private void renderSidebar(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		graphics.fill(winX, winY + HEADER_HEIGHT + 1, winX + sidebarW, winY + winH, COL_SIDEBAR_BG);
		graphics.fill(winX + sidebarW, winY + HEADER_HEIGHT + 1, winX + sidebarW + 1, winY + winH, COL_BORDER);

		int catX = winX + 8;
		int catW = sidebarW - 16;
		int catH = 24;
		int catY = winY + HEADER_HEIGHT + 12;

		// General
		boolean generalSelected = activeCategory == Category.GENERAL;
		boolean generalHovered = isInside(mouseX, mouseY, catX, catY, catW, catH);
		if (generalSelected) {
			graphics.fill(catX, catY, catX + catW, catY + catH, COL_ACCENT_SOFT);
			graphics.fill(catX, catY + 3, catX + 2, catY + catH - 3, COL_ACCENT);
		} else if (generalHovered) {
			graphics.fill(catX, catY, catX + catW, catY + catH, COL_SIDEBAR_HOVER);
		}
		String generalText = this.font.plainSubstrByWidth("General", catW - 12);
		graphics.text(this.font, generalText, catX + 8, catY + 8, generalSelected ? COL_TEXT_PRIMARY : COL_TEXT_MUTED);
		catY += catH + 6;

		// Slayers collapsible group
		boolean slayersActive = activeCategory == Category.SLAYERS_WOLF;
		boolean slayersHovered = isInside(mouseX, mouseY, catX, catY, catW, catH);
		if (slayersHovered) {
			graphics.fill(catX, catY, catX + catW, catY + catH, COL_SIDEBAR_HOVER);
		}
		String slayersLabel = this.font.plainSubstrByWidth((slayersExpanded ? "v " : "> ") + "Slayers", catW - 10);
		graphics.text(this.font, slayersLabel, catX + 6, catY + 8, slayersActive ? COL_ACCENT : COL_TEXT_PRIMARY);
		catY += catH + 2;

		// Wolf subsection
		if (slayersExpanded) {
			int subX = catX + 10;
			int subW = catW - 10;
			int subH = 22;
			boolean wolfSelected = activeCategory == Category.SLAYERS_WOLF;
			boolean wolfHovered = isInside(mouseX, mouseY, subX, catY, subW, subH);
			if (wolfSelected) {
				graphics.fill(subX, catY, subX + subW, catY + subH, COL_ACCENT_SOFT);
				graphics.fill(subX, catY + 3, subX + 2, catY + subH - 3, COL_ACCENT);
			} else if (wolfHovered) {
				graphics.fill(subX, catY, subX + subW, catY + subH, COL_SIDEBAR_HOVER);
			}
			String wolfLabel = this.font.plainSubstrByWidth("Wolf", subW - 10);
			graphics.text(this.font, wolfLabel, subX + 8, catY + 7, wolfSelected ? COL_TEXT_PRIMARY : COL_TEXT_MUTED);
		}
	}

	private void renderRow(
			GuiGraphicsExtractor graphics,
			OptionRow row,
			int x,
			int y,
			int w,
			int h,
			int mouseX,
			int mouseY,
			boolean inViewport
	) {
		if (row instanceof SectionRow section) {
			int labelY = y + 6;
			String text = this.font.plainSubstrByWidth(section.label(), w);
			graphics.text(this.font, text, x + 2, labelY, COL_ACCENT);
			int lineStartX = x + this.font.width(text) + 8;
			if (lineStartX < x + w) {
				graphics.fill(lineStartX, labelY + 4, x + w, labelY + 5, COL_BORDER);
			}
			return;
		}

		boolean hovered = inViewport && isInside(mouseX, mouseY, x, y, w, h);
		graphics.fill(x, y, x + w, y + h, hovered ? COL_CARD_HOVER : COL_CARD_BG);
		drawOutline(graphics, x, y, w, h, COL_BORDER);

		switch (row) {
			case ToggleRow toggle -> {
				int textMaxW = getToggleTextWidth(w);
				drawWrappedTitleAndDesc(graphics, toggle.title(), toggle.description(), x + CARD_PAD_X, y + CARD_PAD_Y, textMaxW);

				boolean on = toggle.getter().getAsBoolean();
				int swX = x + w - TOGGLE_W - CARD_PAD_X;
				int swY = y + (h - TOGGLE_H) / 2;
				graphics.fill(swX, swY, swX + TOGGLE_W, swY + TOGGLE_H, on ? COL_TOGGLE_ON : COL_TOGGLE_OFF);
				drawOutline(graphics, swX, swY, TOGGLE_W, TOGGLE_H, on ? COL_TOGGLE_ON : COL_BORDER_STRONG);
				int knobX = on ? (swX + TOGGLE_W - 14) : (swX + 2);
				graphics.fill(knobX, swY + 2, knobX + 12, swY + TOGGLE_H - 2, COL_TOGGLE_KNOB);
			}
			case ActionRow actionRow -> {
				String label = actionRow.buttonLabel().get();
				int btnW = getActionButtonWidth(label, w);
				int textMaxW = getActionTextWidth(w, btnW);
				drawWrappedTitleAndDesc(graphics, actionRow.title(), actionRow.description(), x + CARD_PAD_X, y + CARD_PAD_Y, textMaxW);

				int btnH = 18;
				int btnX = x + w - btnW - CARD_PAD_X;
				int btnY = y + (h - btnH) / 2;
				boolean btnHover = inViewport && isInside(mouseX, mouseY, btnX, btnY, btnW, btnH);
				graphics.fill(btnX, btnY, btnX + btnW, btnY + btnH, btnHover ? COL_BUTTON_HOVER : COL_BUTTON_BG);
				drawOutline(graphics, btnX, btnY, btnW, btnH, btnHover ? COL_ACCENT : COL_BORDER_STRONG);
				String clippedLabel = this.font.plainSubstrByWidth(label, btnW - 8);
				graphics.centeredText(this.font, clippedLabel, btnX + btnW / 2, btnY + 5, COL_TEXT_PRIMARY);
			}
			case ColorRow colorRow -> {
				int textMaxW = Math.max(80, w - CARD_PAD_X * 2);
				int swatchStartY = drawWrappedTitleAndDesc(
						graphics, colorRow.title(), colorRow.description(), x + CARD_PAD_X, y + CARD_PAD_Y, textMaxW
				) + 5;

				int currentRgb = colorRow.getter().getAsInt() & 0xFFFFFF;
				String hex = String.format("#%06X", currentRgb);
				int hexW = this.font.width(hex);
				int maxSwatchRight = x + w - CARD_PAD_X;

				int sx = x + CARD_PAD_X;
				int sy = swatchStartY;
				for (int preset : COLOR_PRESETS) {
					if (sx + SWATCH_SIZE > maxSwatchRight && sx > x + CARD_PAD_X) {
						sx = x + CARD_PAD_X;
						sy += SWATCH_SIZE + SWATCH_GAP;
					}
					boolean selected = (preset & 0xFFFFFF) == currentRgb;
					if (selected) {
						drawOutline(graphics, sx - 1, sy - 1, SWATCH_SIZE + 2, SWATCH_SIZE + 2, COL_TEXT_PRIMARY);
					}
					graphics.fill(sx, sy, sx + SWATCH_SIZE, sy + SWATCH_SIZE, 0xFF000000 | preset);
					sx += SWATCH_SIZE + SWATCH_GAP;
				}

				// Place hex code at the right of the last swatch row if it fits, otherwise right-aligned below
				int hexY = (sx + hexW + 4 <= maxSwatchRight) ? sy + 3 : sy + SWATCH_SIZE + 4;
				graphics.text(this.font, hex, maxSwatchRight - hexW, hexY, 0xFF000000 | currentRgb);
			}
			case SectionRow ignored -> {
				// Handled above
			}
		}
	}

	/**
	 * Renders wrapped title and description lines within {@code maxWidth} and returns
	 * the bottom Y coordinate of the rendered text block.
	 */
	private int drawWrappedTitleAndDesc(
			GuiGraphicsExtractor graphics,
			String title,
			String description,
			int x,
			int startY,
			int maxWidth
	) {
		int y = startY;
		List<FormattedCharSequence> titleLines = this.font.split(Component.literal(title), maxWidth);
		for (FormattedCharSequence line : titleLines) {
			graphics.text(this.font, line, x, y, COL_TEXT_PRIMARY);
			y += LINE_STEP;
		}
		y += 2;
		List<FormattedCharSequence> descLines = this.font.split(Component.literal(description), maxWidth);
		for (FormattedCharSequence line : descLines) {
			graphics.text(this.font, line, x, y, COL_TEXT_MUTED);
			y += LINE_STEP;
		}
		return y;
	}

	private int measureRowHeight(OptionRow row) {
		return switch (row) {
			case SectionRow ignored -> 18;
			case ToggleRow toggle -> {
				int textMaxW = getToggleTextWidth(this.contentW);
				int textH = measureTextBlockHeight(toggle.title(), toggle.description(), textMaxW);
				yield Math.max(38, CARD_PAD_Y * 2 + textH);
			}
			case ActionRow actionRow -> {
				int btnW = getActionButtonWidth(actionRow.buttonLabel().get(), this.contentW);
				int textMaxW = getActionTextWidth(this.contentW, btnW);
				int textH = measureTextBlockHeight(actionRow.title(), actionRow.description(), textMaxW);
				yield Math.max(38, CARD_PAD_Y * 2 + textH);
			}
			case ColorRow colorRow -> {
				int textMaxW = Math.max(80, this.contentW - CARD_PAD_X * 2);
				int textH = measureTextBlockHeight(colorRow.title(), colorRow.description(), textMaxW);
				int swatchAreaH = measureSwatchAreaHeight(this.contentW);
				yield CARD_PAD_Y * 2 + textH + 5 + swatchAreaH;
			}
		};
	}

	private int measureTextBlockHeight(String title, String description, int maxWidth) {
		int titleLines = Math.max(1, this.font.split(Component.literal(title), maxWidth).size());
		int descLines = Math.max(1, this.font.split(Component.literal(description), maxWidth).size());
		return titleLines * LINE_STEP + 2 + descLines * LINE_STEP;
	}

	private int measureSwatchAreaHeight(int cardWidth) {
		int availableW = Math.max(SWATCH_SIZE, cardWidth - CARD_PAD_X * 2);
		int hexW = this.font.width("#FFFFFF");
		int x = 0;
		int rows = 1;
		for (int i = 0; i < COLOR_PRESETS.length; i++) {
			if (x + SWATCH_SIZE > availableW && x > 0) {
				x = 0;
				rows++;
			}
			x += SWATCH_SIZE + SWATCH_GAP;
		}
		int height = rows * SWATCH_SIZE + (rows - 1) * SWATCH_GAP;
		if (x + hexW + 4 > availableW) {
			height += 13;
		}
		return height;
	}

	private int getToggleTextWidth(int cardWidth) {
		return Math.max(70, cardWidth - CARD_PAD_X * 2 - TOGGLE_W - 12);
	}

	private int getActionButtonWidth(String label, int cardWidth) {
		int desired = Math.max(56, this.font.width(label) + 16);
		int maxAllowed = Math.max(56, cardWidth / 3);
		return Math.min(desired, maxAllowed);
	}

	private int getActionTextWidth(int cardWidth, int buttonWidth) {
		return Math.max(70, cardWidth - CARD_PAD_X * 2 - buttonWidth - 12);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
		if (event.button() != 0) {
			return super.mouseClicked(event, doubled);
		}

		double mx = event.x();
		double my = event.y();

		// Header close button
		int closeX = winX + winW - 25;
		int closeY = winY + 7;
		if (isInside(mx, my, closeX, closeY, 18, 18)) {
			onClose();
			return true;
		}

		// Sidebar categories
		int catX = winX + 8;
		int catW = sidebarW - 16;
		int catH = 24;
		int catY = winY + HEADER_HEIGHT + 12;

		if (isInside(mx, my, catX, catY, catW, catH)) {
			activeCategory = Category.GENERAL;
			scrollOffset = 0.0;
			return true;
		}
		catY += catH + 6;

		if (isInside(mx, my, catX, catY, catW, catH)) {
			slayersExpanded = !slayersExpanded;
			if (slayersExpanded) {
				activeCategory = Category.SLAYERS_WOLF;
				scrollOffset = 0.0;
			}
			return true;
		}
		catY += catH + 2;

		if (slayersExpanded && isInside(mx, my, catX + 10, catY, catW - 10, 22)) {
			activeCategory = Category.SLAYERS_WOLF;
			scrollOffset = 0.0;
			return true;
		}

		// Scrollable option cards
		int listTop = getListTop();
		int listBottom = getListBottom();
		if (my < listTop || my > listBottom || mx < contentX || mx > contentX + contentW) {
			return super.mouseClicked(event, doubled);
		}

		int y = listTop - (int) scrollOffset;
		for (OptionRow row : getActiveRows()) {
			int rowH = measureRowHeight(row);
			if (isInside(mx, my, contentX, y, contentW, rowH)) {
				switch (row) {
					case SectionRow ignored -> {
						return false;
					}
					case ToggleRow toggle -> toggle.setter().accept(!toggle.getter().getAsBoolean());
					case ColorRow colorRow -> handleColorClick(colorRow, contentX, y, contentW, mx, my);
					case ActionRow actionRow -> actionRow.action().run();
				}
				return true;
			}
			y += rowH + ROW_GAP;
		}

		return super.mouseClicked(event, doubled);
	}

	private void handleColorClick(ColorRow colorRow, int cardX, int cardY, int cardW, double mx, double my) {
		int textMaxW = Math.max(80, cardW - CARD_PAD_X * 2);
		int textH = measureTextBlockHeight(colorRow.title(), colorRow.description(), textMaxW);
		int maxSwatchRight = cardX + cardW - CARD_PAD_X;

		int sx = cardX + CARD_PAD_X;
		int sy = cardY + CARD_PAD_Y + textH + 5;
		for (int preset : COLOR_PRESETS) {
			if (sx + SWATCH_SIZE > maxSwatchRight && sx > cardX + CARD_PAD_X) {
				sx = cardX + CARD_PAD_X;
				sy += SWATCH_SIZE + SWATCH_GAP;
			}
			if (isInside(mx, my, sx, sy, SWATCH_SIZE, SWATCH_SIZE)) {
				colorRow.setter().accept(preset);
				return;
			}
			sx += SWATCH_SIZE + SWATCH_GAP;
		}
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		int listTop = getListTop();
		int listBottom = getListBottom();
		int listHeight = Math.max(20, listBottom - listTop);
		int totalHeight = computeTotalHeight(getActiveRows());
		int maxScroll = Math.max(0, totalHeight - listHeight);
		scrollOffset = Math.clamp(scrollOffset - scrollY * 18.0, 0.0, maxScroll);
		return true;
	}

	private int computeTotalHeight(List<OptionRow> rows) {
		int total = 0;
		for (OptionRow row : rows) {
			total += measureRowHeight(row) + ROW_GAP;
		}
		return total;
	}

	private static void drawOutline(GuiGraphicsExtractor graphics, int x, int y, int w, int h, int color) {
		graphics.fill(x, y, x + w, y + 1, color);
		graphics.fill(x, y + h - 1, x + w, y + h, color);
		graphics.fill(x, y, x + 1, y + h, color);
		graphics.fill(x + w - 1, y, x + w, y + h, color);
	}

	private static boolean isInside(double mx, double my, int x, int y, int w, int h) {
		return mx >= x && mx <= x + w && my >= y && my <= y + h;
	}

	@Override
	public void onClose() {
		YasmConfig.save();
		if (this.minecraft != null) {
			this.minecraft.gui.setScreen(this.parent);
		}
	}
}
