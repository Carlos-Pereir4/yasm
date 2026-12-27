package name.yasm.client.debug;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import name.yasm.client.config.YasmConfig;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Writes structured debug telemetry to {@code <minecraft>/logs/yasm/yasm-<timestamp>.txt}.
 * Properly releases its file handle via {@link #close()} on client shutdown or when disabled.
 */
public final class YasmDebugLogger {
	private static final Logger SLF4J = LoggerFactory.getLogger("yasm");
	private static final DateTimeFormatter FILE_TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");
	private static final DateTimeFormatter LINE_TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss.SSS");

	private static Path logFilePath;
	private static BufferedWriter writer;
	private static boolean failedInit = false;

	private YasmDebugLogger() {
	}

	public static boolean isWolfLogEnabled() {
		YasmConfig config = YasmConfig.get();
		return config.isDebugFileLog() && config.isDebugWolfLog();
	}

	public static synchronized void logWolf(String category, String message) {
		if (!isWolfLogEnabled()) {
			return;
		}
		log(category, message);
	}

	public static synchronized void log(String category, String message) {
		if (!YasmConfig.get().isDebugFileLog()) {
			return;
		}
		if (!ensureWriter()) {
			return;
		}
		try {
			String timestamp = LocalDateTime.now().format(LINE_TIME_FMT);
			writer.write('[');
			writer.write(timestamp);
			writer.write("] [");
			writer.write(category);
			writer.write("] ");
			writer.write(message);
			writer.newLine();
			writer.flush();
		} catch (IOException e) {
			SLF4J.warn("Failed writing to YASM debug log; closing log stream", e);
			closeQuietly();
			failedInit = true;
		}
	}

	public static synchronized void logConfigSnapshot(String playerName) {
		YasmConfig c = YasmConfig.get();
		logWolf("CONFIG", String.format(
				"player=%s enabled=%s bossGlow=%s bossTint=%s bossBeam=%s bossColor=#%06X chiefGlow=%s chiefTint=%s chiefBeam=%s chiefColor=#%06X hideOtherChiefs=%s hud=%s bannerMs=%d p1Float=%s detectors=[E:%s W:%s R:%s H:%s]",
				playerName,
				c.isModEnabled(),
				c.isHighlightBoss(),
				c.isBossModelTint(),
				c.isBossBeaconBeam(),
				c.getBossColor(),
				c.isHighlightPossessedChief(),
				c.isChiefModelTint(),
				c.isChiefBeaconBeam(),
				c.getChiefColor(),
				c.isHideOtherChiefGlow(),
				c.isHudWarningEnabled(),
				c.getBannerDurationMs(),
				c.isDetectPhase1BossFloat(),
				c.isDetectExplosive(),
				c.isDetectWarrior(),
				c.isDetectRanger(),
				c.isDetectHowling()
		));
	}

	public static synchronized Path getLogFilePath() {
		if (YasmConfig.get().isDebugFileLog()) {
			ensureWriter();
		}
		return logFilePath;
	}

	public static synchronized void close() {
		closeQuietly();
		failedInit = false;
	}

	private static void closeQuietly() {
		if (writer != null) {
			try {
				writer.flush();
				writer.close();
			} catch (IOException e) {
				SLF4J.warn("Failed closing YASM debug log file", e);
			} finally {
				writer = null;
			}
		}
	}

	private static boolean ensureWriter() {
		if (writer != null) {
			return true;
		}
		if (failedInit) {
			return false;
		}
		try {
			Path yasmLogsDir = FabricLoader.getInstance().getGameDir().resolve("logs").resolve("yasm");
			Files.createDirectories(yasmLogsDir);
			if (logFilePath == null) {
				String fileName = "yasm-" + LocalDateTime.now().format(FILE_TIME_FMT) + ".txt";
				logFilePath = yasmLogsDir.resolve(fileName);
			}
			writer = Files.newBufferedWriter(
					logFilePath,
					StandardCharsets.UTF_8,
					StandardOpenOption.CREATE,
					StandardOpenOption.APPEND
			);
			writer.write("=== Yet Another SkyBlock Mod (YASM) Debug Log Started " + LocalDateTime.now() + " ===");
			writer.newLine();
			writer.flush();
			return true;
		} catch (IOException e) {
			failedInit = true;
			SLF4J.warn("Failed to initialize YASM debug log file", e);
			return false;
		}
	}
}
