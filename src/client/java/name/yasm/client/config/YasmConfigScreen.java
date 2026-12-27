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

/**
 * SkyHanni / NEU-inspired dark category-sidebar configuration menu for YASM.
 */
public final class YasmConfigScreen extends Screen {
	// Palette
	private static final int COL_BACKDROP = 0x88000000;
	private static final int COL_WINDOW_BG = 0xF0181B24;
	private static final int COL_HEADER_BG = 0xFF12141C;
	private static final int COL_SIDEBAR_BG = 0xFF141720;
	private static final int COL_CARD_BG = 0xFF1F2330;
	private static final int COL_CARD_HOVER = 0xFF252A3A;
	private static final int COL_BORDER = 0xFF2F3548;
	private static final int COL_ACCENT = 0xFF55C4FF;
	private static final int COL_TEXT_PRIMARY = 0xFFFFFFFF;
	private static final int COL_TEXT_MUTED = 0xFF9AA3B8;
	private static final int COL_TOGGLE_ON = 0xFF2ECC71;
	private static final int COL_TOGGLE_OFF = 0xFF4B5266;
	private static final int COL_BUTTON_BG = 0xFF2A3042;
	private static final int COL_BUTTON_HOVER = 0xFF363E56;

	private static final int HEADER_HEIGHT = 34;
	private static final int SIDEBAR_WIDTH = 128;
	private static final int ROW_GAP = 6;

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
		GENERAL("General", "Global mod toggle & HUD layout"),
		SLAYERS_WOLF("Slayers > Wolf", "T5 Sven Packmaster boss, chiefs & alerts");

		final String title;
		final String subtitle;

