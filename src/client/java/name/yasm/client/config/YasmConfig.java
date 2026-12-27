package name.yasm.client.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import name.yasm.client.debug.YasmDebugLogger;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Persistent client configuration stored in {@code config/yasm.json}.
 * All mutations go through validated setters to enforce RGB masking and coordinate bounds.
 */
public final class YasmConfig {
	private static final Logger LOGGER = LoggerFactory.getLogger("yasm");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path CONFIG_PATH = FabricLoader.getInstance().getConfigDir().resolve("yasm.json");

	public static final int DEFAULT_BOSS_COLOR = 0xFF3333;  // Red
	public static final int DEFAULT_CHIEF_COLOR = 0x33FF55; // Green
	public static final int DEFAULT_BANNER_DURATION_MS = 1500;
	public static final int MIN_BANNER_DURATION_MS = 500;
	public static final int MAX_BANNER_DURATION_MS = 5000;
	public static final float DEFAULT_BANNER_X = 0.5f;
	public static final float DEFAULT_BANNER_Y = 0.08f;
	public static final float DEFAULT_HUD_X = 0.02f;
	public static final float DEFAULT_HUD_Y = 0.04f;

	private static YasmConfig instance = new YasmConfig();

	private boolean modEnabled = true;
	private boolean highlightBoss = true;
	private boolean bossModelTint = true;
	private boolean bossBeaconBeam = true;
	private boolean highlightPossessedChief = true;
	private boolean chiefModelTint = true;
	private boolean chiefBeaconBeam = true;
	private boolean hideOtherChiefGlow = true;
	private int bossColor = DEFAULT_BOSS_COLOR;
	private int chiefColor = DEFAULT_CHIEF_COLOR;
	private boolean detectPhase1BossFloat = true;
	private boolean detectExplosive = true;
	private boolean detectWarrior = true;
	private boolean detectRanger = true;
	private boolean detectHowling = true;
	private boolean hudWarningEnabled = true;
	private int bannerDurationMs = DEFAULT_BANNER_DURATION_MS;
	private float bannerX = DEFAULT_BANNER_X;
	private float bannerY = DEFAULT_BANNER_Y;
	private float hudX = DEFAULT_HUD_X;
	private float hudY = DEFAULT_HUD_Y;
	private boolean debugChat = false;
	private boolean debugFileLog = true;
	private boolean debugWolfLog = true;

	private YasmConfig() {
	}

	public static YasmConfig get() {
		return instance;
	}

	public static void load() {
		if (!Files.exists(CONFIG_PATH)) {
			save();
			return;
		}
		try (Reader reader = Files.newBufferedReader(CONFIG_PATH)) {
			YasmConfig loaded = GSON.fromJson(reader, YasmConfig.class);
			if (loaded != null) {
				loaded.sanitize();
				instance = loaded;
			}
		} catch (Exception e) {
			LOGGER.warn("Failed to read yasm.json, using defaults", e);
			instance = new YasmConfig();
		}
	}

	public static void save() {
		try {
			Files.createDirectories(CONFIG_PATH.getParent());
			try (Writer writer = Files.newBufferedWriter(CONFIG_PATH)) {
				GSON.toJson(instance, writer);
			}
		} catch (IOException e) {
			LOGGER.warn("Failed to save yasm.json", e);
		}
	}

	public static void resetDefaults() {
		instance = new YasmConfig();
		save();
	}

	private void sanitize() {
		this.bossColor = sanitizeRgb(this.bossColor);
		this.chiefColor = sanitizeRgb(this.chiefColor);
		this.bannerDurationMs = Math.clamp(this.bannerDurationMs, MIN_BANNER_DURATION_MS, MAX_BANNER_DURATION_MS);
		this.bannerX = sanitizeNormalized(this.bannerX, DEFAULT_BANNER_X);
		this.bannerY = sanitizeNormalized(this.bannerY, DEFAULT_BANNER_Y);
		this.hudX = sanitizeNormalized(this.hudX, DEFAULT_HUD_X);
		this.hudY = sanitizeNormalized(this.hudY, DEFAULT_HUD_Y);
	}

	private static int sanitizeRgb(int rgb) {
		return rgb & 0xFFFFFF;
	}

	private static float sanitizeNormalized(float value, float fallback) {
		return Float.isFinite(value) ? Math.clamp(value, 0.0f, 1.0f) : fallback;
	}

	public void resetHudPositions() {
		this.bannerX = DEFAULT_BANNER_X;
		this.bannerY = DEFAULT_BANNER_Y;
		this.hudX = DEFAULT_HUD_X;
		this.hudY = DEFAULT_HUD_Y;
	}

	public boolean isModEnabled() {
		return this.modEnabled;
	}

	public void setModEnabled(boolean modEnabled) {
		this.modEnabled = modEnabled;
	}

	public boolean isHighlightBoss() {
		return this.highlightBoss;
	}

