package name.yasm.client.config;

import name.yasm.client.hud.ChiefWarningHud;
import name.yasm.client.hud.ChiefWarningHud.HudBounds;
import name.yasm.client.sven.ChiefType;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/**
 * Drag-and-drop editor screen for positioning the Warning Banner and Chief Badge HUD elements.
 */
public final class YasmHudEditorScreen extends Screen {
	private static final ChiefType PREVIEW_CHIEF = ChiefType.EXPLOSIVE;

	private enum DragTarget {
		NONE,
		BANNER,
		BADGE
	}

	private final Screen parent;
	private DragTarget dragTarget = DragTarget.NONE;
	private double dragOffsetX = 0.0;
	private double dragOffsetY = 0.0;

	public YasmHudEditorScreen(Screen parent) {
		super(Component.literal("Edit HUD Position"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		int centerX = this.width / 2;
		int bottomY = this.height - 32;

		this.addRenderableWidget(
				Button.builder(Component.literal("Reset Positions"), button -> {
							YasmConfig.get().resetHudPositions();
							YasmConfig.save();
						})
						.bounds(centerX - 104, bottomY, 100, 20)
						.build()
		);

		this.addRenderableWidget(
				Button.builder(CommonComponents.GUI_DONE, button -> onClose())
						.bounds(centerX + 4, bottomY, 100, 20)
						.build()
		);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		super.extractRenderState(graphics, mouseX, mouseY, delta);

		YasmConfig config = YasmConfig.get();
		HudBounds bannerBounds = ChiefWarningHud.renderBigTopBanner(
				graphics,
				this.font,
				this.width,
				this.height,
				PREVIEW_CHIEF,
				config.getBannerX(),
				config.getBannerY(),
				true
		);
		HudBounds badgeBounds = ChiefWarningHud.renderCornerBadge(
				graphics,
				this.font,
				this.width,
				this.height,
				PREVIEW_CHIEF,
				config.getHudX(),
				config.getHudY(),
				true
		);

		int bannerLabelY = Math.min(this.height - 64, bannerBounds.y() + bannerBounds.height() + 3);
		graphics.centeredText(
				this.font,
				Component.literal("Warning Banner"),
				bannerBounds.x() + bannerBounds.width() / 2,
				bannerLabelY,
				0xFFCCCCCC
		);
		int badgeLabelY = Math.min(this.height - 64, badgeBounds.y() + badgeBounds.height() + 3);
		graphics.text(
				this.font,
				Component.literal("Chief Badge"),
				badgeBounds.x(),
				badgeLabelY,
				0xFFCCCCCC
		);

		graphics.centeredText(
				this.font,
				Component.literal("Click and drag the Warning Banner or Chief Badge to move them"),
				this.width / 2,
				this.height - 52,
				0xFFFFFFFF
		);
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
		if (event.button() == 0) {
			YasmConfig config = YasmConfig.get();
			// Check compact badge first if overlapping so it's easy to grab
			HudBounds badgeBounds = ChiefWarningHud.getBadgeBounds(
					this.font, this.width, this.height, PREVIEW_CHIEF, config.getHudX(), config.getHudY()
			);
			if (badgeBounds.contains(event.x(), event.y())) {
				this.dragTarget = DragTarget.BADGE;
				this.dragOffsetX = event.x() - badgeBounds.x();
				this.dragOffsetY = event.y() - badgeBounds.y();
				return true;
			}

			HudBounds bannerBounds = ChiefWarningHud.getBannerBounds(
					this.font, this.width, this.height, PREVIEW_CHIEF, config.getBannerX(), config.getBannerY()
			);
			if (bannerBounds.contains(event.x(), event.y())) {
				this.dragTarget = DragTarget.BANNER;
				this.dragOffsetX = event.x() - bannerBounds.x();
				this.dragOffsetY = event.y() - bannerBounds.y();
				return true;
			}
		}
		return super.mouseClicked(event, doubled);
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
		if (this.dragTarget != DragTarget.NONE && event.button() == 0 && this.width > 0 && this.height > 0) {
			YasmConfig config = YasmConfig.get();
			if (this.dragTarget == DragTarget.BADGE) {
				HudBounds sample = ChiefWarningHud.getBadgeBounds(
						this.font, this.width, this.height, PREVIEW_CHIEF, config.getHudX(), config.getHudY()
				);
				double clampedX = Math.clamp(event.x() - this.dragOffsetX, 0.0, Math.max(0, this.width - sample.width()));
				double clampedY = Math.clamp(event.y() - this.dragOffsetY, 0.0, Math.max(0, this.height - sample.height()));
				config.setHudX((float) (clampedX / this.width));
				config.setHudY((float) (clampedY / this.height));
				return true;
			} else if (this.dragTarget == DragTarget.BANNER) {
				HudBounds sample = ChiefWarningHud.getBannerBounds(
						this.font, this.width, this.height, PREVIEW_CHIEF, config.getBannerX(), config.getBannerY()
				);
				double clampedLeftX = Math.clamp(event.x() - this.dragOffsetX, 0.0, Math.max(0, this.width - sample.width()));
				double clampedTopY = Math.clamp(event.y() - this.dragOffsetY, 0.0, Math.max(0, this.height - sample.height()));
				double centerX = clampedLeftX + sample.width() / 2.0;
				config.setBannerX((float) (centerX / this.width));
				config.setBannerY((float) (clampedTopY / this.height));
				return true;
			}
		}
		return super.mouseDragged(event, dragX, dragY);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (this.dragTarget != DragTarget.NONE && event.button() == 0) {
			this.dragTarget = DragTarget.NONE;
			YasmConfig.save();
			return true;
		}
		return super.mouseReleased(event);
	}

	@Override
	public void onClose() {
		YasmConfig.save();
		if (this.minecraft != null) {
			this.minecraft.gui.setScreen(this.parent);
		}
	}
}