		Category(String title, String subtitle) {
			this.title = title;
			this.subtitle = subtitle;
		}
	}

	private sealed interface OptionRow {
		String title();
		String description();
		int height();
	}

	private record ToggleRow(
			String title,
			String description,
			BooleanSupplier getter,
			Consumer<Boolean> setter
	) implements OptionRow {
		@Override
		public int height() {
			return 40;
		}
	}

	private record ColorRow(
			String title,
			String description,
			IntSupplier getter,
			IntConsumer setter
	) implements OptionRow {
		@Override
		public int height() {
			return 54;
		}
	}

	private record ActionRow(
			String title,
			String description,
			Supplier<String> buttonLabel,
			Runnable action
	) implements OptionRow {
		@Override
		public int height() {
			return 40;
		}
	}

	private final Screen parent;
	private final Map<Category, List<OptionRow>> rowsByCategory;

	private Category activeCategory = Category.GENERAL;
	private boolean slayersExpanded = true;
	private double scrollOffset = 0.0;

	// Cached layout bounds
	private int winX;
	private int winY;
	private int winW;
	private int winH;
	private int contentX;
	private int contentY;
	private int contentW;

	public YasmConfigScreen(Screen parent) {
		super(Component.literal("Yet Another SkyBlock Mod Configuration"));
		this.parent = parent;
		this.rowsByCategory = buildCategoryRows();
	}

	private Map<Category, List<OptionRow>> buildCategoryRows() {
		EnumMap<Category, List<OptionRow>> map = new EnumMap<>(Category.class);
		map.put(Category.GENERAL, List.of(
				toggle(
						"Enable Yet Another SkyBlock Mod",
						"Master switch for all highlights and alerts",
						YasmConfig::isModEnabled,
						YasmConfig::setModEnabled
				),
				action(
						"Edit GUI Position",
						"Drag the Warning Banner and Chief Badge anywhere on screen",
						() -> "Edit GUI",
						() -> {
							if (this.minecraft != null) {
								this.minecraft.gui.setScreen(new YasmHudEditorScreen(this));
							}
						}
				),
				toggle(
						"Write Debug Log File",
						"Master switch for saving debug logs to logs/yasm/yasm-*.txt",
						YasmConfig::isDebugFileLog,
						YasmConfig::setDebugFileLog
				)
		));

		map.put(Category.SLAYERS_WOLF, List.of(
				toggle(
						"Sven Packmaster Boss Glow",
						"Always highlight the T5 Packmaster Soul boss (line-of-sight)",
						YasmConfig::isHighlightBoss,
						YasmConfig::setHighlightBoss
				),
				toggle(
						"Boss Fullbright & Model Tint",
						"Dye the boss wolf bright in your boss color so it stands out",
						YasmConfig::isBossModelTint,
						YasmConfig::setBossModelTint
				),
				toggle(
						"Boss Marker Beam",
						"Sleek vertical beacon beam above the visible boss (depth-tested)",
						YasmConfig::isBossBeaconBeam,
						YasmConfig::setBossBeaconBeam
				),
				color(
						"Boss Glow Color",
						"Outline color for the Sven Packmaster / Packmaster Soul boss",
						YasmConfig::getBossColor,
						YasmConfig::setBossColor
				),
				toggle(
						"Possessed Chief Glow",
						"Highlight the detected Phase 1 & Phase 2 possessed Alpha Chief",
						YasmConfig::isHighlightPossessedChief,
						YasmConfig::setHighlightPossessedChief
				),
				toggle(
						"Chief Fullbright & Model Tint",
						"Dye the possessed chief wolf bright in your chief color",
						YasmConfig::isChiefModelTint,
						YasmConfig::setChiefModelTint
				),
				toggle(
						"Chief Marker Beam",
						"Sleek vertical beacon beam above the possessed chief (depth-tested)",
						YasmConfig::isChiefBeaconBeam,
						YasmConfig::setChiefBeaconBeam
				),
				toggle(
						"Hide Other Chiefs' Glow",
						"Remove red glow from the 3 non-possessed Alpha Chiefs",
						YasmConfig::isHideOtherChiefGlow,
						YasmConfig::setHideOtherChiefGlow
				),
				color(
						"Possessed Chief Color",
						"Outline & model tint color for the possessed chief (default green)",
						YasmConfig::getChiefColor,
						YasmConfig::setChiefColor
				),
				toggle(
						"Phase 1 Boss-Float Detection",
						"Phase 1: lock onto the chief the boss floats onto",
						YasmConfig::isDetectPhase1BossFloat,
						YasmConfig::setDetectPhase1BossFloat
				),
				toggle(
						"Detect Explosive (North)",
						"Detects single-tick teleport / large position jump",
						YasmConfig::isDetectExplosive,
						YasmConfig::setDetectExplosive
				),
				toggle(
						"Detect Warrior (East)",
						"Detects sustained ~1.5x faster horizontal speed",
						YasmConfig::isDetectWarrior,
						YasmConfig::setDetectWarrior
				),
				toggle(
						"Detect Ranger (South)",
						"Detects jumping up and away when approached",
						YasmConfig::isDetectRanger,
						YasmConfig::setDetectRanger
				),
				toggle(
						"Detect Howling (West)",
						"Detects nearby orange blocks / displays",
						YasmConfig::isDetectHowling,
						YasmConfig::setDetectHowling
				),
				toggle(
						"Chief Warning HUD",
						"Big warning banner, then compact badge in your chosen spots",
						YasmConfig::isHudWarningEnabled,
						YasmConfig::setHudWarningEnabled
				),
				action(
						"Warning Banner Duration",
						"How long the big warning banner stays before switching to badge",
						() -> String.format("%.1fs", YasmConfig.get().getBannerDurationMs() / 1000.0),
						YasmConfigScreen::cycleBannerDuration
				),
				action(
						"Test Chief Alert",
						"Preview the Warning Banner and Chief Badge in-game",
						() -> "Preview",
						() -> {
							SvenTracker.getInstance().triggerTestChief(ChiefType.EXPLOSIVE);
							onClose();
						}
				),
				toggle(
						"Debug Detection Chat",
						"Print chief lock-on messages in chat for testing",
						YasmConfig::isDebugChat,
						YasmConfig::setDebugChat
				),
				toggle(
						"Wolf Slayer Debug Log",
						"Log T5 Sven fight, chief detection & glow telemetry (uses main log)",
						YasmConfig::isDebugWolfLog,
						YasmConfig::setDebugWolfLog
				),
				action(
						"Reset All Settings",
						"Restore default colors, toggles, and HUD position",
						() -> "Reset",
						YasmConfig::resetDefaults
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
		this.winW = Math.min(500, Math.max(340, this.width - 40));
		this.winH = Math.min(320, Math.max(220, this.height - 40));
		this.winX = (this.width - this.winW) / 2;
		this.winY = (this.height - this.winH) / 2;
		this.contentX = this.winX + SIDEBAR_WIDTH + 10;
		this.contentY = this.winY + HEADER_HEIGHT + 10;
		this.contentW = this.winW - SIDEBAR_WIDTH - 20;
	}

	private int getListTop() {
		return this.contentY + 26;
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

		// Dimmed full-screen backdrop
		graphics.fill(0, 0, this.width, this.height, COL_BACKDROP);

		// Main window frame + border
		graphics.fill(winX - 1, winY - 1, winX + winW + 1, winY + winH + 1, COL_BORDER);
		graphics.fill(winX, winY, winX + winW, winY + winH, COL_WINDOW_BG);

		// Header bar
		graphics.fill(winX, winY, winX + winW, winY + HEADER_HEIGHT, COL_HEADER_BG);
		graphics.fill(winX, winY + HEADER_HEIGHT, winX + winW, winY + HEADER_HEIGHT + 1, COL_BORDER);

		// Header title
		graphics.text(this.font, "Yet Another SkyBlock Mod", winX + 12, winY + 8, COL_ACCENT);
		graphics.text(this.font, "T5 Sven Packmaster", winX + 12, winY + 20, COL_TEXT_MUTED);

		// Close [X] button in header
		int closeX = winX + winW - 24;
		int closeY = winY + 7;
		boolean hoverClose = isInside(mouseX, mouseY, closeX, closeY, 18, 18);
		graphics.fill(closeX, closeY, closeX + 18, closeY + 18, hoverClose ? 0xFFCC3333 : COL_BUTTON_BG);
		graphics.centeredText(this.font, "x", closeX + 9, closeY + 5, COL_TEXT_PRIMARY);

		// Sidebar
		graphics.fill(winX, winY + HEADER_HEIGHT + 1, winX + SIDEBAR_WIDTH, winY + winH, COL_SIDEBAR_BG);
		graphics.fill(winX + SIDEBAR_WIDTH, winY + HEADER_HEIGHT + 1, winX + SIDEBAR_WIDTH + 1, winY + winH, COL_BORDER);

		int catX = winX + 8;
		int catW = SIDEBAR_WIDTH - 16;
		int catH = 26;
		int catY = winY + HEADER_HEIGHT + 12;

		// Section 1: General
		boolean generalSelected = activeCategory == Category.GENERAL;
		boolean generalHovered = isInside(mouseX, mouseY, catX, catY, catW, catH);
		int generalBg = generalSelected ? 0xFF252D40 : (generalHovered ? 0xFF1E2230 : 0x00000000);
		if (generalBg != 0) {
			graphics.fill(catX, catY, catX + catW, catY + catH, generalBg);
		}
		if (generalSelected) {
			graphics.fill(catX, catY, catX + 3, catY + catH, COL_ACCENT);
		}
		graphics.text(this.font, "General", catX + 10, catY + 9, generalSelected ? COL_TEXT_PRIMARY : COL_TEXT_MUTED);
		catY += catH + 6;

		// Section 2: Slayers (collapsible group)
		boolean slayersActive = activeCategory == Category.SLAYERS_WOLF;
		boolean slayersHovered = isInside(mouseX, mouseY, catX, catY, catW, catH);
		if (slayersHovered) {
			graphics.fill(catX, catY, catX + catW, catY + catH, 0xFF1E2230);
		}
		String arrow = slayersExpanded ? "v " : "> ";
		graphics.text(this.font, arrow + "Slayers", catX + 8, catY + 9, slayersActive ? COL_ACCENT : COL_TEXT_PRIMARY);
		catY += catH + 2;

		// Subsection: Wolf
		if (slayersExpanded) {
			int subX = catX + 12;
			int subW = catW - 12;
			int subH = 24;
			boolean wolfSelected = activeCategory == Category.SLAYERS_WOLF;
			boolean wolfHovered = isInside(mouseX, mouseY, subX, catY, subW, subH);
			int wolfBg = wolfSelected ? 0xFF252D40 : (wolfHovered ? 0xFF1E2230 : 0x00000000);
			if (wolfBg != 0) {
				graphics.fill(subX, catY, subX + subW, catY + subH, wolfBg);
			}
			if (wolfSelected) {
				graphics.fill(subX, catY, subX + 3, catY + subH, COL_ACCENT);
			}
			graphics.text(this.font, "Wolf", subX + 10, catY + 8, wolfSelected ? COL_TEXT_PRIMARY : COL_TEXT_MUTED);
		}

		// Sidebar footer note
		graphics.text(this.font, "LOS-Only Safe", winX + 12, winY + winH - 16, 0xFF5D667E);

		// Right-side category header
		graphics.text(this.font, activeCategory.title, contentX, contentY, COL_TEXT_PRIMARY);
		graphics.text(this.font, activeCategory.subtitle, contentX, contentY + 11, COL_TEXT_MUTED);

		int listTop = getListTop();
		int listBottom = getListBottom();
		int listHeight = Math.max(20, listBottom - listTop);

		List<OptionRow> rows = getActiveRows();
		int totalHeight = computeTotalHeight(rows);
		int maxScroll = Math.max(0, totalHeight - listHeight);
		scrollOffset = Math.clamp(scrollOffset, 0.0, maxScroll);

		// Render visible cards
		int y = listTop - (int) scrollOffset;
		for (OptionRow row : rows) {
			int rowH = row.height();
			if (y + rowH >= listTop && y <= listBottom) {
				renderOptionCard(graphics, row, contentX, y, contentW, rowH, mouseX, mouseY, listTop, listBottom);
			}
			y += rowH + ROW_GAP;
		}

		// Scrollbar indicator if needed
		if (maxScroll > 0) {
			int barX = contentX + contentW + 3;
			int barH = Math.max(20, (int) ((double) listHeight * listHeight / totalHeight));
			int barY = listTop + (int) ((scrollOffset / maxScroll) * (listHeight - barH));
			graphics.fill(barX, listTop, barX + 3, listBottom, 0xFF1E2230);
			graphics.fill(barX, barY, barX + 3, barY + barH, COL_ACCENT);
		}
	}

	private void renderOptionCard(
			GuiGraphicsExtractor graphics,
			OptionRow row,
			int x,
			int y,
			int w,
			int h,
			int mouseX,
			int mouseY,
			int clipTop,
			int clipBottom
	) {
		int drawTop = Math.max(y, clipTop);
		int drawBottom = Math.min(y + h, clipBottom);
		if (drawBottom <= drawTop) {
			return;
		}

		boolean hovered = isInside(mouseX, mouseY, x, drawTop, w, drawBottom - drawTop);
		graphics.fill(x, drawTop, x + w, drawBottom, hovered ? COL_CARD_HOVER : COL_CARD_BG);
		if (y >= clipTop) {
			graphics.fill(x, y, x + w, y + 1, COL_BORDER);
		}
		if (y + h <= clipBottom) {
			graphics.fill(x, y + h - 1, x + w, y + h, COL_BORDER);
		}

		if (y + 7 >= clipTop && y + 16 <= clipBottom) {
			graphics.text(this.font, row.title(), x + 10, y + 7, COL_TEXT_PRIMARY);
		}
		if (y + 19 >= clipTop && y + 28 <= clipBottom) {
			graphics.text(this.font, row.description(), x + 10, y + 19, COL_TEXT_MUTED);
		}

		switch (row) {
			case ToggleRow toggle -> {
				boolean on = toggle.getter().getAsBoolean();
				int swW = 36;
				int swH = 16;
				int swX = x + w - swW - 10;
				int swY = y + (h - swH) / 2;
				if (swY >= clipTop && swY + swH <= clipBottom) {
					graphics.fill(swX, swY, swX + swW, swY + swH, on ? COL_TOGGLE_ON : COL_TOGGLE_OFF);
					int knobX = on ? (swX + swW - 14) : (swX + 2);
					graphics.fill(knobX, swY + 2, knobX + 12, swY + swH - 2, 0xFFFFFFFF);
				}
			}
			case ColorRow colorRow -> {
				int currentRgb = colorRow.getter().getAsInt() & 0xFFFFFF;
				int swatchSize = 14;
				int swatchGap = 4;
				int swatchY = y + 33;
				if (swatchY >= clipTop && swatchY + swatchSize <= clipBottom) {
					int sx = x + 10;
					for (int preset : COLOR_PRESETS) {
						boolean selected = (preset & 0xFFFFFF) == currentRgb;
						if (selected) {
							graphics.fill(sx - 1, swatchY - 1, sx + swatchSize + 1, swatchY + swatchSize + 1, 0xFFFFFFFF);
						}
						graphics.fill(sx, swatchY, sx + swatchSize, swatchY + swatchSize, 0xFF000000 | preset);
						sx += swatchSize + swatchGap;
					}
					String hex = String.format("#%06X", currentRgb);
					graphics.text(this.font, hex, x + w - this.font.width(hex) - 10, swatchY + 3, 0xFF000000 | currentRgb);
				}
			}
			case ActionRow actionRow -> {
				int btnW = 68;
				int btnH = 18;
				int btnX = x + w - btnW - 10;
				int btnY = y + (h - btnH) / 2;
				if (btnY >= clipTop && btnY + btnH <= clipBottom) {
					boolean btnHover = isInside(mouseX, mouseY, btnX, btnY, btnW, btnH);
					graphics.fill(btnX, btnY, btnX + btnW, btnY + btnH, btnHover ? COL_BUTTON_HOVER : COL_BUTTON_BG);
					graphics.fill(btnX, btnY, btnX + btnW, btnY + 1, COL_BORDER);
					graphics.fill(btnX, btnY + btnH - 1, btnX + btnW, btnY + btnH, COL_BORDER);
					graphics.centeredText(this.font, actionRow.buttonLabel().get(), btnX + btnW / 2, btnY + 5, COL_TEXT_PRIMARY);
				}
			}
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
		if (event.button() != 0) {
			return super.mouseClicked(event, doubled);
		}

		double mx = event.x();
		double my = event.y();

		// Header close button
		int closeX = winX + winW - 24;
		int closeY = winY + 7;
		if (isInside(mx, my, closeX, closeY, 18, 18)) {
			onClose();
			return true;
		}

		// Sidebar categories
		int catX = winX + 8;
		int catW = SIDEBAR_WIDTH - 16;
		int catH = 26;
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

		if (slayersExpanded && isInside(mx, my, catX + 12, catY, catW - 12, 24)) {
			activeCategory = Category.SLAYERS_WOLF;
			scrollOffset = 0.0;
			return true;
		}

		// Option cards
		int listTop = getListTop();
		int listBottom = getListBottom();
		if (my < listTop || my > listBottom || mx < contentX || mx > contentX + contentW) {
			return super.mouseClicked(event, doubled);
		}

		int y = listTop - (int) scrollOffset;
		for (OptionRow row : getActiveRows()) {
			int rowH = row.height();
			if (isInside(mx, my, contentX, y, contentW, rowH)) {
				switch (row) {
					case ToggleRow toggle -> toggle.setter().accept(!toggle.getter().getAsBoolean());
					case ColorRow colorRow -> {
						int swatchSize = 14;
						int swatchGap = 4;
						int swatchY = y + 33;
						int sx = contentX + 10;
						for (int preset : COLOR_PRESETS) {
							if (isInside(mx, my, sx, swatchY, swatchSize, swatchSize)) {
								colorRow.setter().accept(preset);
								break;
							}
							sx += swatchSize + swatchGap;
						}
					}
					case ActionRow actionRow -> actionRow.action().run();
				}
				return true;
			}
			y += rowH + ROW_GAP;
		}

		return super.mouseClicked(event, doubled);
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

	private static int computeTotalHeight(List<OptionRow> rows) {
		int total = 0;
		for (OptionRow row : rows) {
			total += row.height() + ROW_GAP;
		}
		return total;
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