	public void setHighlightBoss(boolean highlightBoss) {
		this.highlightBoss = highlightBoss;
	}

	public boolean isBossModelTint() {
		return this.bossModelTint;
	}

	public void setBossModelTint(boolean bossModelTint) {
		this.bossModelTint = bossModelTint;
	}

	public boolean isBossBeaconBeam() {
		return this.bossBeaconBeam;
	}

	public void setBossBeaconBeam(boolean bossBeaconBeam) {
		this.bossBeaconBeam = bossBeaconBeam;
	}

	public boolean isHighlightPossessedChief() {
		return this.highlightPossessedChief;
	}

	public void setHighlightPossessedChief(boolean highlightPossessedChief) {
		this.highlightPossessedChief = highlightPossessedChief;
	}

	public boolean isChiefModelTint() {
		return this.chiefModelTint;
	}

	public void setChiefModelTint(boolean chiefModelTint) {
		this.chiefModelTint = chiefModelTint;
	}

	public boolean isChiefBeaconBeam() {
		return this.chiefBeaconBeam;
	}

	public void setChiefBeaconBeam(boolean chiefBeaconBeam) {
		this.chiefBeaconBeam = chiefBeaconBeam;
	}

	public boolean isHideOtherChiefGlow() {
		return this.hideOtherChiefGlow;
	}

	public void setHideOtherChiefGlow(boolean hideOtherChiefGlow) {
		this.hideOtherChiefGlow = hideOtherChiefGlow;
	}

	public int getBossColor() {
		return this.bossColor;
	}

	public void setBossColor(int bossColor) {
		this.bossColor = sanitizeRgb(bossColor);
	}

	public int getChiefColor() {
		return this.chiefColor;
	}

	public void setChiefColor(int chiefColor) {
		this.chiefColor = sanitizeRgb(chiefColor);
	}

	public boolean isDetectPhase1BossFloat() {
		return this.detectPhase1BossFloat;
	}

	public void setDetectPhase1BossFloat(boolean detectPhase1BossFloat) {
		this.detectPhase1BossFloat = detectPhase1BossFloat;
	}

	public boolean isDetectExplosive() {
		return this.detectExplosive;
	}

	public void setDetectExplosive(boolean detectExplosive) {
		this.detectExplosive = detectExplosive;
	}

	public boolean isDetectWarrior() {
		return this.detectWarrior;
	}

	public void setDetectWarrior(boolean detectWarrior) {
		this.detectWarrior = detectWarrior;
	}

	public boolean isDetectRanger() {
		return this.detectRanger;
	}

	public void setDetectRanger(boolean detectRanger) {
		this.detectRanger = detectRanger;
	}

	public boolean isDetectHowling() {
		return this.detectHowling;
	}

	public void setDetectHowling(boolean detectHowling) {
		this.detectHowling = detectHowling;
	}

	public boolean isHudWarningEnabled() {
		return this.hudWarningEnabled;
	}

	public void setHudWarningEnabled(boolean hudWarningEnabled) {
		this.hudWarningEnabled = hudWarningEnabled;
	}

	public int getBannerDurationMs() {
		return this.bannerDurationMs;
	}

	public void setBannerDurationMs(int bannerDurationMs) {
		this.bannerDurationMs = Math.clamp(bannerDurationMs, MIN_BANNER_DURATION_MS, MAX_BANNER_DURATION_MS);
	}

	public float getBannerX() {
		return this.bannerX;
	}

	public void setBannerX(float bannerX) {
		this.bannerX = sanitizeNormalized(bannerX, DEFAULT_BANNER_X);
	}

	public float getBannerY() {
		return this.bannerY;
	}

	public void setBannerY(float bannerY) {
		this.bannerY = sanitizeNormalized(bannerY, DEFAULT_BANNER_Y);
	}

	public float getHudX() {
		return this.hudX;
	}

	public void setHudX(float hudX) {
		this.hudX = sanitizeNormalized(hudX, DEFAULT_HUD_X);
	}

	public float getHudY() {
		return this.hudY;
	}

	public void setHudY(float hudY) {
		this.hudY = sanitizeNormalized(hudY, DEFAULT_HUD_Y);
	}

	public boolean isDebugChat() {
		return this.debugChat;
	}

	public void setDebugChat(boolean debugChat) {
		this.debugChat = debugChat;
	}

	public boolean isDebugFileLog() {
		return this.debugFileLog;
	}

	public void setDebugFileLog(boolean debugFileLog) {
		this.debugFileLog = debugFileLog;
		if (!debugFileLog) {
			YasmDebugLogger.close();
		}
	}

	public boolean isDebugWolfLog() {
		return this.debugWolfLog;
	}

	public void setDebugWolfLog(boolean debugWolfLog) {
		this.debugWolfLog = debugWolfLog;
	}

	public boolean isChiefFeatureEnabled() {
		return this.highlightPossessedChief || this.hudWarningEnabled;
	}
}
